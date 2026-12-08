package com.loopsmith.game

import android.app.Activity
import android.content.Context
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import android.os.Handler
import android.os.Looper
import com.android.billingclient.api.AcknowledgePurchaseParams
import com.android.billingclient.api.BillingClient
import com.android.billingclient.api.BillingClientStateListener
import com.android.billingclient.api.BillingFlowParams
import com.android.billingclient.api.BillingResult
import com.android.billingclient.api.ConsumeParams
import com.android.billingclient.api.PendingPurchasesParams
import com.android.billingclient.api.ProductDetails
import com.android.billingclient.api.Purchase
import com.android.billingclient.api.PurchasesUpdatedListener
import com.android.billingclient.api.QueryProductDetailsParams
import com.android.billingclient.api.QueryPurchasesParams
import com.google.android.gms.ads.AdError
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.FullScreenContentCallback
import com.google.android.gms.ads.LoadAdError
import com.google.android.gms.ads.MobileAds
import com.google.android.gms.ads.interstitial.InterstitialAd
import com.google.android.gms.ads.interstitial.InterstitialAdLoadCallback
import com.google.android.gms.ads.rewarded.RewardedAd
import com.google.android.gms.ads.rewarded.RewardedAdLoadCallback
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.min

enum class RewardedActionType {
    REVIVE,
    DOUBLE_COINS,
    MYTHIC_UPGRADE,
    FREE_COINS_150,
    VIP_TRIAL_AD
}

enum class BillingStoreStatus {
    CONNECTING,
    READY,
    UNAVAILABLE,
    OFFLINE
}

class MonetizationManager(
    context: Context,
    private val onStateChanged: () -> Unit,
    private val onCurrencyCredited: (coinsDelta: Int, sparksDelta: Int) -> Unit,
    private val onStatusMessage: (String) -> Unit
) : PurchasesUpdatedListener {

    private val appContext = context.applicationContext
    private val prefs: SharedPreferences =
        appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val mainHandler = Handler(Looper.getMainLooper())
    private val stateLock = Any()

    private val productDetailsCache = ConcurrentHashMap<String, ProductDetails>()
    private var reconnectAttempt = 0
    private var isConnecting = false

    @Volatile
    private var storeStatus: BillingStoreStatus = BillingStoreStatus.CONNECTING

    @Volatile
    private var isQueryingProducts: Boolean = false

    @Volatile
    private var reviveRewardedAd: RewardedAd? = null

    @Volatile
    private var isLoadingReviveRewarded = false

    @Volatile
    private var supplyDropRewardedAd: RewardedAd? = null

    @Volatile
    private var isLoadingSupplyDropRewarded = false

    @Volatile
    private var interstitialAd: InterstitialAd? = null

    @Volatile
    private var isLoadingInterstitial = false

    @Volatile
    private var lastInterstitialShownAtMs = 0L

    @Volatile
    private var adsInitialized = false

    private val billingClient: BillingClient = BillingClient.newBuilder(appContext)
        .setListener(this)
        .enablePendingPurchases(
            PendingPurchasesParams.newBuilder()
                .enableOneTimeProducts()
                .build()
        )
        .enableAutoServiceReconnection()
        .build()

    fun initialize() {
        MobileAds.initialize(appContext) {
            adsInitialized = true
            preloadAllAdsIfNeeded()
        }
        startBillingConnection()
    }

    fun restoreAndRefresh() {
        if (isNonPlayStoreInstallOrUnsupportedDevice()) {
            storeStatus = BillingStoreStatus.UNAVAILABLE
        } else if (!isOnline()) {
            storeStatus = BillingStoreStatus.OFFLINE
        } else if (!billingClient.isReady) {
            startBillingConnection()
        } else {
            queryPurchasesInternal()
            if (productDetailsCache.isEmpty()) {
                queryProductDetails()
            }
        }
        if (adsInitialized) {
            preloadAllAdsIfNeeded()
        }
    }

    fun isLifetimeVip(): Boolean = synchronized(stateLock) {
        prefs.getBoolean(KEY_IS_VIP, false)
    }

    fun isVipTrialActive(): Boolean = synchronized(stateLock) {
        prefs.getLong(KEY_VIP_TRIAL_EXPIRES_AT, 0L) > System.currentTimeMillis()
    }

    fun isVip(): Boolean = isLifetimeVip() || isVipTrialActive()

    fun getVipTrialAdCount(): Int = synchronized(stateLock) {
        if (isLifetimeVip() || isVipTrialActive()) 0
        else prefs.getInt(KEY_VIP_TRIAL_AD_COUNT, 0).coerceIn(0, VIP_TRIAL_REQUIRED_ADS - 1)
    }

    fun getVipTrialRemainingMs(): Long = synchronized(stateLock) {
        (prefs.getLong(KEY_VIP_TRIAL_EXPIRES_AT, 0L) - System.currentTimeMillis()).coerceAtLeast(0L)
    }

    fun getVipTrialRemainingLabel(): String {
        val remMs = getVipTrialRemainingMs()
        if (remMs <= 0L) return "0M"
        val totalMinutes = (remMs / 60_000L).toInt().coerceAtLeast(1)
        val hours = totalMinutes / 60
        val mins = totalMinutes % 60
        return if (hours > 0) {
            String.format(Locale.US, "%dH %02dM", hours, mins)
        } else {
            String.format(Locale.US, "%dM", mins)
        }
    }

    fun shouldUseVipTrialFallback(): Boolean {
        if (isLifetimeVip()) return false
        if (isNonPlayStoreInstallOrUnsupportedDevice()) return true
        return storeStatus == BillingStoreStatus.UNAVAILABLE
    }

    fun recordVipTrialAdCompleted(): Boolean {
        val activated24h: Boolean
        val newCount: Int
        synchronized(stateLock) {
            if (isVip()) return true
            val next = prefs.getInt(KEY_VIP_TRIAL_AD_COUNT, 0) + 1
            if (next >= VIP_TRIAL_REQUIRED_ADS) {
                val expiresAt = System.currentTimeMillis() + VIP_TRIAL_DURATION_MS
                prefs.edit()
                    .putInt(KEY_VIP_TRIAL_AD_COUNT, 0)
                    .putLong(KEY_VIP_TRIAL_EXPIRES_AT, expiresAt)
                    .apply()
                activated24h = true
                newCount = VIP_TRIAL_REQUIRED_ADS
            } else {
                prefs.edit()
                    .putInt(KEY_VIP_TRIAL_AD_COUNT, next)
                    .apply()
                activated24h = false
                newCount = next
            }
        }
        mainHandler.post {
            onStateChanged()
            onStatusMessage(
                if (activated24h) "24-Hour VIP Trial Activated!"
                else "VIP Trial Progress: $newCount/$VIP_TRIAL_REQUIRED_ADS Ads"
            )
        }
        return activated24h
    }

    fun getSparksBalance(): Int = synchronized(stateLock) {
        prefs.getInt(KEY_SPARKS_BALANCE, 0)
    }

    fun getExtraCoinsBalance(): Int = synchronized(stateLock) {
        prefs.getInt(KEY_EXTRA_COINS, 0)
    }

    fun spendSparks(amount: Int): Boolean = synchronized(stateLock) {
        if (amount <= 0) return@synchronized true
        val current = prefs.getInt(KEY_SPARKS_BALANCE, 0)
        if (current < amount) return@synchronized false
        prefs.edit().putInt(KEY_SPARKS_BALANCE, current - amount).apply()
        mainHandler.post { onStateChanged() }
        true
    }

    fun isOnline(): Boolean {
        val cm = appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return false
        val activeNetwork = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(activeNetwork) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
    }

    fun getStoreStatus(): BillingStoreStatus {
        if (isNonPlayStoreInstallOrUnsupportedDevice()) return BillingStoreStatus.UNAVAILABLE
        if (!isOnline()) return BillingStoreStatus.OFFLINE
        return storeStatus
    }

    fun getBillingStatusLabel(): String {
        if (isNonPlayStoreInstallOrUnsupportedDevice()) {
            return "MULTI-STORE MODE · 24H VIP TRIAL"
        }
        if (!isOnline()) return "OFFLINE · EARN COINS IN ARENA"
        return when (storeStatus) {
            BillingStoreStatus.READY -> {
                if (productDetailsCache.isEmpty() && isQueryingProducts) {
                    "LOADING PLAY STORE..."
                } else if (productDetailsCache.isEmpty()) {
                    "PLAY DEBUG / SIDELOAD MODE"
                } else {
                    "GOOGLE PLAY STORE READY"
                }
            }
            BillingStoreStatus.CONNECTING -> "CONNECTING TO PLAY STORE..."
            BillingStoreStatus.UNAVAILABLE -> "MULTI-STORE MODE · 24H VIP TRIAL"
            BillingStoreStatus.OFFLINE -> "OFFLINE · EARN COINS IN ARENA"
        }
    }

    fun isRewardedActionAvailable(
        actionType: RewardedActionType = RewardedActionType.FREE_COINS_150
    ): Boolean {
        if (isVip()) return true
        val adReady = when (actionType) {
            RewardedActionType.REVIVE -> reviveRewardedAd != null
            RewardedActionType.FREE_COINS_150,
            RewardedActionType.VIP_TRIAL_AD,
            RewardedActionType.DOUBLE_COINS,
            RewardedActionType.MYTHIC_UPGRADE -> supplyDropRewardedAd != null
        }
        return isOnline() && adReady
    }

    fun isRewardedAdReady(
        actionType: RewardedActionType = RewardedActionType.FREE_COINS_150
    ): Boolean = when (actionType) {
        RewardedActionType.REVIVE -> reviveRewardedAd != null
        RewardedActionType.FREE_COINS_150,
        RewardedActionType.VIP_TRIAL_AD,
        RewardedActionType.DOUBLE_COINS,
        RewardedActionType.MYTHIC_UPGRADE -> supplyDropRewardedAd != null
    }

    fun getFormattedPrice(productId: String, fallback: String): String {
        val details = productDetailsCache[productId]
        return details?.oneTimePurchaseOfferDetails?.formattedPrice ?: fallback
    }

    fun isProductPurchasable(productId: String): Boolean {
        if (!isOnline()) return false
        if (productId == PRODUCT_VIP_FOUNDER && isVip()) return false
        return billingClient.isReady && productDetailsCache.containsKey(productId)
    }

    fun launchPurchase(activity: Activity, productId: String) {
        if (!isOnline()) {
            onStatusMessage("Offline: connect to internet to purchase")
            return
        }
        if (productId == PRODUCT_VIP_FOUNDER && isVip()) {
            onStatusMessage("Ad-Free VIP Pass already active")
            return
        }
        if (shouldUseVipTrialFallback() && productId == PRODUCT_VIP_FOUNDER) {
            onStatusMessage("Use 24-Hour VIP Trial on this store build")
            return
        }
        if (storeStatus == BillingStoreStatus.UNAVAILABLE) {
            onStatusMessage("Play Store unavailable in this build")
            return
        }
        if (!billingClient.isReady) {
            startBillingConnection()
            onStatusMessage("Connecting to Google Play Store...")
            return
        }

        val details = productDetailsCache[productId]
        if (details == null) {
            queryProductDetails()
            onStatusMessage("Store items syncing from Google Play...")
            return
        }

        val productParams = BillingFlowParams.ProductDetailsParams.newBuilder()
            .setProductDetails(details)
            .build()

        val flowParams = BillingFlowParams.newBuilder()
            .setProductDetailsParamsList(listOf(productParams))
            .build()

        val result = billingClient.launchBillingFlow(activity, flowParams)
        if (result.responseCode != BillingClient.BillingResponseCode.OK) {
            onStatusMessage("Purchase canceled")
        }
    }

    fun triggerOptInRewardedAction(
        activity: Activity,
        actionType: RewardedActionType,
        onGranted: () -> Unit,
        onUnavailable: (String) -> Unit
    ) {
        // Lifetime VIP & active 24-Hour VIP Trial skip rewarded ad waits for gameplay/drop perks
        if (isVip()) {
            onGranted()
            return
        }

        if (!isOnline()) {
            onUnavailable("Offline: internet required for rewarded ad")
            return
        }

        val isReviveSlot = actionType == RewardedActionType.REVIVE
        val ad = if (isReviveSlot) reviveRewardedAd else supplyDropRewardedAd
        if (ad == null) {
            if (isReviveSlot) preloadReviveRewardedAdIfNeeded() else preloadSupplyDropRewardedAdIfNeeded()
            onUnavailable("Rewarded ad loading, try again shortly")
            return
        }

        var rewardEarned = false
        ad.fullScreenContentCallback = object : FullScreenContentCallback() {
            override fun onAdShowedFullScreenContent() {
                if (isReviveSlot) reviveRewardedAd = null else supplyDropRewardedAd = null
            }

            override fun onAdDismissedFullScreenContent() {
                if (isReviveSlot) {
                    reviveRewardedAd = null
                    preloadReviveRewardedAdIfNeeded()
                } else {
                    supplyDropRewardedAd = null
                    preloadSupplyDropRewardedAdIfNeeded()
                }
                mainHandler.post {
                    if (rewardEarned) {
                        onGranted()
                    } else {
                        onUnavailable("Ad closed before reward completed")
                    }
                    onStateChanged()
                }
            }

            override fun onAdFailedToShowFullScreenContent(adError: AdError) {
                if (isReviveSlot) {
                    reviveRewardedAd = null
                    preloadReviveRewardedAdIfNeeded()
                } else {
                    supplyDropRewardedAd = null
                    preloadSupplyDropRewardedAdIfNeeded()
                }
                mainHandler.post {
                    onUnavailable("Unable to display ad right now")
                    onStateChanged()
                }
            }
        }

        ad.show(activity) { _ ->
            rewardEarned = true
        }
    }

    fun maybeShowInterstitial(activity: Activity) {
        if (isVip() || !isOnline()) return

        val now = System.currentTimeMillis()
        if (now - lastInterstitialShownAtMs < INTERSTITIAL_COOLDOWN_MS) {
            preloadInterstitialAdIfNeeded()
            return
        }

        val ad = interstitialAd
        if (ad == null) {
            preloadInterstitialAdIfNeeded()
            return
        }

        lastInterstitialShownAtMs = now
        ad.fullScreenContentCallback = object : FullScreenContentCallback() {
            override fun onAdShowedFullScreenContent() {
                interstitialAd = null
            }

            override fun onAdDismissedFullScreenContent() {
                interstitialAd = null
                preloadInterstitialAdIfNeeded()
                mainHandler.post { onStateChanged() }
            }

            override fun onAdFailedToShowFullScreenContent(adError: AdError) {
                interstitialAd = null
                preloadInterstitialAdIfNeeded()
                mainHandler.post { onStateChanged() }
            }
        }
        ad.show(activity)
    }

    private fun isNonPlayStoreInstallOrUnsupportedDevice(): Boolean {
        val installer = getInstallerPackageNameCompat()
        if (installer != null && installer != PLAY_STORE_PACKAGE) {
            return true
        }
        return !isPlayStoreInstalledCompat()
    }

    private fun getInstallerPackageNameCompat(): String? {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                appContext.packageManager.getInstallSourceInfo(appContext.packageName).installingPackageName
            } else {
                @Suppress("DEPRECATION")
                appContext.packageManager.getInstallerPackageName(appContext.packageName)
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun isPlayStoreInstalledCompat(): Boolean {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                appContext.packageManager.getPackageInfo(
                    PLAY_STORE_PACKAGE,
                    PackageManager.PackageInfoFlags.of(0)
                )
            } else {
                @Suppress("DEPRECATION")
                appContext.packageManager.getPackageInfo(PLAY_STORE_PACKAGE, 0)
            }
            true
        } catch (_: PackageManager.NameNotFoundException) {
            false
        } catch (_: Exception) {
            false
        }
    }

    private fun startBillingConnection() {
        if (isNonPlayStoreInstallOrUnsupportedDevice()) {
            storeStatus = BillingStoreStatus.UNAVAILABLE
            mainHandler.post { onStateChanged() }
            return
        }
        if (!isOnline()) {
            storeStatus = BillingStoreStatus.OFFLINE
            return
        }
        if (billingClient.isReady || isConnecting) return
        isConnecting = true
        storeStatus = BillingStoreStatus.CONNECTING

        billingClient.startConnection(object : BillingClientStateListener {
            override fun onBillingSetupFinished(billingResult: BillingResult) {
                isConnecting = false
                when (billingResult.responseCode) {
                    BillingClient.BillingResponseCode.OK -> {
                        reconnectAttempt = 0
                        storeStatus = BillingStoreStatus.READY
                        queryProductDetails()
                        queryPurchasesInternal()
                    }
                    BillingClient.BillingResponseCode.BILLING_UNAVAILABLE,
                    BillingClient.BillingResponseCode.FEATURE_NOT_SUPPORTED -> {
                        storeStatus = BillingStoreStatus.UNAVAILABLE
                        mainHandler.post { onStateChanged() }
                    }
                    else -> {
                        if (reconnectAttempt >= 2) {
                            storeStatus = BillingStoreStatus.UNAVAILABLE
                        } else {
                            scheduleBillingReconnect()
                        }
                        mainHandler.post { onStateChanged() }
                    }
                }
            }

            override fun onBillingServiceDisconnected() {
                isConnecting = false
                storeStatus = BillingStoreStatus.CONNECTING
                scheduleBillingReconnect()
            }
        })
    }

    private fun scheduleBillingReconnect() {
        val delayMs = (1000L shl min(reconnectAttempt, 5)).coerceAtMost(32000L)
        reconnectAttempt++
        mainHandler.postDelayed({ startBillingConnection() }, delayMs)
    }

    private fun queryProductDetails() {
        isQueryingProducts = true
        val products = listOf(
            PRODUCT_VIP_FOUNDER,
            PRODUCT_SPARKS_10,
            PRODUCT_SPARKS_50,
            PRODUCT_COINS_5000
        ).map { id ->
            QueryProductDetailsParams.Product.newBuilder()
                .setProductId(id)
                .setProductType(BillingClient.ProductType.INAPP)
                .build()
        }

        val params = QueryProductDetailsParams.newBuilder()
            .setProductList(products)
            .build()

        // Play Billing 9.1.0 returns QueryProductDetailsResult containing productDetailsList
        billingClient.queryProductDetailsAsync(params) { billingResult, queryProductDetailsResult ->
            isQueryingProducts = false
            if (billingResult.responseCode == BillingClient.BillingResponseCode.OK) {
                for (details in queryProductDetailsResult.productDetailsList.orEmpty()) {
                    productDetailsCache[details.productId] = details
                }
            }
            mainHandler.post { onStateChanged() }
        }
    }

    private fun queryPurchasesInternal() {
        if (!billingClient.isReady) return
        val params = QueryPurchasesParams.newBuilder()
            .setProductType(BillingClient.ProductType.INAPP)
            .build()

        billingClient.queryPurchasesAsync(params) { billingResult, purchases ->
            if (billingResult.responseCode == BillingClient.BillingResponseCode.OK) {
                var vipFound = false
                for (purchase in purchases) {
                    if (purchase.purchaseState == Purchase.PurchaseState.PURCHASED) {
                        if (purchase.products.contains(PRODUCT_VIP_FOUNDER)) {
                            vipFound = true
                        }
                        processPurchase(purchase)
                    }
                }
                if (vipFound && !isLifetimeVip()) {
                    setVipUnlocked(true)
                }
            }
        }
    }

    override fun onPurchasesUpdated(
        billingResult: BillingResult,
        purchases: List<Purchase>?
    ) {
        when (billingResult.responseCode) {
            BillingClient.BillingResponseCode.OK -> {
                purchases?.forEach { purchase ->
                    when (purchase.purchaseState) {
                        Purchase.PurchaseState.PURCHASED -> processPurchase(purchase)
                        Purchase.PurchaseState.PENDING -> {
                            mainHandler.post { onStatusMessage("Purchase pending confirmation") }
                        }
                        else -> Unit
                    }
                }
            }
            BillingClient.BillingResponseCode.USER_CANCELED -> {
                mainHandler.post { onStatusMessage("Purchase canceled") }
            }
            BillingClient.BillingResponseCode.ITEM_ALREADY_OWNED -> {
                queryPurchasesInternal()
            }
            BillingClient.BillingResponseCode.BILLING_UNAVAILABLE -> {
                storeStatus = BillingStoreStatus.UNAVAILABLE
                mainHandler.post { onStatusMessage("Play Store unavailable on this build") }
            }
            else -> {
                mainHandler.post { onStatusMessage("Play Store syncing (${billingResult.responseCode})") }
            }
        }
    }

    private fun processPurchase(purchase: Purchase) {
        val isVipProduct = purchase.products.contains(PRODUCT_VIP_FOUNDER)
        val hasConsumable = purchase.products.any {
            it == PRODUCT_SPARKS_10 || it == PRODUCT_SPARKS_50 || it == PRODUCT_COINS_5000
        }

        if (isVipProduct) {
            setVipUnlocked(true)
            if (!purchase.isAcknowledged) {
                val ackParams = AcknowledgePurchaseParams.newBuilder()
                    .setPurchaseToken(purchase.purchaseToken)
                    .build()
                billingClient.acknowledgePurchase(ackParams) { ackResult ->
                    if (ackResult.responseCode == BillingClient.BillingResponseCode.OK) {
                        mainHandler.post {
                            onStateChanged()
                            onStatusMessage("Founder's VIP Pass activated!")
                        }
                    }
                }
            } else {
                mainHandler.post { onStateChanged() }
            }
        }

        if (hasConsumable) {
            val consumeParams = ConsumeParams.newBuilder()
                .setPurchaseToken(purchase.purchaseToken)
                .build()

            billingClient.consumeAsync(consumeParams) { consumeResult, _ ->
                if (consumeResult.responseCode == BillingClient.BillingResponseCode.OK) {
                    var coinsDelta = 0
                    var sparksDelta = 0
                    for (productId in purchase.products) {
                        when (productId) {
                            PRODUCT_SPARKS_10 -> sparksDelta += 10
                            PRODUCT_SPARKS_50 -> sparksDelta += 50
                            PRODUCT_COINS_5000 -> coinsDelta += 5000
                        }
                    }
                    creditCurrencyInternal(coinsDelta, sparksDelta)
                    mainHandler.post {
                        onCurrencyCredited(coinsDelta, sparksDelta)
                        onStateChanged()
                        val msg = buildString {
                            if (sparksDelta > 0) append("+$sparksDelta Sparks ")
                            if (coinsDelta > 0) append("+$coinsDelta Coins ")
                            append("credited!")
                        }
                        onStatusMessage(msg)
                    }
                }
            }
        }
    }

    private fun setVipUnlocked(unlocked: Boolean) {
        synchronized(stateLock) {
            prefs.edit().putBoolean(KEY_IS_VIP, unlocked).apply()
        }
        if (unlocked) {
            reviveRewardedAd = null
            supplyDropRewardedAd = null
            interstitialAd = null
        }
    }

    private fun creditCurrencyInternal(coinsDelta: Int, sparksDelta: Int) {
        synchronized(stateLock) {
            val prevSparks = prefs.getInt(KEY_SPARKS_BALANCE, 0)
            val prevExtraCoins = prefs.getInt(KEY_EXTRA_COINS, 0)
            prefs.edit()
                .putInt(KEY_SPARKS_BALANCE, prevSparks + sparksDelta)
                .putInt(KEY_EXTRA_COINS, prevExtraCoins + coinsDelta)
                .apply()
        }
    }

    private fun preloadAllAdsIfNeeded() {
        preloadReviveRewardedAdIfNeeded()
        preloadSupplyDropRewardedAdIfNeeded()
        preloadInterstitialAdIfNeeded()
    }

    private fun preloadReviveRewardedAdIfNeeded() {
        if (isVip() || isLoadingReviveRewarded || reviveRewardedAd != null || !isOnline()) return
        isLoadingReviveRewarded = true

        val request = AdRequest.Builder().build()
        RewardedAd.load(
            appContext,
            BuildConfig.ADMOB_REVIVE_ID,
            request,
            object : RewardedAdLoadCallback() {
                override fun onAdLoaded(ad: RewardedAd) {
                    isLoadingReviveRewarded = false
                    reviveRewardedAd = ad
                    mainHandler.post { onStateChanged() }
                }

                override fun onAdFailedToLoad(error: LoadAdError) {
                    isLoadingReviveRewarded = false
                    reviveRewardedAd = null
                    mainHandler.post { onStateChanged() }
                }
            }
        )
    }

    private fun preloadSupplyDropRewardedAdIfNeeded() {
        if (isVip() || isLoadingSupplyDropRewarded || supplyDropRewardedAd != null || !isOnline()) return
        isLoadingSupplyDropRewarded = true

        val request = AdRequest.Builder().build()
        RewardedAd.load(
            appContext,
            BuildConfig.ADMOB_SUPPLY_DROP_ID,
            request,
            object : RewardedAdLoadCallback() {
                override fun onAdLoaded(ad: RewardedAd) {
                    isLoadingSupplyDropRewarded = false
                    supplyDropRewardedAd = ad
                    mainHandler.post { onStateChanged() }
                }

                override fun onAdFailedToLoad(error: LoadAdError) {
                    isLoadingSupplyDropRewarded = false
                    supplyDropRewardedAd = null
                    mainHandler.post { onStateChanged() }
                }
            }
        )
    }

    private fun preloadInterstitialAdIfNeeded() {
        if (isVip() || isLoadingInterstitial || interstitialAd != null || !isOnline()) return
        isLoadingInterstitial = true

        val request = AdRequest.Builder().build()
        InterstitialAd.load(
            appContext,
            BuildConfig.ADMOB_INTERSTITIAL_ID,
            request,
            object : InterstitialAdLoadCallback() {
                override fun onAdLoaded(ad: InterstitialAd) {
                    isLoadingInterstitial = false
                    interstitialAd = ad
                    mainHandler.post { onStateChanged() }
                }

                override fun onAdFailedToLoad(error: LoadAdError) {
                    isLoadingInterstitial = false
                    interstitialAd = null
                    mainHandler.post { onStateChanged() }
                }
            }
        )
    }

    fun destroy() {
        mainHandler.removeCallbacksAndMessages(null)
        if (billingClient.isReady) {
            billingClient.endConnection()
        }
    }

    companion object {
        const val PRODUCT_VIP_FOUNDER = "vip_founder"
        const val PRODUCT_SPARKS_10 = "sparks_10"
        const val PRODUCT_SPARKS_50 = "sparks_50"
        const val PRODUCT_COINS_5000 = "coins_5000"

        const val VIP_TRIAL_REQUIRED_ADS = 3
        private const val VIP_TRIAL_DURATION_MS = 24L * 60L * 60L * 1000L
        private const val INTERSTITIAL_COOLDOWN_MS = 45_000L
        private const val PLAY_STORE_PACKAGE = "com.android.vending"

        private const val PREFS_NAME = "loopsmith_monetization_v1"
        private const val KEY_IS_VIP = "is_vip_founder"
        private const val KEY_VIP_TRIAL_AD_COUNT = "vip_trial_ad_count"
        private const val KEY_VIP_TRIAL_EXPIRES_AT = "vip_trial_expires_at"
        private const val KEY_SPARKS_BALANCE = "sparks_balance"
        private const val KEY_EXTRA_COINS = "extra_coins_credited"
    }
}
