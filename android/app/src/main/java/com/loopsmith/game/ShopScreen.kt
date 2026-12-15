package com.loopsmith.game

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random

enum class ShopTab(val title: String) {
    UPGRADES("UPGRADES"),
    SKINS("SKINS"),
    VIP_DROPS("VIP & DROPS")
}

enum class ArmoryUpgrade(
    val id: String,
    val title: String,
    val levelCosts: IntArray,
    val accentColor: Int
) {
    FEVER_MAGNET(
        id = "fever_magnet",
        title = "Fever Magnet",
        levelCosts = intArrayOf(300, 750, 1850, 4200, 9500),
        accentColor = Color.rgb(232, 121, 249)
    ),
    SHIELD_MATRIX(
        id = "shield_matrix",
        title = "Shield Matrix",
        levelCosts = intArrayOf(500, 1200, 2800, 6200, 13500),
        accentColor = Color.rgb(0, 240, 255)
    ),
    COMBO_MULTIPLIER(
        id = "combo_multiplier",
        title = "Combo Multiplier",
        levelCosts = intArrayOf(250, 650, 1600, 3800, 8500),
        accentColor = Color.rgb(255, 184, 0)
    ),
    COIN_SURGE(
        id = "coin_surge",
        title = "Coin Surge",
        levelCosts = intArrayOf(400, 950, 2200, 5000, 11000),
        accentColor = Color.rgb(52, 211, 153)
    );

    fun nextLevelCost(currentLevel: Int): Int {
        val idx = currentLevel.coerceIn(0, levelCosts.lastIndex)
        return levelCosts[idx]
    }

    fun progressionLabel(currentLevel: Int): String {
        val lvl = currentLevel.coerceIn(0, MAX_LEVEL)
        val next = min(MAX_LEVEL, lvl + 1)
        return when (this) {
            FEVER_MAGNET -> {
                if (lvl >= MAX_LEVEL) "+${lvl * 12}% Fever Charge"
                else "${lvl * 12}% → ${next * 12}% Fever"
            }
            SHIELD_MATRIX -> {
                if (lvl >= MAX_LEVEL) "Shield · -${lvl * 8}% Load"
                else "${lvl * 8}% → ${next * 8}% Load Resist"
            }
            COMBO_MULTIPLIER -> {
                if (lvl >= MAX_LEVEL) "+${lvl * 10}% Pts · +${lvl * 0.5f}s"
                else "+${lvl * 10}% → +${next * 10}% Pts"
            }
            COIN_SURGE -> {
                if (lvl >= MAX_LEVEL) "+${lvl * 15}% Arena Coins"
                else "+${lvl * 15}% → +${next * 15}% Coins"
            }
        }
    }

    companion object {
        const val MAX_LEVEL = 5
    }
}

private data class AmbientSpark(
    var xRatio: Float,
    var yRatio: Float,
    var speedY: Float,
    var driftPhase: Float,
    var sizeDp: Float,
    var color: Int
)

private data class ShopParticle(
    var x: Float,
    var y: Float,
    var vx: Float,
    var vy: Float,
    var radius: Float,
    var color: Int,
    var life: Float,
    val maxLife: Float
)

private data class ShopPopupText(
    val text: String,
    var x: Float,
    var y: Float,
    var vy: Float,
    val color: Int,
    var life: Float,
    val maxLife: Float
)

class ShopScreen(
    private val density: Float,
    private val soundManager: SoundManager,
    private val hapticManager: HapticManager
) {
    private val bgColor = Color.rgb(9, 12, 20)           // #090C14
    private val panelTopColor = Color.rgb(13, 19, 34)   // #0D1322
    private val panelBotColor = Color.rgb(20, 29, 51)   // #141D33
    private val vipTopColor = Color.rgb(30, 23, 10)     // #1E170A
    private val vipBotColor = Color.rgb(43, 31, 10)     // #2B1F0A
    private val cyanColor = Color.rgb(0, 240, 255)      // #00F0FF
    private val goldColor = Color.rgb(255, 184, 0)      // #FFB800
    private val magentaColor = Color.rgb(232, 121, 249) // #E879F9
    private val emeraldColor = Color.rgb(52, 211, 153)  // #34D399
    private val slateFill = Color.rgb(28, 37, 56)
    private val slateBevel = Color.rgb(14, 19, 32)
    private val slateText = Color.rgb(148, 163, 184)

    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val gridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1f
        color = Color.argb(24, 0, 240, 255)
    }
    private val outerFramePaint = Paint().apply {
        style = Paint.Style.STROKE
        strokeWidth = 1f
        color = Color.argb(56, 0, 240, 255)
    }
    private val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
    }
    private val monoPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
    }

    private val rect = RectF()
    private val auxRect = RectF()
    private val previewRect = RectF()
    private val path = Path()

    var activeTab: ShopTab = ShopTab.UPGRADES
        private set

    private var timeSec = 0f
    private var tabIndicatorPos = 0f

    // Top bar spring & roll-up coin counter
    private var backPressed = false
    private var backScale = 1f
    private var displayedCoins = 0f
    private var lastSyncedCoins = -1
    private var coinSparkleTimer = 0f

    // Per-card juice state
    private val upgradeBounceTimer = FloatArray(ArmoryUpgrade.entries.size)
    private val skinFlashTimer = FloatArray(TrailGlow.entries.size)
    private var supplyDropBounceTimer = 0f
    private var megaVaultBounceTimer = 0f

    // Hitboxes computed on draw
    private val backRect = RectF()
    private val coinBadgeRect = RectF()
    private val tabRects = Array(ShopTab.entries.size) { RectF() }
    private val upgradeCardRects = Array(ArmoryUpgrade.entries.size) { RectF() }
    private val upgradeBtnRects = Array(ArmoryUpgrade.entries.size) { RectF() }
    private val skinCardRects = Array(TrailGlow.entries.size) { RectF() }
    private val skinBtnRects = Array(TrailGlow.entries.size) { RectF() }
    private val skinTryRects = Array(TrailGlow.entries.size) { RectF() }
    private val vipHeroRect = RectF()
    private val vipStampCtaRect = RectF()
    private val dropCardRect = RectF()
    private val dropCtaRect = RectF()
    private val megaVaultCardRect = RectF()
    private val megaVaultCtaRect = RectF()
    private val megaVaultSkipRect = RectF()

    private val particles = ArrayList<ShopParticle>(128)
    private val popups = ArrayList<ShopPopupText>(24)
    private val ambientSparks = Array(22) { idx ->
        val colors = intArrayOf(cyanColor, goldColor, magentaColor, emeraldColor)
        AmbientSpark(
            xRatio = ((idx * 37) % 100) / 100f,
            yRatio = ((idx * 53) % 100) / 100f,
            speedY = 0.025f + (idx % 5) * 0.008f,
            driftPhase = idx * 0.7f,
            sizeDp = 1.2f + (idx % 3) * 0.65f,
            color = colors[idx % colors.size]
        )
    }

    fun onEnter(currentCoins: Int, initialTab: ShopTab = ShopTab.UPGRADES) {
        activeTab = initialTab
        tabIndicatorPos = initialTab.ordinal.toFloat()
        backPressed = false
        backScale = 1f
        displayedCoins = currentCoins.toFloat()
        lastSyncedCoins = currentCoins
        coinSparkleTimer = 0f
        particles.clear()
        popups.clear()
        for (i in upgradeBounceTimer.indices) upgradeBounceTimer[i] = 0f
        for (i in skinFlashTimer.indices) skinFlashTimer[i] = 0f
        supplyDropBounceTimer = 0f
        megaVaultBounceTimer = 0f
    }

    fun triggerSupplyDropRewardFX(coinsAdded: Int) {
        supplyDropBounceTimer = 0.42f
        coinSparkleTimer = 0.75f
        val bx = if (!dropCtaRect.isEmpty) dropCtaRect.centerX() else coinBadgeRect.centerX()
        val by = if (!dropCtaRect.isEmpty) dropCtaRect.centerY() else coinBadgeRect.centerY()
        spawnBurst(bx, by, goldColor, cyanColor, 26)
        popups.add(
            ShopPopupText(
                text = "+$coinsAdded COINS",
                x = bx,
                y = by - 14f * density,
                vy = -44f * density,
                color = goldColor,
                life = 0.95f,
                maxLife = 0.95f
            )
        )
    }

    fun triggerMegaVaultRewardFX(coinsAdded: Int) {
        megaVaultBounceTimer = 0.45f
        coinSparkleTimer = 0.85f
        val bx = if (!megaVaultCtaRect.isEmpty) megaVaultCtaRect.centerX() else coinBadgeRect.centerX()
        val by = if (!megaVaultCtaRect.isEmpty) megaVaultCtaRect.centerY() else coinBadgeRect.centerY()
        spawnBurst(bx, by, goldColor, emeraldColor, 32)
        popups.add(
            ShopPopupText(
                text = "+$coinsAdded VAULT!",
                x = bx,
                y = by - 14f * density,
                vy = -46f * density,
                color = goldColor,
                life = 1.0f,
                maxLife = 1.0f
            )
        )
    }

    fun triggerMegaVaultSkipCooldownFX() {
        megaVaultBounceTimer = 0.45f
        val bx = if (!megaVaultCardRect.isEmpty) megaVaultCardRect.centerX() else coinBadgeRect.centerX()
        val by = if (!megaVaultCardRect.isEmpty) megaVaultCardRect.centerY() else coinBadgeRect.centerY()
        spawnBurst(bx, by, emeraldColor, goldColor, 28)
        popups.add(
            ShopPopupText(
                text = "COOLDOWN SKIPPED!",
                x = bx,
                y = by - 14f * density,
                vy = -44f * density,
                color = emeraldColor,
                life = 0.95f,
                maxLife = 0.95f
            )
        )
    }

    fun triggerVipStampProgressFX(completedCount: Int, activated24h: Boolean) {
        val bx = if (!vipStampCtaRect.isEmpty) vipStampCtaRect.centerX() else vipHeroRect.centerX()
        val by = if (!vipStampCtaRect.isEmpty) vipStampCtaRect.centerY() else vipHeroRect.centerY()
        spawnBurst(bx, by, goldColor, if (activated24h) emeraldColor else cyanColor, if (activated24h) 30 else 18)
        popups.add(
            ShopPopupText(
                text = if (activated24h) "24H VIP ACTIVE!" else "STAMP $completedCount/5",
                x = bx,
                y = by - 14f * density,
                vy = -44f * density,
                color = goldColor,
                life = 0.95f,
                maxLife = 0.95f
            )
        )
    }

    fun triggerSkinTrialActivatedFX(skinIndex: Int) {
        if (skinIndex !in skinFlashTimer.indices) return
        skinFlashTimer[skinIndex] = 0.55f
        val skin = TrailGlow.entries[skinIndex]
        val card = skinCardRects[skinIndex]
        val bx = if (!card.isEmpty) card.centerX() else coinBadgeRect.centerX()
        val by = if (!card.isEmpty) card.centerY() else coinBadgeRect.centerY()
        spawnBurst(bx, by, skin.previewColor, goldColor, 26)
        popups.add(
            ShopPopupText(
                text = "TRIAL ACTIVE!",
                x = bx,
                y = by - 14f * density,
                vy = -44f * density,
                color = goldColor,
                life = 0.95f,
                maxLife = 0.95f
            )
        )
    }

    fun update(dt: Float, actualCoins: Int) {
        timeSec += dt

        if (lastSyncedCoins < 0) {
            lastSyncedCoins = actualCoins
            displayedCoins = actualCoins.toFloat()
        } else if (actualCoins != lastSyncedCoins) {
            lastSyncedCoins = actualCoins
            coinSparkleTimer = 0.65f
        }
        val diff = actualCoins - displayedCoins
        if (abs(diff) < 0.8f) {
            displayedCoins = actualCoins.toFloat()
        } else {
            displayedCoins += diff * min(1f, dt * 11f)
        }

        if (coinSparkleTimer > 0f) coinSparkleTimer = max(0f, coinSparkleTimer - dt)
        if (supplyDropBounceTimer > 0f) supplyDropBounceTimer = max(0f, supplyDropBounceTimer - dt)
        if (megaVaultBounceTimer > 0f) megaVaultBounceTimer = max(0f, megaVaultBounceTimer - dt)

        val targetTab = activeTab.ordinal.toFloat()
        tabIndicatorPos += (targetTab - tabIndicatorPos) * min(1f, dt * 16f)

        val targetBackScale = if (backPressed) 0.91f else 1f
        backScale += (targetBackScale - backScale) * min(1f, dt * 22f)

        for (i in upgradeBounceTimer.indices) {
            if (upgradeBounceTimer[i] > 0f) {
                upgradeBounceTimer[i] = max(0f, upgradeBounceTimer[i] - dt)
            }
        }
        for (i in skinFlashTimer.indices) {
            if (skinFlashTimer[i] > 0f) {
                skinFlashTimer[i] = max(0f, skinFlashTimer[i] - dt)
            }
        }

        for (spark in ambientSparks) {
            spark.yRatio -= spark.speedY * dt
            if (spark.yRatio < -0.04f) {
                spark.yRatio = 1.04f
                spark.xRatio = Random.nextFloat()
            }
        }

        for (i in particles.size - 1 downTo 0) {
            val p = particles[i]
            p.x += p.vx * dt
            p.y += p.vy * dt
            p.vx *= 0.92f
            p.vy *= 0.92f
            p.life -= dt
            if (p.life <= 0f) particles.removeAt(i)
        }

        for (i in popups.size - 1 downTo 0) {
            val pop = popups[i]
            pop.y += pop.vy * dt
            pop.life -= dt
            if (pop.life <= 0f) popups.removeAt(i)
        }
    }

    fun onTouchStart(x: Float, y: Float) {
        backPressed = backRect.contains(x, y)
    }

    fun onTouchMove(x: Float, y: Float) {
        if (backPressed && !backRect.contains(x, y)) {
            backPressed = false
        }
    }

    fun onTouchEnd(x: Float, y: Float, engine: LoopEngine) {
        val wasBackPressed = backPressed
        backPressed = false

        if (wasBackPressed && backRect.contains(x, y)) {
            soundManager.playTrailTick(1)
            hapticManager.vibrateGraze()
            engine.closeShop()
            return
        }

        for ((idx, tab) in ShopTab.entries.withIndex()) {
            if (tabRects[idx].contains(x, y)) {
                if (activeTab != tab) {
                    activeTab = tab
                    soundManager.playTrailTick((idx * 2 + 2) % 8)
                    hapticManager.vibrateGraze()
                }
                return
            }
        }

        when (activeTab) {
            ShopTab.UPGRADES -> {
                for ((idx, upgrade) in ArmoryUpgrade.entries.withIndex()) {
                    if (upgradeBtnRects[idx].contains(x, y) || upgradeCardRects[idx].contains(x, y)) {
                        val btn = upgradeBtnRects[idx]
                        if (engine.purchaseArmoryUpgrade(upgrade)) {
                            upgradeBounceTimer[idx] = 0.36f
                            coinSparkleTimer = 0.65f
                            spawnBurst(btn.centerX(), btn.centerY(), upgrade.accentColor, goldColor, 22)
                            popups.add(
                                ShopPopupText(
                                    text = "+1 LVL",
                                    x = btn.centerX(),
                                    y = btn.top - 4f * density,
                                    vy = -46f * density,
                                    color = cyanColor,
                                    life = 0.85f,
                                    maxLife = 0.85f
                                )
                            )
                        }
                        return
                    }
                }
            }

            ShopTab.SKINS -> {
                for ((idx, skin) in TrailGlow.entries.withIndex()) {
                    if (!skinTryRects[idx].isEmpty && skinTryRects[idx].contains(x, y)) {
                        soundManager.playTrailTick(4)
                        hapticManager.vibrateGraze()
                        engine.requestTrialSkinFromShop(skin, idx)
                        return
                    }
                    if (skinBtnRects[idx].contains(x, y) || skinCardRects[idx].contains(x, y)) {
                        val changed = engine.handleTrailPurchaseOrEquip(skin)
                        if (changed) {
                            skinFlashTimer[idx] = 0.48f
                            coinSparkleTimer = 0.65f
                            val card = skinCardRects[idx]
                            spawnBurst(card.centerX(), card.centerY(), skin.previewColor, cyanColor, 20)
                        }
                        return
                    }
                }
            }

            ShopTab.VIP_DROPS -> {
                if (!vipStampCtaRect.isEmpty && (vipStampCtaRect.contains(x, y) || vipHeroRect.contains(x, y))) {
                    soundManager.playTrailTick(4)
                    hapticManager.vibrateGraze()
                    engine.requestVipStampFromArmory()
                    return
                }
                if (!dropCtaRect.isEmpty && (dropCtaRect.contains(x, y) || dropCardRect.contains(x, y))) {
                    soundManager.playTrailTick(5)
                    hapticManager.vibrateGraze()
                    engine.requestSupplyDropFromArmory()
                    return
                }
                if (!megaVaultSkipRect.isEmpty && (megaVaultSkipRect.contains(x, y) || (engine.getMegaVaultCooldownRemainingMs() > 0L && megaVaultCardRect.contains(x, y)))) {
                    soundManager.playTrailTick(6)
                    hapticManager.vibrateGraze()
                    engine.requestSkipMegaVaultCooldownFromArmory()
                    return
                }
                if (!megaVaultCtaRect.isEmpty && (megaVaultCtaRect.contains(x, y) || megaVaultCardRect.contains(x, y))) {
                    soundManager.playTrailTick(6)
                    hapticManager.vibrateGraze()
                    engine.requestMegaVaultFromArmory()
                    return
                }
            }
        }
    }

    fun draw(canvas: Canvas, w: Float, h: Float, engine: LoopEngine) {
        canvas.drawColor(bgColor)
        drawAmbientBackground(canvas, w, h)

        val sidePad = 12f * density
        val topBarTop = 12f * density
        val topBarH = 36f * density

        drawTopBar(canvas, w, sidePad, topBarTop, topBarH)

        val tabsTop = topBarTop + topBarH + 10f * density
        val tabsH = 36f * density
        drawSegmentedTabs(canvas, sidePad, tabsTop, w - sidePad, tabsH)

        val contentTop = tabsTop + tabsH + 10f * density
        val contentBottom = h - 12f * density
        val contentLeft = sidePad
        val contentRight = w - sidePad

        when (activeTab) {
            ShopTab.UPGRADES -> drawUpgradesTab(
                canvas,
                contentLeft,
                contentTop,
                contentRight,
                contentBottom,
                engine
            )
            ShopTab.SKINS -> drawSkinsTab(
                canvas,
                contentLeft,
                contentTop,
                contentRight,
                contentBottom,
                engine
            )
            ShopTab.VIP_DROPS -> drawVipAndDropsTab(
                canvas,
                contentLeft,
                contentTop,
                contentRight,
                contentBottom,
                engine
            )
        }

        drawParticlesAndPopups(canvas)
    }

    private fun drawAmbientBackground(canvas: Canvas, w: Float, h: Float) {
        val colStep = w / 6f
        val rowStep = h / 11f
        val dx = (timeSec * 6f * density) % colStep
        val dy = (timeSec * 4f * density) % rowStep

        var x = -colStep + dx
        while (x < w + colStep) {
            canvas.drawLine(x, 0f, x, h, gridPaint)
            x += colStep
        }
        var y = -rowStep + dy
        while (y < h + rowStep) {
            canvas.drawLine(0f, y, w, y, gridPaint)
            y += rowStep
        }

        val pulseAlpha = (16 + 10 * sin(timeSec * 1.4f)).toInt().coerceIn(8, 30)
        fillPaint.color = withAlpha(cyanColor, pulseAlpha)
        canvas.drawCircle(w * 0.5f, h * 0.32f, min(w, h) * 0.45f, fillPaint)

        for (spark in ambientSparks) {
            val sx = spark.xRatio * w + sin(timeSec * 1.2f + spark.driftPhase) * 8f * density
            val sy = spark.yRatio * h
            val alpha = (95 + 75 * sin(timeSec * 3.1f + spark.driftPhase)).toInt().coerceIn(30, 175)
            fillPaint.color = withAlpha(spark.color, alpha)
            canvas.drawCircle(sx, sy, spark.sizeDp * density, fillPaint)
        }

        canvas.drawRect(0.5f, 0.5f, w - 0.5f, h - 0.5f, outerFramePaint)
    }

    private fun drawObsidianCardShell(
        canvas: Canvas,
        bounds: RectF,
        radius: Float,
        borderColor: Int,
        borderAlpha: Int,
        strokeWidthDp: Float,
        topColor: Int = panelTopColor,
        botColor: Int = panelBotColor,
        auraColor: Int = Color.TRANSPARENT
    ) {
        if (auraColor != Color.TRANSPARENT) {
            auxRect.set(bounds.left - 2f * density, bounds.top - 2f * density, bounds.right + 2f * density, bounds.bottom + 2f * density)
            strokePaint.color = withAlpha(auraColor, 58)
            strokePaint.strokeWidth = 4f * density
            canvas.drawRoundRect(auxRect, radius + 2f * density, radius + 2f * density, strokePaint)
        }

        fillPaint.shader = LinearGradient(
            bounds.left,
            bounds.top,
            bounds.left,
            bounds.bottom,
            topColor,
            botColor,
            Shader.TileMode.CLAMP
        )
        canvas.drawRoundRect(bounds, radius, radius, fillPaint)
        fillPaint.shader = null

        // Subtle inner top-edge highlight
        strokePaint.color = Color.argb(48, 255, 255, 255)
        strokePaint.strokeWidth = 1f * density
        canvas.drawLine(
            bounds.left + radius * 0.65f,
            bounds.top + 1.2f * density,
            bounds.right - radius * 0.65f,
            bounds.top + 1.2f * density,
            strokePaint
        )

        strokePaint.color = withAlpha(borderColor, borderAlpha)
        strokePaint.strokeWidth = strokeWidthDp * density
        canvas.drawRoundRect(bounds, radius, radius, strokePaint)
    }

    private fun drawTactileBevelButton(
        canvas: Canvas,
        bounds: RectF,
        label: String,
        isAffordable: Boolean,
        isActiveBadge: Boolean,
        isMaxed: Boolean,
        accentColor: Int,
        showLockWhenUnaffordable: Boolean,
        pulsePhase: Float = 0f
    ) {
        val radius = 9.5f * density
        val bevelDepth = 3f * density

        if (isActiveBadge || isMaxed) {
            val badgeAccent = if (isMaxed) emeraldColor else cyanColor
            fillPaint.color = withAlpha(badgeAccent, 46)
            canvas.drawRoundRect(bounds, radius, radius, fillPaint)
            strokePaint.color = withAlpha(badgeAccent, 235)
            strokePaint.strokeWidth = 1.4f * density
            canvas.drawRoundRect(bounds, radius, radius, strokePaint)

            monoPaint.textAlign = Paint.Align.CENTER
            monoPaint.textSize = 10f * density
            monoPaint.color = badgeAccent
            canvas.drawText(label, bounds.centerX(), bounds.centerY() + 3.6f * density, monoPaint)
            return
        }

        if (isAffordable) {
            // Subtle outer pulse glow
            val pulseAlpha = (42 + 32 * sin(timeSec * 4.5f + pulsePhase)).toInt().coerceIn(20, 88)
            auxRect.set(bounds.left - 1.8f * density, bounds.top - 1.8f * density, bounds.right + 1.8f * density, bounds.bottom + 2.2f * density)
            fillPaint.color = withAlpha(accentColor, pulseAlpha)
            canvas.drawRoundRect(auxRect, radius + 1.8f * density, radius + 1.8f * density, fillPaint)

            // 3D darkened bottom bevel
            val bevelDark = Color.rgb(
                (Color.red(accentColor) * 0.45f).toInt(),
                (Color.green(accentColor) * 0.45f).toInt(),
                (Color.blue(accentColor) * 0.45f).toInt()
            )
            fillPaint.color = bevelDark
            canvas.drawRoundRect(bounds, radius, radius, fillPaint)

            // Raised glowing face
            auxRect.set(bounds.left, bounds.top, bounds.right, bounds.bottom - bevelDepth)
            val topTint = blendColor(accentColor, Color.WHITE, 0.22f)
            fillPaint.shader = LinearGradient(
                auxRect.left,
                auxRect.top,
                auxRect.left,
                auxRect.bottom,
                topTint,
                accentColor,
                Shader.TileMode.CLAMP
            )
            canvas.drawRoundRect(auxRect, radius, radius, fillPaint)
            fillPaint.shader = null

            // Top crisp specular rim
            strokePaint.color = Color.argb(115, 255, 255, 255)
            strokePaint.strokeWidth = 1f * density
            canvas.drawLine(
                auxRect.left + radius * 0.5f,
                auxRect.top + 1f * density,
                auxRect.right - radius * 0.5f,
                auxRect.top + 1f * density,
                strokePaint
            )

            monoPaint.textAlign = Paint.Align.CENTER
            var labelSize = 10.2f * density
            monoPaint.textSize = labelSize
            val maxTextW = max(24f * density, auxRect.width() - 16f * density)
            val measuredW = monoPaint.measureText(label)
            if (measuredW > maxTextW) {
                labelSize = max(7.4f * density, labelSize * (maxTextW / measuredW))
                monoPaint.textSize = labelSize
            }
            monoPaint.color = bgColor
            canvas.drawText(label, auxRect.centerX(), auxRect.centerY() + labelSize * 0.35f, monoPaint)
        } else {
            // Unaffordable: crisp dark slate bevel + padlock vector icon + price
            fillPaint.color = slateBevel
            canvas.drawRoundRect(bounds, radius, radius, fillPaint)

            auxRect.set(bounds.left, bounds.top, bounds.right, bounds.bottom - bevelDepth * 0.7f)
            fillPaint.color = slateFill
            canvas.drawRoundRect(auxRect, radius, radius, fillPaint)
            strokePaint.color = Color.argb(85, 148, 163, 184)
            strokePaint.strokeWidth = 1f * density
            canvas.drawRoundRect(auxRect, radius, radius, strokePaint)

            monoPaint.textSize = 10f * density
            val textW = monoPaint.measureText(label)
            val lockSize = if (showLockWhenUnaffordable) 8.5f * density else 0f
            val gap = if (showLockWhenUnaffordable) 5f * density else 0f
            val totalW = lockSize + gap + textW
            val startX = auxRect.centerX() - totalW * 0.5f

            if (showLockWhenUnaffordable) {
                drawLockVectorIcon(
                    canvas,
                    startX + lockSize * 0.5f,
                    auxRect.centerY(),
                    lockSize * 0.52f,
                    slateText
                )
            }

            monoPaint.textAlign = Paint.Align.LEFT
            monoPaint.color = slateText
            canvas.drawText(
                label,
                startX + lockSize + gap,
                auxRect.centerY() + 3.5f * density,
                monoPaint
            )
        }
    }

    private fun drawTopBar(
        canvas: Canvas,
        w: Float,
        sidePad: Float,
        top: Float,
        height: Float
    ) {
        val backW = 78f * density
        val backH = 31f * density
        val backTop = top + (height - backH) * 0.5f
        backRect.set(sidePad, backTop, sidePad + backW, backTop + backH)

        canvas.save()
        canvas.scale(backScale, backScale, backRect.centerX(), backRect.centerY())
        val backRadius = backH * 0.5f
        fillPaint.color = panelTopColor
        canvas.drawRoundRect(backRect, backRadius, backRadius, fillPaint)
        strokePaint.color = withAlpha(cyanColor, 185)
        strokePaint.strokeWidth = 1.2f * density
        canvas.drawRoundRect(backRect, backRadius, backRadius, strokePaint)

        monoPaint.textAlign = Paint.Align.CENTER
        monoPaint.textSize = 10.2f * density
        monoPaint.color = cyanColor
        canvas.drawText("← BACK", backRect.centerX(), backRect.centerY() + 3.6f * density, monoPaint)
        canvas.restore()

        val cx = w * 0.5f
        val titleY = top + height * 0.5f + 7f * density
        titlePaint.textAlign = Paint.Align.CENTER
        titlePaint.textSize = 19.5f * density
        titlePaint.color = withAlpha(cyanColor, 95)
        canvas.drawText("ARMORY", cx, titleY + 1.4f * density, titlePaint)
        titlePaint.color = Color.WHITE
        canvas.drawText("ARMORY", cx, titleY, titlePaint)

        val coinValue = displayedCoins.roundToInt()
        val coinText = formatNumber(coinValue) + " C"
        monoPaint.textSize = 10.8f * density
        val badgeW = max(78f * density, monoPaint.measureText(coinText) + 28f * density)
        val badgeH = 31f * density
        val badgeTop = top + (height - badgeH) * 0.5f
        coinBadgeRect.set(w - sidePad - badgeW, badgeTop, w - sidePad, badgeTop + badgeH)

        val sparkleProgress = (coinSparkleTimer / 0.65f).coerceIn(0f, 1f)
        val badgeScale = 1f + 0.08f * sin(sparkleProgress * PI.toFloat())
        canvas.save()
        canvas.scale(badgeScale, badgeScale, coinBadgeRect.centerX(), coinBadgeRect.centerY())
        val coinRad = badgeH * 0.5f
        fillPaint.color = withAlpha(goldColor, if (sparkleProgress > 0f) 48 else 28)
        canvas.drawRoundRect(coinBadgeRect, coinRad, coinRad, fillPaint)
        strokePaint.color = withAlpha(goldColor, if (sparkleProgress > 0f) 255 else 195)
        strokePaint.strokeWidth = 1.2f * density
        canvas.drawRoundRect(coinBadgeRect, coinRad, coinRad, strokePaint)

        val dotX = coinBadgeRect.left + 13f * density
        val dotY = coinBadgeRect.centerY()
        fillPaint.color = goldColor
        canvas.drawCircle(dotX, dotY, 4.2f * density, fillPaint)
        fillPaint.color = bgColor
        canvas.drawCircle(dotX, dotY, 1.5f * density, fillPaint)

        monoPaint.textAlign = Paint.Align.RIGHT
        monoPaint.color = goldColor
        canvas.drawText(
            coinText,
            coinBadgeRect.right - 10f * density,
            coinBadgeRect.centerY() + 3.7f * density,
            monoPaint
        )
        canvas.restore()

        if (sparkleProgress > 0.02f) {
            val starAlpha = (255 * sparkleProgress).toInt().coerceIn(0, 255)
            for (i in 0 until 4) {
                val ang = (i * 90f + 35f) * (PI.toFloat() / 180f)
                val dist = (14f + (1f - sparkleProgress) * 16f) * density
                val sx = coinBadgeRect.centerX() + cos(ang) * dist
                val sy = coinBadgeRect.centerY() + sin(ang) * dist * 0.7f
                fillPaint.color = withAlpha(goldColor, starAlpha)
                canvas.drawCircle(sx, sy, 2.2f * density * sparkleProgress, fillPaint)
            }
        }
    }

    private fun drawSegmentedTabs(
        canvas: Canvas,
        left: Float,
        top: Float,
        right: Float,
        height: Float
    ) {
        rect.set(left, top, right, top + height)
        val radius = 12f * density
        fillPaint.color = panelTopColor
        canvas.drawRoundRect(rect, radius, radius, fillPaint)
        strokePaint.color = Color.argb(60, 0, 240, 255)
        strokePaint.strokeWidth = 1f * density
        canvas.drawRoundRect(rect, radius, radius, strokePaint)

        val pad = 3.5f * density
        val tabW = (rect.width() - pad * 2f) / ShopTab.entries.size
        val tabH = height - pad * 2f

        val indLeft = left + pad + tabIndicatorPos * tabW
        auxRect.set(indLeft, top + pad, indLeft + tabW, top + pad + tabH)
        fillPaint.color = withAlpha(cyanColor, 42)
        canvas.drawRoundRect(auxRect, 9f * density, 9f * density, fillPaint)
        strokePaint.color = withAlpha(cyanColor, 215)
        strokePaint.strokeWidth = 1.2f * density
        canvas.drawRoundRect(auxRect, 9f * density, 9f * density, strokePaint)

        monoPaint.textAlign = Paint.Align.CENTER
        monoPaint.textSize = 9.8f * density
        for ((idx, tab) in ShopTab.entries.withIndex()) {
            val tLeft = left + pad + idx * tabW
            tabRects[idx].set(tLeft, top + pad, tLeft + tabW, top + pad + tabH)
            val isSelected = activeTab == tab
            monoPaint.color = if (isSelected) cyanColor else slateText
            canvas.drawText(
                tab.title,
                tabRects[idx].centerX(),
                tabRects[idx].centerY() + 3.5f * density,
                monoPaint
            )
        }
    }

    private fun drawUpgradesTab(
        canvas: Canvas,
        left: Float,
        top: Float,
        right: Float,
        bottom: Float,
        engine: LoopEngine
    ) {
        val gap = 9f * density
        val cardW = (right - left - gap) * 0.5f
        val cardH = (bottom - top - gap) * 0.5f

        for ((idx, upgrade) in ArmoryUpgrade.entries.withIndex()) {
            val col = idx % 2
            val row = idx / 2
            val cLeft = left + col * (cardW + gap)
            val cTop = top + row * (cardH + gap)
            val cardRect = upgradeCardRects[idx]
            cardRect.set(cLeft, cTop, cLeft + cardW, cTop + cardH)

            val level = engine.getUpgradeLevel(upgrade)
            val isMax = level >= ArmoryUpgrade.MAX_LEVEL
            val cost = upgrade.nextLevelCost(level)
            val canAfford = !isMax && engine.totalCoins >= cost

            val bounceP = (upgradeBounceTimer[idx] / 0.36f).coerceIn(0f, 1f)
            val cardScale = if (bounceP > 0f) 1f + 0.055f * sin(bounceP * PI.toFloat() * 1.5f) * bounceP else 1f

            canvas.save()
            canvas.scale(cardScale, cardScale, cardRect.centerX(), cardRect.centerY())

            val cardRad = 14f * density
            drawObsidianCardShell(
                canvas = canvas,
                bounds = cardRect,
                radius = cardRad,
                borderColor = upgrade.accentColor,
                borderAlpha = if (bounceP > 0f) 245 else if (canAfford || isMax) 165 else 85,
                strokeWidthDp = if (bounceP > 0f || canAfford) 1.5f else 1.15f,
                auraColor = if (canAfford) upgrade.accentColor else Color.TRANSPARENT
            )

            // Top row inside card: glowing radial icon badge + LVL x/5 pill
            val pad = 11f * density
            val iconFloatY = sin(timeSec * 3.0f + idx * 1.3f) * 2.2f * density
            val iconSize = min(cardH * 0.23f, 38f * density)
            val iconCx = cardRect.left + pad + iconSize * 0.5f
            val iconCy = cardRect.top + pad + iconSize * 0.5f + iconFloatY
            val iconR = iconSize * 0.44f

            // Vibrant radial glow behind the upgrade icon
            fillPaint.shader = RadialGradient(
                iconCx,
                iconCy,
                iconSize * 0.92f,
                withAlpha(upgrade.accentColor, 110),
                withAlpha(upgrade.accentColor, 0),
                Shader.TileMode.CLAMP
            )
            canvas.drawCircle(iconCx, iconCy, iconSize * 0.92f, fillPaint)
            fillPaint.shader = null

            auxRect.set(
                iconCx - iconSize * 0.5f,
                iconCy - iconSize * 0.5f,
                iconCx + iconSize * 0.5f,
                iconCy + iconSize * 0.5f
            )
            fillPaint.color = withAlpha(upgrade.accentColor, 34)
            canvas.drawRoundRect(auxRect, 10f * density, 10f * density, fillPaint)
            strokePaint.color = withAlpha(upgrade.accentColor, 155)
            strokePaint.strokeWidth = 1.1f * density
            canvas.drawRoundRect(auxRect, 10f * density, 10f * density, strokePaint)
            drawUpgradeVectorIcon(canvas, upgrade, iconCx, iconCy, iconR)

            // LVL x/5 badge at top-right
            monoPaint.textSize = 9.2f * density
            val lvlText = "LVL $level/${ArmoryUpgrade.MAX_LEVEL}"
            val badgeW = monoPaint.measureText(lvlText) + 14f * density
            val badgeH = 20f * density
            auxRect.set(
                cardRect.right - pad - badgeW,
                cardRect.top + pad,
                cardRect.right - pad,
                cardRect.top + pad + badgeH
            )
            fillPaint.color = withAlpha(upgrade.accentColor, 32)
            canvas.drawRoundRect(auxRect, badgeH * 0.5f, badgeH * 0.5f, fillPaint)
            strokePaint.color = withAlpha(upgrade.accentColor, 130)
            strokePaint.strokeWidth = 1f
            canvas.drawRoundRect(auxRect, badgeH * 0.5f, badgeH * 0.5f, strokePaint)
            monoPaint.textAlign = Paint.Align.CENTER
            monoPaint.color = upgrade.accentColor
            canvas.drawText(lvlText, auxRect.centerX(), auxRect.centerY() + 3.2f * density, monoPaint)

            // Title & exact stat progression (zero dead space)
            val textTop = cardRect.top + pad + iconSize + 15f * density
            titlePaint.textAlign = Paint.Align.LEFT
            titlePaint.textSize = 13.5f * density
            titlePaint.color = Color.WHITE
            canvas.drawText(upgrade.title, cardRect.left + pad, textTop, titlePaint)

            monoPaint.textAlign = Paint.Align.LEFT
            monoPaint.textSize = 10f * density
            monoPaint.color = upgrade.accentColor
            canvas.drawText(upgrade.progressionLabel(level), cardRect.left + pad, textTop + 15f * density, monoPaint)

            // Bottom CTA + segmented energy pips anchored cleanly
            val btnH = min(34f * density, cardH * 0.21f)
            val btnRect = upgradeBtnRects[idx]
            btnRect.set(
                cardRect.left + pad,
                cardRect.bottom - pad - btnH,
                cardRect.right - pad,
                cardRect.bottom - pad
            )

            // Segmented glowing energy pips directly above the CTA button
            val pipY = btnRect.top - 12f * density
            val pipH = 5.5f * density
            val pipGap = 4f * density
            val pipW = (cardRect.width() - pad * 2f - pipGap * (ArmoryUpgrade.MAX_LEVEL - 1)) / ArmoryUpgrade.MAX_LEVEL
            for (p in 0 until ArmoryUpgrade.MAX_LEVEL) {
                val px = cardRect.left + pad + p * (pipW + pipGap)
                auxRect.set(px, pipY, px + pipW, pipY + pipH)
                val lit = p < level
                if (lit) {
                    fillPaint.color = withAlpha(upgrade.accentColor, 80)
                    canvas.drawRoundRect(
                        px - 1f * density,
                        pipY - 1f * density,
                        px + pipW + 1f * density,
                        pipY + pipH + 1f * density,
                        3.5f * density,
                        3.5f * density,
                        fillPaint
                    )
                    fillPaint.color = upgrade.accentColor
                } else {
                    fillPaint.color = Color.argb(65, 148, 163, 184)
                }
                canvas.drawRoundRect(auxRect, 3f * density, 3f * density, fillPaint)
            }

            val btnLabel = if (isMax) "✓ MAXED" else "${formatNumber(cost)} C"
            drawTactileBevelButton(
                canvas = canvas,
                bounds = btnRect,
                label = btnLabel,
                isAffordable = canAfford,
                isActiveBadge = false,
                isMaxed = isMax,
                accentColor = upgrade.accentColor,
                showLockWhenUnaffordable = !isMax && !canAfford,
                pulsePhase = idx * 1.1f
            )

            canvas.restore()
        }
    }

    private fun drawSkinsTab(
        canvas: Canvas,
        left: Float,
        top: Float,
        right: Float,
        bottom: Float,
        engine: LoopEngine
    ) {
        val gap = 9f * density
        val cardW = (right - left - gap) * 0.5f
        val cardH = (bottom - top - gap) * 0.5f
        val equippedSkin = engine.getEffectiveEquippedTrail()
        val rewardReady = engine.isRewardedReady()

        for ((idx, skin) in TrailGlow.entries.withIndex()) {
            val col = idx % 2
            val row = idx / 2
            val cLeft = left + col * (cardW + gap)
            val cTop = top + row * (cardH + gap)
            val cardRect = skinCardRects[idx]
            cardRect.set(cLeft, cTop, cLeft + cardW, cTop + cardH)

            val unlocked = engine.isTrailUnlocked(skin)
            val isTrialActive = !unlocked && engine.trialTrail == skin
            val equipped = unlocked && equippedSkin == skin
            val canAfford = engine.totalCoins >= skin.coinCost
            val flashP = (skinFlashTimer[idx] / 0.48f).coerceIn(0f, 1f)

            val cardRad = 14f * density
            drawObsidianCardShell(
                canvas = canvas,
                bounds = cardRect,
                radius = cardRad,
                borderColor = when {
                    flashP > 0f -> Color.WHITE
                    isTrialActive -> goldColor
                    equipped -> cyanColor
                    unlocked || canAfford -> skin.previewColor
                    else -> slateText
                },
                borderAlpha = when {
                    flashP > 0f -> (255 * flashP).toInt()
                    isTrialActive || equipped -> 245
                    unlocked || canAfford -> 145
                    else -> 78
                },
                strokeWidthDp = if (isTrialActive || equipped || flashP > 0f) 1.75f else 1.15f,
                auraColor = when {
                    isTrialActive -> goldColor
                    equipped -> cyanColor
                    else -> Color.TRANSPARENT
                }
            )

            val pad = 9.5f * density

            // Top header: Rarity badge + ACTIVE / TRIAL ACTIVE pill
            val rarityColor = rarityColorFor(skin.rarity)
            monoPaint.textSize = 8.2f * density
            val badgeW = monoPaint.measureText(skin.rarity) + 11f * density
            val badgeH = 16f * density
            auxRect.set(cardRect.left + pad, cardRect.top + pad, cardRect.left + pad + badgeW, cardRect.top + pad + badgeH)
            fillPaint.color = withAlpha(rarityColor, 36)
            canvas.drawRoundRect(auxRect, 4.5f * density, 4.5f * density, fillPaint)
            strokePaint.color = withAlpha(rarityColor, 165)
            strokePaint.strokeWidth = 1f
            canvas.drawRoundRect(auxRect, 4.5f * density, 4.5f * density, strokePaint)
            monoPaint.textAlign = Paint.Align.CENTER
            monoPaint.color = rarityColor
            canvas.drawText(skin.rarity, auxRect.centerX(), auxRect.centerY() + 3f * density, monoPaint)

            if (isTrialActive) {
                val trialBadge = "TRIAL ACTIVE"
                monoPaint.textSize = 7.6f * density
                val tbW = monoPaint.measureText(trialBadge) + 10f * density
                auxRect.set(
                    cardRect.right - pad - tbW,
                    cardRect.top + pad,
                    cardRect.right - pad,
                    cardRect.top + pad + badgeH
                )
                fillPaint.color = withAlpha(goldColor, 42)
                canvas.drawRoundRect(auxRect, 4.5f * density, 4.5f * density, fillPaint)
                strokePaint.color = withAlpha(goldColor, 225)
                strokePaint.strokeWidth = 1f
                canvas.drawRoundRect(auxRect, 4.5f * density, 4.5f * density, strokePaint)
                monoPaint.textAlign = Paint.Align.CENTER
                monoPaint.color = goldColor
                canvas.drawText(trialBadge, auxRect.centerX(), auxRect.centerY() + 2.8f * density, monoPaint)
            } else if (equipped) {
                monoPaint.textAlign = Paint.Align.RIGHT
                monoPaint.textSize = 8.2f * density
                monoPaint.color = cyanColor
                canvas.drawText("ACTIVE", cardRect.right - pad, auxRect.centerY() + 3f * density, monoPaint)
            }

            // Enriched live mini-canvas orbital preview
            val pTop = auxRect.bottom + 6f * density
            val pHeight = cardH * 0.355f
            previewRect.set(cardRect.left + pad, pTop, cardRect.right - pad, pTop + pHeight)
            fillPaint.color = bgColor
            canvas.drawRoundRect(previewRect, 10f * density, 10f * density, fillPaint)
            strokePaint.color = withAlpha(if (isTrialActive) goldColor else skin.previewColor, 95)
            strokePaint.strokeWidth = 1f
            canvas.drawRoundRect(previewRect, 10f * density, 10f * density, strokePaint)

            drawLiveSkinPreview(canvas, previewRect, skin, idx)

            // Skin title & subtitle cleanly between preview and CTA stack
            titlePaint.textAlign = Paint.Align.LEFT
            titlePaint.textSize = 12.6f * density
            titlePaint.color = Color.WHITE
            canvas.drawText(skin.displayName, cardRect.left + pad, previewRect.bottom + 15.5f * density, titlePaint)

            val subLabel = when {
                isTrialActive -> "1-Run Trial Active"
                equipped -> "Active Loop Trail"
                skin == TrailGlow.SOLAR_FLARE_GOLD && engine.isVip() -> "VIP Gold Star Perk"
                unlocked -> "Unlocked · Ready"
                else -> "Neon Orbit Trail"
            }
            monoPaint.textAlign = Paint.Align.LEFT
            monoPaint.textSize = 8.8f * density
            monoPaint.color = when {
                isTrialActive -> goldColor
                equipped -> cyanColor
                else -> slateText
            }
            canvas.drawText(subLabel, cardRect.left + pad, previewRect.bottom + 27.5f * density, monoPaint)

            // Primary unlock / equip CTA button anchored to card bottom
            val btnH = min(31f * density, cardH * 0.145f)
            val btnRect = skinBtnRects[idx]
            btnRect.set(
                cardRect.left + pad,
                cardRect.bottom - pad - btnH,
                cardRect.right - pad,
                cardRect.bottom - pad
            )

            // Optional minimalist "Try 1 Run (Ad)" button above coin unlock button for locked skins
            val tryH = min(25f * density, cardH * 0.12f)
            val tryGap = 5f * density
            if (!unlocked && isTrialActive) {
                skinTryRects[idx].setEmpty()
                auxRect.set(
                    cardRect.left + pad,
                    btnRect.top - tryGap - tryH,
                    cardRect.right - pad,
                    btnRect.top - tryGap
                )
                fillPaint.color = withAlpha(goldColor, 34)
                canvas.drawRoundRect(auxRect, 8f * density, 8f * density, fillPaint)
                strokePaint.color = withAlpha(goldColor, 215)
                strokePaint.strokeWidth = 1.1f * density
                canvas.drawRoundRect(auxRect, 8f * density, 8f * density, strokePaint)
                monoPaint.textAlign = Paint.Align.CENTER
                monoPaint.textSize = 8.6f * density
                monoPaint.color = goldColor
                canvas.drawText("✓ TRIAL ACTIVE · 1 RUN", auxRect.centerX(), auxRect.centerY() + 3f * density, monoPaint)
            } else if (!unlocked && rewardReady) {
                val tryRect = skinTryRects[idx]
                tryRect.set(
                    cardRect.left + pad,
                    btnRect.top - tryGap - tryH,
                    cardRect.right - pad,
                    btnRect.top - tryGap
                )
                fillPaint.color = Color.argb(215, 11, 17, 32)
                canvas.drawRoundRect(tryRect, 8f * density, 8f * density, fillPaint)
                strokePaint.color = withAlpha(skin.previewColor, 195)
                strokePaint.strokeWidth = 1.15f * density
                canvas.drawRoundRect(tryRect, 8f * density, 8f * density, strokePaint)

                monoPaint.textAlign = Paint.Align.CENTER
                monoPaint.textSize = 8.8f * density
                monoPaint.color = skin.previewColor
                canvas.drawText("▶ Try 1 Run (Ad)", tryRect.centerX(), tryRect.centerY() + 3.1f * density, monoPaint)
            } else {
                skinTryRects[idx].setEmpty()
            }

            val btnLabel = when {
                equipped -> "✓ EQUIPPED"
                unlocked -> "EQUIP"
                else -> "${formatNumber(skin.coinCost)} C"
            }

            if (equipped) {
                drawTactileBevelButton(
                    canvas = canvas,
                    bounds = btnRect,
                    label = btnLabel,
                    isAffordable = false,
                    isActiveBadge = true,
                    isMaxed = false,
                    accentColor = cyanColor,
                    showLockWhenUnaffordable = false
                )
            } else if (unlocked) {
                drawTactileBevelButton(
                    canvas = canvas,
                    bounds = btnRect,
                    label = btnLabel,
                    isAffordable = true,
                    isActiveBadge = false,
                    isMaxed = false,
                    accentColor = skin.previewColor,
                    showLockWhenUnaffordable = false,
                    pulsePhase = idx * 0.9f
                )
            } else {
                drawTactileBevelButton(
                    canvas = canvas,
                    bounds = btnRect,
                    label = btnLabel,
                    isAffordable = canAfford,
                    isActiveBadge = false,
                    isMaxed = false,
                    accentColor = goldColor,
                    showLockWhenUnaffordable = !canAfford,
                    pulsePhase = idx * 0.9f
                )
            }
        }
    }

    private fun drawLiveSkinPreview(canvas: Canvas, bounds: RectF, skin: TrailGlow, index: Int) {
        canvas.save()
        canvas.clipRect(bounds)

        // Subtle mini grid backdrop
        val step = bounds.width() / 5f
        strokePaint.color = withAlpha(skin.previewColor, 22)
        strokePaint.strokeWidth = 0.8f
        var gx = bounds.left + step
        while (gx < bounds.right) {
            canvas.drawLine(gx, bounds.top, gx, bounds.bottom, strokePaint)
            gx += step
        }
        val rowStep = bounds.height() / 3f
        var gy = bounds.top + rowStep
        while (gy < bounds.bottom) {
            canvas.drawLine(bounds.left, gy, bounds.right, gy, strokePaint)
            gy += rowStep
        }

        val cx = bounds.centerX()
        val cy = bounds.centerY()
        val rx = bounds.width() * 0.34f
        val ry = bounds.height() * 0.30f

        // Center glowing target ring node inside preview loop
        val ringPulse = 1f + 0.14f * sin(timeSec * 4.4f + index)
        fillPaint.color = withAlpha(skin.previewColor, 40)
        canvas.drawCircle(cx, cy, 8.5f * density * ringPulse, fillPaint)
        strokePaint.color = withAlpha(skin.previewColor, 185)
        strokePaint.strokeWidth = 1.4f * density
        canvas.drawCircle(cx, cy, 5.2f * density, strokePaint)
        fillPaint.color = Color.WHITE
        canvas.drawCircle(cx, cy, 1.9f * density, fillPaint)

        // Subtle inner guide oval
        strokePaint.color = withAlpha(skin.previewColor, 38)
        strokePaint.strokeWidth = 1f
        canvas.drawOval(cx - rx, cy - ry, cx + rx, cy + ry, strokePaint)

        val speed = 2.75f
        val headAngle = timeSec * speed + index * 1.1f
        val trailSteps = 16
        path.reset()
        for (s in 0..trailSteps) {
            val backT = s.toFloat() / trailSteps
            val ang = headAngle - backT * 2.4f
            val px = cx + cos(ang) * rx
            val py = cy + sin(ang) * ry
            if (s == 0) path.moveTo(px, py) else path.lineTo(px, py)
        }

        strokePaint.color = withAlpha(skin.previewColor, 65)
        strokePaint.strokeWidth = 6.5f * density
        canvas.drawPath(path, strokePaint)

        strokePaint.color = withAlpha(skin.previewColor, 225)
        strokePaint.strokeWidth = 2.5f * density
        canvas.drawPath(path, strokePaint)

        strokePaint.color = withAlpha(skin.secondaryColor, 225)
        strokePaint.strokeWidth = 1.1f * density
        canvas.drawPath(path, strokePaint)

        // Sparkling trail particles
        for (m in 1..6) {
            val lag = headAngle - m * 0.32f
            val mx = cx + cos(lag) * rx + sin(timeSec * 5.6f + m * 1.3f) * 3f * density
            val my = cy + sin(lag) * ry + cos(timeSec * 4.8f + m * 1.7f) * 3f * density
            fillPaint.color = withAlpha(if (m % 2 == 0) skin.secondaryColor else Color.WHITE, 225 - m * 28)
            canvas.drawCircle(mx, my, (2.2f - m * 0.22f) * density, fillPaint)
        }

        val hx = cx + cos(headAngle) * rx
        val hy = cy + sin(headAngle) * ry
        fillPaint.color = withAlpha(skin.previewColor, 90)
        canvas.drawCircle(hx, hy, 7.5f * density, fillPaint)
        fillPaint.color = Color.WHITE
        canvas.drawCircle(hx, hy, 3.2f * density, fillPaint)

        canvas.restore()
    }

    private fun drawVipAndDropsTab(
        canvas: Canvas,
        left: Float,
        top: Float,
        right: Float,
        bottom: Float,
        engine: LoopEngine
    ) {
        val gap = 9f * density
        val totalH = bottom - top - gap * 2f
        val heroH = totalH * 0.50f
        val dropH = (totalH - heroH) * 0.5f

        val vip = engine.isVip()
        val stamps = engine.getVipAdStamps()
        val rewardReady = engine.isRewardedReady()

        // TOP HERO CARD — 24-HOUR VIP PASS (5 Rewarded Ads = 24H Full VIP)
        vipHeroRect.set(left, top, right, top + heroH)
        val heroRad = 15f * density
        drawObsidianCardShell(
            canvas = canvas,
            bounds = vipHeroRect,
            radius = heroRad,
            borderColor = goldColor,
            borderAlpha = if (vip) 245 else 205,
            strokeWidthDp = 1.55f,
            topColor = vipTopColor,
            botColor = vipBotColor,
            auraColor = goldColor
        )

        // Animated diagonal gold shimmer sweep
        val shimmerCycle = (timeSec % 3.2f) / 1.1f
        if (shimmerCycle <= 1f) {
            canvas.save()
            path.reset()
            path.addRoundRect(vipHeroRect, heroRad, heroRad, Path.Direction.CW)
            canvas.clipPath(path)

            val sweepX = vipHeroRect.left - vipHeroRect.width() * 0.4f +
                shimmerCycle * (vipHeroRect.width() * 1.8f)
            fillPaint.shader = LinearGradient(
                sweepX - 58f * density,
                vipHeroRect.top,
                sweepX + 58f * density,
                vipHeroRect.bottom,
                intArrayOf(
                    Color.TRANSPARENT,
                    withAlpha(goldColor, 52),
                    Color.TRANSPARENT
                ),
                null,
                Shader.TileMode.CLAMP
            )
            canvas.drawRect(vipHeroRect, fillPaint)
            fillPaint.shader = null
            canvas.restore()
        }

        // Top-right status pill
        val badgePulse = 0.88f + 0.12f * sin(timeSec * 4.5f)
        monoPaint.textSize = 8.4f * density
        val badgeLabel = if (vip) "VIP ACTIVE" else "LOCKED • $stamps/5 ADS"
        val badgeW = monoPaint.measureText(badgeLabel) + 14f * density
        val badgeH = 20f * density
        auxRect.set(
            vipHeroRect.right - 12f * density - badgeW,
            vipHeroRect.top + 11f * density,
            vipHeroRect.right - 12f * density,
            vipHeroRect.top + 11f * density + badgeH
        )
        val badgeAccent = if (vip) emeraldColor else goldColor
        fillPaint.color = withAlpha(badgeAccent, (48 * badgePulse).toInt())
        canvas.drawRoundRect(auxRect, badgeH * 0.5f, badgeH * 0.5f, fillPaint)
        strokePaint.color = withAlpha(badgeAccent, (220 * badgePulse).toInt())
        strokePaint.strokeWidth = 1f * density
        canvas.drawRoundRect(auxRect, badgeH * 0.5f, badgeH * 0.5f, strokePaint)
        monoPaint.textAlign = Paint.Align.CENTER
        monoPaint.color = badgeAccent
        canvas.drawText(badgeLabel, auxRect.centerX(), auxRect.centerY() + 3f * density, monoPaint)

        // Glowing crown emblem
        val crownX = vipHeroRect.left + 29f * density
        val crownY = vipHeroRect.top + 28f * density
        fillPaint.shader = RadialGradient(
            crownX,
            crownY,
            21f * density,
            withAlpha(goldColor, 90),
            withAlpha(goldColor, 0),
            Shader.TileMode.CLAMP
        )
        canvas.drawCircle(crownX, crownY, 21f * density, fillPaint)
        fillPaint.shader = null
        drawCrownVectorIcon(canvas, crownX, crownY, 11f * density, goldColor)

        val headerLeft = vipHeroRect.left + 50f * density
        val headerMaxW = (auxRect.left - 8f * density - headerLeft).coerceAtLeast(80f * density)
        titlePaint.textAlign = Paint.Align.LEFT
        titlePaint.color = Color.WHITE
        drawFittedSingleLineText(
            canvas = canvas,
            text = "24-Hour VIP Pass",
            x = headerLeft,
            y = vipHeroRect.top + 27f * density,
            maxWidth = headerMaxW,
            baseSizeSp = 15.8f,
            minSizeSp = 10.6f,
            paint = titlePaint
        )

        val countdownLabel = engine.getVipCountdownLabel()
        val subtitleLabel = if (vip) {
            "VIP ACTIVE • $countdownLabel"
        } else {
            "WATCH 5 ADS TO UNLOCK FOR 24H"
        }
        monoPaint.textAlign = Paint.Align.LEFT
        monoPaint.color = if (vip) emeraldColor else goldColor
        drawFittedSingleLineText(
            canvas = canvas,
            text = subtitleLabel,
            x = headerLeft,
            y = vipHeroRect.top + 42f * density,
            maxWidth = headerMaxW,
            baseSizeSp = 8.9f,
            minSizeSp = 6.8f,
            paint = monoPaint
        )

        // Bottom controls inside Gold Card: 5-segment progress meter + single primary CTA
        val innerPad = 12f * density
        val btnH = min(38f * density, heroH * 0.145f)
        val stampBtnBottom = vipHeroRect.bottom - 11f * density
        val stampBtnTop = stampBtnBottom - btnH
        val meterBarH = 9f * density
        val meterBarBottom = stampBtnTop - 9f * density
        val meterBarTop = meterBarBottom - meterBarH
        val meterLabelY = meterBarTop - 5f * density

        // 4 exact VIP perk rows between header and 5-segment progress meter
        val perksTop = vipHeroRect.top + 52f * density
        val perksBottom = meterLabelY - 12f * density
        val rowH = max(16f * density, (perksBottom - perksTop) / 4f)
        val perkLabels = arrayOf(
            "No Forced Interstitials while active",
            "EMP Pulse + Reflex Slow",
            "Orbiting Cyber Drone + Gold Star Trail",
            "2× Fever Charge & 3× Fever Coin Magnet"
        )
        for (i in 0 until 4) {
            val rowCy = perksTop + rowH * (i + 0.5f)
            val iconCx = vipHeroRect.left + 21f * density
            val boxHalf = min(8.6f * density, rowH * 0.36f)
            auxRect.set(iconCx - boxHalf, rowCy - boxHalf, iconCx + boxHalf, rowCy + boxHalf)
            fillPaint.color = withAlpha(goldColor, 34)
            canvas.drawRoundRect(auxRect, 5f * density, 5f * density, fillPaint)
            strokePaint.color = withAlpha(goldColor, 145)
            strokePaint.strokeWidth = 1f
            canvas.drawRoundRect(auxRect, 5f * density, 5f * density, strokePaint)

            drawVipPerkVectorIcon(canvas, i, iconCx, rowCy, boxHalf * 0.54f)

            val textX = iconCx + boxHalf + 8f * density
            val maxTextW = (vipHeroRect.right - innerPad - textX).coerceAtLeast(80f * density)
            titlePaint.textAlign = Paint.Align.LEFT
            titlePaint.color = Color.rgb(241, 245, 249)
            drawFittedSingleLineText(
                canvas = canvas,
                text = perkLabels[i],
                x = textX,
                y = rowCy + 3.6f * density,
                maxWidth = maxTextW,
                baseSizeSp = 11.2f,
                minSizeSp = 8.4f,
                paint = titlePaint
            )
        }

        // 5-segment VIP progress meter ("VIP PROGRESS: X / 5 ADS")
        monoPaint.textAlign = Paint.Align.LEFT
        monoPaint.color = if (vip) emeraldColor else goldColor
        drawFittedSingleLineText(
            canvas = canvas,
            text = "VIP PROGRESS: $stamps / 5 ADS",
            x = vipHeroRect.left + innerPad,
            y = meterLabelY,
            maxWidth = vipHeroRect.width() * 0.62f,
            baseSizeSp = 9.2f,
            minSizeSp = 7.4f,
            paint = monoPaint
        )
        if (vip) {
            monoPaint.textAlign = Paint.Align.RIGHT
            monoPaint.textSize = 9.0f * density
            monoPaint.color = emeraldColor
            canvas.drawText(
                countdownLabel,
                vipHeroRect.right - innerPad,
                meterLabelY,
                monoPaint
            )
        }

        val segGap = 6f * density
        val segTotalW = vipHeroRect.width() - innerPad * 2f
        val segW = (segTotalW - segGap * 4f) / 5f
        for (s in 0 until 5) {
            val sLeft = vipHeroRect.left + innerPad + s * (segW + segGap)
            auxRect.set(sLeft, meterBarTop, sLeft + segW, meterBarBottom)
            val filled = s < stamps
            fillPaint.color = when {
                filled && vip -> emeraldColor
                filled -> goldColor
                else -> Color.argb(175, 18, 24, 42)
            }
            canvas.drawRoundRect(auxRect, meterBarH * 0.45f, meterBarH * 0.45f, fillPaint)
            strokePaint.color = if (filled) Color.argb(145, 255, 255, 255) else withAlpha(goldColor, 80)
            strokePaint.strokeWidth = 0.9f * density
            canvas.drawRoundRect(auxRect, meterBarH * 0.45f, meterBarH * 0.45f, strokePaint)
        }

        // Single primary button ("WATCH AD TO UNLOCK (X/5)" or live "VIP ACTIVE • 23H 59M LEFT")
        vipStampCtaRect.set(vipHeroRect.left + innerPad, stampBtnTop, vipHeroRect.right - innerPad, stampBtnBottom)
        when {
            vip -> {
                drawTactileBevelButton(
                    canvas = canvas,
                    bounds = vipStampCtaRect,
                    label = "VIP ACTIVE • $countdownLabel",
                    isAffordable = false,
                    isActiveBadge = false,
                    isMaxed = true,
                    accentColor = emeraldColor,
                    showLockWhenUnaffordable = false
                )
                vipStampCtaRect.setEmpty()
            }
            rewardReady -> {
                drawTactileBevelButton(
                    canvas = canvas,
                    bounds = vipStampCtaRect,
                    label = "WATCH AD TO UNLOCK ($stamps/5)",
                    isAffordable = true,
                    isActiveBadge = false,
                    isMaxed = false,
                    accentColor = goldColor,
                    showLockWhenUnaffordable = false,
                    pulsePhase = 0.4f
                )
            }
            else -> {
                vipStampCtaRect.setEmpty()
                fillPaint.color = Color.argb(165, 20, 25, 40)
                canvas.drawRoundRect(
                    RectF(vipHeroRect.left + innerPad, stampBtnTop, vipHeroRect.right - innerPad, stampBtnBottom),
                    9f * density,
                    9f * density,
                    fillPaint
                )
                monoPaint.textAlign = Paint.Align.CENTER
                monoPaint.textSize = 9.4f * density
                monoPaint.color = slateText
                canvas.drawText(
                    "REWARDED AD LOADING... ($stamps/5)",
                    vipHeroRect.centerX(),
                    (stampBtnTop + stampBtnBottom) * 0.5f + 3.4f * density,
                    monoPaint
                )
            }
        }

        // CARD 2 — SUPPLY DROP: +150 COINS (WATCH AD)
        val dropTop = vipHeroRect.bottom + gap
        dropCardRect.set(left, dropTop, right, dropTop + dropH)
        val dropBounceP = (supplyDropBounceTimer / 0.42f).coerceIn(0f, 1f)
        val dropScale = if (dropBounceP > 0f) 1f + 0.04f * sin(dropBounceP * PI.toFloat() * 1.5f) * dropBounceP else 1f

        canvas.save()
        canvas.scale(dropScale, dropScale, dropCardRect.centerX(), dropCardRect.centerY())
        drawObsidianCardShell(
            canvas = canvas,
            bounds = dropCardRect,
            radius = 14f * density,
            borderColor = cyanColor,
            borderAlpha = (155 + 80 * sin(timeSec * 3.1f)).toInt().coerceIn(110, 240),
            strokeWidthDp = 1.45f,
            auraColor = cyanColor
        )

        val dropBtnH = min(36f * density, dropH * 0.34f)
        val crateCx1 = dropCardRect.left + 32f * density
        val crateCy1 = dropCardRect.top + (dropH - dropBtnH - 12f * density) * 0.5f + 4f * density
        val bobY1 = sin(timeSec * 3.1f) * 2.2f * density
        drawSupplyCrateIcon(canvas, crateCx1, crateCy1 + bobY1, 13f * density)

        val infoLeft1 = dropCardRect.left + 58f * density
        val maxInfoW1 = (dropCardRect.right - innerPad - infoLeft1).coerceAtLeast(100f * density)
        titlePaint.textAlign = Paint.Align.LEFT
        titlePaint.color = Color.WHITE
        drawFittedSingleLineText(
            canvas = canvas,
            text = "SUPPLY DROP: +150 COINS (WATCH AD)",
            x = infoLeft1,
            y = dropCardRect.top + 24f * density,
            maxWidth = maxInfoW1,
            baseSizeSp = 12.6f,
            minSizeSp = 9.2f,
            paint = titlePaint
        )

        monoPaint.textAlign = Paint.Align.LEFT
        monoPaint.color = cyanColor
        drawFittedSingleLineText(
            canvas = canvas,
            text = if (rewardReady) "INSTANT DROP · NO COOLDOWN" else "SUPPLY DROP AD LOADING...",
            x = infoLeft1,
            y = dropCardRect.top + 40f * density,
            maxWidth = maxInfoW1,
            baseSizeSp = 9.4f,
            minSizeSp = 7.6f,
            paint = monoPaint
        )

        if (rewardReady) {
            dropCtaRect.set(
                dropCardRect.left + innerPad,
                dropCardRect.bottom - 10f * density - dropBtnH,
                dropCardRect.right - innerPad,
                dropCardRect.bottom - 10f * density
            )
            drawTactileBevelButton(
                canvas = canvas,
                bounds = dropCtaRect,
                label = "CLAIM +150 COINS (WATCH AD)",
                isAffordable = true,
                isActiveBadge = false,
                isMaxed = false,
                accentColor = cyanColor,
                showLockWhenUnaffordable = false,
                pulsePhase = 1.6f
            )
        } else {
            dropCtaRect.setEmpty()
        }
        canvas.restore()

        // CARD 3 — MEGA VAULT: +400 COINS (WATCH AD) with 15-min cooldown
        val vaultTop = dropCardRect.bottom + gap
        megaVaultCardRect.set(left, vaultTop, right, vaultTop + dropH)
        val vaultBounceP = (megaVaultBounceTimer / 0.45f).coerceIn(0f, 1f)
        val vaultScale = if (vaultBounceP > 0f) 1f + 0.04f * sin(vaultBounceP * PI.toFloat() * 1.5f) * vaultBounceP else 1f

        val vaultCooldownMs = engine.getMegaVaultCooldownRemainingMs()
        val vaultOnCooldown = vaultCooldownMs > 0L
        val vaultAccent = if (vaultOnCooldown) Color.rgb(148, 163, 184) else emeraldColor

        canvas.save()
        canvas.scale(vaultScale, vaultScale, megaVaultCardRect.centerX(), megaVaultCardRect.centerY())
        drawObsidianCardShell(
            canvas = canvas,
            bounds = megaVaultCardRect,
            radius = 14f * density,
            borderColor = if (vaultOnCooldown) goldColor else emeraldColor,
            borderAlpha = if (vaultOnCooldown) 135 else 220,
            strokeWidthDp = 1.45f,
            auraColor = if (vaultOnCooldown) Color.TRANSPARENT else emeraldColor
        )

        val crateCx2 = megaVaultCardRect.left + 32f * density
        val crateCy2 = megaVaultCardRect.top + (dropH - dropBtnH - 12f * density) * 0.5f + 4f * density
        val bobY2 = sin(timeSec * 2.7f + 1.1f) * 2.2f * density
        drawSupplyCrateIcon(canvas, crateCx2, crateCy2 + bobY2, 13f * density)

        val infoLeft2 = megaVaultCardRect.left + 58f * density
        val maxInfoW2 = (megaVaultCardRect.right - innerPad - infoLeft2).coerceAtLeast(100f * density)
        titlePaint.textAlign = Paint.Align.LEFT
        titlePaint.color = goldColor
        drawFittedSingleLineText(
            canvas = canvas,
            text = "MEGA VAULT: +400 COINS (WATCH AD)",
            x = infoLeft2,
            y = megaVaultCardRect.top + 24f * density,
            maxWidth = maxInfoW2,
            baseSizeSp = 12.6f,
            minSizeSp = 9.2f,
            paint = titlePaint
        )

        monoPaint.textAlign = Paint.Align.LEFT
        monoPaint.color = if (vaultOnCooldown) goldColor else emeraldColor
        val vaultSub = when {
            vaultOnCooldown -> "COOLDOWN ACTIVE · READY IN ${engine.getMegaVaultCooldownLabel()}"
            rewardReady -> "15M COOLDOWN · VAULT UNLOCKED!"
            else -> "15M COOLDOWN · AD LOADING..."
        }
        drawFittedSingleLineText(
            canvas = canvas,
            text = vaultSub,
            x = infoLeft2,
            y = megaVaultCardRect.top + 40f * density,
            maxWidth = maxInfoW2,
            baseSizeSp = 9.4f,
            minSizeSp = 7.6f,
            paint = monoPaint
        )

        val ctaLeft = megaVaultCardRect.left + innerPad
        val ctaRight = megaVaultCardRect.right - innerPad
        val ctaTop = megaVaultCardRect.bottom - 10f * density - dropBtnH
        val ctaBot = megaVaultCardRect.bottom - 10f * density
        when {
            vaultOnCooldown -> {
                megaVaultCtaRect.setEmpty()
                val splitGap = 7f * density
                val totalRowW = ctaRight - ctaLeft
                val timerW = min(98f * density, totalRowW * 0.34f)
                auxRect.set(ctaLeft, ctaTop, ctaLeft + timerW, ctaBot)
                drawTactileBevelButton(
                    canvas = canvas,
                    bounds = auxRect,
                    label = engine.getMegaVaultCooldownLabel(),
                    isAffordable = false,
                    isActiveBadge = false,
                    isMaxed = false,
                    accentColor = goldColor,
                    showLockWhenUnaffordable = true
                )

                megaVaultSkipRect.set(auxRect.right + splitGap, ctaTop, ctaRight, ctaBot)
                drawTactileBevelButton(
                    canvas = canvas,
                    bounds = megaVaultSkipRect,
                    label = "Skip Wait (Watch Ad)",
                    isAffordable = rewardReady,
                    isActiveBadge = false,
                    isMaxed = false,
                    accentColor = goldColor,
                    showLockWhenUnaffordable = false,
                    pulsePhase = 1.9f
                )
            }
            rewardReady -> {
                megaVaultSkipRect.setEmpty()
                megaVaultCtaRect.set(ctaLeft, ctaTop, ctaRight, ctaBot)
                drawTactileBevelButton(
                    canvas = canvas,
                    bounds = megaVaultCtaRect,
                    label = "CLAIM +400 COINS (WATCH AD)",
                    isAffordable = true,
                    isActiveBadge = false,
                    isMaxed = false,
                    accentColor = vaultAccent,
                    showLockWhenUnaffordable = false,
                    pulsePhase = 2.1f
                )
            }
            else -> {
                megaVaultSkipRect.setEmpty()
                megaVaultCtaRect.setEmpty()
            }
        }
        canvas.restore()
    }

    private fun drawFittedSingleLineText(
        canvas: Canvas,
        text: String,
        x: Float,
        y: Float,
        maxWidth: Float,
        baseSizeSp: Float,
        minSizeSp: Float,
        paint: Paint
    ) {
        var sizePx = baseSizeSp * density
        paint.textSize = sizePx
        val measured = paint.measureText(text)
        if (measured > maxWidth && measured > 0f) {
            sizePx = max(minSizeSp * density, sizePx * (maxWidth / measured))
            paint.textSize = sizePx
        }
        canvas.drawText(text, x, y, paint)
    }

    private fun drawVipPerkVectorIcon(canvas: Canvas, index: Int, cx: Float, cy: Float, r: Float) {
        strokePaint.color = goldColor
        strokePaint.strokeWidth = 1.4f * density
        when (index) {
            0 -> {
                // Zero forced interstitial ads slash circle
                canvas.drawCircle(cx, cy, r, strokePaint)
                canvas.drawLine(cx - r * 0.7f, cy + r * 0.7f, cx + r * 0.7f, cy - r * 0.7f, strokePaint)
            }
            1 -> {
                // EMP shockwave rings + core pulse
                canvas.drawCircle(cx, cy, r * 0.98f, strokePaint)
                strokePaint.color = cyanColor
                canvas.drawCircle(cx, cy, r * 0.56f, strokePaint)
                fillPaint.color = goldColor
                canvas.drawCircle(cx, cy, r * 0.24f, fillPaint)
            }
            2 -> {
                // Orbiting Cyber Drone + Gold Star Trail
                path.reset()
                for (i in 0 until 8) {
                    val rad = if (i % 2 == 0) r * 1.05f else r * 0.42f
                    val a = (PI * i / 4.0) - PI * 0.5
                    val px = cx + (cos(a) * rad).toFloat()
                    val py = cy + (sin(a) * rad).toFloat()
                    if (i == 0) path.moveTo(px, py) else path.lineTo(px, py)
                }
                path.close()
                fillPaint.color = goldColor
                canvas.drawPath(path, fillPaint)
            }
            else -> {
                // Lightning bolt for 2x Fever Charge & 3x Fever Coin Magnet
                path.reset()
                path.moveTo(cx + r * 0.2f, cy - r)
                path.lineTo(cx - r * 0.55f, cy + r * 0.1f)
                path.lineTo(cx + r * 0.05f, cy + r * 0.1f)
                path.lineTo(cx - r * 0.2f, cy + r)
                path.lineTo(cx + r * 0.55f, cy - r * 0.1f)
                path.lineTo(cx - r * 0.05f, cy - r * 0.1f)
                path.close()
                fillPaint.color = goldColor
                canvas.drawPath(path, fillPaint)
            }
        }
    }

    private fun drawLockVectorIcon(canvas: Canvas, cx: Float, cy: Float, r: Float, color: Int) {
        strokePaint.color = color
        strokePaint.strokeWidth = 1.3f * density
        auxRect.set(cx - r * 0.6f, cy - r * 0.95f, cx + r * 0.6f, cy + r * 0.1f)
        canvas.drawArc(auxRect, 180f, 180f, false, strokePaint)

        auxRect.set(cx - r * 0.85f, cy - r * 0.22f, cx + r * 0.85f, cy + r * 0.95f)
        fillPaint.color = color
        canvas.drawRoundRect(auxRect, 1.8f * density, 1.8f * density, fillPaint)
    }

    private fun drawUpgradeVectorIcon(
        canvas: Canvas,
        upgrade: ArmoryUpgrade,
        cx: Float,
        cy: Float,
        r: Float
    ) {
        val color = upgrade.accentColor
        strokePaint.color = color
        strokePaint.strokeWidth = 1.9f * density
        fillPaint.color = withAlpha(color, 120)

        when (upgrade) {
            ArmoryUpgrade.FEVER_MAGNET -> {
                auxRect.set(cx - r * 0.78f, cy - r * 0.78f, cx + r * 0.78f, cy + r * 0.78f)
                canvas.drawArc(auxRect, 180f, 180f, false, strokePaint)
                canvas.drawLine(cx - r * 0.78f, cy, cx - r * 0.78f, cy + r * 0.65f, strokePaint)
                canvas.drawLine(cx + r * 0.78f, cy, cx + r * 0.78f, cy + r * 0.65f, strokePaint)
                fillPaint.color = cyanColor
                canvas.drawCircle(cx, cy + r * 0.55f, 2.8f * density, fillPaint)
            }
            ArmoryUpgrade.SHIELD_MATRIX -> {
                path.reset()
                path.moveTo(cx, cy - r * 0.92f)
                path.lineTo(cx + r * 0.82f, cy - r * 0.45f)
                path.lineTo(cx + r * 0.65f, cy + r * 0.42f)
                path.lineTo(cx, cy + r * 0.95f)
                path.lineTo(cx - r * 0.65f, cy + r * 0.42f)
                path.lineTo(cx - r * 0.82f, cy - r * 0.45f)
                path.close()
                canvas.drawPath(path, fillPaint)
                canvas.drawPath(path, strokePaint)
            }
            ArmoryUpgrade.COMBO_MULTIPLIER -> {
                path.reset()
                path.moveTo(cx + r * 0.18f, cy - r * 0.95f)
                path.lineTo(cx - r * 0.58f, cy + r * 0.08f)
                path.lineTo(cx - r * 0.05f, cy + r * 0.08f)
                path.lineTo(cx - r * 0.22f, cy + r * 0.95f)
                path.lineTo(cx + r * 0.58f, cy - r * 0.08f)
                path.lineTo(cx + r * 0.05f, cy - r * 0.08f)
                path.close()
                canvas.drawPath(path, fillPaint)
                canvas.drawPath(path, strokePaint)
            }
            ArmoryUpgrade.COIN_SURGE -> {
                canvas.drawCircle(cx, cy, r * 0.85f, fillPaint)
                canvas.drawCircle(cx, cy, r * 0.85f, strokePaint)
                path.reset()
                for (i in 0 until 8) {
                    val rad = if (i % 2 == 0) r * 0.48f else r * 0.20f
                    val a = (PI * i / 4.0) - PI * 0.5
                    val px = cx + (cos(a) * rad).toFloat()
                    val py = cy + (sin(a) * rad).toFloat()
                    if (i == 0) path.moveTo(px, py) else path.lineTo(px, py)
                }
                path.close()
                fillPaint.color = goldColor
                canvas.drawPath(path, fillPaint)
            }
        }
    }

    private fun drawCrownVectorIcon(canvas: Canvas, cx: Float, cy: Float, r: Float, color: Int) {
        path.reset()
        path.moveTo(cx - r, cy + r * 0.62f)
        path.lineTo(cx - r * 1.04f, cy - r * 0.42f)
        path.lineTo(cx - r * 0.42f, cy + r * 0.10f)
        path.lineTo(cx, cy - r * 0.78f)
        path.lineTo(cx + r * 0.42f, cy + r * 0.10f)
        path.lineTo(cx + r * 1.04f, cy - r * 0.42f)
        path.lineTo(cx + r, cy + r * 0.62f)
        path.close()

        fillPaint.color = withAlpha(color, 135)
        canvas.drawPath(path, fillPaint)
        strokePaint.color = color
        strokePaint.strokeWidth = 1.8f * density
        canvas.drawPath(path, strokePaint)
    }

    private fun drawSupplyCrateIcon(canvas: Canvas, cx: Float, cy: Float, r: Float) {
        auxRect.set(cx - r, cy - r, cx + r, cy + r)
        fillPaint.color = withAlpha(cyanColor, 44)
        canvas.drawRoundRect(auxRect, 5f * density, 5f * density, fillPaint)
        strokePaint.color = cyanColor
        strokePaint.strokeWidth = 1.6f * density
        canvas.drawRoundRect(auxRect, 5f * density, 5f * density, strokePaint)

        path.reset()
        for (i in 0 until 8) {
            val rad = if (i % 2 == 0) r * 0.58f else r * 0.25f
            val a = (PI * i / 4.0) - PI * 0.5
            val px = cx + (cos(a) * rad).toFloat()
            val py = cy + (sin(a) * rad).toFloat()
            if (i == 0) path.moveTo(px, py) else path.lineTo(px, py)
        }
        path.close()
        fillPaint.color = goldColor
        canvas.drawPath(path, fillPaint)
    }

    private fun drawParticlesAndPopups(canvas: Canvas) {
        for (p in particles) {
            val ratio = (p.life / p.maxLife).coerceIn(0f, 1f)
            fillPaint.color = withAlpha(p.color, (255 * ratio).toInt())
            canvas.drawCircle(p.x, p.y, p.radius * (0.4f + 0.6f * ratio), fillPaint)
        }

        monoPaint.textAlign = Paint.Align.CENTER
        monoPaint.textSize = 13f * density
        for (pop in popups) {
            val alpha = ((pop.life / pop.maxLife) * 255f).toInt().coerceIn(0, 255)
            monoPaint.color = withAlpha(pop.color, alpha)
            canvas.drawText(pop.text, pop.x, pop.y, monoPaint)
        }
    }

    private fun spawnBurst(x: Float, y: Float, primary: Int, secondary: Int, count: Int) {
        for (i in 0 until count) {
            val ang = Random.nextFloat() * 2f * PI.toFloat()
            val speed = (70f + Random.nextFloat() * 190f) * density
            val life = 0.28f + Random.nextFloat() * 0.34f
            particles.add(
                ShopParticle(
                    x = x,
                    y = y,
                    vx = cos(ang) * speed,
                    vy = sin(ang) * speed,
                    radius = (2.1f + Random.nextFloat() * 2.8f) * density,
                    color = if (i % 2 == 0) primary else secondary,
                    life = life,
                    maxLife = life
                )
            )
        }
    }

    private fun rarityColorFor(rarity: String): Int = when (rarity) {
        "STARTER" -> cyanColor
        "RARE" -> goldColor
        "EPIC" -> magentaColor
        "MYTHIC" -> emeraldColor
        else -> cyanColor
    }

    private fun formatNumber(value: Int): String {
        val str = value.toString()
        if (str.length <= 3) return str
        val sb = StringBuilder()
        var count = 0
        for (i in str.length - 1 downTo 0) {
            sb.append(str[i])
            count++
            if (count % 3 == 0 && i > 0) sb.append(',')
        }
        return sb.reverse().toString()
    }

    private fun blendColor(c1: Int, c2: Int, t: Float): Int {
        val r = (Color.red(c1) + (Color.red(c2) - Color.red(c1)) * t).toInt().coerceIn(0, 255)
        val g = (Color.green(c1) + (Color.green(c2) - Color.green(c1)) * t).toInt().coerceIn(0, 255)
        val b = (Color.blue(c1) + (Color.blue(c2) - Color.blue(c1)) * t).toInt().coerceIn(0, 255)
        return Color.rgb(r, g, b)
    }

    private fun withAlpha(color: Int, alpha: Int): Int {
        return Color.argb(alpha.coerceIn(0, 255), Color.red(color), Color.green(color), Color.blue(color))
    }
}
