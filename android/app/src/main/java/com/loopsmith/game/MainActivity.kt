package com.loopsmith.game

import android.os.Build
import android.os.Bundle
import android.view.View
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat

class MainActivity : ComponentActivity(), MonetizationHost {

    private lateinit var soundManager: SoundManager
    private lateinit var hapticManager: HapticManager
    private lateinit var monetizationManager: MonetizationManager
    private lateinit var loopEngine: LoopEngine
    private lateinit var gameView: GameView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val density = resources.displayMetrics.density
        soundManager = SoundManager()
        hapticManager = HapticManager(this)

        monetizationManager = MonetizationManager(
            context = this,
            onStateChanged = {
                // State is read live by LoopEngine & GameView on render/touch
            },
            onCurrencyCredited = { coinsDelta, _ ->
                if (::loopEngine.isInitialized && coinsDelta > 0) {
                    loopEngine.creditPurchasedCoins(coinsDelta)
                }
            },
            onStatusMessage = { msg ->
                if (::loopEngine.isInitialized) {
                    loopEngine.showToast(msg)
                }
            }
        )
        monetizationManager.initialize()

        loopEngine = LoopEngine(
            context = this,
            density = density,
            soundManager = soundManager,
            hapticManager = hapticManager,
            monetizationManager = monetizationManager,
            monetizationHost = this
        )

        gameView = GameView(
            context = this,
            engine = loopEngine,
            soundManager = soundManager
        )
        setContentView(gameView)

        ViewCompat.setOnApplyWindowInsetsListener(gameView) { _, insets ->
            val topInset = insets.getInsetsIgnoringVisibility(
                WindowInsetsCompat.Type.displayCutout() or WindowInsetsCompat.Type.systemBars()
            ).top
            gameView.setSafeTopInset(topInset.toFloat())
            insets
        }
        ViewCompat.requestApplyInsets(gameView)

        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        applyImmersiveFullscreen()

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (!loopEngine.handleBackPressed()) {
                    isEnabled = false
                    onBackPressedDispatcher.onBackPressed()
                }
            }
        })
    }

    override fun requestPurchase(productId: String) {
        runOnUiThread {
            monetizationManager.launchPurchase(this, productId)
        }
    }

    override fun requestRewardedAction(
        actionType: RewardedActionType,
        onGranted: () -> Unit,
        onUnavailable: () -> Unit
    ) {
        runOnUiThread {
            monetizationManager.triggerOptInRewardedAction(
                activity = this,
                actionType = actionType,
                onGranted = onGranted,
                onUnavailable = { message ->
                    loopEngine.showToast(message)
                    onUnavailable()
                }
            )
        }
    }

    override fun requestPostRunInterstitial(watchedRewardedAdInRound: Boolean) {
        runOnUiThread {
            monetizationManager.maybeShowInterstitial(this, watchedRewardedAdInRound)
        }
    }

    override fun requestScheduledInterstitialBreak(onAdClosed: () -> Unit) {
        runOnUiThread {
            monetizationManager.showScheduledInterstitial(this, onAdClosed)
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) {
            applyImmersiveFullscreen()
        }
    }

    override fun onResume() {
        super.onResume()
        applyImmersiveFullscreen()
        monetizationManager.restoreAndRefresh()
        gameView.resumeLoop()
    }

    override fun onPause() {
        if (::loopEngine.isInitialized) {
            loopEngine.onAppBackgrounded()
        }
        gameView.pauseLoop()
        super.onPause()
    }

    override fun onDestroy() {
        gameView.pauseLoop()
        monetizationManager.destroy()
        soundManager.release()
        super.onDestroy()
    }

    private fun applyImmersiveFullscreen() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            @Suppress("DEPRECATION")
            window.setDecorFitsSystemWindows(false)
            window.insetsController?.let { controller ->
                controller.hide(WindowInsets.Type.statusBars() or WindowInsets.Type.navigationBars())
                controller.systemBarsBehavior =
                    WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            }
        } else {
            @Suppress("DEPRECATION")
            window.decorView.systemUiVisibility = (
                View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                    or View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                    or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                    or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                    or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                    or View.SYSTEM_UI_FLAG_FULLSCREEN
                )
        }
    }
}
