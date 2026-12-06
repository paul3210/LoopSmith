package com.loopsmith.game

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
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
    val statPreview: String,
    val baseCost: Int,
    val costStep: Int,
    val accentColor: Int
) {
    FEVER_MAGNET(
        id = "fever_magnet",
        title = "Fever Magnet",
        statPreview = "+12% Fever Charge",
        baseCost = 150,
        costStep = 220,
        accentColor = Color.rgb(232, 121, 249)
    ),
    SHIELD_MATRIX(
        id = "shield_matrix",
        title = "Shield Matrix",
        statPreview = "1 Hit Shield · -8% Load",
        baseCost = 220,
        costStep = 280,
        accentColor = Color.rgb(0, 240, 255)
    ),
    COMBO_MULTIPLIER(
        id = "combo_multiplier",
        title = "Combo Multiplier",
        statPreview = "+0.5s Window · +10% Pts",
        baseCost = 200,
        costStep = 260,
        accentColor = Color.rgb(255, 184, 0)
    ),
    COIN_SURGE(
        id = "coin_surge",
        title = "Coin Surge",
        statPreview = "+15% Arena Coins",
        baseCost = 180,
        costStep = 240,
        accentColor = Color.rgb(52, 211, 153)
    );

    fun nextLevelCost(currentLevel: Int): Int {
        return baseCost + currentLevel * costStep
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
    private val bgColor = Color.rgb(9, 12, 20)
    private val cardColor = Color.rgb(17, 22, 37)
    private val cyanColor = Color.rgb(0, 240, 255)
    private val goldColor = Color.rgb(255, 184, 0)
    private val magentaColor = Color.rgb(232, 121, 249)
    private val emeraldColor = Color.rgb(52, 211, 153)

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

    // Hitboxes computed on draw
    private val backRect = RectF()
    private val coinBadgeRect = RectF()
    private val tabRects = Array(ShopTab.entries.size) { RectF() }
    private val upgradeCardRects = Array(ArmoryUpgrade.entries.size) { RectF() }
    private val upgradeBtnRects = Array(ArmoryUpgrade.entries.size) { RectF() }
    private val skinCardRects = Array(TrailGlow.entries.size) { RectF() }
    private val skinBtnRects = Array(TrailGlow.entries.size) { RectF() }
    private val vipHeroRect = RectF()
    private val vipCtaRect = RectF()
    private val dropCardRect = RectF()
    private val dropCtaRect = RectF()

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

    fun onEnter(currentCoins: Int) {
        activeTab = ShopTab.UPGRADES
        tabIndicatorPos = 0f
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

    fun update(dt: Float, actualCoins: Int) {
        timeSec += dt

        // Smooth roll-up coin counter + sparkle pop when balance changes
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

        // Smooth sliding neon tab bar
        val targetTab = activeTab.ordinal.toFloat()
        tabIndicatorPos += (targetTab - tabIndicatorPos) * min(1f, dt * 16f)

        // Back button spring settle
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
                            spawnBurst(btn.centerX(), btn.centerY(), cyanColor, goldColor, 20)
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
                    if (skinBtnRects[idx].contains(x, y) || skinCardRects[idx].contains(x, y)) {
                        val changed = engine.handleTrailPurchaseOrEquip(skin)
                        if (changed) {
                            skinFlashTimer[idx] = 0.48f
                            coinSparkleTimer = 0.65f
                            val card = skinCardRects[idx]
                            spawnBurst(card.centerX(), card.centerY(), skin.previewColor, cyanColor, 18)
                        }
                        return
                    }
                }
            }

            ShopTab.VIP_DROPS -> {
                if (vipCtaRect.contains(x, y) || vipHeroRect.contains(x, y)) {
                    soundManager.playTrailTick(4)
                    hapticManager.vibrateGraze()
                    engine.requestVipPurchaseFromArmory()
                    return
                }
                if (dropCtaRect.contains(x, y) || dropCardRect.contains(x, y)) {
                    soundManager.playTrailTick(5)
                    hapticManager.vibrateGraze()
                    engine.requestSupplyDropFromArmory()
                    return
                }
            }
        }
    }

    fun draw(canvas: Canvas, w: Float, h: Float, engine: LoopEngine) {
        canvas.drawColor(bgColor)
        drawAmbientBackground(canvas, w, h)

        val sidePad = 14f * density
        val topBarTop = 14f * density
        val topBarH = 38f * density

        drawTopBar(canvas, w, sidePad, topBarTop, topBarH)

        val tabsTop = topBarTop + topBarH + 12f * density
        val tabsH = 38f * density
        drawSegmentedTabs(canvas, sidePad, tabsTop, w - sidePad, tabsH)

        val contentTop = tabsTop + tabsH + 14f * density
        val contentBottom = h - 14f * density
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

        // Faint ambient neon radial pulse
        val pulseAlpha = (16 + 10 * sin(timeSec * 1.4f)).toInt().coerceIn(8, 30)
        fillPaint.color = withAlpha(cyanColor, pulseAlpha)
        canvas.drawCircle(w * 0.5f, h * 0.32f, min(w, h) * 0.45f, fillPaint)

        // Slow-drifting micro-sparks
        for (spark in ambientSparks) {
            val sx = spark.xRatio * w + sin(timeSec * 1.2f + spark.driftPhase) * 8f * density
            val sy = spark.yRatio * h
            val alpha = (95 + 75 * sin(timeSec * 3.1f + spark.driftPhase)).toInt().coerceIn(30, 175)
            fillPaint.color = withAlpha(spark.color, alpha)
            canvas.drawCircle(sx, sy, spark.sizeDp * density, fillPaint)
        }

        canvas.drawRect(0.5f, 0.5f, w - 0.5f, h - 0.5f, outerFramePaint)
    }

    private fun drawTopBar(
        canvas: Canvas,
        w: Float,
        sidePad: Float,
        top: Float,
        height: Float
    ) {
        // Left: Tactile ← BACK pill button with spring-press scale
        val backW = 80f * density
        val backH = 32f * density
        val backTop = top + (height - backH) * 0.5f
        backRect.set(sidePad, backTop, sidePad + backW, backTop + backH)

        canvas.save()
        canvas.scale(backScale, backScale, backRect.centerX(), backRect.centerY())
        val backRadius = backH * 0.5f
        fillPaint.color = Color.argb(220, 17, 22, 37)
        canvas.drawRoundRect(backRect, backRadius, backRadius, fillPaint)
        strokePaint.color = withAlpha(cyanColor, 175)
        strokePaint.strokeWidth = 1.2f * density
        canvas.drawRoundRect(backRect, backRadius, backRadius, strokePaint)

        monoPaint.textAlign = Paint.Align.CENTER
        monoPaint.textSize = 10.5f * density
        monoPaint.color = cyanColor
        canvas.drawText("← BACK", backRect.centerX(), backRect.centerY() + 3.8f * density, monoPaint)
        canvas.restore()

        // Center: Bold ARMORY title with subtle cyan glow
        val cx = w * 0.5f
        val titleY = top + height * 0.5f + 7f * density
        titlePaint.textAlign = Paint.Align.CENTER
        titlePaint.textSize = 20f * density
        titlePaint.color = withAlpha(cyanColor, 90)
        canvas.drawText("ARMORY", cx, titleY + 1.5f * density, titlePaint)
        titlePaint.color = Color.WHITE
        canvas.drawText("ARMORY", cx, titleY, titlePaint)

        // Right: Gold coin badge with animated roll-up counter & sparkle pop
        val coinValue = displayedCoins.roundToInt()
        val coinText = "$coinValue C"
        monoPaint.textSize = 11f * density
        val badgeW = max(78f * density, monoPaint.measureText(coinText) + 28f * density)
        val badgeH = 32f * density
        val badgeTop = top + (height - badgeH) * 0.5f
        coinBadgeRect.set(w - sidePad - badgeW, badgeTop, w - sidePad, badgeTop + badgeH)

        val sparkleProgress = (coinSparkleTimer / 0.65f).coerceIn(0f, 1f)
        val badgeScale = 1f + 0.08f * sin(sparkleProgress * PI.toFloat())
        canvas.save()
        canvas.scale(badgeScale, badgeScale, coinBadgeRect.centerX(), coinBadgeRect.centerY())
        val coinRad = badgeH * 0.5f
        fillPaint.color = withAlpha(goldColor, if (sparkleProgress > 0f) 46 else 26)
        canvas.drawRoundRect(coinBadgeRect, coinRad, coinRad, fillPaint)
        strokePaint.color = withAlpha(goldColor, if (sparkleProgress > 0f) 255 else 185)
        strokePaint.strokeWidth = 1.2f * density
        canvas.drawRoundRect(coinBadgeRect, coinRad, coinRad, strokePaint)

        // Mini gold coin dot + text
        val dotX = coinBadgeRect.left + 13f * density
        val dotY = coinBadgeRect.centerY()
        fillPaint.color = goldColor
        canvas.drawCircle(dotX, dotY, 4.2f * density, fillPaint)
        fillPaint.color = bgColor
        canvas.drawCircle(dotX, dotY, 1.6f * density, fillPaint)

        monoPaint.textAlign = Paint.Align.RIGHT
        monoPaint.color = goldColor
        canvas.drawText(
            coinText,
            coinBadgeRect.right - 11f * density,
            coinBadgeRect.centerY() + 3.8f * density,
            monoPaint
        )
        canvas.restore()

        // Brief sparkle pop around coin badge when coins are spent or earned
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
        fillPaint.color = Color.argb(215, 17, 22, 37)
        canvas.drawRoundRect(rect, radius, radius, fillPaint)
        strokePaint.color = Color.argb(46, 0, 240, 255)
        strokePaint.strokeWidth = 1f * density
        canvas.drawRoundRect(rect, radius, radius, strokePaint)

        val pad = 3.5f * density
        val tabW = (rect.width() - pad * 2f) / ShopTab.entries.size
        val tabH = height - pad * 2f

        // Sliding neon indicator pill
        val indLeft = left + pad + tabIndicatorPos * tabW
        auxRect.set(indLeft, top + pad, indLeft + tabW, top + pad + tabH)
        fillPaint.color = withAlpha(cyanColor, 38)
        canvas.drawRoundRect(auxRect, 9f * density, 9f * density, fillPaint)
        strokePaint.color = withAlpha(cyanColor, 200)
        strokePaint.strokeWidth = 1.2f * density
        canvas.drawRoundRect(auxRect, 9f * density, 9f * density, strokePaint)

        monoPaint.textAlign = Paint.Align.CENTER
        monoPaint.textSize = 10f * density
        for ((idx, tab) in ShopTab.entries.withIndex()) {
            val tLeft = left + pad + idx * tabW
            tabRects[idx].set(tLeft, top + pad, tLeft + tabW, top + pad + tabH)
            val isSelected = activeTab == tab
            monoPaint.color = if (isSelected) cyanColor else Color.rgb(148, 163, 184)
            canvas.drawText(
                tab.title,
                tabRects[idx].centerX(),
                tabRects[idx].centerY() + 3.6f * density,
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
        val gap = 10f * density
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

            // Spring card bounce on purchase
            val bounceP = (upgradeBounceTimer[idx] / 0.36f).coerceIn(0f, 1f)
            val cardScale = if (bounceP > 0f) 1f + 0.055f * sin(bounceP * PI.toFloat() * 1.5f) * bounceP else 1f

            canvas.save()
            canvas.scale(cardScale, cardScale, cardRect.centerX(), cardRect.centerY())

            val cardRad = 15f * density
            fillPaint.color = Color.argb(230, 17, 22, 37)
            canvas.drawRoundRect(cardRect, cardRad, cardRad, fillPaint)
            strokePaint.color = withAlpha(
                upgrade.accentColor,
                if (bounceP > 0f) 245 else if (canAfford || isMax) 130 else 65
            )
            strokePaint.strokeWidth = if (bounceP > 0f) 1.8f * density else 1.2f * density
            canvas.drawRoundRect(cardRect, cardRad, cardRad, strokePaint)

            // Gently floating / pulsing vector icon at top
            val iconFloatY = sin(timeSec * 3.0f + idx * 1.3f) * 3f * density
            val iconCx = cardRect.centerX()
            val iconCy = cardRect.top + min(cardH * 0.22f, 40f * density) + iconFloatY
            val iconR = min(cardH * 0.11f, 20f * density)

            fillPaint.color = withAlpha(upgrade.accentColor, 26)
            canvas.drawCircle(iconCx, iconCy, iconR * 1.45f, fillPaint)
            drawUpgradeVectorIcon(canvas, upgrade, iconCx, iconCy, iconR)

            // Title & Level tag
            titlePaint.textAlign = Paint.Align.CENTER
            titlePaint.textSize = 13f * density
            titlePaint.color = Color.WHITE
            canvas.drawText(upgrade.title, cardRect.centerX(), cardRect.top + cardH * 0.44f, titlePaint)

            monoPaint.textAlign = Paint.Align.CENTER
            monoPaint.textSize = 10f * density
            monoPaint.color = upgrade.accentColor
            canvas.drawText(upgrade.statPreview, cardRect.centerX(), cardRect.top + cardH * 0.54f, monoPaint)

            // Glowing level pips (0..5) + numeric badge (e.g. 2/5)
            val pipW = (cardW - 36f * density - 4f * 4f * density) / ArmoryUpgrade.MAX_LEVEL
            val pipH = 5.5f * density
            val pipY = cardRect.top + cardH * 0.61f
            val pipStartX = cardRect.left + 18f * density
            for (p in 0 until ArmoryUpgrade.MAX_LEVEL) {
                val px = pipStartX + p * (pipW + 4f * density)
                auxRect.set(px, pipY, px + pipW, pipY + pipH)
                val lit = p < level
                fillPaint.color = if (lit) upgrade.accentColor else Color.argb(65, 148, 163, 184)
                canvas.drawRoundRect(auxRect, 3f * density, 3f * density, fillPaint)
            }

            monoPaint.textAlign = Paint.Align.CENTER
            monoPaint.textSize = 9.5f * density
            monoPaint.color = Color.rgb(148, 163, 184)
            canvas.drawText("LVL $level/${ArmoryUpgrade.MAX_LEVEL}", cardRect.centerX(), pipY + 18f * density, monoPaint)

            // High-contrast upgrade CTA button
            val btnH = min(34f * density, cardH * 0.19f)
            val btnRect = upgradeBtnRects[idx]
            btnRect.set(
                cardRect.left + 12f * density,
                cardRect.bottom - 12f * density - btnH,
                cardRect.right - 12f * density,
                cardRect.bottom - 12f * density
            )
            val btnRad = btnH * 0.5f
            val btnText = if (isMax) "MAXED" else "UPGRADE · $cost C"
            fillPaint.color = when {
                isMax -> withAlpha(emeraldColor, 42)
                canAfford -> upgrade.accentColor
                else -> Color.argb(85, 30, 41, 59)
            }
            canvas.drawRoundRect(btnRect, btnRad, btnRad, fillPaint)
            strokePaint.color = when {
                isMax -> withAlpha(emeraldColor, 180)
                canAfford -> upgrade.accentColor
                else -> Color.argb(95, 148, 163, 184)
            }
            strokePaint.strokeWidth = 1.1f * density
            canvas.drawRoundRect(btnRect, btnRad, btnRad, strokePaint)

            monoPaint.textAlign = Paint.Align.CENTER
            monoPaint.textSize = 10f * density
            monoPaint.color = when {
                isMax -> emeraldColor
                canAfford -> bgColor
                else -> Color.rgb(148, 163, 184)
            }
            canvas.drawText(btnText, btnRect.centerX(), btnRect.centerY() + 3.5f * density, monoPaint)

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
        val gap = 10f * density
        val cardW = (right - left - gap) * 0.5f
        val cardH = (bottom - top - gap) * 0.5f
        val equippedSkin = engine.getEffectiveEquippedTrail()

        for ((idx, skin) in TrailGlow.entries.withIndex()) {
            val col = idx % 2
            val row = idx / 2
            val cLeft = left + col * (cardW + gap)
            val cTop = top + row * (cardH + gap)
            val cardRect = skinCardRects[idx]
            cardRect.set(cLeft, cTop, cLeft + cardW, cTop + cardH)

            val unlocked = engine.isTrailUnlocked(skin)
            val equipped = equippedSkin == skin
            val canAfford = engine.totalCoins >= skin.coinCost
            val flashP = (skinFlashTimer[idx] / 0.48f).coerceIn(0f, 1f)

            val cardRad = 15f * density
            fillPaint.color = Color.argb(232, 17, 22, 37)
            canvas.drawRoundRect(cardRect, cardRad, cardRad, fillPaint)

            strokePaint.color = when {
                flashP > 0f -> withAlpha(Color.WHITE, (255 * flashP).toInt())
                equipped -> withAlpha(cyanColor, 235)
                unlocked -> withAlpha(skin.previewColor, 130)
                else -> Color.argb(72, 148, 163, 184)
            }
            strokePaint.strokeWidth = if (equipped || flashP > 0f) 1.8f * density else 1.2f * density
            canvas.drawRoundRect(cardRect, cardRad, cardRad, strokePaint)

            // Live mini-canvas orbital preview window
            val pPad = 10f * density
            val pHeight = cardH * 0.50f
            previewRect.set(cardRect.left + pPad, cardRect.top + pPad, cardRect.right - pPad, cardRect.top + pPad + pHeight)
            fillPaint.color = bgColor
            canvas.drawRoundRect(previewRect, 11f * density, 11f * density, fillPaint)
            strokePaint.color = withAlpha(skin.previewColor, 72)
            strokePaint.strokeWidth = 1f
            canvas.drawRoundRect(previewRect, 11f * density, 11f * density, strokePaint)

            drawLiveSkinPreview(canvas, previewRect, skin, idx)

            // Skin title
            titlePaint.textAlign = Paint.Align.CENTER
            titlePaint.textSize = 12.5f * density
            titlePaint.color = Color.WHITE
            canvas.drawText(skin.displayName, cardRect.centerX(), previewRect.bottom + cardH * 0.14f, titlePaint)

            val subLabel = when {
                equipped -> "Active Loop Trail"
                skin == TrailGlow.SOLAR_FLARE_GOLD && engine.isVip() -> "VIP Gold Star Perk"
                unlocked -> "Unlocked · Ready"
                else -> "Unlock Theme"
            }
            monoPaint.textAlign = Paint.Align.CENTER
            monoPaint.textSize = 9f * density
            monoPaint.color = Color.rgb(148, 163, 184)
            canvas.drawText(subLabel, cardRect.centerX(), previewRect.bottom + cardH * 0.23f, monoPaint)

            // EQUIPPED / EQUIP / UNLOCK [Cost] button
            val btnH = min(32f * density, cardH * 0.17f)
            val btnRect = skinBtnRects[idx]
            btnRect.set(
                cardRect.left + 12f * density,
                cardRect.bottom - 10f * density - btnH,
                cardRect.right - 12f * density,
                cardRect.bottom - 10f * density
            )
            val btnRad = btnH * 0.5f
            val badgeText = when {
                equipped -> "EQUIPPED"
                unlocked -> "EQUIP"
                else -> "UNLOCK ${skin.coinCost} C"
            }
            val btnAccent = when {
                equipped -> cyanColor
                unlocked -> skin.previewColor
                canAfford -> goldColor
                else -> Color.rgb(148, 163, 184)
            }

            fillPaint.color = when {
                equipped -> withAlpha(cyanColor, 44)
                unlocked -> withAlpha(skin.previewColor, 30)
                canAfford -> withAlpha(goldColor, 34)
                else -> Color.argb(70, 30, 41, 59)
            }
            canvas.drawRoundRect(btnRect, btnRad, btnRad, fillPaint)
            strokePaint.color = withAlpha(btnAccent, if (equipped) 240 else 170)
            strokePaint.strokeWidth = 1.2f * density
            canvas.drawRoundRect(btnRect, btnRad, btnRad, strokePaint)

            monoPaint.textAlign = Paint.Align.CENTER
            monoPaint.textSize = 9.8f * density
            monoPaint.color = btnAccent
            canvas.drawText(badgeText, btnRect.centerX(), btnRect.centerY() + 3.4f * density, monoPaint)
        }
    }

    private fun drawLiveSkinPreview(canvas: Canvas, bounds: RectF, skin: TrailGlow, index: Int) {
        canvas.save()
        canvas.clipRect(bounds)

        val cx = bounds.centerX()
        val cy = bounds.centerY()
        val rx = bounds.width() * 0.31f
        val ry = bounds.height() * 0.27f

        // Subtle inner dotted guide loop
        strokePaint.color = withAlpha(skin.previewColor, 34)
        strokePaint.strokeWidth = 1f
        canvas.drawOval(cx - rx, cy - ry, cx + rx, cy + ry, strokePaint)

        // Orbiting token with trailing ribbon + micro-particles
        val speed = 2.6f
        val headAngle = timeSec * speed + index * 1.1f
        val trailSteps = 14
        path.reset()
        for (s in 0..trailSteps) {
            val backT = s.toFloat() / trailSteps
            val ang = headAngle - backT * 2.2f
            val px = cx + cos(ang) * rx
            val py = cy + sin(ang * 1.0f) * ry
            if (s == 0) path.moveTo(px, py) else path.lineTo(px, py)
        }

        strokePaint.color = withAlpha(skin.previewColor, 65)
        strokePaint.strokeWidth = 6.5f * density
        canvas.drawPath(path, strokePaint)

        strokePaint.color = withAlpha(skin.previewColor, 215)
        strokePaint.strokeWidth = 2.6f * density
        canvas.drawPath(path, strokePaint)

        strokePaint.color = withAlpha(skin.secondaryColor, 220)
        strokePaint.strokeWidth = 1.1f * density
        canvas.drawPath(path, strokePaint)

        // Micro-particles trailing behind the orbiting token
        for (m in 1..4) {
            val lag = headAngle - m * 0.38f
            val mx = cx + cos(lag) * rx + sin(timeSec * 5f + m) * 2.5f * density
            val my = cy + sin(lag) * ry + cos(timeSec * 4.5f + m) * 2.5f * density
            fillPaint.color = withAlpha(skin.secondaryColor, 210 - m * 42)
            canvas.drawCircle(mx, my, (2.2f - m * 0.32f) * density, fillPaint)
        }

        // Orbiting glowing token head
        val hx = cx + cos(headAngle) * rx
        val hy = cy + sin(headAngle) * ry
        fillPaint.color = withAlpha(skin.previewColor, 75)
        canvas.drawCircle(hx, hy, 8f * density, fillPaint)
        fillPaint.color = Color.WHITE
        canvas.drawCircle(hx, hy, 3.6f * density, fillPaint)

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
        val gap = 12f * density
        val totalH = bottom - top - gap
        val heroH = totalH * 0.56f
        val dropH = totalH - heroH

        val vip = engine.isVip()
        val online = engine.isOnline()

        // TOP HERO CARD — Ad-Free VIP Pass
        vipHeroRect.set(left, top, right, top + heroH)
        val heroRad = 18f * density
        fillPaint.color = Color.argb(238, 17, 22, 37)
        canvas.drawRoundRect(vipHeroRect, heroRad, heroRad, fillPaint)

        // Animated diagonal light-shimmer sweep passing every ~3.2s
        val shimmerCycle = (timeSec % 3.2f) / 1.1f
        if (shimmerCycle <= 1f) {
            canvas.save()
            path.reset()
            path.addRoundRect(vipHeroRect, heroRad, heroRad, Path.Direction.CW)
            canvas.clipPath(path)

            val sweepX = vipHeroRect.left - vipHeroRect.width() * 0.4f +
                shimmerCycle * (vipHeroRect.width() * 1.8f)
            val grad = LinearGradient(
                sweepX - 55f * density,
                vipHeroRect.top,
                sweepX + 55f * density,
                vipHeroRect.bottom,
                intArrayOf(
                    Color.TRANSPARENT,
                    withAlpha(goldColor, 42),
                    Color.TRANSPARENT
                ),
                null,
                Shader.TileMode.CLAMP
            )
            fillPaint.shader = grad
            canvas.drawRect(vipHeroRect, fillPaint)
            fillPaint.shader = null
            canvas.restore()
        }

        strokePaint.color = withAlpha(goldColor, if (vip) 245 else 210)
        strokePaint.strokeWidth = 1.6f * density
        canvas.drawRoundRect(vipHeroRect, heroRad, heroRad, strokePaint)

        // Pulsing BEST VALUE badge at top-right of hero card
        val badgePulse = 0.86f + 0.14f * sin(timeSec * 4.5f)
        monoPaint.textSize = 9.5f * density
        val badgeLabel = if (vip) "VIP ACTIVE" else "BEST VALUE"
        val badgeW = monoPaint.measureText(badgeLabel) + 18f * density
        val badgeH = 22f * density
        auxRect.set(
            vipHeroRect.right - 14f * density - badgeW,
            vipHeroRect.top + 14f * density,
            vipHeroRect.right - 14f * density,
            vipHeroRect.top + 14f * density + badgeH
        )
        fillPaint.color = withAlpha(goldColor, (44 * badgePulse).toInt())
        canvas.drawRoundRect(auxRect, badgeH * 0.5f, badgeH * 0.5f, fillPaint)
        strokePaint.color = withAlpha(goldColor, (220 * badgePulse).toInt())
        strokePaint.strokeWidth = 1f * density
        canvas.drawRoundRect(auxRect, badgeH * 0.5f, badgeH * 0.5f, strokePaint)
        monoPaint.textAlign = Paint.Align.CENTER
        monoPaint.color = goldColor
        canvas.drawText(badgeLabel, auxRect.centerX(), auxRect.centerY() + 3.3f * density, monoPaint)

        // Hero Crown icon + title
        val crownX = vipHeroRect.left + 32f * density
        val crownY = vipHeroRect.top + 32f * density
        drawCrownVectorIcon(canvas, crownX, crownY, 13f * density, goldColor)

        titlePaint.textAlign = Paint.Align.LEFT
        titlePaint.textSize = 18f * density
        titlePaint.color = Color.WHITE
        canvas.drawText("Ad-Free VIP Pass", vipHeroRect.left + 54f * density, vipHeroRect.top + 36f * density, titlePaint)

        monoPaint.textAlign = Paint.Align.LEFT
        monoPaint.textSize = 9.5f * density
        monoPaint.color = goldColor
        canvas.drawText(
            "GOOGLE PLAY ONE-TIME PASS",
            vipHeroRect.left + 54f * density,
            vipHeroRect.top + 52f * density,
            monoPaint
        )

        // Crisp perk bullets
        val perks = arrayOf(
            "Zero Interstitial Ads",
            "2x Fever Charge Rate",
            "Exclusive Gold Star Trail"
        )
        var perkY = vipHeroRect.top + heroH * 0.39f
        val perkStep = heroH * 0.125f
        titlePaint.textAlign = Paint.Align.LEFT
        titlePaint.textSize = 12.5f * density
        for (perk in perks) {
            fillPaint.color = goldColor
            canvas.drawCircle(vipHeroRect.left + 22f * density, perkY - 4f * density, 2.8f * density, fillPaint)
            titlePaint.color = Color.rgb(226, 232, 240)
            canvas.drawText(perk, vipHeroRect.left + 34f * density, perkY, titlePaint)
            perkY += perkStep
        }

        // Glowing gold CTA button showing real Play Store price
        val ctaH = min(44f * density, heroH * 0.21f)
        vipCtaRect.set(
            vipHeroRect.left + 14f * density,
            vipHeroRect.bottom - 14f * density - ctaH,
            vipHeroRect.right - 14f * density,
            vipHeroRect.bottom - 14f * density
        )
        val vipPriceText = if (vip) {
            "OWNED · ALL VIP PERKS ACTIVE"
        } else {
            "UNLOCK VIP · ${engine.getPriceLabel(MonetizationManager.PRODUCT_VIP_FOUNDER, "$4.99")}"
        }
        val vipEnabled = vip || online
        fillPaint.color = if (vip) withAlpha(emeraldColor, 42) else if (vipEnabled) goldColor else withAlpha(goldColor, 70)
        canvas.drawRoundRect(vipCtaRect, ctaH * 0.5f, ctaH * 0.5f, fillPaint)
        strokePaint.color = if (vip) emeraldColor else goldColor
        strokePaint.strokeWidth = 1.4f * density
        canvas.drawRoundRect(vipCtaRect, ctaH * 0.5f, ctaH * 0.5f, strokePaint)

        monoPaint.textAlign = Paint.Align.CENTER
        monoPaint.textSize = 11.5f * density
        monoPaint.color = if (vip) emeraldColor else bgColor
        canvas.drawText(vipPriceText, vipCtaRect.centerX(), vipCtaRect.centerY() + 4f * density, monoPaint)

        // BOTTOM CARD — FREE SUPPLY DROP
        val dropTop = vipHeroRect.bottom + gap
        dropCardRect.set(left, dropTop, right, dropTop + dropH)
        val dropBounceP = (supplyDropBounceTimer / 0.42f).coerceIn(0f, 1f)
        val dropScale = if (dropBounceP > 0f) 1f + 0.045f * sin(dropBounceP * PI.toFloat() * 1.5f) * dropBounceP else 1f

        canvas.save()
        canvas.scale(dropScale, dropScale, dropCardRect.centerX(), dropCardRect.centerY())

        val dropRad = 18f * density
        fillPaint.color = Color.argb(232, 17, 22, 37)
        canvas.drawRoundRect(dropCardRect, dropRad, dropRad, fillPaint)

        // Cyan animated breathing border
        val breatheAlpha = (145 + 100 * sin(timeSec * 3.2f)).toInt().coerceIn(90, 250)
        strokePaint.color = withAlpha(cyanColor, breatheAlpha)
        strokePaint.strokeWidth = 1.5f * density
        canvas.drawRoundRect(dropCardRect, dropRad, dropRad, strokePaint)

        // Gently bobbing supply crate / star vector icon
        val bobY = sin(timeSec * 3.1f) * 3.5f * density
        val crateCx = dropCardRect.left + 38f * density
        val crateCy = dropCardRect.top + dropH * 0.36f + bobY
        drawSupplyCrateIcon(canvas, crateCx, crateCy, 15f * density)

        titlePaint.textAlign = Paint.Align.LEFT
        titlePaint.textSize = 16.5f * density
        titlePaint.color = Color.WHITE
        canvas.drawText("FREE SUPPLY DROP", dropCardRect.left + 68f * density, dropCardRect.top + dropH * 0.32f, titlePaint)

        monoPaint.textAlign = Paint.Align.LEFT
        monoPaint.textSize = 10.5f * density
        monoPaint.color = cyanColor
        val dropSub = if (vip) "+150 COINS · VIP 0-SEC INSTANT CLAIM" else "+150 COINS · OPT-IN REWARDED BOOST"
        canvas.drawText(dropSub, dropCardRect.left + 68f * density, dropCardRect.top + dropH * 0.46f, monoPaint)

        val dropBtnH = min(42f * density, dropH * 0.25f)
        dropCtaRect.set(
            dropCardRect.left + 14f * density,
            dropCardRect.bottom - 14f * density - dropBtnH,
            dropCardRect.right - 14f * density,
            dropCardRect.bottom - 14f * density
        )
        val rewardReady = engine.isRewardedAvailable()
        val dropBtnLabel = when {
            vip -> "CLAIM BOOST (+150 C · 0s)"
            !online -> "OFFLINE · CONNECT TO CLAIM"
            !rewardReady -> "AD LOADING..."
            else -> "CLAIM BOOST (+150 COINS)"
        }
        fillPaint.color = if (rewardReady) cyanColor else withAlpha(cyanColor, 52)
        canvas.drawRoundRect(dropCtaRect, dropBtnH * 0.5f, dropBtnH * 0.5f, fillPaint)
        strokePaint.color = withAlpha(cyanColor, if (rewardReady) 255 else 100)
        strokePaint.strokeWidth = 1.2f * density
        canvas.drawRoundRect(dropCtaRect, dropBtnH * 0.5f, dropBtnH * 0.5f, strokePaint)

        monoPaint.textAlign = Paint.Align.CENTER
        monoPaint.textSize = 11f * density
        monoPaint.color = if (rewardReady) bgColor else Color.rgb(148, 163, 184)
        canvas.drawText(dropBtnLabel, dropCtaRect.centerX(), dropCtaRect.centerY() + 4f * density, monoPaint)

        canvas.restore()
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
        strokePaint.strokeWidth = 2.0f * density
        fillPaint.color = withAlpha(color, 110)

        when (upgrade) {
            ArmoryUpgrade.FEVER_MAGNET -> {
                // Horseshoe U-magnet arc + poles
                auxRect.set(cx - r * 0.78f, cy - r * 0.78f, cx + r * 0.78f, cy + r * 0.78f)
                canvas.drawArc(auxRect, 180f, 180f, false, strokePaint)
                canvas.drawLine(cx - r * 0.78f, cy, cx - r * 0.78f, cy + r * 0.65f, strokePaint)
                canvas.drawLine(cx + r * 0.78f, cy, cx + r * 0.78f, cy + r * 0.65f, strokePaint)
                fillPaint.color = cyanColor
                canvas.drawCircle(cx, cy + r * 0.55f, 3f * density, fillPaint)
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

        fillPaint.color = withAlpha(color, 115)
        canvas.drawPath(path, fillPaint)
        strokePaint.color = color
        strokePaint.strokeWidth = 1.8f * density
        canvas.drawPath(path, strokePaint)
    }

    private fun drawSupplyCrateIcon(canvas: Canvas, cx: Float, cy: Float, r: Float) {
        auxRect.set(cx - r, cy - r, cx + r, cy + r)
        fillPaint.color = withAlpha(cyanColor, 42)
        canvas.drawRoundRect(auxRect, 5f * density, 5f * density, fillPaint)
        strokePaint.color = cyanColor
        strokePaint.strokeWidth = 1.6f * density
        canvas.drawRoundRect(auxRect, 5f * density, 5f * density, strokePaint)

        // Glowing gold star emblem inside crate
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

    private fun withAlpha(color: Int, alpha: Int): Int {
        return Color.argb(alpha.coerceIn(0, 255), Color.red(color), Color.green(color), Color.blue(color))
    }
}
