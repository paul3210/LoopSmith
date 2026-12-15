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
    VIP_TRIAL_AD,
    MEGA_PACK_SKIP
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
    private var billingClient: BillingClient? = null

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
    private var roundsSinceLastInterstitial = 0

    @Volatile
    private var lastInterstitialShownAtMs = System.currentTimeMillis()

    @Volatile
    private var rewardedAdWatchedThisRound = false

    @Volatile
    private var adsInitialized = false

    @Volatile
    private var pendingRewardSource: RewardedActionType? = null

    fun initialize() {
        // Ensure VIP defaults to inactive (0/5 stamps) unless earned via the 5-ad 24-Hour VIP Pass
        if (prefs.contains(KEY_IS_VIP) || prefs.contains("vip_runs_remaining") || prefs.contains("vipActive")) {
            prefs.edit()
                .remove(KEY_IS_VIP)
                .remove("vip_runs_remaining")
                .remove("vipActive")
                .apply()
        }
        lastInterstitialShownAtMs = System.currentTimeMillis()
        MobileAds.initialize(appContext) {
            adsInitialized = true
            mainHandler.post {
                preloadRevive()
                preloadRewarded()
                preloadInterstitial()
            }
        }
        startBillingConnection()
    }

    fun restoreAndRefresh() {
        if (!isInstalledFromPlayStore()) {
            storeStatus = BillingStoreStatus.UNAVAILABLE
        } else if (!isOnline()) {
            storeStatus = BillingStoreStatus.OFFLINE
        } else {
            val client = billingClient
            if (client == null || !client.isReady) {
                startBillingConnection()
            } else {
                queryPurchasesInternal()
                if (productDetailsCache.isEmpty()) {
                    queryProductDetails()
                }
            }
        }
        if (adsInitialized) {
            preloadAllAdsIfNeeded()
        }
    }

    fun onRoundStarted() {
        rewardedAdWatchedThisRound = false
        if (adsInitialized) {
            preloadAllAdsIfNeeded()
        }
    }

    fun isVip(): Boolean = synchronized(stateLock) {
        val expiresAt = prefs.getLong(KEY_VIP_EXPIRES_AT, 0L)
        if (expiresAt <= 0L) return@synchronized false
        val now = System.currentTimeMillis()
        if (now < expiresAt) {
            return@synchronized true
        }
        // Reset vipAdStamps back to 0 once the 24-hour VIP pass expires
        prefs.edit()
            .putLong(KEY_VIP_EXPIRES_AT, 0L)
            .putInt(KEY_VIP_AD_STAMPS, 0)
            .apply()
        false
    }

    fun getVipAdStamps(): Int = synchronized(stateLock) {
        val expiresAt = prefs.getLong(KEY_VIP_EXPIRES_AT, 0L)
        val now = System.currentTimeMillis()
        if (expiresAt > 0L) {
            if (now < expiresAt) {
                return@synchronized VIP_STAMP_REQUIRED_ADS
            }
            prefs.edit()
                .putLong(KEY_VIP_EXPIRES_AT, 0L)
                .putInt(KEY_VIP_AD_STAMPS, 0)
                .apply()
            return@synchronized 0
        }
        prefs.getInt(KEY_VIP_AD_STAMPS, 0).coerceIn(0, VIP_STAMP_REQUIRED_ADS - 1)
    }

    fun getVipRemainingMs(): Long = synchronized(stateLock) {
        val expiresAt = prefs.getLong(KEY_VIP_EXPIRES_AT, 0L)
        if (expiresAt <= 0L) return@synchronized 0L
        val rem = expiresAt - System.currentTimeMillis()
        if (rem <= 0L) {
            prefs.edit()
                .putLong(KEY_VIP_EXPIRES_AT, 0L)
                .putInt(KEY_VIP_AD_STAMPS, 0)
                .apply()
            0L
        } else {
            rem
        }
    }

    fun getVipCountdownLabel(): String {
        val remMs = getVipRemainingMs()
        if (remMs <= 0L) return "00H 00M REMAINING"
        if (remMs < 60_000L) {
            val secs = (remMs / 1000L).toInt().coerceAtLeast(1)
            return String.format(Locale.US, "00H 00M %02dS REMAINING", secs)
        }
        val totalMinutes = (remMs / 60_000L).toInt()
        val hours = totalMinutes / 60
        val mins = totalMinutes % 60
        return String.format(Locale.US, "%02dH %02dM REMAINING", hours, mins)
    }

    fun getVipCompactCountdownLabel(): String {
        val remMs = getVipRemainingMs()
        if (remMs <= 0L) return "00H 00M"
        if (remMs < 60_000L) {
            val secs = (remMs / 1000L).toInt().coerceAtLeast(1)
            return String.format(Locale.US, "00M %02dS", secs)
        }
        val totalMinutes = (remMs / 60_000L).toInt()
        val hours = totalMinutes / 60
        val mins = totalMinutes % 60
        return String.format(Locale.US, "%02dH %02dM", hours, mins)
    }

    fun isInstalledFromPlayStore(): Boolean {
        val installer = getInstallerPackageNameCompat()
        return installer == PLAY_STORE_PACKAGE && isPlayStoreInstalledCompat()
    }

    fun recordVipStampAdCompleted(): Boolean {
        val activated24h: Boolean
        val newCount: Int
        synchronized(stateLock) {
            if (isVip()) return true
            val next = prefs.getInt(KEY_VIP_AD_STAMPS, 0) + 1
            if (next >= VIP_STAMP_REQUIRED_ADS) {
                val expiresAt = System.currentTimeMillis() + VIP_24H_DURATION_MS
                prefs.edit()
                    .putInt(KEY_VIP_AD_STAMPS, VIP_STAMP_REQUIRED_ADS)
                    .putLong(KEY_VIP_EXPIRES_AT, expiresAt)
                    .apply()
                interstitialAd = null
                activated24h = true
                newCount = VIP_STAMP_REQUIRED_ADS
            } else {
                prefs.edit()
                    .putInt(KEY_VIP_AD_STAMPS, next)
                    .apply()
                activated24h = false
                newCount = next
            }
        }
        mainHandler.post {
            onStateChanged()
            onStatusMessage(
                if (activated24h) "24-Hour VIP Pass Activated!"
                else "VIP Progress: $newCount/$VIP_STAMP_REQUIRED_ADS Ads"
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
        if (!isInstalledFromPlayStore()) return BillingStoreStatus.UNAVAILABLE
        if (!isOnline()) return BillingStoreStatus.OFFLINE
        return storeStatus
    }

    fun getBillingStatusLabel(): String {
        if (!isInstalledFromPlayStore()) {
            return "MULTI-STORE · REWARDED VIP PASS"
        }
        if (!isOnline()) return "OFFLINE · EARN COINS IN ARENA"
        return when (storeStatus) {
            BillingStoreStatus.READY -> {
                if (productDetailsCache.isEmpty() && isQueryingProducts) {
                    "LOADING PLAY STORE..."
                } else if (productDetailsCache.isEmpty()) {
                    "PLAY STORE SYNCING..."
                } else {
                    "GOOGLE PLAY STORE READY"
                }
            }
            BillingStoreStatus.CONNECTING -> "CONNECTING TO PLAY STORE..."
            BillingStoreStatus.UNAVAILABLE -> "MULTI-STORE · REWARDED VIP PASS"
            BillingStoreStatus.OFFLINE -> "OFFLINE · EARN COINS IN ARENA"
        }
    }

    fun isReviveReady(): Boolean = isOnline() && reviveRewardedAd != null

    fun isRewardedReady(): Boolean = isOnline() && supplyDropRewardedAd != null

    fun isRewardedActionAvailable(
        actionType: RewardedActionType = RewardedActionType.FREE_COINS_150
    ): Boolean = when (actionType) {
        RewardedActionType.REVIVE -> isReviveReady()
        RewardedActionType.FREE_COINS_150,
        RewardedActionType.VIP_TRIAL_AD,
        RewardedActionType.DOUBLE_COINS,
        RewardedActionType.MYTHIC_UPGRADE,
        RewardedActionType.MEGA_PACK_SKIP -> isRewardedReady()
    }

    fun isRewardedAdReady(
        actionType: RewardedActionType = RewardedActionType.FREE_COINS_150
    ): Boolean = when (actionType) {
        RewardedActionType.REVIVE -> reviveRewardedAd != null
        RewardedActionType.FREE_COINS_150,
        RewardedActionType.VIP_TRIAL_AD,
        RewardedActionType.DOUBLE_COINS,
        RewardedActionType.MYTHIC_UPGRADE,
        RewardedActionType.MEGA_PACK_SKIP -> supplyDropRewardedAd != null
    }

    fun getFormattedPrice(productId: String, fallback: String): String {
        val details = productDetailsCache[productId]
        return details?.oneTimePurchaseOfferDetails?.formattedPrice ?: fallback
    }

    fun isProductPurchasable(productId: String): Boolean {
        if (!isInstalledFromPlayStore() || !isOnline()) return false
        val client = billingClient ?: return false
        return client.isReady && productDetailsCache.containsKey(productId)
    }

    fun launchPurchase(activity: Activity, productId: String) {
        if (!isInstalledFromPlayStore()) {
            storeStatus = BillingStoreStatus.UNAVAILABLE
            onStatusMessage("Play Store billing disabled on this store build")
            return
        }
        if (!isOnline()) {
            onStatusMessage("Offline: connect to internet to purchase")
            return
        }
        if (storeStatus == BillingStoreStatus.UNAVAILABLE) {
            onStatusMessage("Play Store unavailable in this build")
            return
        }
        val client = getOrCreateBillingClient()
        if (client == null || !client.isReady) {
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

        val result = client.launchBillingFlow(activity, flowParams)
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
        if (!isOnline()) {
            pendingRewardSource = null
            onUnavailable("Ad not ready — try again")
            return
        }

        val isReviveSlot = actionType == RewardedActionType.REVIVE
        val ad = if (isReviveSlot) reviveRewardedAd else supplyDropRewardedAd
        if (ad == null) {
            pendingRewardSource = null
            if (isReviveSlot) preloadReviveRewardedAdIfNeeded() else preloadSupplyDropRewardedAdIfNeeded()
            onUnavailable("Ad not ready — try again")
            return
        }

        val expectedSource = actionType
        pendingRewardSource = expectedSource
        var rewardEarned = false
        ad.fullScreenContentCallback = object : FullScreenContentCallback() {
            override fun onAdShowedFullScreenContent() {
                rewardedAdWatchedThisRound = true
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
                val sourceMatched = pendingRewardSource == expectedSource
                pendingRewardSource = null
                mainHandler.post {
                    if (rewardEarned && sourceMatched) {
                        onGranted()
                    } else {
                        onUnavailable("Ad not ready — try again")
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
                pendingRewardSource = null
                mainHandler.post {
                    onUnavailable("Ad not ready — try again")
                    onStateChanged()
                }
            }
        }

        ad.show(activity) { _ ->
            if (pendingRewardSource == expectedSource) {
                rewardEarned = true
            }
        }
    }

    fun maybeShowInterstitial(activity: Activity, watchedRewardedAdInRound: Boolean = false) {
        roundsSinceLastInterstitial++
        val skippedForRewarded = watchedRewardedAdInRound || rewardedAdWatchedThisRound
        rewardedAdWatchedThisRound = false

        if (isVip() || skippedForRewarded || !isOnline()) {
            preloadAllAdsIfNeeded()
            return
        }

        val now = System.currentTimeMillis()
        val elapsedMs = now - lastInterstitialShownAtMs
        if (roundsSinceLastInterstitial < MIN_ROUNDS_BETWEEN_INTERSTITIALS ||
            elapsedMs < INTERSTITIAL_COOLDOWN_MS
        ) {
            preloadInterstitialAdIfNeeded()
            return
        }

        val ad = interstitialAd
        if (ad == null) {
            preloadInterstitialAdIfNeeded()
            return
        }

        interstitialAd = null
        ad.fullScreenContentCallback = object : FullScreenContentCallback() {
            override fun onAdShowedFullScreenContent() {
                interstitialAd = null
                roundsSinceLastInterstitial = 0
                lastInterstitialShownAtMs = System.currentTimeMillis()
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

    fun isInterstitialReady(): Boolean = isOnline() && !isVip() && interstitialAd != null

    fun showScheduledInterstitial(activity: Activity, onAdClosed: () -> Unit) {
        if (isVip() || !isOnline()) {
            if (!isVip()) preloadInterstitialAdIfNeeded()
            mainHandler.post { onAdClosed() }
            return
        }

        val ad = interstitialAd
        if (ad == null) {
            preloadInterstitialAdIfNeeded()
            mainHandler.post { onAdClosed() }
            return
        }

        interstitialAd = null
        ad.fullScreenContentCallback = object : FullScreenContentCallback() {
            override fun onAdShowedFullScreenContent() {
                interstitialAd = null
                roundsSinceLastInterstitial = 0
                lastInterstitialShownAtMs = System.currentTimeMillis()
            }

            override fun onAdDismissedFullScreenContent() {
                interstitialAd = null
                preloadInterstitialAdIfNeeded()
                mainHandler.post {
                    onStateChanged()
                    onAdClosed()
                }
            }

            override fun onAdFailedToShowFullScreenContent(adError: AdError) {
                interstitialAd = null
                preloadInterstitialAdIfNeeded()
                mainHandler.post {
                    onStateChanged()
                    onAdClosed()
                }
            }
        }
        ad.show(activity)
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

    private fun getOrCreateBillingClient(): BillingClient? {
        if (!isInstalledFromPlayStore()) return null
        val existing = billingClient
        if (existing != null) return existing
        val created = BillingClient.newBuilder(appContext)
            .setListener(this)
            .enablePendingPurchases(
                PendingPurchasesParams.newBuilder()
                    .enableOneTimeProducts()
                    .build()
            )
            .enableAutoServiceReconnection()
            .build()
        billingClient = created
        return created
    }

    private fun startBillingConnection() {
        if (!isInstalledFromPlayStore()) {
            storeStatus = BillingStoreStatus.UNAVAILABLE
            mainHandler.post { onStateChanged() }
            return
        }
        if (!isOnline()) {
            storeStatus = BillingStoreStatus.OFFLINE
            return
        }
        val client = getOrCreateBillingClient() ?: run {
            storeStatus = BillingStoreStatus.UNAVAILABLE
            return
        }
        if (client.isReady || isConnecting) return
        isConnecting = true
        storeStatus = BillingStoreStatus.CONNECTING

        client.startConnection(object : BillingClientStateListener {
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
        val client = billingClient ?: return
        if (!client.isReady) return
        isQueryingProducts = true
        val products = listOf(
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
        client.queryProductDetailsAsync(params) { billingResult, queryProductDetailsResult ->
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
        val client = billingClient ?: return
        if (!client.isReady) return
        val params = QueryPurchasesParams.newBuilder()
            .setProductType(BillingClient.ProductType.INAPP)
            .build()

        client.queryPurchasesAsync(params) { billingResult, purchases ->
            if (billingResult.responseCode == BillingClient.BillingResponseCode.OK) {
                for (purchase in purchases) {
                    if (purchase.purchaseState == Purchase.PurchaseState.PURCHASED) {
                        processPurchase(purchase)
                    }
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
        val client = billingClient ?: return
        val hasConsumable = purchase.products.any {
            it == PRODUCT_SPARKS_10 || it == PRODUCT_SPARKS_50 || it == PRODUCT_COINS_5000
        }

        if (hasConsumable) {
            val consumeParams = ConsumeParams.newBuilder()
                .setPurchaseToken(purchase.purchaseToken)
                .build()

            client.consumeAsync(consumeParams) { consumeResult, _ ->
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

    fun preloadRevive() = preloadReviveRewardedAdIfNeeded()

    fun preloadRewarded() = preloadSupplyDropRewardedAdIfNeeded()

    fun preloadInterstitial() = preloadInterstitialAdIfNeeded()

    fun preloadAllAdsIfNeeded() {
        if (!adsInitialized) return
        if (Looper.myLooper() != Looper.getMainLooper()) {
            mainHandler.post { preloadAllAdsIfNeeded() }
            return
        }
        preloadRevive()
        preloadRewarded()
        preloadInterstitial()
    }

    private fun preloadReviveRewardedAdIfNeeded() {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            mainHandler.post { preloadReviveRewardedAdIfNeeded() }
            return
        }
        if (isLoadingReviveRewarded || reviveRewardedAd != null || !isOnline()) return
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
        if (Looper.myLooper() != Looper.getMainLooper()) {
            mainHandler.post { preloadSupplyDropRewardedAdIfNeeded() }
            return
        }
        if (isLoadingSupplyDropRewarded || supplyDropRewardedAd != null || !isOnline()) return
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
        if (Looper.myLooper() != Looper.getMainLooper()) {
            mainHandler.post { preloadInterstitialAdIfNeeded() }
            return
        }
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
        billingClient?.let { client ->
            if (client.isReady) {
                client.endConnection()
            }
        }
    }

    companion object {
        const val PRODUCT_SPARKS_10 = "sparks_10"
        const val PRODUCT_SPARKS_50 = "sparks_50"
        const val PRODUCT_COINS_5000 = "coins_5000"

        const val VIP_STAMP_REQUIRED_ADS = 5
        private const val VIP_24H_DURATION_MS = 86_400_000L
        private const val INTERSTITIAL_COOLDOWN_MS = 75_000L
        private const val MIN_ROUNDS_BETWEEN_INTERSTITIALS = 2
        private const val PLAY_STORE_PACKAGE = "com.android.vending"

        private const val PREFS_NAME = "loopsmith_monetization_v1"
        private const val KEY_IS_VIP = "is_vip_founder"
        private const val KEY_VIP_AD_STAMPS = "vipAdStamps"
        private const val KEY_VIP_EXPIRES_AT = "vipExpiresAtTimestamp"
        private const val KEY_SPARKS_BALANCE = "sparks_balance"
        private const val KEY_EXTRA_COINS = "extra_coins_credited"
    }
}
