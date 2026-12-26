package com.loopsmith.game

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.os.Build
import android.view.MotionEvent
import android.view.SurfaceHolder
import android.view.SurfaceView
import java.util.Locale
import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

@SuppressLint("ViewConstructor")
class GameView(
    context: Context,
    private val engine: LoopEngine,
    private val soundManager: SoundManager
) : SurfaceView(context), SurfaceHolder.Callback {

    private val density = resources.displayMetrics.density
    private var renderThread: Thread? = null

    @Volatile
    private var running = false

    @Volatile
    private var surfaceReady = false

    @Volatile
    private var viewWidth = 0f

    @Volatile
    private var viewHeight = 0f

    @Volatile
    private var safeTopPx = 0f

    fun setSafeTopInset(topPx: Float) {
        safeTopPx = max(0f, topPx)
    }

    // Minimalist Matte Slate-Obsidian & Frosted-Glass Palette
    private val bgColor = Color.rgb(18, 22, 30)       // #12161E
    private val cardColor = Color.rgb(27, 33, 45)     // #1B212D
    private val cyanColor = Color.rgb(60, 226, 216)   // #3CE2D8
    private val goldColor = Color.rgb(245, 196, 105)  // #F5C469
    private val pearlColor = Color.rgb(248, 250, 252) // #F8FAFC
    private val amberColor = Color.rgb(245, 173, 92)  // #F5AD5C
    private val magentaColor = Color.rgb(185, 152, 247) // #B998F7
    private val emeraldColor = Color.rgb(52, 211, 153)
    private val hazardColor = Color.rgb(220, 71, 90)  // #DC475A

    private val gridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1f
        color = Color.argb(26, 0, 240, 255)
    }
    private val outerFramePaint = Paint().apply {
        style = Paint.Style.STROKE
        strokeWidth = 1f
        color = Color.argb(56, 0, 240, 255)
    }
    private val trailOuterPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        strokeWidth = 16f * density
    }
    private val trailMidPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        strokeWidth = 7f * density
    }
    private val trailCorePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        strokeWidth = 2.5f * density
        color = Color.WHITE
    }
    private val grazeRingPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.2f * density
        pathEffect = DashPathEffect(floatArrayOf(5f * density, 5f * density), 0f)
    }
    private val tutorialLoopPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeWidth = 3f * density
    }
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
    }
    private val monoPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
    }

    private val reusablePath = Path()
    private val reusableRect = RectF()

    init {
        holder.addCallback(this)
        isFocusable = true
        isFocusableInTouchMode = true
    }

    override fun surfaceCreated(holder: SurfaceHolder) {
        surfaceReady = true
        resumeLoop()
    }

    override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
        viewWidth = width.toFloat()
        viewHeight = height.toFloat()
        engine.setArenaSize(viewWidth, viewHeight)
    }

    override fun surfaceDestroyed(holder: SurfaceHolder) {
        surfaceReady = false
        pauseLoop()
    }

    fun resumeLoop() {
        if (!surfaceReady || running) return
        running = true
        renderThread = Thread(::runGameLoop, "Loopsmith60FpsThread").apply { start() }
    }

    fun pauseLoop() {
        if (!running && renderThread == null) return
        running = false
        var waiting = true
        while (waiting) {
            try {
                renderThread?.join()
                waiting = false
            } catch (_: InterruptedException) {
            }
        }
        renderThread = null
    }

    private fun runGameLoop() {
        val targetFrameNs = 16_666_667L
        var lastNs = System.nanoTime()

        while (running) {
            val frameStartNs = System.nanoTime()
            val dt = ((frameStartNs - lastNs) / 1_000_000_000f).coerceIn(0.001f, 0.05f)
            lastNs = frameStartNs

            engine.update(dt)

            val canvas: Canvas? = try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    holder.lockHardwareCanvas()
                } else {
                    @Suppress("DEPRECATION")
                    holder.lockCanvas()
                }
            } catch (_: IllegalStateException) {
                null
            }

            if (canvas != null) {
                try {
                    drawFrame(canvas)
                } finally {
                    try {
                        holder.unlockCanvasAndPost(canvas)
                    } catch (_: IllegalStateException) {
                    }
                }
            }

            val elapsedNs = System.nanoTime() - frameStartNs
            val remainingNs = targetFrameNs - elapsedNs
            if (remainingNs > 1_000_000L) {
                try {
                    Thread.sleep(remainingNs / 1_000_000L)
                } catch (_: InterruptedException) {
                }
            }
        }
    }

    private fun drawFrame(canvas: Canvas) {
        val w = viewWidth
        val h = viewHeight
        if (w <= 0f || h <= 0f) return

        if (engine.state == EngineState.SHOP) {
            engine.shopScreen.draw(canvas, w, h, engine)
            engine.statusToast?.let { toast ->
                drawStatusToast(canvas, w, h, toast)
            }
            return
        }

        canvas.drawColor(bgColor)

        canvas.save()
        canvas.translate(engine.shakeX, engine.shakeY)

        drawArenaGrid(canvas, w, h)
        drawLoopFlashes(canvas)
        drawShockwaves(canvas)
        drawZapArcs(canvas)
        drawNodes(canvas)
        if (engine.state == EngineState.PLAYING && !engine.isTutorialActive && engine.isVip() && engine.droneInitialized) {
            drawVipCyberDrone(canvas)
        }

        if (engine.state == EngineState.PLAYING && engine.tutorialOverlayAlpha > 0.01f) {
            drawTutorialGhostOverlay(canvas, w)
        }

        drawLassoTrail(canvas, w, h)
        drawParticles(canvas)
        drawCallouts(canvas)

        canvas.restore()

        if (engine.state == EngineState.PLAYING && engine.isVip() && engine.slowMoTimer > 0f) {
            drawSlowMoVignette(canvas, w, h)
        }

        if (engine.state != EngineState.TITLE && engine.state != EngineState.HOME) {
            drawHud(canvas, w)
        } else {
            engine.muteButtonRect.setEmpty()
            engine.pauseButtonRect.setEmpty()
            engine.shopButtonRect.setEmpty()
        }

        if (engine.state != EngineState.HOME && engine.state != EngineState.GAME_OVER) {
            for (i in 0 until 3) {
                engine.missionRerollRects[i].setEmpty()
                engine.missionClaimRects[i].setEmpty()
                engine.missionDoubleClaimRects[i].setEmpty()
            }
        }

        if (engine.state != EngineState.TITLE) {
            engine.titleStartRect.setEmpty()
        }
        if (engine.state != EngineState.HOME) {
            engine.homeDailyRewardRect.setEmpty()
        }

        when (engine.state) {
            EngineState.TITLE -> drawTitleOverlay(canvas, w, h)
            EngineState.HOME -> drawHomeOverlay(canvas, w, h)
            EngineState.PAUSED -> drawPauseOverlay(canvas, w, h)
            EngineState.REVIVE_PROMPT -> drawRevivePromptOverlay(canvas, w, h)
            EngineState.GAME_OVER -> {
                drawGameOverOverlay(canvas, w, h)
                drawParticles(canvas)
                drawCallouts(canvas)
            }
            EngineState.PLAYING -> {
                drawBottomLeftEnergyBar(canvas, h)
                when (engine.adBreakPhase) {
                    AdBreakPhase.WARNING_PILL -> drawAdBreakWarningPill(canvas, w)
                    AdBreakPhase.PRE_AD_COUNTDOWN, AdBreakPhase.AD_SHOWING -> {
                        engine.adWatchNowRect.setEmpty()
                        drawScheduledAdCountdownModal(canvas, w, h)
                    }
                    AdBreakPhase.NONE -> engine.adWatchNowRect.setEmpty()
                }
            }
            EngineState.SHOP -> engine.adWatchNowRect.setEmpty()
        }

        if (engine.state != EngineState.PLAYING) {
            engine.adWatchNowRect.setEmpty()
        }

        engine.statusToast?.let { toast ->
            drawStatusToast(canvas, w, h, toast)
        }
    }

    private fun drawArenaGrid(canvas: Canvas, w: Float, h: Float) {
        // Minimalist matte slate-obsidian backdrop (#12161E) with soft centered radial ambient glow
        val ambientPulse = 0.88f + 0.12f * sin(engine.timeSec * 0.85f)
        val ambientR = max(w, h) * 0.56f
        val centerColor = when {
            engine.feverTimeRemaining > 0f -> Color.argb((24 * ambientPulse).toInt(), 245, 196, 105)
            engine.currentWave == TempoWave.POLARITY -> Color.argb((78 * ambientPulse).toInt(), 48, 50, 112)
            engine.currentWave == TempoWave.PULSE -> Color.argb((74 * ambientPulse).toInt(), 40, 68, 84)
            else -> Color.argb((72 * ambientPulse).toInt(), 56, 72, 98)
        }
        val midColor = when {
            engine.feverTimeRemaining > 0f -> Color.argb((54 * ambientPulse).toInt(), 48, 44, 52)
            engine.currentWave == TempoWave.POLARITY -> Color.argb((52 * ambientPulse).toInt(), 26, 28, 60)
            engine.currentWave == TempoWave.PULSE -> Color.argb((50 * ambientPulse).toInt(), 22, 36, 46)
            else -> Color.argb((50 * ambientPulse).toInt(), 30, 37, 50)
        }
        fillPaint.shader = RadialGradient(
            w * 0.5f,
            h * 0.48f,
            ambientR,
            intArrayOf(centerColor, midColor, Color.TRANSPARENT),
            floatArrayOf(0f, 0.48f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawRect(0f, 0f, w, h, fillPaint)
        fillPaint.shader = null

        // Faint concentric water-like ripples (emitted on tap & loop closure)
        for (rp in engine.ripples) {
            if (rp.delay > 0f) continue
            val p = (rp.life / rp.maxLife).coerceIn(0f, 1f)
            strokePaint.color = withAlpha(rp.color, (255f * rp.alpha * p * p).toInt().coerceIn(0, 255))
            strokePaint.strokeWidth = 1.25f * density * (0.4f + 0.6f * p)
            canvas.drawCircle(rp.x, rp.y, rp.radius, strokePaint)
        }
    }

    private fun drawVipCyberDrone(canvas: Canvas) {
        val dx = engine.dronePos.x
        val dy = engine.dronePos.y
        val pulse = 0.85f + 0.15f * sin(engine.timeSec * 9f)
        val haloR = 16f * density * pulse

        fillPaint.shader = RadialGradient(
            dx,
            dy,
            haloR,
            intArrayOf(withAlpha(goldColor, 145), withAlpha(cyanColor, 65), Color.TRANSPARENT),
            floatArrayOf(0f, 0.55f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawCircle(dx, dy, haloR, fillPaint)
        fillPaint.shader = null

        canvas.save()
        canvas.translate(dx, dy)
        canvas.rotate((engine.timeSec * 150f) % 360f)

        strokePaint.color = withAlpha(cyanColor, 225)
        strokePaint.strokeWidth = 1.6f * density
        val ringR = 8.8f * density
        reusableRect.set(-ringR, -ringR, ringR, ringR)
        canvas.drawArc(reusableRect, 15f, 110f, false, strokePaint)
        canvas.drawArc(reusableRect, 195f, 110f, false, strokePaint)

        fillPaint.color = goldColor
        drawPolygon(canvas, 4, 5.2f * density, fillPaint)

        fillPaint.color = Color.WHITE
        canvas.drawCircle(0f, 0f, 2.2f * density, fillPaint)
        canvas.restore()
    }

    private fun drawSlowMoVignette(canvas: Canvas, w: Float, h: Float) {
        val fade = (engine.slowMoTimer / 0.50f).coerceIn(0f, 1f)
        val outerR = max(w, h) * 0.72f
        fillPaint.shader = RadialGradient(
            w * 0.5f,
            h * 0.5f,
            outerR,
            intArrayOf(
                Color.TRANSPARENT,
                withAlpha(cyanColor, (22 * fade).toInt()),
                withAlpha(goldColor, (64 * fade).toInt())
            ),
            floatArrayOf(0.52f, 0.84f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawRect(0f, 0f, w, h, fillPaint)
        fillPaint.shader = null

        strokePaint.color = withAlpha(cyanColor, (150 * fade).toInt())
        strokePaint.strokeWidth = 2.5f * density
        canvas.drawRect(1.5f, 1.5f, w - 1.5f, h - 1.5f, strokePaint)
    }

    private fun drawBottomLeftEnergyBar(canvas: Canvas, h: Float) {
        val barW = 5.5f * density
        val barH = min(h * 0.21f, 128f * density)
        val left = 10f * density
        val bottom = h - 16f * density
        val top = bottom - barH
        val radius = barW * 0.5f

        val energy = engine.overloadProgress.coerceIn(0f, 1f)
        val isOverloadWarn = energy >= 0.72f
        val warnT = ((energy - 0.72f) / 0.28f).coerceIn(0f, 1f)
        val baseAccent = if (isOverloadWarn) lerpRgb(amberColor, hazardColor, warnT) else cyanColor

        reusableRect.set(left, top, left + barW, bottom)
        fillPaint.color = Color.argb(140, 17, 22, 37)
        canvas.drawRoundRect(reusableRect, radius, radius, fillPaint)

        strokePaint.color = withAlpha(baseAccent, if (isOverloadWarn) 145 else 76)
        strokePaint.strokeWidth = 1f
        canvas.drawRoundRect(reusableRect, radius, radius, strokePaint)

        if (energy > 0.005f) {
            val fillH = max(barW, barH * energy)
            val fillTop = bottom - fillH
            val barColor = if (energy >= 0.85f) {
                val pulse = (195 + 60 * sin(engine.timeSec * 12f)).toInt().coerceIn(130, 255)
                withAlpha(baseAccent, pulse)
            } else {
                withAlpha(baseAccent, 230)
            }

            // Soft tight outer glow
            reusableRect.set(left - 1.5f * density, fillTop - 1f * density, left + barW + 1.5f * density, bottom + 1f * density)
            fillPaint.color = withAlpha(baseAccent, if (isOverloadWarn) 56 else 36)
            canvas.drawRoundRect(reusableRect, radius + 1.5f * density, radius + 1.5f * density, fillPaint)

            reusableRect.set(left, fillTop, left + barW, bottom)
            fillPaint.color = barColor
            canvas.drawRoundRect(reusableRect, radius, radius, fillPaint)
        }

        if (isOverloadWarn) {
            val labelAlpha = (175 + 75 * sin(engine.timeSec * 8f)).toInt().coerceIn(135, 250)
            textPaint.textAlign = Paint.Align.LEFT
            textPaint.textSize = 7.5f * density
            textPaint.letterSpacing = 0.12f
            textPaint.color = withAlpha(baseAccent, labelAlpha)
            canvas.drawText("OVERLOAD", left, top - 6f * density, textPaint)
            textPaint.letterSpacing = 0f
        }
    }

    private fun drawTutorialGhostOverlay(canvas: Canvas, w: Float) {
        val alphaFactor = engine.tutorialOverlayAlpha.coerceIn(0f, 1f)
        val cx = engine.tutorialTargetCenter.x
        val cy = engine.tutorialTargetCenter.y
        val rx = engine.tutorialTargetRadius
        val ry = engine.tutorialTargetRadius * 0.72f
        val t = engine.timeSec

        // Faint animated dotted cyan loop circling two center nodes
        val dashOffset = -t * 36f * density
        tutorialLoopPaint.pathEffect = DashPathEffect(
            floatArrayOf(10f * density, 9f * density),
            dashOffset
        )
        tutorialLoopPaint.strokeWidth = 8f * density
        tutorialLoopPaint.color = withAlpha(cyanColor, (48 * alphaFactor).toInt())
        reusableRect.set(cx - rx, cy - ry, cx + rx, cy + ry)
        canvas.drawOval(reusableRect, tutorialLoopPaint)

        tutorialLoopPaint.strokeWidth = 2.6f * density
        tutorialLoopPaint.color = withAlpha(cyanColor, (205 * alphaFactor).toInt())
        canvas.drawOval(reusableRect, tutorialLoopPaint)

        // Animated ghost finger cursor orbiting the dotted loop
        val angle = t * 2.1f
        val gx = cx + cos(angle) * rx
        val gy = cy + sin(angle) * ry
        fillPaint.color = withAlpha(cyanColor, (70 * alphaFactor).toInt())
        canvas.drawCircle(gx, gy, 15f * density, fillPaint)
        fillPaint.color = withAlpha(Color.WHITE, (235 * alphaFactor).toInt())
        canvas.drawCircle(gx, gy, 5.5f * density, fillPaint)

        // Crisp tutorial prompt pill above the ghost loop
        val promptW = min(w - 28f * density, 344f * density)
        val promptH = 50f * density
        val promptTop = max(74f * density, cy - ry - 72f * density)
        reusableRect.set(cx - promptW * 0.5f, promptTop, cx + promptW * 0.5f, promptTop + promptH)

        fillPaint.color = withAlpha(cardColor, (224 * alphaFactor).toInt())
        canvas.drawRoundRect(reusableRect, 14f * density, 14f * density, fillPaint)
        strokePaint.color = withAlpha(cyanColor, (175 * alphaFactor).toInt())
        strokePaint.strokeWidth = 1.4f * density
        canvas.drawRoundRect(reusableRect, 14f * density, 14f * density, strokePaint)

        textPaint.textAlign = Paint.Align.CENTER
        textPaint.textSize = 11.5f * density
        textPaint.color = withAlpha(Color.WHITE, (255 * alphaFactor).toInt())
        canvas.drawText(
            "DRAG A LOOP AROUND NODES — AVOID RED SPIKES",
            cx,
            promptTop + 22f * density,
            textPaint
        )

        monoPaint.textAlign = Paint.Align.CENTER
        monoPaint.textSize = 9.5f * density
        monoPaint.color = withAlpha(cyanColor, (215 * alphaFactor).toInt())
        canvas.drawText(
            "RED SPIKES FROZEN · TOUCH ANYWHERE TO DRAW",
            cx,
            promptTop + 40f * density,
            monoPaint
        )
    }

    private fun drawTitleOverlay(canvas: Canvas, w: Float, h: Float) {
        // Pure dark wash over subtle animated grid & outer perimeter ambient nodes
        fillPaint.color = Color.argb(96, 9, 12, 20)
        canvas.drawRect(0f, 0f, w, h, fillPaint)

        // Ensure no Home or HUD hit regions are active on the Title screen
        engine.homePlayRect.setEmpty()
        engine.homeShopRect.setEmpty()
        engine.homeVipRect.setEmpty()
        engine.homeHowToPlayRect.setEmpty()
        engine.homeDailyStreakRect.setEmpty()
        engine.homeDailyRewardRect.setEmpty()

        val cx = w * 0.5f
        val cy = h * 0.415f
        val ringBaseR = min(w * 0.34f, min(h * 0.21f, 126f * density))
        val breath = 1f + 0.022f * sin(engine.timeSec * 2.4f)
        val ringR = ringBaseR * breath

        // Soft ambient radial glow behind the centerpiece ring
        fillPaint.shader = RadialGradient(
            cx,
            cy,
            ringR * 1.48f,
            intArrayOf(withAlpha(cyanColor, 44), withAlpha(goldColor, 18), Color.TRANSPARENT),
            floatArrayOf(0f, 0.55f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawCircle(cx, cy, ringR * 1.48f, fillPaint)
        fillPaint.shader = null

        // Subtle dark core fill inside ring so logo stays razor sharp
        fillPaint.color = Color.argb(175, 9, 12, 20)
        canvas.drawCircle(cx, cy, ringR, fillPaint)

        // Outer neon-cyan aura & crisp ring border
        strokePaint.color = withAlpha(cyanColor, 48)
        strokePaint.strokeWidth = 12f * density
        canvas.drawCircle(cx, cy, ringR, strokePaint)

        strokePaint.color = withAlpha(cyanColor, 235)
        strokePaint.strokeWidth = 2.6f * density
        canvas.drawCircle(cx, cy, ringR, strokePaint)

        // Counter-rotating dashed cyan inner orbital ring
        canvas.save()
        canvas.rotate((-engine.timeSec * 22f) % 360f, cx, cy)
        grazeRingPaint.color = withAlpha(cyanColor, 110)
        canvas.drawCircle(cx, cy, ringR * 0.86f, grazeRingPaint)
        canvas.restore()

        // Dual rotating gold orbital arcs + glowing leading nodes
        val sweepStart = (engine.timeSec * 48f) % 360f
        reusableRect.set(cx - ringR, cy - ringR, cx + ringR, cy + ringR)
        strokePaint.color = withAlpha(goldColor, 235)
        strokePaint.strokeWidth = 3.2f * density
        canvas.drawArc(reusableRect, sweepStart, 58f, false, strokePaint)
        canvas.drawArc(reusableRect, (sweepStart + 180f) % 360f, 58f, false, strokePaint)

        for (offsetDeg in floatArrayOf(58f, 238f)) {
            val rad = Math.toRadians((sweepStart + offsetDeg).toDouble())
            val gx = cx + (cos(rad) * ringR).toFloat()
            val gy = cy + (sin(rad) * ringR).toFloat()
            fillPaint.color = withAlpha(goldColor, 95)
            canvas.drawCircle(gx, gy, 6.2f * density, fillPaint)
            fillPaint.color = goldColor
            canvas.drawCircle(gx, gy, 3.4f * density, fillPaint)
        }

        // Bold "LOOPSMITH" logo centered inside the kinetic ring
        textPaint.textAlign = Paint.Align.CENTER
        textPaint.textSize = min(35f * density, ringBaseR * 0.31f)
        textPaint.color = withAlpha(cyanColor, 105)
        canvas.drawText("LOOPSMITH", cx, cy - 3f * density + 2f * density, textPaint)
        textPaint.color = Color.WHITE
        canvas.drawText("LOOPSMITH", cx, cy - 3f * density, textPaint)

        // Clean tagline underneath inside the ring
        monoPaint.textAlign = Paint.Align.CENTER
        val tagline = "DRAW LOOPS • POP NODES • SURVIVE"
        var tagSz = 9.2f * density
        monoPaint.textSize = tagSz
        val maxTagW = ringBaseR * 1.62f
        val measuredTagW = monoPaint.measureText(tagline)
        if (measuredTagW > maxTagW) {
            tagSz = max(7.0f * density, tagSz * (maxTagW / measuredTagW))
            monoPaint.textSize = tagSz
        }
        monoPaint.color = withAlpha(cyanColor, 225)
        canvas.drawText(tagline, cx, cy + 20f * density, monoPaint)

        // Glowing pulsing neon-cyan "START" pill button cleanly below the centerpiece ring
        val btnW = min(w * 0.64f, 232f * density)
        val btnH = 52f * density
        val btnTop = min(h - btnH - 42f * density, cy + ringBaseR + 36f * density)
        engine.titleStartRect.set(cx - btnW * 0.5f, btnTop, cx + btnW * 0.5f, btnTop + btnH)

        val pulseWave = 0.5f + 0.5f * sin(engine.timeSec * 3.8f)
        val glowSpread = (3f + 4f * pulseWave) * density
        val glowAlpha = (48 + 44 * pulseWave).toInt().coerceIn(30, 105)
        reusableRect.set(
            engine.titleStartRect.left - glowSpread,
            engine.titleStartRect.top - glowSpread,
            engine.titleStartRect.right + glowSpread,
            engine.titleStartRect.bottom + glowSpread
        )
        fillPaint.color = withAlpha(cyanColor, glowAlpha)
        canvas.drawRoundRect(
            reusableRect,
            btnH * 0.5f + glowSpread,
            btnH * 0.5f + glowSpread,
            fillPaint
        )

        drawPillButton(
            canvas = canvas,
            rect = engine.titleStartRect,
            label = "START",
            fillColor = cyanColor,
            strokeColor = Color.argb(225, 165, 243, 252),
            textColor = bgColor,
            textSizeSp = 17.5f
        )

        // Keep floating ambient nodes safely outside the centerpiece ring & START button
        engine.titleSafeZoneRect.set(
            min(cx - ringBaseR - 18f * density, engine.titleStartRect.left - 18f * density),
            cy - ringBaseR - 18f * density,
            max(cx + ringBaseR + 18f * density, engine.titleStartRect.right + 18f * density),
            engine.titleStartRect.bottom + 20f * density
        )
    }

    private fun drawHomeOverlay(canvas: Canvas, w: Float, h: Float) {
        // Subtle dark wash keeping outer showcase nodes clearly visible without washing out center clarity
        val reveal = engine.homeRevealProgress.coerceIn(0f, 1f)
        fillPaint.color = Color.argb((102 * reveal).toInt(), 9, 12, 20)
        canvas.drawRect(0f, 0f, w, h, fillPaint)

        val saveCount = if (reveal < 0.995f) {
            val s = 0.97f + 0.03f * reveal
            canvas.saveLayerAlpha(0f, 0f, w, h, (255 * reveal).toInt()).also {
                canvas.scale(s, s, w * 0.5f, h * 0.5f)
            }
        } else {
            -1
        }

        val topY = max(14f * density, safeTopPx + 8f * density)
        val sidePad = 14f * density
        val streakSnap = engine.getDailyStreakSnapshot()

        // 1. Clean Top HUD Bar (Top-Left: formatted BEST + compact Coin & Daily Streak pill row)
        monoPaint.textAlign = Paint.Align.LEFT
        monoPaint.textSize = 13.5f * density
        val bestPrefix = "BEST "
        val bestPrefixW = monoPaint.measureText(bestPrefix)
        monoPaint.color = cyanColor
        canvas.drawText(bestPrefix, sidePad, topY + 13f * density, monoPaint)
        monoPaint.color = Color.WHITE
        canvas.drawText(formatCount(engine.highScore), sidePad + bestPrefixW, topY + 13f * density, monoPaint)

        val pillRowTop = topY + 21f * density
        val pillH = 22f * density
        val pillRadius = pillH * 0.5f

        // Coins pill
        val coinsText = formatCount(engine.totalCoins)
        monoPaint.textAlign = Paint.Align.LEFT
        monoPaint.textSize = 9.8f * density
        val coinsTextW = monoPaint.measureText(coinsText)
        val coinsPillW = 22f * density + coinsTextW + 9f * density
        reusableRect.set(sidePad, pillRowTop, sidePad + coinsPillW, pillRowTop + pillH)
        fillPaint.color = Color.argb(215, 17, 22, 37)
        canvas.drawRoundRect(reusableRect, pillRadius, pillRadius, fillPaint)
        strokePaint.color = withAlpha(goldColor, 175)
        strokePaint.strokeWidth = 1f * density
        canvas.drawRoundRect(reusableRect, pillRadius, pillRadius, strokePaint)

        // Crisp vector gold coin icon inside Coins pill
        val coinCx = reusableRect.left + 12f * density
        val coinCy = reusableRect.centerY()
        fillPaint.color = withAlpha(goldColor, 65)
        canvas.drawCircle(coinCx, coinCy, 6.4f * density, fillPaint)
        fillPaint.color = goldColor
        canvas.drawCircle(coinCx, coinCy, 4.4f * density, fillPaint)
        fillPaint.color = Color.rgb(255, 240, 175)
        canvas.drawCircle(coinCx - 1f * density, coinCy - 1f * density, 1.4f * density, fillPaint)

        monoPaint.color = goldColor
        canvas.drawText(coinsText, reusableRect.left + 21f * density, reusableRect.centerY() + 3.4f * density, monoPaint)

        // Daily Streak pill (tappable to open/claim Daily Streak modal)
        val streakDayLabel = "DAY ${streakSnap.activeCycleDay}"
        monoPaint.textSize = 9.6f * density
        val streakTextW = monoPaint.measureText(streakDayLabel)
        val readyDotW = if (streakSnap.isClaimableToday) 9f * density else 0f
        val streakPillW = 21f * density + streakTextW + readyDotW + 8f * density
        val streakLeft = reusableRect.right + 6f * density
        engine.homeDailyStreakRect.set(streakLeft, pillRowTop, streakLeft + streakPillW, pillRowTop + pillH)

        val streakAccent = if (streakSnap.isClaimableToday || streakSnap.isBroken) goldColor else Color.rgb(251, 146, 60)
        val streakPulse = if (streakSnap.isClaimableToday) (175 + 75 * sin(engine.timeSec * 5f)).toInt().coerceIn(120, 250) else 155
        fillPaint.color = if (streakSnap.isClaimableToday) Color.argb(228, 30, 22, 14) else Color.argb(215, 17, 22, 37)
        canvas.drawRoundRect(engine.homeDailyStreakRect, pillRadius, pillRadius, fillPaint)
        strokePaint.color = withAlpha(streakAccent, streakPulse)
        strokePaint.strokeWidth = if (streakSnap.isClaimableToday) 1.25f * density else 1f * density
        canvas.drawRoundRect(engine.homeDailyStreakRect, pillRadius, pillRadius, strokePaint)

        // Crisp vector flame icon on left of streak pill
        val fx = engine.homeDailyStreakRect.left + 11.5f * density
        val fy = engine.homeDailyStreakRect.centerY() + 4.2f * density
        reusablePath.reset()
        reusablePath.moveTo(fx, fy - 9.2f * density)
        reusablePath.cubicTo(
            fx + 4.8f * density, fy - 5.2f * density,
            fx + 4.6f * density, fy - 0.5f * density,
            fx, fy
        )
        reusablePath.cubicTo(
            fx - 4.6f * density, fy - 0.5f * density,
            fx - 4.8f * density, fy - 5.2f * density,
            fx, fy - 9.2f * density
        )
        reusablePath.close()
        fillPaint.color = streakAccent
        canvas.drawPath(reusablePath, fillPaint)
        fillPaint.color = Color.rgb(255, 240, 175)
        canvas.drawCircle(fx, fy - 2.2f * density, 1.5f * density, fillPaint)

        monoPaint.textAlign = Paint.Align.LEFT
        monoPaint.color = Color.WHITE
        canvas.drawText(
            streakDayLabel,
            engine.homeDailyStreakRect.left + 19.5f * density,
            engine.homeDailyStreakRect.centerY() + 3.4f * density,
            monoPaint
        )
        if (streakSnap.isClaimableToday) {
            fillPaint.color = goldColor
            canvas.drawCircle(
                engine.homeDailyStreakRect.right - 7f * density,
                engine.homeDailyStreakRect.centerY(),
                2.5f * density,
                fillPaint
            )
        }

        // Top-Right: ONLY two clean circular icon buttons ('?' How to Play + Speaker/SFX toggle); no duplicate SHOP button
        engine.shopButtonRect.setEmpty()
        engine.pauseButtonRect.setEmpty()

        val iconSize = 32f * density
        val iconGap = 8f * density
        engine.muteButtonRect.set(w - sidePad - iconSize, topY, w - sidePad, topY + iconSize)
        engine.homeHowToPlayRect.set(
            engine.muteButtonRect.left - iconGap - iconSize,
            topY,
            engine.muteButtonRect.left - iconGap,
            topY + iconSize
        )

        val muted = soundManager.isMuted()
        val sfxColor = if (muted) Color.rgb(148, 163, 184) else cyanColor
        drawCircularIconShell(canvas, engine.homeHowToPlayRect, cyanColor)
        drawCircularIconShell(canvas, engine.muteButtonRect, sfxColor)

        // '?' inside How to Play circle
        textPaint.textAlign = Paint.Align.CENTER
        textPaint.textSize = 15f * density
        textPaint.color = Color.WHITE
        canvas.drawText(
            "?",
            engine.homeHowToPlayRect.centerX(),
            engine.homeHowToPlayRect.centerY() + 5.2f * density,
            textPaint
        )

        // Speaker icon inside SFX circle
        drawSpeakerVectorIcon(canvas, engine.muteButtonRect.centerX(), engine.muteButtonRect.centerY(), muted, sfxColor)

        // 2. Uncluttered Centerpiece Kinetic Ring + Primary Action Stack (tightly stacked, no middle gap)
        val cx = w * 0.5f
        val hudBottom = pillRowTop + pillH + 10f * density
        val ringBaseR = min(w * 0.215f, min(h * 0.102f, 76f * density))
        val panelW = min(w - sidePad * 2f, 326f * density)
        val footerY = h - 14f * density

        val playH = 44f * density
        val row2H = 38f * density
        val dailyBarH = 44f * density
        val missionsMinH = 132f * density
        val totalLowerNeed = ringBaseR + 12f * density + playH + 10f * density + row2H + 16f * density + missionsMinH + 16f * density + dailyBarH + 14f * density
        val maxCyFit = max(hudBottom + ringBaseR + 6f * density, footerY - 14f * density - totalLowerNeed)
        val cy = min(maxCyFit, hudBottom + ringBaseR + 10f * density)

        val pulse = 1f + 0.025f * sin(engine.timeSec * 2.8f)
        val ringR = ringBaseR * pulse

        // Ambient halo + crisp neon-cyan outer loop ring
        strokePaint.color = withAlpha(cyanColor, 42)
        strokePaint.strokeWidth = 10f * density
        canvas.drawCircle(cx, cy, ringR, strokePaint)

        strokePaint.color = withAlpha(cyanColor, 225)
        strokePaint.strokeWidth = 2.2f * density
        canvas.drawCircle(cx, cy, ringR, strokePaint)

        // Counter-rotating dashed inner kinetic orbital ring
        canvas.save()
        canvas.rotate((-engine.timeSec * 24f) % 360f, cx, cy)
        grazeRingPaint.color = withAlpha(cyanColor, 95)
        canvas.drawCircle(cx, cy, ringR * 0.86f, grazeRingPaint)
        canvas.restore()

        // Dual rotating gold orbital arcs
        val sweepStart = (engine.timeSec * 52f) % 360f
        reusableRect.set(cx - ringR, cy - ringR, cx + ringR, cy + ringR)
        strokePaint.color = withAlpha(goldColor, 225)
        strokePaint.strokeWidth = 2.8f * density
        canvas.drawArc(reusableRect, sweepStart, 54f, false, strokePaint)
        canvas.drawArc(reusableRect, (sweepStart + 180f) % 360f, 54f, false, strokePaint)

        val headAngle = Math.toRadians((sweepStart + 54f).toDouble())
        fillPaint.color = goldColor
        canvas.drawCircle(
            cx + (cos(headAngle) * ringR).toFloat(),
            cy + (sin(headAngle) * ringR).toFloat(),
            3.2f * density,
            fillPaint
        )

        // Centerpiece Logo & Tagline ONLY inside ring (no Play button inside ring)
        textPaint.textAlign = Paint.Align.CENTER
        textPaint.textSize = min(26f * density, ringBaseR * 0.34f)
        textPaint.color = withAlpha(cyanColor, 90)
        canvas.drawText("LOOPSMITH", cx, cy - 3f * density + 2f * density, textPaint)
        textPaint.color = Color.WHITE
        canvas.drawText("LOOPSMITH", cx, cy - 3f * density, textPaint)

        monoPaint.textAlign = Paint.Align.CENTER
        val tagText = "DRAW LOOPS · POP NODES · SURVIVE"
        var tagSz = 7.6f * density
        monoPaint.textSize = tagSz
        val maxTagW = ringBaseR * 1.66f
        val tagMeasured = monoPaint.measureText(tagText)
        if (tagMeasured > maxTagW) {
            tagSz = max(6.2f * density, tagSz * (maxTagW / tagMeasured))
            monoPaint.textSize = tagSz
        }
        monoPaint.color = withAlpha(cyanColor, 220)
        canvas.drawText(tagText, cx, cy + 14f * density, monoPaint)

        // Primary Action Stack directly below ring
        val stackTop = cy + ringBaseR + 12f * density
        engine.homePlayRect.set(cx - panelW * 0.5f, stackTop, cx + panelW * 0.5f, stackTop + playH)

        // Elevated glowing cyan PLAY CTA
        val playGlowAlpha = (54 + 26 * sin(engine.timeSec * 4.2f)).toInt().coerceIn(28, 92)
        reusableRect.set(
            engine.homePlayRect.left - 3f * density,
            engine.homePlayRect.top - 3f * density,
            engine.homePlayRect.right + 3f * density,
            engine.homePlayRect.bottom + 3f * density
        )
        fillPaint.color = withAlpha(cyanColor, playGlowAlpha)
        canvas.drawRoundRect(reusableRect, playH * 0.5f + 3f * density, playH * 0.5f + 3f * density, fillPaint)
        drawPillButton(
            canvas = canvas,
            rect = engine.homePlayRect,
            label = "▶ PLAY",
            fillColor = cyanColor,
            strokeColor = Color.argb(200, 165, 243, 252),
            textColor = bgColor,
            textSizeSp = 15.5f
        )

        // Row 2: Side-by-side ARMORY (store/bag icon) & 24H VIP (crown icon)
        val row2Top = engine.homePlayRect.bottom + 10f * density
        val rowGap = 10f * density
        val halfW = (panelW - rowGap) * 0.5f

        engine.homeShopRect.set(cx - panelW * 0.5f, row2Top, cx - panelW * 0.5f + halfW, row2Top + row2H)
        drawIconPillButton(
            canvas = canvas,
            rect = engine.homeShopRect,
            label = "ARMORY",
            fillColor = Color.argb(222, 17, 22, 37),
            strokeColor = goldColor,
            textColor = goldColor,
            textSizeSp = 11.8f,
            iconType = PillIconType.ARMORY_BAG
        )

        engine.homeVipRect.set(engine.homeShopRect.right + rowGap, row2Top, cx + panelW * 0.5f, row2Top + row2H)
        val vipActive = engine.isVip()
        val vipLabel = if (vipActive) {
            "VIP · ${engine.getVipCompactCountdownLabel()}"
        } else {
            "24H VIP (${engine.getVipAdStamps()}/5)"
        }
        drawIconPillButton(
            canvas = canvas,
            rect = engine.homeVipRect,
            label = vipLabel,
            fillColor = if (vipActive) Color.argb(226, 14, 34, 38) else Color.argb(222, 22, 20, 34),
            strokeColor = if (vipActive) emeraldColor else withAlpha(goldColor, 205),
            textColor = if (vipActive) emeraldColor else Color.rgb(253, 224, 71),
            textSizeSp = if (vipActive) 10.4f else 11.2f,
            iconType = PillIconType.VIP_CROWN
        )

        // 3. Tightly Anchored Mini-Missions Card (16dp below ARMORY / 24H VIP row)
        val panelLeft = cx - panelW * 0.5f
        val panelRight = cx + panelW * 0.5f
        val missionsTop = engine.homeVipRect.bottom + 16f * density
        val missionsMaxBottom = footerY - 14f * density - dailyBarH - 16f * density
        val missionsBottom = drawMiniMissionsPanel(
            canvas = canvas,
            left = panelLeft,
            top = missionsTop,
            right = panelRight,
            maxBottom = missionsMaxBottom,
            engine = engine,
            anchorToBottom = false
        )

        // 4. Compact Single-Bar DAILY REWARD Card (16dp below Mini-Missions, above footer)
        val dailyTop = missionsBottom + 16f * density
        val dailyMaxTop = max(missionsBottom + 8f * density, footerY - 14f * density - dailyBarH)
        drawHomeDailyRewardBar(
            canvas = canvas,
            left = panelLeft,
            top = min(dailyTop, dailyMaxTop),
            right = panelRight,
            height = dailyBarH,
            streakSnap = streakSnap
        )

        // Register central + lower Home safe zone so drifting showcase nodes stay in upper/outer margins and never cross footer
        engine.homeSafeZoneRect.set(
            panelLeft - 10f * density,
            min(cy - ringBaseR - 10f * density, hudBottom),
            panelRight + 10f * density,
            h
        )

        // Single clean footer line
        val equipped = engine.getEffectiveEquippedTrail()
        val trialTrail = engine.trialTrail
        monoPaint.textAlign = Paint.Align.CENTER
        monoPaint.textSize = 9.4f * density
        monoPaint.color = if (trialTrail != null) goldColor else Color.argb(175, 203, 213, 225)
        val footerPrefix = if (trialTrail != null) "TRIAL ACTIVE: " else "EQUIPPED: "
        canvas.drawText(
            "$footerPrefix${equipped.displayName.uppercase(Locale.US)}  •  RUNS: ${engine.runCount}",
            cx,
            footerY,
            monoPaint
        )

        if (engine.isDailyStreakModalOpen) {
            drawDailyStreakModal(canvas, w, h, streakSnap)
        }

        if (saveCount != -1) {
            canvas.restoreToCount(saveCount)
        }
    }

    private enum class PillIconType {
        ARMORY_BAG,
        VIP_CROWN
    }

    private fun drawHomeDailyRewardBar(
        canvas: Canvas,
        left: Float,
        top: Float,
        right: Float,
        height: Float,
        streakSnap: DailyStreakSnapshot
    ) {
        val barRect = engine.homeDailyRewardRect
        barRect.set(left, top, right, top + height)

        val claimable = streakSnap.isClaimableToday
        val radius = 12f * density
        val pulse = 0.5f + 0.5f * sin(engine.timeSec * 4.4f)

        if (claimable) {
            fillPaint.shader = LinearGradient(
                barRect.left, barRect.top, barRect.right, barRect.bottom,
                Color.argb(232, 24, 24, 38),
                Color.argb(232, 16, 29, 44),
                Shader.TileMode.CLAMP
            )
            canvas.drawRoundRect(barRect, radius, radius, fillPaint)
            fillPaint.shader = null

            strokePaint.color = withAlpha(goldColor, (175 + 70 * pulse).toInt().coerceIn(130, 245))
            strokePaint.strokeWidth = 1.35f * density
            canvas.drawRoundRect(barRect, radius, radius, strokePaint)

            // Right glowing gold/cyan CTA pill button
            val ctaW = 70f * density
            val ctaH = 26f * density
            val ctaRight = barRect.right - 10f * density
            val ctaTop = barRect.centerY() - ctaH * 0.5f
            val ctaRect = RectF(ctaRight - ctaW, ctaTop, ctaRight, ctaTop + ctaH)

            reusableRect.set(ctaRect.left - 2f * density, ctaRect.top - 2f * density, ctaRect.right + 2f * density, ctaRect.bottom + 2f * density)
            fillPaint.color = withAlpha(goldColor, (40 + 36 * pulse).toInt())
            canvas.drawRoundRect(reusableRect, ctaH * 0.5f + 2f * density, ctaH * 0.5f + 2f * density, fillPaint)

            fillPaint.shader = LinearGradient(
                ctaRect.left, ctaRect.top, ctaRect.right, ctaRect.bottom,
                goldColor,
                cyanColor,
                Shader.TileMode.CLAMP
            )
            canvas.drawRoundRect(ctaRect, ctaH * 0.5f, ctaH * 0.5f, fillPaint)
            fillPaint.shader = null

            monoPaint.textAlign = Paint.Align.CENTER
            monoPaint.textSize = 8.8f * density
            monoPaint.color = bgColor
            canvas.drawText("CLAIM", ctaRect.centerX(), ctaRect.centerY() + 3.1f * density, monoPaint)

            // Crisp gift/flame badge on left
            val iconCx = barRect.left + 19f * density
            val iconCy = barRect.centerY() + 4f * density
            reusablePath.reset()
            reusablePath.moveTo(iconCx, iconCy - 9.5f * density)
            reusablePath.cubicTo(iconCx + 5f * density, iconCy - 5.2f * density, iconCx + 4.8f * density, iconCy - 0.4f * density, iconCx, iconCy)
            reusablePath.cubicTo(iconCx - 4.8f * density, iconCy - 0.4f * density, iconCx - 5f * density, iconCy - 5.2f * density, iconCx, iconCy - 9.5f * density)
            reusablePath.close()
            fillPaint.color = goldColor
            canvas.drawPath(reusablePath, fillPaint)
            fillPaint.color = Color.rgb(255, 244, 194)
            canvas.drawCircle(iconCx, iconCy - 2.3f * density, 1.5f * density, fillPaint)

            val labelLeft = barRect.left + 32f * density
            val maxLabelW = (ctaRect.left - 8f * density - labelLeft).coerceAtLeast(80f * density)
            val labelText = "DAILY REWARD • CLAIM NOW"
            monoPaint.textAlign = Paint.Align.LEFT
            var lblSz = 9.4f * density
            monoPaint.textSize = lblSz
            val measured = monoPaint.measureText(labelText)
            if (measured > maxLabelW) {
                lblSz = max(7.4f * density, lblSz * (maxLabelW / measured))
                monoPaint.textSize = lblSz
            }
            monoPaint.color = Color.WHITE
            canvas.drawText(labelText, labelLeft, barRect.centerY() + 3.4f * density, monoPaint)
        } else {
            fillPaint.color = Color.argb(214, 13, 19, 34)
            canvas.drawRoundRect(barRect, radius, radius, fillPaint)
            strokePaint.color = withAlpha(cyanColor, 120)
            strokePaint.strokeWidth = 1.1f * density
            canvas.drawRoundRect(barRect, radius, radius, strokePaint)

            val pad = 11f * density
            monoPaint.textAlign = Paint.Align.LEFT
            monoPaint.textSize = 9.2f * density
            monoPaint.color = Color.WHITE
            canvas.drawText(
                "DAILY REWARD • CLAIM IN ${streakSnap.hoursUntilNextClaim}H",
                barRect.left + pad,
                barRect.top + 18f * density,
                monoPaint
            )

            monoPaint.textAlign = Paint.Align.RIGHT
            monoPaint.textSize = 8.4f * density
            monoPaint.color = withAlpha(cyanColor, 215)
            canvas.drawText(
                "DAY ${streakSnap.activeCycleDay}/7 ›",
                barRect.right - pad,
                barRect.top + 18f * density,
                monoPaint
            )

            val trackTop = barRect.bottom - 13f * density
            val trackH = 4.8f * density
            val trackLeft = barRect.left + pad
            val trackRight = barRect.right - pad
            reusableRect.set(trackLeft, trackTop, trackRight, trackTop + trackH)
            fillPaint.color = Color.argb(72, 148, 163, 184)
            canvas.drawRoundRect(reusableRect, trackH * 0.5f, trackH * 0.5f, fillPaint)

            val fillW = max(trackH, (trackRight - trackLeft) * streakSnap.dayCooldownProgress.coerceIn(0.04f, 1f))
            reusableRect.set(trackLeft, trackTop, min(trackRight, trackLeft + fillW), trackTop + trackH)
            fillPaint.color = cyanColor
            canvas.drawRoundRect(reusableRect, trackH * 0.5f, trackH * 0.5f, fillPaint)
        }
    }

    private fun drawIconPillButton(
        canvas: Canvas,
        rect: RectF,
        label: String,
        fillColor: Int,
        strokeColor: Int,
        textColor: Int,
        textSizeSp: Float,
        iconType: PillIconType
    ) {
        val radius = rect.height() * 0.5f
        fillPaint.color = fillColor
        canvas.drawRoundRect(rect, radius, radius, fillPaint)

        strokePaint.color = strokeColor
        strokePaint.strokeWidth = 1.8f * density
        canvas.drawRoundRect(rect, radius, radius, strokePaint)

        val iconSize = 11f * density
        val iconGap = 5.5f * density
        textPaint.textSize = textSizeSp * density
        val textW = textPaint.measureText(label)
        val totalW = iconSize + iconGap + textW
        val startX = rect.centerX() - totalW * 0.5f
        val iconCx = startX + iconSize * 0.5f
        val iconCy = rect.centerY()

        when (iconType) {
            PillIconType.ARMORY_BAG -> drawShoppingBagVectorIcon(canvas, iconCx, iconCy, iconSize, textColor)
            PillIconType.VIP_CROWN -> drawCrownVectorIcon(canvas, iconCx, iconCy, iconSize, textColor)
        }

        textPaint.textAlign = Paint.Align.LEFT
        textPaint.color = textColor
        canvas.drawText(
            label,
            startX + iconSize + iconGap,
            rect.centerY() + (textSizeSp * 0.35f) * density,
            textPaint
        )
    }

    private fun drawShoppingBagVectorIcon(canvas: Canvas, cx: Float, cy: Float, size: Float, color: Int) {
        val halfW = size * 0.44f
        val topY = cy - size * 0.14f
        val botY = cy + size * 0.45f
        reusableRect.set(cx - halfW, topY, cx + halfW, botY)
        strokePaint.color = color
        strokePaint.strokeWidth = 1.4f * density
        canvas.drawRoundRect(reusableRect, 2.0f * density, 2.0f * density, strokePaint)

        // Top bag handle arc
        reusableRect.set(cx - size * 0.24f, cy - size * 0.46f, cx + size * 0.24f, topY + size * 0.14f)
        canvas.drawArc(reusableRect, 180f, 180f, false, strokePaint)
    }

    private fun drawCrownVectorIcon(canvas: Canvas, cx: Float, cy: Float, size: Float, color: Int) {
        val halfW = size * 0.48f
        val topY = cy - size * 0.36f
        val midY = cy + size * 0.02f
        val botY = cy + size * 0.36f
        reusablePath.reset()
        reusablePath.moveTo(cx - halfW, botY)
        reusablePath.lineTo(cx - halfW, topY + size * 0.08f)
        reusablePath.lineTo(cx - halfW * 0.45f, midY)
        reusablePath.lineTo(cx, topY)
        reusablePath.lineTo(cx + halfW * 0.45f, midY)
        reusablePath.lineTo(cx + halfW, topY + size * 0.08f)
        reusablePath.lineTo(cx + halfW, botY)
        reusablePath.close()
        strokePaint.color = color
        strokePaint.strokeWidth = 1.35f * density
        canvas.drawPath(reusablePath, strokePaint)
    }

    private fun drawCircularIconShell(canvas: Canvas, rect: RectF, accent: Int) {
        val radius = rect.width() * 0.5f
        fillPaint.color = Color.argb(220, 17, 22, 37)
        canvas.drawCircle(rect.centerX(), rect.centerY(), radius, fillPaint)
        strokePaint.color = withAlpha(accent, 175)
        strokePaint.strokeWidth = 1.2f * density
        canvas.drawCircle(rect.centerX(), rect.centerY(), radius, strokePaint)
    }

    private fun drawSpeakerVectorIcon(canvas: Canvas, cx: Float, cy: Float, muted: Boolean, color: Int) {
        // Left speaker trapezoid cone
        reusablePath.reset()
        reusablePath.moveTo(cx - 5.8f * density, cy - 2.3f * density)
        reusablePath.lineTo(cx - 2.8f * density, cy - 2.3f * density)
        reusablePath.lineTo(cx + 0.6f * density, cy - 5.2f * density)
        reusablePath.lineTo(cx + 0.6f * density, cy + 5.2f * density)
        reusablePath.lineTo(cx - 2.8f * density, cy + 2.3f * density)
        reusablePath.lineTo(cx - 5.8f * density, cy + 2.3f * density)
        reusablePath.close()
        fillPaint.color = color
        canvas.drawPath(reusablePath, fillPaint)

        strokePaint.color = color
        strokePaint.strokeWidth = 1.35f * density
        if (muted) {
            canvas.drawLine(cx + 2.4f * density, cy - 2.8f * density, cx + 6.4f * density, cy + 2.8f * density, strokePaint)
            canvas.drawLine(cx + 6.4f * density, cy - 2.8f * density, cx + 2.4f * density, cy + 2.8f * density, strokePaint)
        } else {
            reusableRect.set(cx - 0.8f * density, cy - 3.2f * density, cx + 3.8f * density, cy + 3.2f * density)
            canvas.drawArc(reusableRect, -55f, 110f, false, strokePaint)
            reusableRect.set(cx - 1.2f * density, cy - 5.6f * density, cx + 6.2f * density, cy + 5.6f * density)
            canvas.drawArc(reusableRect, -55f, 110f, false, strokePaint)
        }
    }

    private fun drawDailyStreakModal(canvas: Canvas, w: Float, h: Float, snap: DailyStreakSnapshot) {
        fillPaint.color = Color.argb(222, 9, 12, 20)
        canvas.drawRect(0f, 0f, w, h, fillPaint)

        val rewardReady = engine.isRewardedReady()
        val showDoubleBtn = !snap.isBroken && snap.isClaimableToday && rewardReady
        val showRestoreBtn = snap.isBroken && snap.canRestoreWithAd
        val twoButtons = showDoubleBtn || showRestoreBtn

        val cardW = min(w - 24f * density, 344f * density)
        val cardH = if (twoButtons) 368f * density else 314f * density
        val left = (w - cardW) * 0.5f
        val top = (h - cardH) * 0.5f
        val card = engine.dailyStreakCardRect
        card.set(left, top, left + cardW, top + cardH)

        // Layered obsidian-indigo panel
        fillPaint.shader = LinearGradient(
            card.left, card.top, card.left, card.bottom,
            Color.rgb(13, 19, 34),
            Color.rgb(20, 29, 51),
            Shader.TileMode.CLAMP
        )
        canvas.drawRoundRect(card, 18f * density, 18f * density, fillPaint)
        fillPaint.shader = null

        val modalAccent = if (snap.isBroken || snap.activeCycleDay == 7) goldColor else cyanColor
        strokePaint.color = withAlpha(modalAccent, 210)
        strokePaint.strokeWidth = 1.6f * density
        canvas.drawRoundRect(card, 18f * density, 18f * density, strokePaint)

        // Close X button
        val closeSize = 28f * density
        engine.dailyStreakCloseRect.set(
            card.right - 14f * density - closeSize,
            card.top + 14f * density,
            card.right - 14f * density,
            card.top + 14f * density + closeSize
        )
        fillPaint.color = Color.argb(190, 23, 32, 54)
        canvas.drawRoundRect(engine.dailyStreakCloseRect, 8f * density, 8f * density, fillPaint)
        strokePaint.color = Color.argb(130, 148, 163, 184)
        strokePaint.strokeWidth = 1f * density
        canvas.drawRoundRect(engine.dailyStreakCloseRect, 8f * density, 8f * density, strokePaint)
        textPaint.textAlign = Paint.Align.CENTER
        textPaint.textSize = 13f * density
        textPaint.color = Color.rgb(203, 213, 225)
        canvas.drawText("✕", engine.dailyStreakCloseRect.centerX(), engine.dailyStreakCloseRect.centerY() + 4.6f * density, textPaint)

        // Title & Subtitle
        textPaint.textAlign = Paint.Align.CENTER
        textPaint.textSize = 20f * density
        textPaint.color = Color.WHITE
        canvas.drawText("DAILY STREAK", card.centerX(), card.top + 32f * density, textPaint)

        monoPaint.textAlign = Paint.Align.CENTER
        monoPaint.textSize = 9.5f * density
        monoPaint.color = modalAccent
        val subText = when {
            snap.isBroken -> "MISSED YESTERDAY · DAY ${snap.brokenFromDay} STREAK AT RISK"
            snap.activeCycleDay == 7 && snap.isClaimableToday -> "DAY 7 FINALE · 750 C + MYSTERY BONUS!"
            snap.isClaimableToday -> "DAY ${snap.activeCycleDay} OF 7 READY TO CLAIM"
            else -> "TODAY'S BONUS CLAIMED · COME BACK TOMORROW"
        }
        canvas.drawText(subText, card.centerX(), card.top + 49f * density, monoPaint)

        // 7-Day Escalating Tile Grid (Row 1: Days 1-4, Row 2: Days 5-6 + double-wide Day 7)
        val pad = 14f * density
        val gridGap = 7f * density
        val colW = (cardW - pad * 2f - gridGap * 3f) / 4f
        val rowH = 62f * density
        val row1Top = card.top + 64f * density
        val row2Top = row1Top + rowH + gridGap

        for (day in 1..7) {
            val isRow1 = day <= 4
            val colIdx = if (isRow1) day - 1 else day - 5
            val tileLeft = card.left + pad + colIdx * (colW + gridGap)
            val tileTop = if (isRow1) row1Top else row2Top
            val tileW = if (day == 7) colW * 2f + gridGap else colW
            reusableRect.set(tileLeft, tileTop, tileLeft + tileW, tileTop + rowH)

            val isCompleted = if (snap.isBroken) {
                day <= snap.brokenFromDay
            } else {
                day <= snap.claimedDaysCompleted
            }
            val isReadyToday = !snap.isBroken && snap.isClaimableToday && day == snap.activeCycleDay
            val isDay7 = day == 7

            val tileBg = when {
                isReadyToday -> Color.argb(245, 22, 34, 60)
                isCompleted && !snap.isBroken -> Color.argb(220, 14, 34, 38)
                isCompleted && snap.isBroken -> Color.argb(220, 38, 28, 18)
                else -> Color.argb(200, 14, 19, 34)
            }
            val tileBorder = when {
                isReadyToday -> if (isDay7) goldColor else cyanColor
                isCompleted && !snap.isBroken -> emeraldColor
                isCompleted && snap.isBroken -> goldColor
                isDay7 -> withAlpha(goldColor, 130)
                else -> Color.argb(85, 148, 163, 184)
            }

            fillPaint.color = tileBg
            canvas.drawRoundRect(reusableRect, 10f * density, 10f * density, fillPaint)
            strokePaint.color = tileBorder
            strokePaint.strokeWidth = if (isReadyToday) 1.75f * density else 1.1f * density
            canvas.drawRoundRect(reusableRect, 10f * density, 10f * density, strokePaint)

            monoPaint.textAlign = Paint.Align.CENTER
            monoPaint.textSize = 8.8f * density
            monoPaint.color = when {
                isReadyToday -> tileBorder
                isCompleted -> tileBorder
                else -> Color.rgb(148, 163, 184)
            }
            val dayLabel = if (isDay7) "DAY 7 FINALE" else "DAY $day"
            canvas.drawText(dayLabel, reusableRect.centerX(), reusableRect.top + 16f * density, monoPaint)

            textPaint.textAlign = Paint.Align.CENTER
            textPaint.textSize = if (isDay7) 13.5f * density else 12.5f * density
            textPaint.color = if (isDay7) goldColor else Color.WHITE
            val amountLabel = if (isDay7) "750 + ?" else "${engine.getDailyStreakBaseCoins(day)} C"
            canvas.drawText(amountLabel, reusableRect.centerX(), reusableRect.top + 36f * density, textPaint)

            monoPaint.textAlign = Paint.Align.CENTER
            monoPaint.textSize = 8f * density
            val statusStr = when {
                isReadyToday -> "READY"
                isCompleted && !snap.isBroken -> "✓ CLAIMED"
                isCompleted && snap.isBroken -> "PAUSED"
                isDay7 -> "MYSTERY DROP"
                else -> "LOCKED"
            }
            monoPaint.color = when {
                isReadyToday -> tileBorder
                isCompleted && !snap.isBroken -> emeraldColor
                isCompleted && snap.isBroken -> goldColor
                isDay7 -> withAlpha(goldColor, 200)
                else -> Color.argb(145, 148, 163, 184)
            }
            canvas.drawText(statusStr, reusableRect.centerX(), reusableRect.bottom - 9f * density, monoPaint)
        }

        // Action Buttons
        val btnH = 44f * density
        val btnGap = 10f * density
        var btnY = row2Top + rowH + 16f * density

        when {
            snap.isBroken && snap.canRestoreWithAd -> {
                engine.dailyStreakPrimaryRect.set(card.left + pad, btnY, card.right - pad, btnY + btnH)
                drawActionButton(
                    canvas,
                    engine.dailyStreakPrimaryRect,
                    "RESTORE STREAK (WATCH AD)",
                    goldColor,
                    bgColor,
                    enabled = true
                )
                btnY += btnH + btnGap

                engine.dailyStreakSecondaryRect.set(card.left + pad, btnY, card.right - pad, btnY + btnH)
                drawOutlineButton(
                    canvas,
                    engine.dailyStreakSecondaryRect,
                    "CLAIM DAY 1 (+50 C)",
                    cyanColor,
                    enabled = true
                )
            }
            snap.isClaimableToday -> {
                val claimLabel = if (snap.activeCycleDay == 7) {
                    "CLAIM (+750 C + ?)"
                } else {
                    "CLAIM (+${snap.baseCoins} C)"
                }
                if (rewardReady) {
                    engine.dailyStreakPrimaryRect.set(card.left + pad, btnY, card.right - pad, btnY + btnH)
                    drawActionButton(
                        canvas,
                        engine.dailyStreakPrimaryRect,
                        "CLAIM 2× (WATCH AD)",
                        goldColor,
                        bgColor,
                        enabled = true
                    )
                    btnY += btnH + btnGap

                    engine.dailyStreakSecondaryRect.set(card.left + pad, btnY, card.right - pad, btnY + btnH)
                    drawOutlineButton(
                        canvas,
                        engine.dailyStreakSecondaryRect,
                        claimLabel,
                        cyanColor,
                        enabled = true
                    )
                } else {
                    engine.dailyStreakPrimaryRect.setEmpty()
                    engine.dailyStreakSecondaryRect.set(card.left + pad, btnY, card.right - pad, btnY + btnH)
                    drawActionButton(
                        canvas,
                        engine.dailyStreakSecondaryRect,
                        claimLabel,
                        cyanColor,
                        bgColor,
                        enabled = true
                    )
                }
            }
            else -> {
                engine.dailyStreakPrimaryRect.setEmpty()
                engine.dailyStreakSecondaryRect.set(card.left + pad, btnY, card.right - pad, btnY + btnH)
                drawOutlineButton(canvas, engine.dailyStreakSecondaryRect, "DONE", cyanColor, enabled = true)
            }
        }
    }

    private fun drawPauseOverlay(canvas: Canvas, w: Float, h: Float) {
        fillPaint.color = Color.argb(214, 18, 22, 30)
        canvas.drawRect(0f, 0f, w, h, fillPaint)

        val cx = w * 0.5f
        textPaint.textAlign = Paint.Align.CENTER
        textPaint.textSize = 26f * density
        textPaint.color = Color.rgb(241, 245, 249)
        canvas.drawText("Paused", cx, h * 0.30f, textPaint)

        textPaint.textSize = 12f * density
        textPaint.color = goldColor
        canvas.drawText(
            String.format(Locale.US, "%,d · WAVE %02d", engine.score, engine.waveNumber),
            cx,
            h * 0.345f,
            textPaint
        )

        val btnW = min(w * 0.68f, 236f * density)
        val btnH = 44f * density
        val gap = 12f * density
        var y = h * 0.40f

        engine.pauseResumeRect.set(cx - btnW * 0.5f, y, cx + btnW * 0.5f, y + btnH)
        drawPillButton(canvas, engine.pauseResumeRect, "Resume", goldColor, goldColor, bgColor, 14f)
        y += btnH + gap

        engine.pauseMuteRect.set(cx - btnW * 0.5f, y, cx + btnW * 0.5f, y + btnH)
        drawPillButton(
            canvas,
            engine.pauseMuteRect,
            if (soundManager.isMuted()) "Sound Off" else "Sound On",
            cardColor,
            Color.argb(55, 248, 250, 252),
            Color.rgb(241, 245, 249),
            13f
        )
        y += btnH + gap

        engine.pausePlayAgainRect.set(cx - btnW * 0.5f, y, cx + btnW * 0.5f, y + btnH)
        drawPillButton(
            canvas,
            engine.pausePlayAgainRect,
            "Restart",
            cardColor,
            Color.argb(55, 248, 250, 252),
            Color.rgb(241, 245, 249),
            13f
        )
        y += btnH + gap

        engine.pauseHomeRect.set(cx - btnW * 0.5f, y, cx + btnW * 0.5f, y + btnH)
        drawPillButton(
            canvas,
            engine.pauseHomeRect,
            "Home",
            Color.argb(30, 245, 196, 105),
            withAlpha(goldColor, 95),
            goldColor,
            13f
        )
    }

    private fun drawLoopFlashes(canvas: Canvas) {
        for (flash in engine.loopFlashes) {
            if (flash.vertices.size < 3) continue
            val p = (flash.life / flash.maxLife).coerceIn(0f, 1f)
            reusablePath.reset()
            reusablePath.moveTo(flash.vertices[0].x, flash.vertices[0].y)
            for (i in 1 until flash.vertices.size) {
                reusablePath.lineTo(flash.vertices[i].x, flash.vertices[i].y)
            }
            reusablePath.close()

            fillPaint.color = withAlpha(flash.fillColor, (Color.alpha(flash.fillColor) * p).toInt())
            canvas.drawPath(reusablePath, fillPaint)

            strokePaint.color = withAlpha(flash.strokeColor, (220 * p).toInt())
            strokePaint.strokeWidth = 3f * density * p
            canvas.drawPath(reusablePath, strokePaint)
        }
    }

    private fun drawShockwaves(canvas: Canvas) {
        for (s in engine.shockwaves) {
            val p = (s.life / s.maxLife).coerceIn(0f, 1f)
            strokePaint.color = withAlpha(s.color, (210 * p).toInt())
            strokePaint.strokeWidth = 3f * density * (p + 0.25f)
            canvas.drawCircle(s.x, s.y, s.radius, strokePaint)
        }
    }

    private fun drawZapArcs(canvas: Canvas) {
        for (z in engine.zapArcs) {
            val p = (z.life / z.maxLife).coerceIn(0f, 1f)
            val midX = (z.x1 + z.x2) * 0.5f + sin(engine.timeSec * 45f) * 10f * density
            val midY = (z.y1 + z.y2) * 0.5f + cos(engine.timeSec * 40f) * 10f * density
            reusablePath.reset()
            reusablePath.moveTo(z.x1, z.y1)
            reusablePath.lineTo(midX, midY)
            reusablePath.lineTo(z.x2, z.y2)

            strokePaint.color = withAlpha(z.color, (255 * p).toInt())
            strokePaint.strokeWidth = 3.2f * density
            canvas.drawPath(reusablePath, strokePaint)
        }
    }

    private fun traceRoundedDiamond(path: Path, r: Float, cornerRatio: Float = 0.30f) {
        val ext = r * 1.06f
        val xs = floatArrayOf(0f, ext, 0f, -ext)
        val ys = floatArrayOf(-ext, 0f, ext, 0f)
        path.reset()
        for (i in 0 until 4) {
            val prev = (i + 3) % 4
            val next = (i + 1) % 4
            val p1x = xs[i] + (xs[prev] - xs[i]) * cornerRatio
            val p1y = ys[i] + (ys[prev] - ys[i]) * cornerRatio
            val p2x = xs[i] + (xs[next] - xs[i]) * cornerRatio
            val p2y = ys[i] + (ys[next] - ys[i]) * cornerRatio
            if (i == 0) path.moveTo(p1x, p1y) else path.lineTo(p1x, p1y)
            path.quadTo(xs[i], ys[i], p2x, p2y)
        }
        path.close()
    }

    private fun drawTactileNode(
        canvas: Canvas,
        x: Float,
        y: Float,
        r: Float,
        type: NodeType,
        rotationDeg: Float,
        alpha: Int,
        pulsePhase: Float,
        isTelegraph: Boolean,
        isPulseActive: Boolean,
        nearMissGlow: Float = 0f
    ) {
        val t = engine.timeSec
        val af = alpha / 255f

        // Delicate soft drop shadow underneath
        val shadowR = r * 1.25f
        fillPaint.shader = RadialGradient(
            x,
            y + r * 0.42f,
            shadowR,
            intArrayOf(Color.argb((122 * af).toInt(), 6, 8, 12), Color.argb((40 * af).toInt(), 6, 8, 12), Color.TRANSPARENT),
            floatArrayOf(0f, 0.65f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawCircle(x, y + r * 0.42f, shadowR, fillPaint)
        fillPaint.shader = null

        if (type == NodeType.RED_HAZARD) {
            // Calm understated crimson ring when far away
            val ringBreath = 1.15f + 0.08f * sin(t * 3.0f + pulsePhase)
            if (isTelegraph || isPulseActive) {
                val ringR = if (isTelegraph) r * 1.38f else r * 1.48f
                strokePaint.color = if (isTelegraph) {
                    withAlpha(goldColor, ((115 + 75 * sin(t * 20f)) * af).toInt().coerceIn(50, 235))
                } else {
                    withAlpha(hazardColor, (150 * af).toInt())
                }
                strokePaint.strokeWidth = 1.6f * density
                canvas.drawCircle(x, y, ringR, strokePaint)
            } else {
                strokePaint.color = withAlpha(hazardColor, (42 * af).toInt())
                strokePaint.strokeWidth = 1.0f * density
                canvas.drawCircle(x, y, r * ringBreath, strokePaint)
            }

            // Razor-close crimson proximity telegraph warning ring
            if (nearMissGlow > 0.02f) {
                val warnR = r + (15f + (1f - nearMissGlow) * 6f) * density
                strokePaint.color = Color.argb((224f * nearMissGlow * af).toInt().coerceIn(0, 255), 239, 68, 92)
                strokePaint.strokeWidth = 1.5f * density
                canvas.drawCircle(x, y, warnR, strokePaint)

                strokePaint.color = Color.argb((82f * nearMissGlow * af).toInt().coerceIn(0, 255), 255, 145, 160)
                strokePaint.strokeWidth = 0.8f * density
                canvas.drawCircle(x, y, r + 45f * density, strokePaint)
            }
        } else {
            val haloColor = when (type) {
                NodeType.CYAN -> Color.argb((42 * af).toInt(), 60, 226, 216)
                NodeType.MAGENTA_PULSE -> Color.argb((42 * af).toInt(), 185, 152, 247)
                else -> Color.argb((42 * af).toInt(), 245, 173, 92)
            }
            fillPaint.shader = RadialGradient(
                x, y, r * 1.75f,
                haloColor,
                Color.TRANSPARENT,
                Shader.TileMode.CLAMP
            )
            canvas.drawCircle(x, y, r * 1.75f, fillPaint)
            fillPaint.shader = null
        }

        canvas.save()
        canvas.translate(x, y)
        canvas.rotate(rotationDeg)

        when (type) {
            NodeType.RED_HAZARD -> {
                val outerR = r * 1.10f
                val innerR = r * 0.56f
                reusablePath.reset()
                for (i in 0 until 16) {
                    val rad = if (i % 2 == 0) outerR else innerR
                    val a = PI * i / 8.0 - PI / 2.0
                    val px = (cos(a) * rad).toFloat()
                    val py = (sin(a) * rad).toFloat()
                    if (i == 0) reusablePath.moveTo(px, py) else reusablePath.lineTo(px, py)
                }
                reusablePath.close()

                fillPaint.shader = RadialGradient(
                    -r * 0.25f, -r * 0.28f, outerR,
                    intArrayOf(
                        Color.argb((235 * af).toInt(), 128, 46, 62),
                        Color.argb((240 * af).toInt(), 54, 22, 32),
                        Color.argb((245 * af).toInt(), 26, 12, 18)
                    ),
                    floatArrayOf(0f, 0.55f, 1f),
                    Shader.TileMode.CLAMP
                )
                canvas.drawPath(reusablePath, fillPaint)
                fillPaint.shader = null

                strokePaint.color = if (isTelegraph) {
                    withAlpha(goldColor, (215 * af).toInt())
                } else {
                    Color.argb((148 * af).toInt(), 220, 71, 90)
                }
                strokePaint.strokeWidth = 1.2f * density
                canvas.drawPath(reusablePath, strokePaint)

                // Tight crimson core glow
                fillPaint.shader = RadialGradient(
                    -r * 0.08f, -r * 0.08f, r * 0.34f,
                    intArrayOf(
                        if (isTelegraph) withAlpha(goldColor, (240 * af).toInt()) else Color.argb((230 * af).toInt(), 255, 123, 142),
                        if (isTelegraph) withAlpha(amberColor, (160 * af).toInt()) else Color.argb((210 * af).toInt(), 190, 42, 64),
                        Color.TRANSPARENT
                    ),
                    floatArrayOf(0f, 0.6f, 1f),
                    Shader.TileMode.CLAMP
                )
                canvas.drawCircle(0f, 0f, r * 0.34f, fillPaint)
                fillPaint.shader = null
            }
            NodeType.MAGENTA_PULSE -> {
                fillPaint.shader = RadialGradient(
                    -r * 0.32f, -r * 0.36f, r,
                    intArrayOf(
                        Color.argb((108 * af).toInt(), 246, 240, 255),
                        Color.argb((58 * af).toInt(), 185, 152, 247),
                        Color.argb((88 * af).toInt(), 72, 58, 112),
                        Color.argb((128 * af).toInt(), 34, 28, 56)
                    ),
                    floatArrayOf(0f, 0.42f, 0.84f, 1f),
                    Shader.TileMode.CLAMP
                )
                canvas.drawCircle(0f, 0f, r, fillPaint)
                fillPaint.shader = null

                val coreR = r * 0.60f * (0.92f + 0.08f * sin(t * 4.2f + pulsePhase))
                fillPaint.shader = RadialGradient(
                    0f, 0f, coreR,
                    intArrayOf(
                        Color.argb((245 * af).toInt(), 245, 238, 255),
                        Color.argb((198 * af).toInt(), 188, 155, 250),
                        Color.TRANSPARENT
                    ),
                    floatArrayOf(0f, 0.45f, 1f),
                    Shader.TileMode.CLAMP
                )
                canvas.drawCircle(0f, 0f, coreR, fillPaint)
                fillPaint.shader = null

                strokePaint.color = Color.argb((122 * af).toInt(), 232, 222, 255)
                strokePaint.strokeWidth = 1.1f * density
                canvas.drawCircle(0f, 0f, r - 0.5f * density, strokePaint)

                fillPaint.color = Color.argb((115 * af).toInt(), 255, 255, 255)
                canvas.drawCircle(-r * 0.30f, -r * 0.34f, r * 0.16f, fillPaint)
            }
            else -> {
                val isAmber = type == NodeType.GOLD
                traceRoundedDiamond(reusablePath, r, 0.30f)

                fillPaint.shader = RadialGradient(
                    -r * 0.30f, -r * 0.34f, r * 1.12f,
                    if (isAmber) {
                        intArrayOf(
                            Color.argb((112 * af).toInt(), 255, 244, 222),
                            Color.argb((62 * af).toInt(), 245, 173, 92),
                            Color.argb((92 * af).toInt(), 116, 74, 38),
                            Color.argb((132 * af).toInt(), 54, 34, 18)
                        )
                    } else {
                        intArrayOf(
                            Color.argb((108 * af).toInt(), 232, 254, 252),
                            Color.argb((58 * af).toInt(), 60, 226, 216),
                            Color.argb((92 * af).toInt(), 26, 86, 94),
                            Color.argb((132 * af).toInt(), 14, 42, 50)
                        )
                    },
                    floatArrayOf(0f, 0.44f, 0.84f, 1f),
                    Shader.TileMode.CLAMP
                )
                canvas.drawPath(reusablePath, fillPaint)
                fillPaint.shader = null

                fillPaint.shader = RadialGradient(
                    0f, 0f, r * 0.56f,
                    if (isAmber) {
                        intArrayOf(
                            Color.argb((245 * af).toInt(), 255, 246, 224),
                            Color.argb((205 * af).toInt(), 245, 178, 92),
                            Color.TRANSPARENT
                        )
                    } else {
                        intArrayOf(
                            Color.argb((245 * af).toInt(), 234, 255, 253),
                            Color.argb((205 * af).toInt(), 60, 226, 216),
                            Color.TRANSPARENT
                        )
                    },
                    floatArrayOf(0f, 0.42f, 1f),
                    Shader.TileMode.CLAMP
                )
                canvas.drawCircle(0f, 0f, r * 0.56f, fillPaint)
                fillPaint.shader = null

                strokePaint.color = if (isAmber) {
                    Color.argb((132 * af).toInt(), 255, 224, 178)
                } else {
                    Color.argb((122 * af).toInt(), 186, 250, 246)
                }
                strokePaint.strokeWidth = 1.05f * density
                canvas.drawPath(reusablePath, strokePaint)

                fillPaint.color = Color.argb((112 * af).toInt(), 255, 255, 255)
                canvas.drawCircle(-r * 0.24f, -r * 0.26f, r * 0.14f, fillPaint)
            }
        }
        canvas.restore()
    }

    private fun drawNodes(canvas: Canvas) {
        val t = engine.timeSec
        for (node in engine.nodes) {
            val isTelegraph = node.type == NodeType.RED_HAZARD && node.telegraphTimer > 0f
            val isPulseActive = node.type == NodeType.RED_HAZARD && node.pulseActiveTimer > 0f
            val pulseScale = if (isPulseActive) 1.25f else 1f
            val pulse = (1f + 0.045f * sin(t * 3.2f + node.phase)) * pulseScale
            val r = node.radius * pulse
            val alpha = if (node.spawnGraceTimer > 0f) 132 else 255
            // Polarity Wave contrasting outer halo ring
            if (node.type != NodeType.RED_HAZARD && !node.isPhaseNode && node.outerRingAlpha > 0.02f) {
                val ringColor = when (node.outerRing) {
                    OuterRingColor.AMBER -> Color.rgb(245, 173, 92)
                    OuterRingColor.TEAL -> Color.rgb(60, 226, 216)
                    OuterRingColor.CORAL -> Color.rgb(242, 123, 114)
                }
                val ra = (alpha * node.outerRingAlpha).toInt().coerceIn(0, 255)
                strokePaint.color = withAlpha(ringColor, (ra * 0.24f).toInt())
                strokePaint.strokeWidth = 6.5f * density
                canvas.drawCircle(node.pos.x, node.pos.y, r * 1.44f, strokePaint)
                strokePaint.color = withAlpha(ringColor, (ra * 0.92f).toInt())
                strokePaint.strokeWidth = 2.1f * density
                canvas.drawCircle(node.pos.x, node.pos.y, r * 1.44f, strokePaint)
            }

            if (node.isPhaseNode && node.type != NodeType.RED_HAZARD) {
                val armed = node.phaseArmed
                val isFlipTelegraph = node.phaseTimer <= LoopEngine.PHASE_TELEGRAPH_SEC
                val teleProg = if (isFlipTelegraph) {
                    (1f - (node.phaseTimer / LoopEngine.PHASE_TELEGRAPH_SEC).coerceIn(0f, 1f))
                } else 0f
                val ringR = when {
                    isFlipTelegraph -> r * (1.72f - teleProg * 0.62f)
                    armed -> r * (1.36f + 0.1f * sin(t * 9.5f + node.phase))
                    else -> r * 1.46f
                }
                strokePaint.color = when {
                    isFlipTelegraph && armed -> Color.argb(215, 94, 194, 198)
                    isFlipTelegraph -> Color.argb(215, 239, 68, 92)
                    armed -> Color.argb(185, 239, 68, 92)
                    else -> Color.argb(72, 94, 194, 198)
                }
                strokePaint.strokeWidth = (if (armed || isFlipTelegraph) 1.85f else 1.1f) * density
                canvas.drawCircle(node.pos.x, node.pos.y, ringR, strokePaint)

                fillPaint.color = if (armed) Color.argb(145, 220, 71, 90) else Color.argb(88, 94, 194, 198)
                canvas.drawCircle(node.pos.x, node.pos.y, r * 1.04f, fillPaint)
                strokePaint.color = if (armed) Color.argb(190, 255, 152, 166) else Color.argb(140, 165, 224, 228)
                strokePaint.strokeWidth = 1.25f * density
                canvas.drawCircle(node.pos.x, node.pos.y, r * 1.04f, strokePaint)
                fillPaint.color = if (armed) Color.rgb(255, 143, 160) else Color.rgb(169, 230, 232)
                canvas.drawCircle(node.pos.x, node.pos.y, if (armed) r * 0.4f else r * 0.24f, fillPaint)
            } else {
                drawTactileNode(
                    canvas,
                    node.pos.x,
                    node.pos.y,
                    r,
                    node.type,
                    node.rotation,
                    alpha,
                    node.phase,
                    isTelegraph,
                    isPulseActive,
                    node.nearMissGlow
                )
            }
        }

        // Captured nodes pulled smoothly inward toward centroid before shattering
        for (imp in engine.implosions) {
            val prog = 1f - (imp.life / imp.maxLife).coerceIn(0f, 1f)
            val eased = prog * prog * (3f - 2f * prog)
            val ix = imp.startX + (imp.targetX - imp.startX) * eased
            val iy = imp.startY + (imp.targetY - imp.startY) * eased
            val ir = max(3f * density, imp.radius * (1f - eased * 0.58f))
            val alpha = (255f * max(0.15f, 1f - eased * 0.65f)).toInt()
            drawTactileNode(canvas, ix, iy, ir, imp.type, imp.rotation + eased * 120f, alpha, 0f, false, false)
        }
    }

    private fun lerpRgb(a: Int, b: Int, t: Float): Int {
        val k = t.coerceIn(0f, 1f)
        val r = (Color.red(a) + (Color.red(b) - Color.red(a)) * k).toInt()
        val g = (Color.green(a) + (Color.green(b) - Color.green(a)) * k).toInt()
        val bl = (Color.blue(a) + (Color.blue(b) - Color.blue(a)) * k).toInt()
        return Color.rgb(r, g, bl)
    }

    private fun drawLassoTrail(canvas: Canvas, w: Float, h: Float) {
        val trail = engine.lassoPath
        val n = trail.size
        if (n < 2) return

        val momentumT = ((engine.loopStreak - 1) / 4f).coerceIn(0f, 1f)
        val warmGoldBoost = momentumT * 0.38f

        var closureBoost = 0f
        if (n >= 6) {
            val dx = trail[n - 1].x - trail[0].x
            val dy = trail[n - 1].y - trail[0].y
            val dist = kotlin.math.sqrt(dx * dx + dy * dy)
            val maxD = 140f * density
            closureBoost = ((1f - dist / maxD) * 0.45f).coerceIn(0f, 0.45f)
        }

        // Smooth quadratic Bézier segments using pearl-to-gold for CYBER_CYAN or equipped/trial trail colors
        val activeTrail = engine.getEffectiveEquippedTrail()
        val isDefaultTrail = activeTrail == TrailGlow.CYBER_CYAN
        val trailStartColor = if (isDefaultTrail) pearlColor else activeTrail.secondaryColor
        val trailEndColor = if (isDefaultTrail) goldColor else activeTrail.previewColor
        val coreStartColor = if (isDefaultTrail) Color.WHITE else lerpRgb(Color.WHITE, trailStartColor, 0.25f)
        val coreEndColor = if (isDefaultTrail) Color.rgb(252, 224, 152) else lerpRgb(Color.WHITE, trailEndColor, 0.45f)

        trailOuterPaint.shader = null
        trailMidPaint.shader = null

        for (pass in 0..2) {
            val paint = when (pass) {
                0 -> trailOuterPaint
                1 -> trailMidPaint
                else -> trailCorePaint
            }
            if (n == 2) {
                reusablePath.reset()
                reusablePath.moveTo(trail[0].x, trail[0].y)
                reusablePath.quadTo(
                    (trail[0].x + trail[1].x) * 0.5f,
                    (trail[0].y + trail[1].y) * 0.5f,
                    trail[1].x,
                    trail[1].y
                )
                val mix = (0.25f + closureBoost + warmGoldBoost).coerceIn(0f, 1f)
                paint.color = when (pass) {
                    0 -> withAlpha(lerpRgb(trailStartColor, trailEndColor, mix), (36 + (26 + 15 * momentumT) * mix).toInt().coerceIn(0, 255))
                    1 -> withAlpha(lerpRgb(trailStartColor, trailEndColor, mix), (108 + (36 + 20 * momentumT) * mix).toInt().coerceIn(0, 255))
                    else -> withAlpha(lerpRgb(coreStartColor, coreEndColor, mix), 245)
                }
                paint.strokeWidth = when (pass) {
                    0 -> (14f + 4f * mix + 3f * momentumT) * density
                    1 -> (5.4f + 1.4f * mix + 0.8f * momentumT) * density
                    else -> 2.3f * density
                }
                canvas.drawPath(reusablePath, paint)
            } else {
                for (i in 1 until n - 1) {
                    val p0x = if (i == 1) trail[0].x else (trail[i - 1].x + trail[i].x) * 0.5f
                    val p0y = if (i == 1) trail[0].y else (trail[i - 1].y + trail[i].y) * 0.5f
                    val p2x = if (i == n - 2) trail[n - 1].x else (trail[i].x + trail[i + 1].x) * 0.5f
                    val p2y = if (i == n - 2) trail[n - 1].y else (trail[i].y + trail[i + 1].y) * 0.5f
                    val t = i.toFloat() / max(1, n - 2)
                    val mix = (t * 0.92f + closureBoost + warmGoldBoost).coerceIn(0f, 1f)

                    reusablePath.reset()
                    reusablePath.moveTo(p0x, p0y)
                    reusablePath.quadTo(trail[i].x, trail[i].y, p2x, p2y)

                    paint.color = when (pass) {
                        0 -> withAlpha(lerpRgb(trailStartColor, trailEndColor, mix), (36 + (26 + 15 * momentumT) * mix).toInt().coerceIn(0, 255))
                        1 -> withAlpha(lerpRgb(trailStartColor, trailEndColor, mix), (108 + (36 + 20 * momentumT) * mix).toInt().coerceIn(0, 255))
                        else -> withAlpha(lerpRgb(coreStartColor, coreEndColor, mix), 245)
                    }
                    paint.strokeWidth = when (pass) {
                        0 -> (14f + 4f * mix + 3f * momentumT) * density
                        1 -> (5.4f + 1.4f * mix + 0.8f * momentumT) * density
                        else -> 2.3f * density
                    }
                    canvas.drawPath(reusablePath, paint)
                }
            }
        }

        if (n >= 5) {
            val start = trail[0]
            val pulse = 1f + 0.1f * sin(engine.timeSec * 5.2f)
            val anchorCol = lerpRgb(trailStartColor, trailEndColor, (closureBoost * 2.1f).coerceIn(0f, 1f))
            strokePaint.color = withAlpha(anchorCol, (140 + 115 * closureBoost).toInt().coerceIn(0, 255))
            strokePaint.strokeWidth = 1.4f * density
            canvas.drawCircle(start.x, start.y, 11f * density * pulse, strokePaint)
            fillPaint.color = withAlpha(trailStartColor, 215)
            canvas.drawCircle(start.x, start.y, 2.8f * density, fillPaint)
        }
    }

    private fun drawParticles(canvas: Canvas) {
        for (p in engine.particles) {
            val ratio = (p.life / p.maxLife).coerceIn(0f, 1f)
            if (p.isShard) {
                canvas.save()
                canvas.translate(p.x, p.y)
                canvas.rotate(p.angle)
                val sz = p.radius * (0.45f + 0.55f * ratio)
                reusablePath.reset()
                reusablePath.moveTo(-sz, -sz * p.aspect * 0.4f)
                reusablePath.lineTo(sz * 0.9f, -sz * p.aspect)
                reusablePath.lineTo(sz * 0.35f, sz * p.aspect)
                reusablePath.close()
                fillPaint.color = withAlpha(p.color, (200 * ratio).toInt())
                canvas.drawPath(reusablePath, fillPaint)
                strokePaint.color = Color.argb((140 * ratio).toInt(), 255, 255, 255)
                strokePaint.strokeWidth = 0.65f * density
                canvas.drawPath(reusablePath, strokePaint)
                canvas.restore()
            } else {
                fillPaint.color = withAlpha(p.color, (220 * ratio).toInt())
                canvas.drawCircle(p.x, p.y, p.radius * (0.35f + 0.65f * ratio), fillPaint)
            }
        }
    }

    private fun drawCallouts(canvas: Canvas) {
        textPaint.textAlign = Paint.Align.CENTER
        for (c in engine.callouts) {
            val alpha = ((c.life / c.maxLife) * 235f).toInt().coerceIn(0, 255)
            textPaint.textSize = 13f * density * c.scale
            textPaint.color = withAlpha(c.color, alpha)
            canvas.drawText(c.text, c.x, c.y, textPaint)
        }
    }

    private fun drawHud(canvas: Canvas, w: Float) {
        val topY = max(18f * density, safeTopPx + 8f * density)
        val sidePad = 20f * density

        // Top-left: Minimalist off-white score + tiny gain underneath
        textPaint.textAlign = Paint.Align.LEFT
        textPaint.textSize = 26f * density
        textPaint.color = Color.rgb(241, 245, 249)
        canvas.drawText(String.format(Locale.US, "%,d", engine.score), sidePad, topY + 22f * density, textPaint)

        if (engine.lastScoreGain > 0) {
            val gainFade = (engine.lastScoreGainTimer / 0.8f).coerceIn(0.32f, 1f)
            textPaint.textSize = 11f * density
            textPaint.color = withAlpha(goldColor, (255 * gainFade).toInt())
            canvas.drawText(
                String.format(Locale.US, "+%,d", engine.lastScoreGain),
                sidePad,
                topY + 37f * density,
                textPaint
            )
        }

        // Top-center: Sleek thin 'WAVE 01' progress line + frosted-glass rule pill banner
        val cx = w * 0.5f
        val waveLabel = String.format(Locale.US, "WAVE %02d", engine.waveNumber)
        textPaint.textAlign = Paint.Align.CENTER
        textPaint.textSize = 10f * density
        textPaint.letterSpacing = 0.16f
        textPaint.color = Color.argb(205, 203, 213, 225)
        canvas.drawText(waveLabel, cx, topY + 14f * density, textPaint)
        textPaint.letterSpacing = 0f

        val barW = min(w * 0.25f, 96f * density)
        val barH = 2f * density
        val barTop = topY + 21f * density
        reusableRect.set(cx - barW * 0.5f, barTop, cx + barW * 0.5f, barTop + barH)
        fillPaint.color = Color.argb(32, 255, 255, 255)
        canvas.drawRoundRect(reusableRect, barH * 0.5f, barH * 0.5f, fillPaint)

        val waveProg = ((LoopEngine.WAVE_DURATION_SEC - engine.waveTimeRemaining) / LoopEngine.WAVE_DURATION_SEC).coerceIn(0.04f, 1f)
        reusableRect.right = reusableRect.left + barW * waveProg
        val barStartCol = when (engine.currentWave) {
            TempoWave.POLARITY -> Color.rgb(165, 180, 252)
            TempoWave.PULSE -> Color.rgb(94, 194, 198)
            TempoWave.FLOW -> pearlColor
        }
        val barEndCol = when (engine.currentWave) {
            TempoWave.PULSE -> Color.rgb(242, 123, 114)
            else -> goldColor
        }
        fillPaint.shader = LinearGradient(
            reusableRect.left, barTop, reusableRect.right, barTop,
            barStartCol, barEndCol, Shader.TileMode.CLAMP
        )
        canvas.drawRoundRect(reusableRect, barH * 0.5f, barH * 0.5f, fillPaint)
        fillPaint.shader = null

        // Frosted-glass rule pill banner beneath the wave bar
        val bannerText = when (engine.currentWave) {
            TempoWave.FLOW -> "FLOW WAVE • ENCIRCLE & CHAIN"
            TempoWave.POLARITY -> "POLARITY WAVE • MATCH OUTER RING"
            TempoWave.PULSE -> "PULSE WAVE • LOOP ON DORMANT"
        }
        textPaint.textSize = 8.6f * density
        textPaint.letterSpacing = 0.12f
        val pillW = min(w - 110f * density, textPaint.measureText(bannerText) + 22f * density)
        val pillH = 20f * density
        val pillTop = barTop + 8f * density
        reusableRect.set(cx - pillW * 0.5f, pillTop, cx + pillW * 0.5f, pillTop + pillH)
        fillPaint.color = Color.argb(16, 255, 255, 255)
        canvas.drawRoundRect(reusableRect, pillH * 0.5f, pillH * 0.5f, fillPaint)
        strokePaint.color = Color.argb(38, 255, 255, 255)
        strokePaint.strokeWidth = 0.9f * density
        canvas.drawRoundRect(reusableRect, pillH * 0.5f, pillH * 0.5f, strokePaint)
        textPaint.color = Color.rgb(226, 232, 240)
        canvas.drawText(bannerText, cx, pillTop + 13.2f * density, textPaint)
        textPaint.letterSpacing = 0f

        // Top-right: Single minimalist translucent circular pause button ('||')
        engine.muteButtonRect.setEmpty()
        engine.shopButtonRect.setEmpty()
        if (engine.state == EngineState.PLAYING) {
            val btnSize = 36f * density
            val pLeft = w - sidePad - btnSize
            engine.pauseButtonRect.set(pLeft, topY + 2f * density, pLeft + btnSize, topY + 2f * density + btnSize)
            val pcx = engine.pauseButtonRect.centerX()
            val pcy = engine.pauseButtonRect.centerY()
            fillPaint.color = Color.argb(20, 255, 255, 255)
            canvas.drawCircle(pcx, pcy, btnSize * 0.5f, fillPaint)
            strokePaint.color = Color.argb(42, 255, 255, 255)
            strokePaint.strokeWidth = 1f * density
            canvas.drawCircle(pcx, pcy, btnSize * 0.5f, strokePaint)

            val barHalfH = 5.5f * density
            val barOffsetX = 3.2f * density
            strokePaint.color = Color.rgb(241, 245, 249)
            strokePaint.strokeWidth = 2f * density
            canvas.drawLine(pcx - barOffsetX, pcy - barHalfH, pcx - barOffsetX, pcy + barHalfH, strokePaint)
            canvas.drawLine(pcx + barOffsetX, pcy - barHalfH, pcx + barOffsetX, pcy + barHalfH, strokePaint)
        } else {
            engine.pauseButtonRect.setEmpty()
        }
    }

    private fun drawHudChip(canvas: Canvas, rect: RectF, label: String, textColor: Int) {
        val pillRadius = rect.height() * 0.5f
        fillPaint.color = Color.argb(205, 17, 22, 37)
        canvas.drawRoundRect(rect, pillRadius, pillRadius, fillPaint)
        strokePaint.color = withAlpha(textColor, 165)
        strokePaint.strokeWidth = 1.1f * density
        canvas.drawRoundRect(rect, pillRadius, pillRadius, strokePaint)

        monoPaint.textAlign = Paint.Align.CENTER
        monoPaint.textSize = 9.5f * density
        monoPaint.color = textColor
        canvas.drawText(label, rect.centerX(), rect.centerY() + 3.4f * density, monoPaint)
    }

    private fun drawAdBreakWarningPill(canvas: Canvas, w: Float) {
        val slide = engine.adWarningSlideProgress.coerceIn(0f, 1f)
        val ease = 1f - (1f - slide) * (1f - slide)
        val pillH = 34f * density
        val targetTop = 70f * density
        val pillTop = -44f * density + (targetTop + 44f * density) * ease
        val pillW = min(w - 16f * density, 360f * density)
        val left = (w - pillW) * 0.5f
        val pillRect = RectF(left, pillTop, left + pillW, pillTop + pillH)
        val radius = pillH * 0.5f

        fillPaint.color = Color.argb(226, 13, 19, 34)
        canvas.drawRoundRect(pillRect, radius, radius, fillPaint)
        strokePaint.color = withAlpha(cyanColor, 185)
        strokePaint.strokeWidth = 1.2f * density
        canvas.drawRoundRect(pillRect, radius, radius, strokePaint)

        // Watch Now (+50 Coins) pill button anchored right
        val btnLabel = "Watch Now (+50 Coins)"
        monoPaint.textSize = 7.8f * density
        val maxBtnW = pillW * 0.43f
        val measuredBtnW = monoPaint.measureText(btnLabel) + 14f * density
        if (measuredBtnW > maxBtnW) {
            monoPaint.textSize = max(6.4f * density, 7.8f * density * ((maxBtnW - 10f * density) / max(1f, monoPaint.measureText(btnLabel))))
        }
        val btnW = min(maxBtnW, monoPaint.measureText(btnLabel) + 14f * density)
        val btnH = 24f * density
        val btnRight = pillRect.right - 6f * density
        val btnTop = pillRect.centerY() - btnH * 0.5f
        val btnRect = RectF(btnRight - btnW, btnTop, btnRight, btnTop + btnH)
        engine.adWatchNowRect.set(btnRect.left - 3f * density, btnRect.top - 4f * density, btnRect.right + 3f * density, btnRect.bottom + 4f * density)

        fillPaint.color = goldColor
        canvas.drawRoundRect(btnRect, btnH * 0.5f, btnH * 0.5f, fillPaint)
        monoPaint.textAlign = Paint.Align.CENTER
        monoPaint.color = bgColor
        canvas.drawText(btnLabel, btnRect.centerX(), btnRect.centerY() + 2.7f * density, monoPaint)

        // Pulsing status dot + live countdown copy on left
        val dotPulse = 0.65f + 0.35f * sin(engine.timeSec * 7f)
        val dotX = pillRect.left + 13f * density
        val dotY = pillRect.centerY()
        fillPaint.color = withAlpha(goldColor, (240 * dotPulse).toInt())
        canvas.drawCircle(dotX, dotY, 3.2f * density, fillPaint)

        val secs = ceil(engine.adWarningRemainingSec.toDouble()).toInt().coerceIn(1, 30)
        val msg = "Ad break in ${secs}s — Finish your loop!"
        val textLeft = pillRect.left + 21f * density
        val maxMsgW = (btnRect.left - 8f * density - textLeft).coerceAtLeast(60f * density)
        monoPaint.textAlign = Paint.Align.LEFT
        monoPaint.color = Color.WHITE
        var msgSz = 8.4f * density
        monoPaint.textSize = msgSz
        val msgW = monoPaint.measureText(msg)
        if (msgW > maxMsgW) {
            msgSz = max(6.4f * density, msgSz * (maxMsgW / msgW))
            monoPaint.textSize = msgSz
        }
        canvas.drawText(msg, textLeft, pillRect.centerY() + 2.9f * density, monoPaint)
    }

    private fun drawScheduledAdCountdownModal(canvas: Canvas, w: Float, h: Float) {
        fillPaint.color = Color.argb(228, 9, 12, 20)
        canvas.drawRect(0f, 0f, w, h, fillPaint)

        val cx = w * 0.5f
        val cy = h * 0.5f
        val cardW = min(w - 32f * density, 304f * density)
        val cardH = 158f * density
        reusableRect.set(cx - cardW * 0.5f, cy - cardH * 0.5f, cx + cardW * 0.5f, cy + cardH * 0.5f)

        fillPaint.color = Color.argb(248, 15, 22, 38)
        canvas.drawRoundRect(reusableRect, 18f * density, 18f * density, fillPaint)
        strokePaint.color = withAlpha(cyanColor, 185)
        strokePaint.strokeWidth = 1.6f * density
        canvas.drawRoundRect(reusableRect, 18f * density, 18f * density, strokePaint)

        val badgeR = 24f * density
        val badgeCy = reusableRect.top + 48f * density
        fillPaint.color = Color.argb(225, 20, 31, 56)
        canvas.drawCircle(cx, badgeCy, badgeR, fillPaint)
        strokePaint.color = goldColor
        strokePaint.strokeWidth = 2.2f * density
        canvas.drawCircle(cx, badgeCy, badgeR, strokePaint)

        val digit = if (engine.adBreakPhase == AdBreakPhase.AD_SHOWING) {
            1
        } else {
            ceil(engine.adPreCountdownSec.toDouble()).toInt().coerceIn(1, 3)
        }
        textPaint.textAlign = Paint.Align.CENTER
        textPaint.textSize = 22f * density
        textPaint.color = goldColor
        canvas.drawText(digit.toString(), cx, badgeCy + 7.5f * density, textPaint)

        textPaint.textAlign = Paint.Align.CENTER
        textPaint.textSize = 14.5f * density
        textPaint.color = Color.WHITE
        canvas.drawText("Commercial break in 3... 2... 1...", cx, reusableRect.top + 104f * density, textPaint)

        monoPaint.textAlign = Paint.Align.CENTER
        monoPaint.textSize = 9.5f * density
        monoPaint.color = cyanColor
        val sub = if (engine.adBreakPhase == AdBreakPhase.AD_SHOWING) {
            "OPENING AD BREAK · GAME PAUSED"
        } else {
            "STARTING IN ${digit}S · AUDIO MUTED"
        }
        canvas.drawText(sub, cx, reusableRect.top + 128f * density, monoPaint)
    }

    private fun drawRevivePromptOverlay(canvas: Canvas, w: Float, h: Float) {
        fillPaint.color = Color.argb(226, 9, 12, 20)
        canvas.drawRect(0f, 0f, w, h, fillPaint)

        val closeCall = engine.isCloseToHighScore()
        val cx = w * 0.5f
        val cardW = min(w - 28f * density, 326f * density)
        val cardH = if (closeCall) 374f * density else 348f * density
        val cardTop = (h - cardH) * 0.5f
        reusableRect.set(cx - cardW * 0.5f, cardTop, cx + cardW * 0.5f, cardTop + cardH)

        if (closeCall) {
            val auraAlpha = (48 + 34 * sin(engine.timeSec * 6f)).toInt().coerceIn(24, 96)
            val auraRect = RectF(
                reusableRect.left - 4f * density,
                reusableRect.top - 4f * density,
                reusableRect.right + 4f * density,
                reusableRect.bottom + 4f * density
            )
            strokePaint.color = withAlpha(goldColor, auraAlpha)
            strokePaint.strokeWidth = 6f * density
            canvas.drawRoundRect(auraRect, 24f * density, 24f * density, strokePaint)
        }

        fillPaint.color = Color.rgb(15, 21, 36)
        canvas.drawRoundRect(reusableRect, 20f * density, 20f * density, fillPaint)
        strokePaint.color = if (closeCall) withAlpha(goldColor, 235) else withAlpha(cyanColor, 185)
        strokePaint.strokeWidth = if (closeCall) 2.2f * density else 1.6f * density
        canvas.drawRoundRect(reusableRect, 20f * density, 20f * density, strokePaint)

        var contentY = cardTop + 26f * density
        if (closeCall) {
            val pillW = min(cardW - 36f * density, 224f * density)
            val pillH = 24f * density
            val pillRect = RectF(cx - pillW * 0.5f, cardTop + 14f * density, cx + pillW * 0.5f, cardTop + 14f * density + pillH)
            val pulse = (180 + 75 * sin(engine.timeSec * 7f)).toInt().coerceIn(130, 255)
            fillPaint.color = withAlpha(goldColor, 38)
            canvas.drawRoundRect(pillRect, pillH * 0.5f, pillH * 0.5f, fillPaint)
            strokePaint.color = withAlpha(goldColor, pulse)
            strokePaint.strokeWidth = 1.2f * density
            canvas.drawRoundRect(pillRect, pillH * 0.5f, pillH * 0.5f, strokePaint)

            monoPaint.textAlign = Paint.Align.CENTER
            monoPaint.textSize = 10f * density
            monoPaint.color = goldColor
            canvas.drawText("SO CLOSE TO NEW BEST!", cx, pillRect.centerY() + 3.5f * density, monoPaint)
            contentY = pillRect.bottom + 24f * density
        } else {
            contentY += 8f * density
        }

        // Minimalist title & score context
        textPaint.textAlign = Paint.Align.CENTER
        textPaint.textSize = 21f * density
        textPaint.color = if (closeCall) goldColor else Color.WHITE
        canvas.drawText(if (closeCall) "CLOSE-CALL REVIVE" else "SECOND CHANCE", cx, contentY, textPaint)

        monoPaint.textAlign = Paint.Align.CENTER
        monoPaint.textSize = 10.5f * density
        monoPaint.color = Color.rgb(148, 163, 184)
        val scoreLine = if (closeCall) {
            "SCORE ${engine.score} · BEST ${engine.runStartHighScore} · WAVE ${engine.waveNumber}"
        } else {
            "WAVE ${engine.waveNumber} · SCORE ${engine.score} · ${engine.runCoins} C AT RISK"
        }
        canvas.drawText(scoreLine, cx, contentY + 18f * density, monoPaint)

        // Smooth 3-second circular countdown ring
        val countdownRatio = (engine.reviveCountdownSec / LoopEngine.REVIVE_COUNTDOWN_SEC).coerceIn(0f, 1f)
        val secondsLeft = kotlin.math.ceil(engine.reviveCountdownSec.toDouble()).toInt().coerceIn(0, 3)
        val ringR = 32f * density
        val ringCx = cx
        val ringCy = contentY + 68f * density

        fillPaint.color = Color.argb(180, 9, 12, 20)
        canvas.drawCircle(ringCx, ringCy, ringR + 4f * density, fillPaint)

        strokePaint.color = Color.argb(65, 148, 163, 184)
        strokePaint.strokeWidth = 4.5f * density
        canvas.drawCircle(ringCx, ringCy, ringR, strokePaint)

        reusableRect.set(ringCx - ringR, ringCy - ringR, ringCx + ringR, ringCy + ringR)
        strokePaint.color = if (closeCall) goldColor else cyanColor
        strokePaint.strokeWidth = 4.8f * density
        canvas.drawArc(reusableRect, -90f, 360f * countdownRatio, false, strokePaint)

        monoPaint.textAlign = Paint.Align.CENTER
        monoPaint.textSize = 20f * density
        monoPaint.color = Color.WHITE
        canvas.drawText("${secondsLeft}s", ringCx, ringCy + 7f * density, monoPaint)

        val btnW = cardW - 28f * density
        val btnH = 50f * density
        val btnTop = ringCy + ringR + 24f * density
        val showReviveBtn = engine.isReviveReady() || engine.isWaitingForReviveAd

        if (showReviveBtn) {
            engine.reviveWatchAdRect.set(cx - btnW * 0.5f, btnTop, cx + btnW * 0.5f, btnTop + btnH)

            val ctaColor = if (closeCall) goldColor else cyanColor
            val pulseGlow = (75 + 55 * sin(engine.timeSec * 6f)).toInt().coerceIn(30, 140)
            reusableRect.set(
                engine.reviveWatchAdRect.left - 3f * density,
                engine.reviveWatchAdRect.top - 3f * density,
                engine.reviveWatchAdRect.right + 3f * density,
                engine.reviveWatchAdRect.bottom + 3f * density
            )
            fillPaint.color = withAlpha(ctaColor, pulseGlow)
            canvas.drawRoundRect(reusableRect, 15f * density, 15f * density, fillPaint)

            fillPaint.color = ctaColor
            canvas.drawRoundRect(engine.reviveWatchAdRect, 13f * density, 13f * density, fillPaint)

            textPaint.textAlign = Paint.Align.CENTER
            textPaint.textSize = 13.5f * density
            textPaint.color = bgColor
            val reviveLabel = if (engine.isWaitingForReviveAd) "LOADING REVIVE..." else "▶ REVIVE (WATCH AD)"
            canvas.drawText(
                reviveLabel,
                engine.reviveWatchAdRect.centerX(),
                engine.reviveWatchAdRect.centerY() + 4.8f * density,
                textPaint
            )
        } else {
            engine.reviveWatchAdRect.setEmpty()
        }

        // Minimalist SKIP button underneath
        val skipW = min(btnW * 0.52f, 154f * density)
        val skipH = 36f * density
        val skipTop = if (showReviveBtn) engine.reviveWatchAdRect.bottom + 12f * density else btnTop + 12f * density
        engine.reviveEndRunRect.set(cx - skipW * 0.5f, skipTop, cx + skipW * 0.5f, skipTop + skipH)
        fillPaint.color = Color.argb(180, 22, 30, 48)
        canvas.drawRoundRect(engine.reviveEndRunRect, 10f * density, 10f * density, fillPaint)
        strokePaint.color = Color.argb(115, 148, 163, 184)
        strokePaint.strokeWidth = 1.1f * density
        canvas.drawRoundRect(engine.reviveEndRunRect, 10f * density, 10f * density, strokePaint)

        monoPaint.textAlign = Paint.Align.CENTER
        monoPaint.textSize = 10.5f * density
        monoPaint.color = Color.rgb(203, 213, 225)
        canvas.drawText("SKIP", engine.reviveEndRunRect.centerX(), engine.reviveEndRunRect.centerY() + 3.6f * density, monoPaint)
    }

    private fun drawGameOverOverlay(canvas: Canvas, w: Float, h: Float) {
        fillPaint.color = Color.argb(224, 9, 12, 20)
        canvas.drawRect(0f, 0f, w, h, fillPaint)

        val cx = w * 0.5f
        val rewardReady = engine.isRewardedReady()
        val reviveReady = engine.isReviveReady()
        var y = max(h * 0.11f, 64f * density)

        textPaint.textAlign = Paint.Align.CENTER
        textPaint.textSize = 20f * density
        textPaint.color = hazardColor
        canvas.drawText(engine.gameOverReason, cx, y + 14f * density, textPaint)

        monoPaint.textAlign = Paint.Align.CENTER
        monoPaint.textSize = 40f * density
        monoPaint.color = Color.WHITE
        canvas.drawText(engine.score.toString(), cx, y + 52f * density, monoPaint)

        monoPaint.textSize = 11.5f * density
        monoPaint.color = goldColor
        canvas.drawText(
            "BEST ${engine.highScore} · +${engine.runCoins} COINS · RUN #${engine.runCount}",
            cx,
            y + 70f * density,
            monoPaint
        )

        val btnW = min(w * 0.88f, 326f * density)
        val btnH = 42f * density
        val gap = 8f * density
        y += 84f * density

        val canDoubleCoins = !engine.coinsDoubledThisRun && engine.runCoins > 0 && rewardReady
        if (canDoubleCoins) {
            val rowGap = 10f * density
            val halfBtnW = (btnW - rowGap) * 0.5f
            engine.playAgainRect.set(cx - btnW * 0.5f, y, cx - btnW * 0.5f + halfBtnW, y + btnH)
            drawPillButton(canvas, engine.playAgainRect, "PLAY AGAIN", cyanColor, cyanColor, bgColor, 12.5f)

            engine.doubleCoinsAdRect.set(engine.playAgainRect.right + rowGap, y, cx + btnW * 0.5f, y + btnH)
            val coinLabel = "2× COINS (+${engine.runCoins})"
            val coinLabelSize = if (coinLabel.length > 13) 10.8f else 12f
            drawPillButton(
                canvas = canvas,
                rect = engine.doubleCoinsAdRect,
                label = coinLabel,
                fillColor = goldColor,
                strokeColor = goldColor,
                textColor = bgColor,
                textSizeSp = coinLabelSize
            )
        } else {
            engine.playAgainRect.set(cx - btnW * 0.5f, y, cx + btnW * 0.5f, y + btnH)
            drawPillButton(canvas, engine.playAgainRect, "PLAY AGAIN", cyanColor, cyanColor, bgColor, 13.5f)
            engine.doubleCoinsAdRect.setEmpty()
        }
        y += btnH + gap

        // Opt-In First-Death Revive (hidden whenever Revive ad is not loaded)
        if (!engine.reviveUsedThisRun && reviveReady) {
            engine.reviveAdRect.set(cx - btnW * 0.5f, y, cx + btnW * 0.5f, y + btnH)
            drawActionButton(
                canvas,
                engine.reviveAdRect,
                "FIRST-DEATH REVIVE (AD)",
                goldColor,
                bgColor,
                enabled = true
            )
            y += btnH + gap
        } else {
            engine.reviveAdRect.setEmpty()
        }

        // Opt-In Mythic Upgrade (hidden whenever Rewarded ad is not loaded)
        if (!engine.mythicArmedForNextRun && rewardReady) {
            engine.mythicUpgradeGameOverRect.set(cx - btnW * 0.5f, y, cx + btnW * 0.5f, y + 38f * density)
            drawOutlineButton(
                canvas,
                engine.mythicUpgradeGameOverRect,
                "MYTHIC BOOST 1.5X (AD)",
                magentaColor,
                enabled = true
            )
            y += 38f * density + gap
        } else {
            engine.mythicUpgradeGameOverRect.setEmpty()
        }

        // Trial Unlock Progress note & bar when finishing a 1-run trial
        val completedTrial = engine.trialRunConsumedOnGameOver
        if (completedTrial != null && !engine.isTrailUnlocked(completedTrial)) {
            val cardH = 44f * density
            reusableRect.set(cx - btnW * 0.5f, y, cx + btnW * 0.5f, y + cardH)
            fillPaint.color = Color.argb(215, 17, 22, 37)
            canvas.drawRoundRect(reusableRect, 11f * density, 11f * density, fillPaint)
            strokePaint.color = withAlpha(completedTrial.previewColor, 175)
            strokePaint.strokeWidth = 1.2f * density
            canvas.drawRoundRect(reusableRect, 11f * density, 11f * density, strokePaint)

            val remaining = max(0, completedTrial.coinCost - engine.totalCoins)
            val progress = (engine.totalCoins.toFloat() / max(1, completedTrial.coinCost).toFloat()).coerceIn(0f, 1f)
            val noteText = if (remaining > 0) {
                "Only ${formatCount(remaining)} more coins to unlock ${completedTrial.displayName}!"
            } else {
                "Enough coins to unlock ${completedTrial.displayName}!"
            }

            textPaint.textAlign = Paint.Align.CENTER
            var noteSize = 10.2f * density
            textPaint.textSize = noteSize
            val maxNoteW = btnW - 20f * density
            val noteMeasured = textPaint.measureText(noteText)
            if (noteMeasured > maxNoteW) {
                noteSize = max(8.0f * density, noteSize * (maxNoteW / noteMeasured))
                textPaint.textSize = noteSize
            }
            textPaint.color = if (remaining > 0) Color.WHITE else emeraldColor
            canvas.drawText(noteText, cx, reusableRect.top + 17f * density, textPaint)

            val barPad = 14f * density
            val barLeft = reusableRect.left + barPad
            val barRight = reusableRect.right - barPad - 58f * density
            val barTop = reusableRect.top + 26f * density
            val barH = 6.5f * density

            val trackRect = RectF(barLeft, barTop, barRight, barTop + barH)
            fillPaint.color = Color.argb(70, 148, 163, 184)
            canvas.drawRoundRect(trackRect, barH * 0.5f, barH * 0.5f, fillPaint)

            if (progress > 0.01f) {
                val fillW = max(barH, (barRight - barLeft) * progress)
                val progRect = RectF(barLeft, barTop, min(barRight, barLeft + fillW), barTop + barH)
                fillPaint.color = if (remaining > 0) completedTrial.previewColor else emeraldColor
                canvas.drawRoundRect(progRect, barH * 0.5f, barH * 0.5f, fillPaint)
            }

            monoPaint.textAlign = Paint.Align.RIGHT
            monoPaint.textSize = 8.4f * density
            monoPaint.color = goldColor
            canvas.drawText(
                "${formatCount(engine.totalCoins)}/${formatCount(completedTrial.coinCost)}",
                reusableRect.right - barPad,
                barTop + 6f * density,
                monoPaint
            )

            y += cardH + gap
        }

        // 3 Active Mini-Missions Summary Card
        val bottomRowH = 40f * density
        val maxMissionsBottom = h - 14f * density - bottomRowH - gap
        val drawnMissionsBottom = drawMiniMissionsPanel(
            canvas = canvas,
            left = cx - btnW * 0.5f,
            top = y,
            right = cx + btnW * 0.5f,
            maxBottom = maxMissionsBottom,
            engine = engine
        )
        y = drawnMissionsBottom + gap

        // Bottom row: SHOP & HOME side-by-side
        val halfW = (btnW - 10f * density) * 0.5f
        engine.gameOverShopRect.set(cx - btnW * 0.5f, y, cx - btnW * 0.5f + halfW, y + bottomRowH)
        drawOutlineButton(canvas, engine.gameOverShopRect, "SHOP & TRAILS", goldColor, enabled = true)

        engine.gameOverHomeRect.set(cx - btnW * 0.5f + halfW + 10f * density, y, cx + btnW * 0.5f, y + bottomRowH)
        drawOutlineButton(canvas, engine.gameOverHomeRect, "HOME", cyanColor, enabled = true)
    }

    private fun drawMiniMissionsPanel(
        canvas: Canvas,
        left: Float,
        top: Float,
        right: Float,
        maxBottom: Float,
        engine: LoopEngine,
        anchorToBottom: Boolean = false
    ): Float {
        val availH = maxBottom - top
        if (availH < 104f * density) {
            for (i in 0 until 3) {
                engine.missionRerollRects[i].setEmpty()
                engine.missionClaimRects[i].setEmpty()
                engine.missionDoubleClaimRects[i].setEmpty()
            }
            return top
        }

        val missions = engine.getMissionsSnapshot()
        val rewardReady = engine.isRewardedReady()
        val pad = 8f * density
        val headerH = 16f * density
        val rowGap = 4.5f * density
        val targetRowH = min(38f * density, max(31f * density, (availH - pad * 2f - headerH - rowGap * 2f) / 3f))
        val panelH = pad * 2f + headerH + targetRowH * 3f + rowGap * 2f
        val panelTop = if (anchorToBottom) max(top, maxBottom - panelH) else top

        reusableRect.set(left, panelTop, right, panelTop + panelH)
        fillPaint.color = Color.argb(214, 13, 19, 34)
        canvas.drawRoundRect(reusableRect, 12f * density, 12f * density, fillPaint)
        strokePaint.color = withAlpha(cyanColor, 110)
        strokePaint.strokeWidth = 1.1f * density
        canvas.drawRoundRect(reusableRect, 12f * density, 12f * density, strokePaint)

        val doneCount = missions.count { it.completed }
        monoPaint.textAlign = Paint.Align.LEFT
        monoPaint.textSize = 9.0f * density
        monoPaint.color = cyanColor
        canvas.drawText("ACTIVE MINI-MISSIONS", left + pad + 2f * density, panelTop + pad + 8.5f * density, monoPaint)

        monoPaint.textAlign = Paint.Align.RIGHT
        monoPaint.textSize = 8.6f * density
        monoPaint.color = if (doneCount > 0) emeraldColor else goldColor
        val statusRight = if (doneCount > 0) "$doneCount READY TO CLAIM" else "3 ACTIVE"
        canvas.drawText(statusRight, right - pad - 2f * density, panelTop + pad + 8.5f * density, monoPaint)

        var rowTop = panelTop + pad + headerH
        for (i in 0 until 3) {
            if (i >= missions.size) {
                engine.missionRerollRects[i].setEmpty()
                engine.missionClaimRects[i].setEmpty()
                engine.missionDoubleClaimRects[i].setEmpty()
                continue
            }
            val m = missions[i]
            val rowRect = RectF(left + pad, rowTop, right - pad, rowTop + targetRowH)

            fillPaint.color = if (m.completed) Color.argb(230, 15, 34, 38) else Color.argb(210, 19, 27, 48)
            canvas.drawRoundRect(rowRect, 8f * density, 8f * density, fillPaint)
            strokePaint.color = if (m.completed) withAlpha(emeraldColor, 195) else Color.argb(70, 148, 163, 184)
            strokePaint.strokeWidth = if (m.completed) 1.2f * density else 0.9f * density
            canvas.drawRoundRect(rowRect, 8f * density, 8f * density, strokePaint)

            val innerPad = 8f * density
            if (m.completed) {
                engine.missionRerollRects[i].setEmpty()

                val btnH = min(23f * density, targetRowH - 8f * density)
                val btnTop = rowRect.centerY() - btnH * 0.5f
                var rightEdge = rowRect.right - innerPad

                if (rewardReady) {
                    val dblW = 48f * density
                    engine.missionDoubleClaimRects[i].set(rightEdge - dblW, btnTop, rightEdge, btnTop + btnH)
                    fillPaint.color = goldColor
                    canvas.drawRoundRect(engine.missionDoubleClaimRects[i], 6f * density, 6f * density, fillPaint)
                    monoPaint.textAlign = Paint.Align.CENTER
                    monoPaint.textSize = 8.2f * density
                    monoPaint.color = bgColor
                    canvas.drawText(
                        "2× AD",
                        engine.missionDoubleClaimRects[i].centerX(),
                        engine.missionDoubleClaimRects[i].centerY() + 2.8f * density,
                        monoPaint
                    )
                    rightEdge = engine.missionDoubleClaimRects[i].left - 5f * density
                } else {
                    engine.missionDoubleClaimRects[i].setEmpty()
                }

                val claimW = 60f * density
                engine.missionClaimRects[i].set(rightEdge - claimW, btnTop, rightEdge, btnTop + btnH)
                fillPaint.color = withAlpha(emeraldColor, 46)
                canvas.drawRoundRect(engine.missionClaimRects[i], 6f * density, 6f * density, fillPaint)
                strokePaint.color = emeraldColor
                strokePaint.strokeWidth = 1f * density
                canvas.drawRoundRect(engine.missionClaimRects[i], 6f * density, 6f * density, strokePaint)
                monoPaint.textAlign = Paint.Align.CENTER
                monoPaint.textSize = 8.1f * density
                monoPaint.color = emeraldColor
                canvas.drawText(
                    "CLAIM +${m.rewardCoins}",
                    engine.missionClaimRects[i].centerX(),
                    engine.missionClaimRects[i].centerY() + 2.8f * density,
                    monoPaint
                )

                val textLeft = rowRect.left + innerPad
                val maxTitleW = (engine.missionClaimRects[i].left - 6f * density - textLeft).coerceAtLeast(60f * density)
                textPaint.textAlign = Paint.Align.LEFT
                textPaint.color = Color.WHITE
                var titleSz = 9.5f * density
                textPaint.textSize = titleSz
                val tw = textPaint.measureText(m.title)
                if (tw > maxTitleW) {
                    titleSz = max(7.3f * density, titleSz * (maxTitleW / tw))
                    textPaint.textSize = titleSz
                }
                canvas.drawText(m.title, textLeft, rowRect.top + targetRowH * 0.43f, textPaint)

                monoPaint.textAlign = Paint.Align.LEFT
                monoPaint.textSize = 7.6f * density
                monoPaint.color = emeraldColor
                canvas.drawText("COMPLETE! TAP TO CLAIM", textLeft, rowRect.bottom - 5.5f * density, monoPaint)
            } else {
                engine.missionClaimRects[i].setEmpty()
                engine.missionDoubleClaimRects[i].setEmpty()

                val rightEdge = rowRect.right - innerPad
                var topRightBound = rightEdge
                if (rewardReady) {
                    val rerollW = 40f * density
                    val rerollH = 14.5f * density
                    val rrTop = rowRect.top + 3.5f * density
                    engine.missionRerollRects[i].set(rightEdge - rerollW, rrTop, rightEdge, rrTop + rerollH)
                    fillPaint.color = Color.argb(215, 15, 23, 42)
                    canvas.drawRoundRect(engine.missionRerollRects[i], 5f * density, 5f * density, fillPaint)
                    strokePaint.color = withAlpha(cyanColor, 165)
                    strokePaint.strokeWidth = 0.95f * density
                    canvas.drawRoundRect(engine.missionRerollRects[i], 5f * density, 5f * density, strokePaint)

                    monoPaint.textAlign = Paint.Align.CENTER
                    monoPaint.textSize = 7.6f * density
                    monoPaint.color = cyanColor
                    canvas.drawText(
                        "↻ Ad",
                        engine.missionRerollRects[i].centerX(),
                        engine.missionRerollRects[i].centerY() + 2.6f * density,
                        monoPaint
                    )

                    topRightBound = engine.missionRerollRects[i].left - 6f * density
                } else {
                    engine.missionRerollRects[i].setEmpty()
                }

                // Coin reward badge directly left of '↻ Ad'
                val coinStr = "+${m.rewardCoins}C"
                monoPaint.textAlign = Paint.Align.RIGHT
                monoPaint.textSize = 8.4f * density
                monoPaint.color = goldColor
                val coinStrW = monoPaint.measureText(coinStr)
                canvas.drawText(coinStr, topRightBound, rowRect.top + 13.5f * density, monoPaint)

                val textLeft = rowRect.left + innerPad
                val maxTitleW = (topRightBound - coinStrW - 6f * density - textLeft).coerceAtLeast(60f * density)
                textPaint.textAlign = Paint.Align.LEFT
                textPaint.color = Color.rgb(241, 245, 249)
                var titleSz = 9.4f * density
                textPaint.textSize = titleSz
                val tw = textPaint.measureText(m.title)
                if (tw > maxTitleW) {
                    titleSz = max(7.2f * density, titleSz * (maxTitleW / tw))
                    textPaint.textSize = titleSz
                }
                canvas.drawText(m.title, textLeft, rowRect.top + 13.8f * density, textPaint)

                // Progress counter anchored bottom-right directly under '↻ Ad'
                val progText = "${formatCount(m.progress)}/${formatCount(m.target)}"
                monoPaint.textAlign = Paint.Align.RIGHT
                monoPaint.textSize = 7.6f * density
                monoPaint.color = Color.rgb(148, 163, 184)
                val progW = monoPaint.measureText(progText)
                canvas.drawText(progText, rightEdge, rowRect.bottom - 4.6f * density, monoPaint)

                val barRight = rightEdge - progW - 6f * density
                val barH = 4.0f * density
                val barTop = rowRect.bottom - 8.6f * density
                if (barRight > textLeft + 16f * density) {
                    reusableRect.set(textLeft, barTop, barRight, barTop + barH)
                    fillPaint.color = Color.argb(70, 148, 163, 184)
                    canvas.drawRoundRect(reusableRect, barH * 0.5f, barH * 0.5f, fillPaint)

                    val ratio = (m.progress.toFloat() / max(1, m.target).toFloat()).coerceIn(0f, 1f)
                    if (ratio > 0.01f) {
                        val fillW = max(barH, (barRight - textLeft) * ratio)
                        reusableRect.set(textLeft, barTop, min(barRight, textLeft + fillW), barTop + barH)
                        fillPaint.color = cyanColor
                        canvas.drawRoundRect(reusableRect, barH * 0.5f, barH * 0.5f, fillPaint)
                    }
                }
            }

            rowTop += targetRowH + rowGap
        }

        return panelTop + panelH
    }

    private fun drawPillButton(
        canvas: Canvas,
        rect: RectF,
        label: String,
        fillColor: Int,
        strokeColor: Int,
        textColor: Int,
        textSizeSp: Float
    ) {
        val radius = rect.height() * 0.5f
        fillPaint.color = fillColor
        canvas.drawRoundRect(rect, radius, radius, fillPaint)

        strokePaint.color = strokeColor
        strokePaint.strokeWidth = 1.8f * density
        canvas.drawRoundRect(rect, radius, radius, strokePaint)

        textPaint.textAlign = Paint.Align.CENTER
        textPaint.textSize = textSizeSp * density
        textPaint.color = textColor
        canvas.drawText(label, rect.centerX(), rect.centerY() + (textSizeSp * 0.35f) * density, textPaint)
    }

    private fun drawActionButton(
        canvas: Canvas,
        rect: RectF,
        label: String,
        bg: Int,
        fg: Int,
        enabled: Boolean
    ) {
        fillPaint.color = if (enabled) bg else withAlpha(bg, 65)
        canvas.drawRoundRect(rect, 11f * density, 11f * density, fillPaint)

        textPaint.textAlign = Paint.Align.CENTER
        textPaint.textSize = 13.5f * density
        textPaint.color = if (enabled) fg else Color.argb(170, 226, 232, 240)
        canvas.drawText(label, rect.centerX(), rect.centerY() + 4.8f * density, textPaint)
    }

    private fun drawOutlineButton(
        canvas: Canvas,
        rect: RectF,
        label: String,
        accent: Int,
        enabled: Boolean
    ) {
        fillPaint.color = Color.argb(if (enabled) 205 else 110, 17, 22, 37)
        canvas.drawRoundRect(rect, 11f * density, 11f * density, fillPaint)

        strokePaint.color = withAlpha(accent, if (enabled) 165 else 65)
        strokePaint.strokeWidth = 1.4f * density
        canvas.drawRoundRect(rect, 11f * density, 11f * density, strokePaint)

        textPaint.textAlign = Paint.Align.CENTER
        textPaint.textSize = 12f * density
        textPaint.color = withAlpha(Color.WHITE, if (enabled) 255 else 120)
        canvas.drawText(label, rect.centerX(), rect.centerY() + 4.3f * density, textPaint)
    }

    private fun drawStatusToast(canvas: Canvas, w: Float, h: Float, message: String) {
        val boxW = min(w * 0.88f, 336f * density)
        val boxH = 38f * density
        val left = (w - boxW) * 0.5f
        val top = h - 62f * density
        reusableRect.set(left, top, left + boxW, top + boxH)

        fillPaint.color = Color.argb(242, 17, 22, 37)
        canvas.drawRoundRect(reusableRect, 10f * density, 10f * density, fillPaint)
        strokePaint.color = cyanColor
        strokePaint.strokeWidth = 1.2f * density
        canvas.drawRoundRect(reusableRect, 10f * density, 10f * density, strokePaint)

        textPaint.textAlign = Paint.Align.CENTER
        textPaint.textSize = 12f * density
        textPaint.color = Color.WHITE
        canvas.drawText(message, w * 0.5f, reusableRect.centerY() + 4.2f * density, textPaint)
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                engine.onTouchStart(event.x, event.y)
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                for (h in 0 until event.historySize) {
                    engine.onTouchMove(event.getHistoricalX(h), event.getHistoricalY(h))
                }
                engine.onTouchMove(event.x, event.y)
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                engine.onTouchEnd(event.x, event.y)
                return true
            }
        }
        return true
    }

    private fun drawPolygon(canvas: Canvas, sides: Int, radius: Float, paint: Paint) {
        reusablePath.reset()
        for (i in 0 until sides) {
            val a = (2.0 * PI * i / sides) - PI * 0.5
            val px = (cos(a) * radius).toFloat()
            val py = (sin(a) * radius).toFloat()
            if (i == 0) reusablePath.moveTo(px, py) else reusablePath.lineTo(px, py)
        }
        reusablePath.close()
        canvas.drawPath(reusablePath, paint)
    }

    private fun drawStar(canvas: Canvas, points: Int, outerR: Float, innerR: Float, paint: Paint) {
        reusablePath.reset()
        val total = points * 2
        for (i in 0 until total) {
            val r = if (i % 2 == 0) outerR else innerR
            val a = (PI * i / points) - PI * 0.5
            val px = (cos(a) * r).toFloat()
            val py = (sin(a) * r).toFloat()
            if (i == 0) reusablePath.moveTo(px, py) else reusablePath.lineTo(px, py)
        }
        reusablePath.close()
        canvas.drawPath(reusablePath, paint)
    }

    private fun formatCount(value: Int): String {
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

    private fun withAlpha(color: Int, alpha: Int): Int {
        return Color.argb(alpha.coerceIn(0, 255), Color.red(color), Color.green(color), Color.blue(color))
    }
}
