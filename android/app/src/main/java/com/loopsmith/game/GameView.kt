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

    // Obsidian & Neon Palette
    private val bgColor = Color.rgb(9, 12, 20)        // #090C14
    private val cardColor = Color.rgb(17, 22, 37)    // #111625
    private val cyanColor = Color.rgb(0, 240, 255)   // #00F0FF
    private val goldColor = Color.rgb(255, 184, 0)   // #FFB800
    private val magentaColor = Color.rgb(232, 121, 249)
    private val emeraldColor = Color.rgb(52, 211, 153)
    private val hazardColor = Color.rgb(255, 59, 92)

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

        if (engine.state != EngineState.HOME) {
            drawBottomLeftEnergyBar(canvas, h)
            drawHud(canvas, w)
        }

        when (engine.state) {
            EngineState.HOME -> drawHomeOverlay(canvas, w, h)
            EngineState.PAUSED -> drawPauseOverlay(canvas, w, h)
            EngineState.REVIVE_PROMPT -> drawRevivePromptOverlay(canvas, w, h)
            EngineState.GAME_OVER -> drawGameOverOverlay(canvas, w, h)
            EngineState.PLAYING, EngineState.SHOP -> Unit
        }

        engine.statusToast?.let { toast ->
            drawStatusToast(canvas, w, h, toast)
        }
    }

    private fun drawArenaGrid(canvas: Canvas, w: Float, h: Float) {
        val vipHyperGold = engine.state == EngineState.PLAYING &&
            engine.isVip() &&
            engine.feverTimeRemaining > 0f

        if (vipHyperGold) {
            val pulse = (0.72f + 0.28f * sin(engine.timeSec * 8f))
            gridPaint.color = Color.argb((44 * pulse).toInt(), 255, 184, 0)
            outerFramePaint.color = Color.argb((165 * pulse).toInt(), 255, 184, 0)
            fillPaint.shader = RadialGradient(
                w * 0.5f,
                h * 0.5f,
                max(w, h) * 0.65f,
                Color.argb((26 * pulse).toInt(), 255, 184, 0),
                Color.TRANSPARENT,
                Shader.TileMode.CLAMP
            )
            canvas.drawRect(0f, 0f, w, h, fillPaint)
            fillPaint.shader = null
        } else {
            gridPaint.color = Color.argb(26, 0, 240, 255)
            outerFramePaint.color = Color.argb(56, 0, 240, 255)
        }

        val colStep = w / 6f
        val rowStep = h / 11f
        val driftX = (engine.timeSec * 8f * density) % colStep
        val driftY = (engine.timeSec * 5f * density) % rowStep

        var x = -colStep + driftX
        while (x < w + colStep) {
            canvas.drawLine(x, 0f, x, h, gridPaint)
            x += colStep
        }
        var y = -rowStep + driftY
        while (y < h + rowStep) {
            canvas.drawLine(0f, y, w, y, gridPaint)
            y += rowStep
        }

        // Subtle 1px full-bleed outer border frame
        canvas.drawRect(0.5f, 0.5f, w - 0.5f, h - 0.5f, outerFramePaint)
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

        reusableRect.set(left, top, left + barW, bottom)
        fillPaint.color = Color.argb(140, 17, 22, 37)
        canvas.drawRoundRect(reusableRect, radius, radius, fillPaint)

        strokePaint.color = withAlpha(cyanColor, 76)
        strokePaint.strokeWidth = 1f
        canvas.drawRoundRect(reusableRect, radius, radius, strokePaint)

        val energy = engine.overloadProgress.coerceIn(0f, 1f)
        if (energy > 0.005f) {
            val fillH = max(barW, barH * energy)
            val fillTop = bottom - fillH
            val barColor = if (energy >= 0.85f) {
                val pulse = (195 + 60 * sin(engine.timeSec * 12f)).toInt().coerceIn(130, 255)
                withAlpha(cyanColor, pulse)
            } else {
                withAlpha(cyanColor, 230)
            }

            // Soft tight outer cyan glow
            reusableRect.set(left - 1.5f * density, fillTop - 1f * density, left + barW + 1.5f * density, bottom + 1f * density)
            fillPaint.color = withAlpha(cyanColor, 36)
            canvas.drawRoundRect(reusableRect, radius + 1.5f * density, radius + 1.5f * density, fillPaint)

            reusableRect.set(left, fillTop, left + barW, bottom)
            fillPaint.color = barColor
            canvas.drawRoundRect(reusableRect, radius, radius, fillPaint)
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

    private fun drawHomeOverlay(canvas: Canvas, w: Float, h: Float) {
        // Subtle dark wash keeping drifting nodes clearly visible behind the UI
        fillPaint.color = Color.argb(115, 9, 12, 20)
        canvas.drawRect(0f, 0f, w, h, fillPaint)

        val topY = 16f * density
        val sidePad = 14f * density

        // Top HUD bar: BEST + COINS / SPARKS wallet on left, SHOP & SFX pills on right
        monoPaint.textAlign = Paint.Align.LEFT
        monoPaint.textSize = 13f * density
        monoPaint.color = cyanColor
        canvas.drawText("BEST ${engine.highScore}", sidePad, topY + 13f * density, monoPaint)

        monoPaint.textSize = 10f * density
        monoPaint.color = goldColor
        val vipTag = if (engine.isVip()) "VIP · " else ""
        canvas.drawText(
            "${vipTag}C:${engine.totalCoins} · S:${engine.getSparks()}",
            sidePad,
            topY + 28f * density,
            monoPaint
        )

        val pillH = 26f * density
        val sfxW = 48f * density
        val shopW = 50f * density
        val gap = 6f * density

        engine.muteButtonRect.set(w - sidePad - sfxW, topY, w - sidePad, topY + pillH)
        engine.shopButtonRect.set(
            engine.muteButtonRect.left - gap - shopW,
            topY,
            engine.muteButtonRect.left - gap,
            topY + pillH
        )
        engine.pauseButtonRect.setEmpty()

        drawHudChip(canvas, engine.shopButtonRect, "SHOP", goldColor)
        drawHudChip(
            canvas,
            engine.muteButtonRect,
            if (soundManager.isMuted()) "MUTE" else "SFX",
            if (soundManager.isMuted()) Color.rgb(148, 163, 184) else cyanColor
        )

        // Centerpiece: Pulsing thin electric cyan ring around bold LOOPSMITH title & PLAY pill
        val cx = w * 0.5f
        val cy = h * 0.43f
        val ringBaseR = min(w * 0.34f, 134f * density)
        val pulse = 1f + 0.035f * sin(engine.timeSec * 3.0f)
        val ringR = ringBaseR * pulse

        // Outer ambient halo
        strokePaint.color = withAlpha(cyanColor, 48)
        strokePaint.strokeWidth = 10f * density
        canvas.drawCircle(cx, cy, ringR, strokePaint)

        // Crisp electric cyan ring
        strokePaint.color = withAlpha(cyanColor, 220)
        strokePaint.strokeWidth = 2.2f * density
        canvas.drawCircle(cx, cy, ringR, strokePaint)

        // Rotating arc accent on the ring
        val sweepStart = (engine.timeSec * 48f) % 360f
        reusableRect.set(cx - ringR, cy - ringR, cx + ringR, cy + ringR)
        strokePaint.color = withAlpha(goldColor, 195)
        strokePaint.strokeWidth = 2.6f * density
        canvas.drawArc(reusableRect, sweepStart, 56f, false, strokePaint)

        // Bold LOOPSMITH title
        textPaint.textAlign = Paint.Align.CENTER
        textPaint.textSize = 36f * density
        textPaint.color = withAlpha(cyanColor, 85)
        canvas.drawText("LOOPSMITH", cx, cy - 16f * density + 2f * density, textPaint)
        textPaint.color = Color.WHITE
        canvas.drawText("LOOPSMITH", cx, cy - 16f * density, textPaint)

        monoPaint.textAlign = Paint.Align.CENTER
        monoPaint.textSize = 10.5f * density
        monoPaint.color = withAlpha(cyanColor, 200)
        canvas.drawText("DRAW LOOPS · POP NODES · SURVIVE", cx, cy + 7f * density, monoPaint)

        // Primary sleek pill-shaped PLAY button centered inside lower ring
        val playW = min(ringBaseR * 1.48f, 204f * density)
        val playH = 48f * density
        val playTop = cy + 28f * density
        engine.homePlayRect.set(cx - playW * 0.5f, playTop, cx + playW * 0.5f, playTop + playH)
        drawPillButton(
            canvas = canvas,
            rect = engine.homePlayRect,
            label = "PLAY",
            fillColor = cyanColor,
            strokeColor = cyanColor,
            textColor = bgColor,
            textSizeSp = 16f
        )

        // Secondary clean pill buttons below PLAY: SHOP (gold outline) and HOW TO PLAY (cyan outline)
        val secW = min(w * 0.68f, 236f * density)
        val secH = 44f * density
        val secGap = 13f * density
        val shopTop = max(cy + ringBaseR + 26f * density, engine.homePlayRect.bottom + 24f * density)

        engine.homeShopRect.set(cx - secW * 0.5f, shopTop, cx + secW * 0.5f, shopTop + secH)
        drawPillButton(
            canvas = canvas,
            rect = engine.homeShopRect,
            label = "SHOP",
            fillColor = Color.argb(215, 17, 22, 37),
            strokeColor = goldColor,
            textColor = goldColor,
            textSizeSp = 13.5f
        )

        val howTop = engine.homeShopRect.bottom + secGap
        engine.homeHowToPlayRect.set(cx - secW * 0.5f, howTop, cx + secW * 0.5f, howTop + secH)
        drawPillButton(
            canvas = canvas,
            rect = engine.homeHowToPlayRect,
            label = "HOW TO PLAY",
            fillColor = Color.argb(215, 17, 22, 37),
            strokeColor = cyanColor,
            textColor = cyanColor,
            textSizeSp = 13.5f
        )

        // Active trail badge footer
        val equipped = engine.getEffectiveEquippedTrail()
        monoPaint.textAlign = Paint.Align.CENTER
        monoPaint.textSize = 10.5f * density
        monoPaint.color = Color.argb(170, 203, 213, 225)
        canvas.drawText(
            "TRAIL: ${equipped.displayName.uppercase(Locale.US)} · RUNS ${engine.runCount}",
            cx,
            min(h - 24f * density, engine.homeHowToPlayRect.bottom + 28f * density),
            monoPaint
        )
    }

    private fun drawPauseOverlay(canvas: Canvas, w: Float, h: Float) {
        fillPaint.color = Color.argb(218, 9, 12, 20)
        canvas.drawRect(0f, 0f, w, h, fillPaint)

        val cx = w * 0.5f
        textPaint.textAlign = Paint.Align.CENTER
        textPaint.textSize = 30f * density
        textPaint.color = Color.WHITE
        canvas.drawText("PAUSED", cx, h * 0.30f, textPaint)

        monoPaint.textAlign = Paint.Align.CENTER
        monoPaint.textSize = 13f * density
        monoPaint.color = cyanColor
        canvas.drawText(
            "SCORE ${engine.score} · WAVE ${engine.waveNumber}",
            cx,
            h * 0.345f,
            monoPaint
        )

        val btnW = min(w * 0.72f, 250f * density)
        val btnH = 48f * density
        val gap = 14f * density
        var y = h * 0.41f

        engine.pauseResumeRect.set(cx - btnW * 0.5f, y, cx + btnW * 0.5f, y + btnH)
        drawPillButton(canvas, engine.pauseResumeRect, "RESUME", cyanColor, cyanColor, bgColor, 14.5f)
        y += btnH + gap

        engine.pausePlayAgainRect.set(cx - btnW * 0.5f, y, cx + btnW * 0.5f, y + btnH)
        drawPillButton(canvas, engine.pausePlayAgainRect, "PLAY AGAIN", cardColor, cyanColor, Color.WHITE, 13.5f)
        y += btnH + gap

        engine.pauseHomeRect.set(cx - btnW * 0.5f, y, cx + btnW * 0.5f, y + btnH)
        drawPillButton(canvas, engine.pauseHomeRect, "HOME", cardColor, goldColor, goldColor, 13.5f)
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

    private fun drawNodes(canvas: Canvas) {
        val showGrazeZone = engine.state == EngineState.PLAYING && engine.lassoPath.isNotEmpty()
        val t = engine.timeSec

        for (node in engine.nodes) {
            val color = engine.colorForNodeType(node.type)
            val isTelegraph = node.type == NodeType.RED_HAZARD && node.telegraphTimer > 0f
            val isPulseActive = node.type == NodeType.RED_HAZARD && node.pulseActiveTimer > 0f
            val pulseScale = if (isPulseActive) 1.38f else 1f
            val pulse = (1f + 0.08f * sin(t * 5.2f + node.phase)) * pulseScale
            val r = node.radius * pulse
            val alpha = if (node.spawnGraceTimer > 0f) 130 else 255

            // Tight subtle outer halo (~55% to 60% of a 6-column cell width in diameter)
            fillPaint.color = withAlpha(color, if (isPulseActive) 70 else if (node.spawnGraceTimer > 0f) 18 else 32)
            canvas.drawCircle(node.pos.x, node.pos.y, r * 1.45f, fillPaint)

            // Waves 5+ warning telegraph ring before danger radius expansion
            if (isTelegraph) {
                val warnRatio = (node.telegraphTimer / 0.85f).coerceIn(0f, 1f)
                val warnR = node.radius * (1.2f + (1f - warnRatio) * 0.9f)
                strokePaint.color = withAlpha(goldColor, (150 + 100 * sin(t * 24f)).toInt().coerceIn(80, 255))
                strokePaint.strokeWidth = 2.0f * density
                canvas.drawCircle(node.pos.x, node.pos.y, warnR, strokePaint)
            } else if (isPulseActive) {
                strokePaint.color = withAlpha(hazardColor, 200)
                strokePaint.strokeWidth = 2.2f * density
                canvas.drawCircle(node.pos.x, node.pos.y, node.radius * 1.55f, strokePaint)
            }

            if (node.type == NodeType.RED_HAZARD && showGrazeZone && node.spawnGraceTimer <= 0f) {
                grazeRingPaint.color = withAlpha(goldColor, 85)
                val grazeR = node.radius * (if (isPulseActive) 1.55f else 1f) + 18f * density
                canvas.drawCircle(node.pos.x, node.pos.y, grazeR, grazeRingPaint)
            }

            canvas.save()
            canvas.translate(node.pos.x, node.pos.y)
            canvas.rotate(node.rotation)

            strokePaint.color = withAlpha(color, alpha)
            strokePaint.strokeWidth = 2.0f * density

            when (node.type) {
                NodeType.CYAN -> {
                    drawPolygon(canvas, 4, r, strokePaint)
                    fillPaint.color = withAlpha(Color.WHITE, (215 * alpha / 255f).toInt())
                    canvas.drawCircle(0f, 0f, r * 0.28f, fillPaint)
                }
                NodeType.GOLD -> {
                    drawStar(canvas, 6, r * 1.08f, r * 0.50f, strokePaint)
                    fillPaint.color = withAlpha(color, 120)
                    canvas.drawCircle(0f, 0f, r * 0.34f, fillPaint)
                }
                NodeType.MAGENTA_PULSE -> {
                    canvas.drawCircle(0f, 0f, r, strokePaint)
                    val innerR = r * (0.42f + 0.12f * sin(t * 8f + node.phase))
                    fillPaint.color = withAlpha(color, 175)
                    canvas.drawCircle(0f, 0f, innerR, fillPaint)
                }
                NodeType.RED_HAZARD -> {
                    drawStar(canvas, 8, r * 1.12f, r * 0.52f, strokePaint)
                    fillPaint.color = withAlpha(if (isTelegraph) goldColor else color, 140)
                    canvas.drawCircle(0f, 0f, r * 0.32f, fillPaint)
                }
            }
            canvas.restore()
        }
    }

    private fun drawLassoTrail(canvas: Canvas, w: Float, h: Float) {
        val trail = engine.lassoPath
        if (trail.size < 2) return

        reusablePath.reset()
        reusablePath.moveTo(trail[0].x, trail[0].y)
        for (i in 1 until trail.size) {
            reusablePath.lineTo(trail[i].x, trail[i].y)
        }

        val equipped = engine.getEffectiveEquippedTrail()
        val goldStarActive = engine.isUsingGoldStarTrail()
        val glowColor = engine.getComboTrailColor()
        if (equipped != TrailGlow.CYBER_CYAN || goldStarActive) {
            val c1 = if (equipped != TrailGlow.CYBER_CYAN) equipped.previewColor else goldColor
            val c2 = if (equipped != TrailGlow.CYBER_CYAN) equipped.secondaryColor else Color.rgb(255, 107, 0)
            val shader = LinearGradient(0f, 0f, w, h, intArrayOf(c1, c2, c1), null, Shader.TileMode.MIRROR)
            trailOuterPaint.shader = shader
            trailOuterPaint.alpha = 80
            trailMidPaint.shader = shader
            trailMidPaint.alpha = 195
        } else {
            trailOuterPaint.shader = null
            trailMidPaint.shader = null
            trailOuterPaint.color = withAlpha(glowColor, 68)
            trailMidPaint.color = withAlpha(glowColor, 175)
        }

        canvas.drawPath(reusablePath, trailOuterPaint)
        canvas.drawPath(reusablePath, trailMidPaint)
        canvas.drawPath(reusablePath, trailCorePaint)

        if (goldStarActive) {
            fillPaint.color = withAlpha(goldColor, 235)
            for (i in 2 until trail.size step 5) {
                val pt = trail[i]
                val starR = (4.0f + 1.3f * sin(engine.timeSec * 8f + i)) * density
                canvas.save()
                canvas.translate(pt.x, pt.y)
                canvas.rotate((engine.timeSec * 65f + i * 24f) % 360f)
                drawStar(canvas, 4, starR, starR * 0.36f, fillPaint)
                canvas.restore()
            }
        }

        if (trail.size >= 8) {
            val start = trail[0]
            val pulse = 1f + 0.14f * sin(engine.timeSec * 7f)
            strokePaint.color = withAlpha(glowColor, 190)
            strokePaint.strokeWidth = 2f * density
            canvas.drawCircle(start.x, start.y, 16f * density * pulse, strokePaint)
        }
    }

    private fun drawParticles(canvas: Canvas) {
        for (p in engine.particles) {
            val ratio = (p.life / p.maxLife).coerceIn(0f, 1f)
            fillPaint.color = withAlpha(p.color, (255 * ratio).toInt())
            canvas.drawCircle(p.x, p.y, p.radius * (0.35f + 0.65f * ratio), fillPaint)
        }
    }

    private fun drawCallouts(canvas: Canvas) {
        monoPaint.textAlign = Paint.Align.CENTER
        for (c in engine.callouts) {
            val alpha = ((c.life / c.maxLife) * 255f).toInt().coerceIn(0, 255)
            monoPaint.textSize = 15f * density * c.scale
            monoPaint.color = withAlpha(c.color, alpha)
            canvas.drawText(c.text, c.x, c.y, monoPaint)
        }
    }

    private fun drawHud(canvas: Canvas, w: Float) {
        val topY = 16f * density
        val sidePad = 14f * density

        // Top-left: Score counter + compact currency/stats readout (C:... · S:...)
        monoPaint.textAlign = Paint.Align.LEFT
        monoPaint.textSize = 21f * density
        monoPaint.color = Color.WHITE
        canvas.drawText(engine.score.toString(), sidePad, topY + 18f * density, monoPaint)

        monoPaint.textAlign = Paint.Align.LEFT
        monoPaint.textSize = 9.5f * density
        monoPaint.color = if (engine.reviveInvulnTimer > 0f) cyanColor else if (engine.isVip()) goldColor else Color.argb(185, 203, 213, 225)
        val vipTag = if (engine.isVip()) "VIP · " else ""
        val runCoinsTag = if (engine.state == EngineState.PLAYING && engine.runCoins > 0) " (+${engine.runCoins})" else ""
        val shieldTag = when {
            engine.reviveInvulnTimer > 0f -> String.format(Locale.US, " · INV %.1fs", engine.reviveInvulnTimer)
            engine.state == EngineState.PLAYING && engine.shieldCharges > 0 -> " · SHD"
            else -> ""
        }
        canvas.drawText(
            "${vipTag}C:${engine.totalCoins}${runCoinsTag} · S:${engine.getSparks()}${shieldTag}",
            sidePad,
            topY + 32f * density,
            monoPaint
        )

        // Top-center: Compact wave/timer line, thin progress bar, and fever multiplier
        val cx = w * 0.5f
        val waveText = if (engine.currentWave == TempoWave.GOLD_RUSH) {
            String.format(Locale.US, "GOLD RUSH · %.0fs", engine.waveTimeRemaining)
        } else {
            String.format(Locale.US, "WAVE %d · %.0fs", engine.waveNumber, engine.waveTimeRemaining)
        }
        monoPaint.textAlign = Paint.Align.CENTER
        monoPaint.textSize = 10f * density
        monoPaint.color = if (engine.currentWave == TempoWave.GOLD_RUSH) {
            goldColor
        } else {
            Color.rgb(148, 163, 184)
        }
        canvas.drawText(waveText, cx, topY + 10f * density, monoPaint)

        val barW = min(w * 0.24f, 98f * density)
        val barH = 4.5f * density
        val barTop = topY + 15f * density
        reusableRect.set(cx - barW * 0.5f, barTop, cx + barW * 0.5f, barTop + barH)
        fillPaint.color = Color.argb(55, 148, 163, 184)
        canvas.drawRoundRect(reusableRect, 3f * density, 3f * density, fillPaint)

        val feverRatio = engine.feverProgress.coerceIn(0f, 1f)
        if (feverRatio > 0.01f) {
            reusableRect.right = reusableRect.left + barW * feverRatio
            fillPaint.color = if (engine.feverTimeRemaining > 0f) goldColor else magentaColor
            canvas.drawRoundRect(reusableRect, 3f * density, 3f * density, fillPaint)
        }

        monoPaint.textSize = 9.2f * density
        monoPaint.color = if (engine.feverTimeRemaining > 0f) goldColor else Color.argb(185, 226, 232, 240)
        val feverLabel = if (engine.feverTimeRemaining > 0f) {
            if (engine.isVip()) {
                String.format(Locale.US, "OVERDRIVE %.1fs · 3xC", engine.feverTimeRemaining)
            } else {
                String.format(Locale.US, "FEVER %.1fs · 2x", engine.feverTimeRemaining)
            }
        } else {
            "FEVER ${(feverRatio * 100).toInt()}% · x${engine.combo}"
        }
        canvas.drawText(feverLabel, cx, barTop + 16f * density, monoPaint)

        if (engine.state == EngineState.PLAYING && !engine.isTutorialActive && engine.isVip() && !engine.empUsedThisRun) {
            val badgeText = "EMP READY [2x TAP]"
            val pulse = 0.78f + 0.22f * sin(engine.timeSec * 5.2f)
            monoPaint.textSize = 8.2f * density
            val badgeW = monoPaint.measureText(badgeText) + 14f * density
            val badgeH = 15f * density
            val badgeTop = barTop + 21f * density
            reusableRect.set(cx - badgeW * 0.5f, badgeTop, cx + badgeW * 0.5f, badgeTop + badgeH)
            fillPaint.color = Color.argb(190, 24, 19, 10)
            canvas.drawRoundRect(reusableRect, badgeH * 0.5f, badgeH * 0.5f, fillPaint)
            strokePaint.color = withAlpha(goldColor, (195 * pulse).toInt())
            strokePaint.strokeWidth = 1f * density
            canvas.drawRoundRect(reusableRect, badgeH * 0.5f, badgeH * 0.5f, strokePaint)
            monoPaint.color = withAlpha(goldColor, (245 * pulse).toInt())
            canvas.drawText(badgeText, cx, badgeTop + 10.6f * density, monoPaint)
        }

        // Top-right: Compact pill buttons with thin borders for SHOP (#FFB800) & SFX (#00F0FF)
        val pillH = 26f * density
        val sfxW = 44f * density
        val shopW = 48f * density
        val gap = 5f * density

        engine.muteButtonRect.set(w - sidePad - sfxW, topY, w - sidePad, topY + pillH)
        drawHudChip(
            canvas,
            engine.muteButtonRect,
            if (soundManager.isMuted()) "MUTE" else "SFX",
            if (soundManager.isMuted()) Color.rgb(148, 163, 184) else cyanColor
        )

        engine.shopButtonRect.set(
            engine.muteButtonRect.left - gap - shopW,
            topY,
            engine.muteButtonRect.left - gap,
            topY + pillH
        )
        drawHudChip(canvas, engine.shopButtonRect, "SHOP", goldColor)

        if (engine.state == EngineState.PLAYING) {
            val pauseW = 26f * density
            engine.pauseButtonRect.set(
                engine.shopButtonRect.left - gap - pauseW,
                topY,
                engine.shopButtonRect.left - gap,
                topY + pillH
            )
            drawHudChip(canvas, engine.pauseButtonRect, "||", Color.argb(215, 226, 232, 240))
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

    private fun drawRevivePromptOverlay(canvas: Canvas, w: Float, h: Float) {
        fillPaint.color = Color.argb(226, 9, 12, 20)
        canvas.drawRect(0f, 0f, w, h, fillPaint)

        val cx = w * 0.5f
        val cardW = min(w - 28f * density, 326f * density)
        val cardH = 330f * density
        val cardTop = (h - cardH) * 0.5f
        reusableRect.set(cx - cardW * 0.5f, cardTop, cx + cardW * 0.5f, cardTop + cardH)

        fillPaint.color = Color.rgb(15, 21, 36)
        canvas.drawRoundRect(reusableRect, 20f * density, 20f * density, fillPaint)
        strokePaint.color = withAlpha(hazardColor, 205)
        strokePaint.strokeWidth = 1.6f * density
        canvas.drawRoundRect(reusableRect, 20f * density, 20f * density, strokePaint)

        // Title: SYSTEM BREACH
        textPaint.textAlign = Paint.Align.CENTER
        textPaint.textSize = 23f * density
        textPaint.color = hazardColor
        canvas.drawText("SYSTEM BREACH", cx, cardTop + 38f * density, textPaint)

        monoPaint.textAlign = Paint.Align.CENTER
        monoPaint.textSize = 10f * density
        monoPaint.color = Color.rgb(148, 163, 184)
        canvas.drawText("RECOVER CONNECTION BEFORE DATA WIPE", cx, cardTop + 56f * density, monoPaint)

        // Stat grid: Current Wave | Run Score | Unbanked Coins at Risk
        val statsTop = cardTop + 72f * density
        val statsH = 74f * density
        val statPad = 14f * density
        val statRect = RectF(reusableRect.left + statPad, statsTop, reusableRect.right - statPad, statsTop + statsH)
        fillPaint.color = Color.argb(200, 9, 12, 20)
        canvas.drawRoundRect(statRect, 12f * density, 12f * density, fillPaint)
        strokePaint.color = Color.argb(65, 255, 184, 0)
        strokePaint.strokeWidth = 1f
        canvas.drawRoundRect(statRect, 12f * density, 12f * density, strokePaint)

        val colW = statRect.width() / 2f
        monoPaint.textAlign = Paint.Align.CENTER
        monoPaint.textSize = 9.5f * density
        monoPaint.color = Color.rgb(148, 163, 184)
        canvas.drawText("WAVE", statRect.left + colW * 0.5f, statsTop + 18f * density, monoPaint)
        canvas.drawText("RUN SCORE", statRect.left + colW * 1.5f, statsTop + 18f * density, monoPaint)

        monoPaint.textSize = 16f * density
        monoPaint.color = cyanColor
        canvas.drawText("${engine.waveNumber}", statRect.left + colW * 0.5f, statsTop + 36f * density, monoPaint)
        monoPaint.color = Color.WHITE
        canvas.drawText("${engine.score}", statRect.left + colW * 1.5f, statsTop + 36f * density, monoPaint)

        // Unbanked Coins at Risk in gold (#FFB800)
        monoPaint.textSize = 11.5f * density
        monoPaint.color = goldColor
        canvas.drawText(
            "UNBANKED COINS AT RISK: ${engine.runCoins} C",
            cx,
            statsTop + 60f * density,
            monoPaint
        )

        // 5-second visual countdown arc ring + pulsing cyan WATCH AD TO REVIVE button
        val countdownRatio = (engine.reviveCountdownSec / LoopEngine.REVIVE_COUNTDOWN_SEC).coerceIn(0f, 1f)
        val secondsLeft = kotlin.math.ceil(engine.reviveCountdownSec.toDouble()).toInt().coerceIn(0, 5)
        val btnW = cardW - 28f * density
        val btnH = 52f * density
        val btnTop = statsTop + statsH + 22f * density
        engine.reviveWatchAdRect.set(cx - btnW * 0.5f, btnTop, cx + btnW * 0.5f, btnTop + btnH)

        val pulseGlow = (75 + 55 * sin(engine.timeSec * 6f)).toInt().coerceIn(30, 140)
        reusableRect.set(
            engine.reviveWatchAdRect.left - 3f * density,
            engine.reviveWatchAdRect.top - 3f * density,
            engine.reviveWatchAdRect.right + 3f * density,
            engine.reviveWatchAdRect.bottom + 3f * density
        )
        fillPaint.color = withAlpha(cyanColor, pulseGlow)
        canvas.drawRoundRect(reusableRect, 15f * density, 15f * density, fillPaint)

        fillPaint.color = cyanColor
        canvas.drawRoundRect(engine.reviveWatchAdRect, 13f * density, 13f * density, fillPaint)

        // 5-second visual countdown ring inside left of button
        val ringR = 14f * density
        val ringCx = engine.reviveWatchAdRect.left + 26f * density
        val ringCy = engine.reviveWatchAdRect.centerY()
        strokePaint.color = Color.argb(65, 9, 12, 20)
        strokePaint.strokeWidth = 3f * density
        canvas.drawCircle(ringCx, ringCy, ringR, strokePaint)

        reusableRect.set(ringCx - ringR, ringCy - ringR, ringCx + ringR, ringCy + ringR)
        strokePaint.color = bgColor
        strokePaint.strokeWidth = 3.2f * density
        canvas.drawArc(reusableRect, -90f, 360f * countdownRatio, false, strokePaint)

        monoPaint.textAlign = Paint.Align.CENTER
        monoPaint.textSize = 11f * density
        monoPaint.color = bgColor
        canvas.drawText("${secondsLeft}s", ringCx, ringCy + 3.8f * density, monoPaint)

        textPaint.textAlign = Paint.Align.CENTER
        textPaint.textSize = 13f * density
        textPaint.color = bgColor
        val reviveLabel = when {
            engine.isWaitingForReviveAd -> "LOADING REVIVE..."
            else -> "▶ WATCH AD TO REVIVE"
        }
        canvas.drawText(
            reviveLabel,
            engine.reviveWatchAdRect.centerX() + 14f * density,
            engine.reviveWatchAdRect.centerY() + 4.5f * density,
            textPaint
        )

        // Smaller END RUN button underneath
        val endW = min(btnW * 0.56f, 164f * density)
        val endH = 36f * density
        val endTop = engine.reviveWatchAdRect.bottom + 14f * density
        engine.reviveEndRunRect.set(cx - endW * 0.5f, endTop, cx + endW * 0.5f, endTop + endH)
        fillPaint.color = Color.argb(180, 22, 30, 48)
        canvas.drawRoundRect(engine.reviveEndRunRect, 10f * density, 10f * density, fillPaint)
        strokePaint.color = Color.argb(115, 148, 163, 184)
        strokePaint.strokeWidth = 1.1f * density
        canvas.drawRoundRect(engine.reviveEndRunRect, 10f * density, 10f * density, strokePaint)

        monoPaint.textAlign = Paint.Align.CENTER
        monoPaint.textSize = 10.5f * density
        monoPaint.color = Color.rgb(203, 213, 225)
        canvas.drawText("END RUN", engine.reviveEndRunRect.centerX(), engine.reviveEndRunRect.centerY() + 3.6f * density, monoPaint)
    }

    private fun drawGameOverOverlay(canvas: Canvas, w: Float, h: Float) {
        fillPaint.color = Color.argb(224, 9, 12, 20)
        canvas.drawRect(0f, 0f, w, h, fillPaint)

        val cx = w * 0.5f
        val online = engine.isOnline()
        val rewardEnabled = engine.isRewardedAvailable()
        val reviveRewardEnabled = engine.isRewardedAvailable(RewardedActionType.REVIVE)

        textPaint.textAlign = Paint.Align.CENTER
        textPaint.textSize = 22f * density
        textPaint.color = hazardColor
        canvas.drawText(engine.gameOverReason, cx, h * 0.19f, textPaint)

        monoPaint.textAlign = Paint.Align.CENTER
        monoPaint.textSize = 46f * density
        monoPaint.color = Color.WHITE
        canvas.drawText(engine.score.toString(), cx, h * 0.27f, monoPaint)

        monoPaint.textSize = 12.5f * density
        monoPaint.color = goldColor
        canvas.drawText(
            "BEST ${engine.highScore} · +${engine.runCoins} COINS · RUN #${engine.runCount}",
            cx,
            h * 0.315f,
            monoPaint
        )

        val btnW = min(w * 0.78f, 294f * density)
        val btnH = 46f * density
        val gap = 11f * density
        var y = h * 0.365f

        // Instant 1-tap PLAY AGAIN
        engine.playAgainRect.set(cx - btnW * 0.5f, y, cx + btnW * 0.5f, y + btnH)
        drawPillButton(canvas, engine.playAgainRect, "PLAY AGAIN", cyanColor, cyanColor, bgColor, 14f)
        y += btnH + gap

        // Opt-In First-Death Revive
        if (!engine.reviveUsedThisRun) {
            engine.reviveAdRect.set(cx - btnW * 0.5f, y, cx + btnW * 0.5f, y + btnH)
            val reviveLabel = when {
                !online -> "REVIVE (OFFLINE)"
                !reviveRewardEnabled -> "REVIVE (AD LOADING)"
                else -> "FIRST-DEATH REVIVE (AD)"
            }
            drawActionButton(
                canvas,
                engine.reviveAdRect,
                reviveLabel,
                goldColor,
                bgColor,
                enabled = reviveRewardEnabled
            )
            y += btnH + gap
        } else {
            engine.reviveAdRect.setEmpty()
        }

        // Opt-In 2x Coins
        if (!engine.coinsDoubledThisRun && engine.runCoins > 0) {
            engine.doubleCoinsAdRect.set(cx - btnW * 0.5f, y, cx + btnW * 0.5f, y + 42f * density)
            val dblLabel = when {
                !online -> "2X COINS (OFFLINE)"
                !rewardEnabled -> "2X COINS (AD LOADING)"
                else -> "2X RUN COINS (AD)"
            }
            drawOutlineButton(
                canvas,
                engine.doubleCoinsAdRect,
                dblLabel,
                emeraldColor,
                enabled = rewardEnabled
            )
            y += 42f * density + gap
        } else {
            engine.doubleCoinsAdRect.setEmpty()
        }

        // Opt-In Mythic Upgrade
        if (!engine.mythicArmedForNextRun) {
            engine.mythicUpgradeGameOverRect.set(cx - btnW * 0.5f, y, cx + btnW * 0.5f, y + 42f * density)
            val mythicLabel = when {
                !online -> "MYTHIC BOOST (OFFLINE)"
                !rewardEnabled -> "MYTHIC BOOST (AD LOADING)"
                else -> "MYTHIC BOOST 1.5X (AD)"
            }
            drawOutlineButton(
                canvas,
                engine.mythicUpgradeGameOverRect,
                mythicLabel,
                magentaColor,
                enabled = rewardEnabled
            )
            y += 42f * density + gap
        } else {
            engine.mythicUpgradeGameOverRect.setEmpty()
        }

        // Bottom row: SHOP & HOME side-by-side
        val halfW = (btnW - 10f * density) * 0.5f
        engine.gameOverShopRect.set(cx - btnW * 0.5f, y, cx - btnW * 0.5f + halfW, y + 44f * density)
        drawOutlineButton(canvas, engine.gameOverShopRect, "SHOP & TRAILS", goldColor, enabled = true)

        engine.gameOverHomeRect.set(cx - btnW * 0.5f + halfW + 10f * density, y, cx + btnW * 0.5f, y + 44f * density)
        drawOutlineButton(canvas, engine.gameOverHomeRect, "HOME", cyanColor, enabled = true)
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

    private fun withAlpha(color: Int, alpha: Int): Int {
        return Color.argb(alpha.coerceIn(0, 255), Color.red(color), Color.green(color), Color.blue(color))
    }
}
