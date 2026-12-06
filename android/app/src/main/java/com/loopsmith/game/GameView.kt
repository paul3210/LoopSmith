package com.loopsmith.game

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PathMeasure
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

    private val bgColor = Color.rgb(7, 9, 19)
    private val gridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1f * density
        color = Color.argb(28, 56, 189, 248)
    }
    private val borderTrackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 4f * density
        color = Color.argb(40, 148, 163, 184)
    }
    private val borderGaugePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 5f * density
        strokeCap = Paint.Cap.ROUND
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
    private val perimeterFullPath = Path()
    private val perimeterProgressPath = Path()
    private val pathMeasure = PathMeasure()
    private val reusableRect = RectF()
    private var cachedPerimeterW = 0f
    private var cachedPerimeterH = 0f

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

        canvas.drawColor(bgColor)

        canvas.save()
        canvas.translate(engine.shakeX, engine.shakeY)

        drawArenaGrid(canvas, w, h)
        drawLoopFlashes(canvas)
        drawShockwaves(canvas)
        drawZapArcs(canvas)
        drawNodes(canvas)
        drawLassoTrail(canvas, w, h)
        drawParticles(canvas)
        drawCallouts(canvas)

        canvas.restore()

        drawOverloadPerimeterGauge(canvas, w, h)
        drawHud(canvas, w)

        if (engine.isShopOpen) {
            drawShopModal(canvas, w, h)
        } else if (engine.state == EngineState.GAME_OVER) {
            drawGameOverOverlay(canvas, w, h)
        }

        engine.statusToast?.let { toast ->
            drawStatusToast(canvas, w, h, toast)
        }
    }

    private fun drawArenaGrid(canvas: Canvas, w: Float, h: Float) {
        val spacing = 48f * density
        val driftX = (engine.timeSec * 10f * density) % spacing
        val driftY = (engine.timeSec * 6f * density) % spacing

        var x = -spacing + driftX
        while (x < w + spacing) {
            canvas.drawLine(x, 0f, x, h, gridPaint)
            x += spacing
        }
        var y = -spacing + driftY
        while (y < h + spacing) {
            canvas.drawLine(0f, y, w, y, gridPaint)
            y += spacing
        }
    }

    private fun drawOverloadPerimeterGauge(canvas: Canvas, w: Float, h: Float) {
        val pad = 8f * density
        if (cachedPerimeterW != w || cachedPerimeterH != h) {
            cachedPerimeterW = w
            cachedPerimeterH = h
            perimeterFullPath.reset()
            val rx = 18f * density
            reusableRect.set(pad, pad, w - pad, h - pad)
            perimeterFullPath.addRoundRect(reusableRect, rx, rx, Path.Direction.CW)
        }

        canvas.drawPath(perimeterFullPath, borderTrackPaint)

        val overload = engine.overloadProgress.coerceIn(0f, 1f)
        if (overload > 0.005f) {
            pathMeasure.setPath(perimeterFullPath, false)
            val totalLen = pathMeasure.length
            perimeterProgressPath.reset()
            pathMeasure.getSegment(0f, totalLen * overload, perimeterProgressPath, true)

            val gaugeColor = when {
                overload >= 0.78f -> Color.rgb(255, 59, 92)
                overload >= 0.50f -> Color.rgb(251, 146, 60)
                else -> Color.rgb(56, 189, 248)
            }
            val pulseAlpha = if (overload >= 0.78f) {
                (170 + 85 * sin(engine.timeSec * 12f)).toInt().coerceIn(100, 255)
            } else {
                220
            }
            borderGaugePaint.color = withAlpha(gaugeColor, pulseAlpha)
            canvas.drawPath(perimeterProgressPath, borderGaugePaint)
        }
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
        val showGrazeZone = engine.lassoPath.isNotEmpty()
        val t = engine.timeSec

        for (node in engine.nodes) {
            val color = engine.colorForNodeType(node.type)
            val pulse = 1f + 0.10f * sin(t * 5.2f + node.phase)
            val r = node.radius * pulse
            val alpha = if (node.spawnGraceTimer > 0f) 130 else 255

            fillPaint.color = withAlpha(color, if (node.spawnGraceTimer > 0f) 28 else 52)
            canvas.drawCircle(node.pos.x, node.pos.y, r * 1.65f, fillPaint)

            if (node.type == NodeType.RED_HAZARD && showGrazeZone && node.spawnGraceTimer <= 0f) {
                grazeRingPaint.color = withAlpha(Color.rgb(250, 204, 21), 95)
                canvas.drawCircle(node.pos.x, node.pos.y, node.radius + 18f * density, grazeRingPaint)
            }

            canvas.save()
            canvas.translate(node.pos.x, node.pos.y)
            canvas.rotate(node.rotation)

            strokePaint.color = withAlpha(color, alpha)
            strokePaint.strokeWidth = 2.4f * density

            when (node.type) {
                NodeType.CYAN -> {
                    drawPolygon(canvas, 4, r, strokePaint)
                    fillPaint.color = withAlpha(Color.WHITE, (215 * alpha / 255f).toInt())
                    canvas.drawCircle(0f, 0f, r * 0.30f, fillPaint)
                }
                NodeType.GOLD -> {
                    drawStar(canvas, 6, r * 1.15f, r * 0.55f, strokePaint)
                    fillPaint.color = withAlpha(color, 130)
                    canvas.drawCircle(0f, 0f, r * 0.36f, fillPaint)
                }
                NodeType.MAGENTA_PULSE -> {
                    canvas.drawCircle(0f, 0f, r, strokePaint)
                    val innerR = r * (0.45f + 0.15f * sin(t * 8f + node.phase))
                    fillPaint.color = withAlpha(color, 185)
                    canvas.drawCircle(0f, 0f, innerR, fillPaint)
                }
                NodeType.RED_HAZARD -> {
                    drawStar(canvas, 8, r * 1.18f, r * 0.56f, strokePaint)
                    fillPaint.color = withAlpha(color, 140)
                    canvas.drawCircle(0f, 0f, r * 0.35f, fillPaint)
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

        val glowColor = engine.getComboTrailColor()
        if (engine.isVip()) {
            val baseHue = (engine.timeSec * 140f) % 360f
            val prismaticColors = intArrayOf(
                Color.HSVToColor(floatArrayOf(baseHue, 0.9f, 1f)),
                Color.HSVToColor(floatArrayOf((baseHue + 90f) % 360f, 0.9f, 1f)),
                Color.HSVToColor(floatArrayOf((baseHue + 180f) % 360f, 0.9f, 1f)),
                Color.HSVToColor(floatArrayOf((baseHue + 270f) % 360f, 0.9f, 1f))
            )
            val shader = LinearGradient(0f, 0f, w, h, prismaticColors, null, Shader.TileMode.MIRROR)
            trailOuterPaint.shader = shader
            trailOuterPaint.alpha = 78
            trailMidPaint.shader = shader
            trailMidPaint.alpha = 190
        } else {
            trailOuterPaint.shader = null
            trailMidPaint.shader = null
            trailOuterPaint.color = withAlpha(glowColor, 62)
            trailMidPaint.color = withAlpha(glowColor, 165)
        }

        canvas.drawPath(reusablePath, trailOuterPaint)
        canvas.drawPath(reusablePath, trailMidPaint)
        canvas.drawPath(reusablePath, trailCorePaint)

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
        val topY = 26f * density
        val sidePad = 20f * density

        // Score & Best/Coins/Sparks (top-left)
        monoPaint.textAlign = Paint.Align.LEFT
        monoPaint.textSize = 26f * density
        monoPaint.color = Color.WHITE
        canvas.drawText(engine.score.toString(), sidePad, topY + 22f * density, monoPaint)

        textPaint.textAlign = Paint.Align.LEFT
        textPaint.textSize = 10.5f * density
        textPaint.color = if (engine.isVip()) Color.rgb(250, 204, 21) else Color.argb(175, 203, 213, 225)
        val vipTag = if (engine.isVip()) "VIP · " else ""
        canvas.drawText(
            "${vipTag}C:${engine.totalCoins} · S:${engine.getSparks()}",
            sidePad,
            topY + 40f * density,
            textPaint
        )

        // Wave & Fever (top-center)
        val cx = w * 0.5f
        val waveText = if (engine.currentWave == TempoWave.GOLD_RUSH) {
            String.format(Locale.US, "GOLD RUSH · %.0fs", engine.waveTimeRemaining)
        } else {
            String.format(Locale.US, "WAVE %d · %.0fs", engine.waveNumber, engine.waveTimeRemaining)
        }
        monoPaint.textAlign = Paint.Align.CENTER
        monoPaint.textSize = 11.5f * density
        monoPaint.color = if (engine.currentWave == TempoWave.GOLD_RUSH) {
            Color.rgb(250, 204, 21)
        } else {
            Color.rgb(148, 163, 184)
        }
        canvas.drawText(waveText, cx, topY + 14f * density, monoPaint)

        val barW = min(w * 0.28f, 118f * density)
        val barH = 7f * density
        val barTop = topY + 22f * density
        reusableRect.set(cx - barW * 0.5f, barTop, cx + barW * 0.5f, barTop + barH)
        fillPaint.color = Color.argb(55, 148, 163, 184)
        canvas.drawRoundRect(reusableRect, 4f * density, 4f * density, fillPaint)

        val feverRatio = engine.feverProgress.coerceIn(0f, 1f)
        if (feverRatio > 0.01f) {
            reusableRect.right = reusableRect.left + barW * feverRatio
            fillPaint.color = if (engine.feverTimeRemaining > 0f) {
                Color.rgb(250, 204, 21)
            } else {
                Color.rgb(232, 121, 249)
            }
            canvas.drawRoundRect(reusableRect, 4f * density, 4f * density, fillPaint)
        }

        monoPaint.textSize = 10f * density
        monoPaint.color = if (engine.feverTimeRemaining > 0f) Color.rgb(250, 204, 21) else Color.argb(180, 226, 232, 240)
        val feverLabel = if (engine.feverTimeRemaining > 0f) {
            String.format(Locale.US, "FEVER %.1fs · 2x", engine.feverTimeRemaining)
        } else {
            "FEVER ${(feverRatio * 100).toInt()}% · x${engine.combo}"
        }
        canvas.drawText(feverLabel, cx, barTop + 21f * density, monoPaint)

        // Top-right corner: SHOP button + MUTE button
        val btnW = 54f * density
        val btnH = 32f * density
        engine.muteButtonRect.set(w - sidePad - btnW, topY, w - sidePad, topY + btnH)
        drawHudChip(
            canvas,
            engine.muteButtonRect,
            if (soundManager.isMuted()) "MUTE" else "SFX",
            if (soundManager.isMuted()) Color.rgb(148, 163, 184) else Color.rgb(34, 211, 238)
        )

        engine.shopButtonRect.set(
            engine.muteButtonRect.left - 8f * density - btnW,
            topY,
            engine.muteButtonRect.left - 8f * density,
            topY + btnH
        )
        drawHudChip(canvas, engine.shopButtonRect, "SHOP", Color.rgb(250, 204, 21))
    }

    private fun drawHudChip(canvas: Canvas, rect: RectF, label: String, textColor: Int) {
        fillPaint.color = Color.argb(195, 17, 24, 39)
        canvas.drawRoundRect(rect, 8f * density, 8f * density, fillPaint)
        strokePaint.color = withAlpha(textColor, 120)
        strokePaint.strokeWidth = 1.2f * density
        canvas.drawRoundRect(rect, 8f * density, 8f * density, strokePaint)

        monoPaint.textAlign = Paint.Align.CENTER
        monoPaint.textSize = 10.5f * density
        monoPaint.color = textColor
        canvas.drawText(label, rect.centerX(), rect.centerY() + 3.8f * density, monoPaint)
    }

    private fun drawGameOverOverlay(canvas: Canvas, w: Float, h: Float) {
        fillPaint.color = Color.argb(220, 7, 9, 19)
        canvas.drawRect(0f, 0f, w, h, fillPaint)

        val cx = w * 0.5f
        val online = engine.isOnline()
        val vip = engine.isVip()
        val rewardEnabled = engine.isRewardedAvailable()

        textPaint.textAlign = Paint.Align.CENTER
        textPaint.textSize = 22f * density
        textPaint.color = Color.rgb(255, 59, 92)
        canvas.drawText(engine.gameOverReason, cx, h * 0.21f, textPaint)

        monoPaint.textAlign = Paint.Align.CENTER
        monoPaint.textSize = 48f * density
        monoPaint.color = Color.WHITE
        canvas.drawText(engine.score.toString(), cx, h * 0.29f, monoPaint)

        monoPaint.textSize = 12.5f * density
        monoPaint.color = Color.rgb(250, 204, 21)
        canvas.drawText(
            "BEST ${engine.highScore} · +${engine.runCoins} COINS · RUN #${engine.runCount}",
            cx,
            h * 0.335f,
            monoPaint
        )

        val btnW = min(w * 0.78f, 290f * density)
        val btnH = 48f * density
        val gap = 12f * density
        var y = h * 0.39f

        // Instant 1-tap PLAY AGAIN
        engine.playAgainRect.set(cx - btnW * 0.5f, y, cx + btnW * 0.5f, y + btnH)
        drawActionButton(canvas, engine.playAgainRect, "PLAY AGAIN", Color.rgb(34, 211, 238), bgColor, enabled = true)
        y += btnH + gap

        // Opt-In First-Death Revive
        if (!engine.reviveUsedThisRun) {
            engine.reviveAdRect.set(cx - btnW * 0.5f, y, cx + btnW * 0.5f, y + btnH)
            val reviveLabel = when {
                vip -> "VIP INSTANT REVIVE"
                !online -> "REVIVE (OFFLINE)"
                !rewardEnabled -> "REVIVE (AD LOADING)"
                else -> "FIRST-DEATH REVIVE (AD)"
            }
            drawActionButton(
                canvas,
                engine.reviveAdRect,
                reviveLabel,
                Color.rgb(250, 204, 21),
                bgColor,
                enabled = rewardEnabled
            )
            y += btnH + gap
        } else {
            engine.reviveAdRect.setEmpty()
        }

        // Opt-In 2x Coins
        if (!engine.coinsDoubledThisRun && engine.runCoins > 0) {
            engine.doubleCoinsAdRect.set(cx - btnW * 0.5f, y, cx + btnW * 0.5f, y + 44f * density)
            val dblLabel = when {
                vip -> "VIP 2X COINS (+${engine.runCoins})"
                !online -> "2X COINS (OFFLINE)"
                !rewardEnabled -> "2X COINS (AD LOADING)"
                else -> "2X RUN COINS (AD)"
            }
            drawOutlineButton(
                canvas,
                engine.doubleCoinsAdRect,
                dblLabel,
                Color.rgb(52, 211, 153),
                enabled = rewardEnabled
            )
            y += 44f * density + gap
        } else {
            engine.doubleCoinsAdRect.setEmpty()
        }

        // Opt-In Mythic Upgrade
        if (!engine.mythicArmedForNextRun) {
            engine.mythicUpgradeGameOverRect.set(cx - btnW * 0.5f, y, cx + btnW * 0.5f, y + 44f * density)
            val mythicLabel = when {
                vip -> "VIP MYTHIC BOOST (NEXT RUN)"
                !online -> "MYTHIC BOOST (OFFLINE)"
                !rewardEnabled -> "MYTHIC BOOST (AD LOADING)"
                else -> "MYTHIC BOOST 1.5X (AD)"
            }
            drawOutlineButton(
                canvas,
                engine.mythicUpgradeGameOverRect,
                mythicLabel,
                Color.rgb(232, 121, 249),
                enabled = rewardEnabled
            )
            y += 44f * density + gap
        } else {
            engine.mythicUpgradeGameOverRect.setEmpty()
        }

        // Corner/bottom Shop entry on Game Over
        engine.gameOverShopRect.set(cx - btnW * 0.5f, y, cx + btnW * 0.5f, y + 44f * density)
        drawOutlineButton(canvas, engine.gameOverShopRect, "OPEN SHOP & VIP PASS", Color.rgb(250, 204, 21), enabled = true)
    }

    private fun drawShopModal(canvas: Canvas, w: Float, h: Float) {
        fillPaint.color = Color.argb(236, 7, 9, 19)
        canvas.drawRect(0f, 0f, w, h, fillPaint)

        val pad = 20f * density
        val cardW = min(w - pad * 2f, 390f * density)
        val left = (w - cardW) * 0.5f
        val right = left + cardW
        val online = engine.isOnline()
        val vip = engine.isVip()

        // Modal Header
        textPaint.textAlign = Paint.Align.LEFT
        textPaint.textSize = 22f * density
        textPaint.color = Color.WHITE
        canvas.drawText("LOOPSMITH SHOP", left, 56f * density, textPaint)

        engine.shopCloseRect.set(right - 74f * density, 30f * density, right, 64f * density)
        drawOutlineButton(canvas, engine.shopCloseRect, "CLOSE", Color.rgb(148, 163, 184), enabled = true)

        monoPaint.textAlign = Paint.Align.LEFT
        monoPaint.textSize = 12f * density
        monoPaint.color = Color.rgb(250, 204, 21)
        canvas.drawText(
            "COINS: ${engine.totalCoins}  ·  SPARKS: ${engine.getSparks()}${if (!online) "  ·  OFFLINE" else ""}",
            left,
            82f * density,
            monoPaint
        )

        var y = 104f * density
        val gap = 12f * density

        // 1. Founder's VIP Pass (Non-Consumable)
        val vipHeight = 80f * density
        engine.shopVipRect.set(left, y, right, y + vipHeight)
        drawShopCard(
            canvas = canvas,
            rect = engine.shopVipRect,
            title = "Founder's VIP Pass",
            subtitle = "+25% Coins · Prismatic Trail · 0s Instant Rewards",
            ctaText = when {
                vip -> "OWNED"
                !online -> "OFFLINE"
                else -> engine.getPriceLabel(MonetizationManager.PRODUCT_VIP_FOUNDER, "$4.99")
            },
            accentColor = Color.rgb(250, 204, 21),
            enabled = vip || online
        )
        y += vipHeight + gap

        // 2. Consumable Currency Packs
        val rowH = 62f * density
        engine.shopSparks10Rect.set(left, y, right, y + rowH)
        drawShopCard(
            canvas = canvas,
            rect = engine.shopSparks10Rect,
            title = "10 Sparks Pack",
            subtitle = "Instant Mythic upgrades & run boosts",
            ctaText = if (online) engine.getPriceLabel(MonetizationManager.PRODUCT_SPARKS_10, "$0.99") else "OFFLINE",
            accentColor = Color.rgb(232, 121, 249),
            enabled = online
        )
        y += rowH + gap

        engine.shopSparks50Rect.set(left, y, right, y + rowH)
        drawShopCard(
            canvas = canvas,
            rect = engine.shopSparks50Rect,
            title = "50 Sparks Bundle",
            subtitle = "Best value Spark pack for endless runs",
            ctaText = if (online) engine.getPriceLabel(MonetizationManager.PRODUCT_SPARKS_50, "$3.99") else "OFFLINE",
            accentColor = Color.rgb(232, 121, 249),
            enabled = online
        )
        y += rowH + gap

        engine.shopCoins5000Rect.set(left, y, right, y + rowH)
        drawShopCard(
            canvas = canvas,
            rect = engine.shopCoins5000Rect,
            title = "5,000 Coins Vault",
            subtitle = "Boost your permanent coin treasury",
            ctaText = if (online) engine.getPriceLabel(MonetizationManager.PRODUCT_COINS_5000, "$1.99") else "OFFLINE",
            accentColor = Color.rgb(34, 211, 238),
            enabled = online
        )
        y += rowH + gap + 6f * density

        // 3. Mythic Overdrive Activation (Sparks OR Opt-in Ad)
        textPaint.textAlign = Paint.Align.LEFT
        textPaint.textSize = 14f * density
        textPaint.color = Color.WHITE
        canvas.drawText("Mythic Overdrive (1.5x Score + 50% Fever)", left, y + 12f * density, textPaint)
        y += 22f * density

        val halfW = (cardW - 10f * density) * 0.5f
        val btnH = 44f * density
        engine.shopMythicSparksRect.set(left, y, left + halfW, y + btnH)
        val hasSparks = engine.getSparks() >= 10
        drawOutlineButton(
            canvas,
            engine.shopMythicSparksRect,
            if (engine.mythicArmedForNextRun || engine.mythicActiveThisRun) "ARMED" else "10 SPARKS",
            Color.rgb(232, 121, 249),
            enabled = hasSparks && !engine.mythicArmedForNextRun && !engine.mythicActiveThisRun
        )

        engine.shopMythicAdRect.set(left + halfW + 10f * density, y, right, y + btnH)
        val rewardReady = engine.isRewardedAvailable()
        val adText = when {
            engine.mythicArmedForNextRun || engine.mythicActiveThisRun -> "ARMED"
            vip -> "VIP FREE (0s)"
            !online -> "OFFLINE"
            !rewardReady -> "LOADING AD"
            else -> "WATCH AD"
        }
        drawActionButton(
            canvas,
            engine.shopMythicAdRect,
            adText,
            Color.rgb(232, 121, 249),
            bgColor,
            enabled = rewardReady && !engine.mythicArmedForNextRun && !engine.mythicActiveThisRun
        )
    }

    private fun drawShopCard(
        canvas: Canvas,
        rect: RectF,
        title: String,
        subtitle: String,
        ctaText: String,
        accentColor: Int,
        enabled: Boolean
    ) {
        val alphaFactor = if (enabled) 1f else 0.45f
        fillPaint.color = Color.argb((215 * alphaFactor).toInt(), 16, 22, 34)
        canvas.drawRoundRect(rect, 12f * density, 12f * density, fillPaint)

        strokePaint.color = withAlpha(accentColor, (145 * alphaFactor).toInt())
        strokePaint.strokeWidth = 1.4f * density
        canvas.drawRoundRect(rect, 12f * density, 12f * density, strokePaint)

        textPaint.textAlign = Paint.Align.LEFT
        textPaint.textSize = 15f * density
        textPaint.color = withAlpha(Color.WHITE, (255 * alphaFactor).toInt())
        canvas.drawText(title, rect.left + 14f * density, rect.top + 26f * density, textPaint)

        textPaint.textSize = 11f * density
        textPaint.color = withAlpha(Color.rgb(148, 163, 184), (255 * alphaFactor).toInt())
        canvas.drawText(subtitle, rect.left + 14f * density, rect.top + 46f * density, textPaint)

        monoPaint.textAlign = Paint.Align.RIGHT
        monoPaint.textSize = 13f * density
        monoPaint.color = withAlpha(accentColor, (255 * alphaFactor).toInt())
        canvas.drawText(ctaText, rect.right - 14f * density, rect.centerY() + 5f * density, monoPaint)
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
        fillPaint.color = Color.argb(if (enabled) 200 else 110, 16, 22, 34)
        canvas.drawRoundRect(rect, 11f * density, 11f * density, fillPaint)

        strokePaint.color = withAlpha(accent, if (enabled) 160 else 65)
        strokePaint.strokeWidth = 1.4f * density
        canvas.drawRoundRect(rect, 11f * density, 11f * density, strokePaint)

        textPaint.textAlign = Paint.Align.CENTER
        textPaint.textSize = 12.5f * density
        textPaint.color = withAlpha(Color.WHITE, if (enabled) 255 else 120)
        canvas.drawText(label, rect.centerX(), rect.centerY() + 4.5f * density, textPaint)
    }

    private fun drawStatusToast(canvas: Canvas, w: Float, h: Float, message: String) {
        val boxW = min(w * 0.86f, 320f * density)
        val boxH = 38f * density
        val left = (w - boxW) * 0.5f
        val top = h - 64f * density
        reusableRect.set(left, top, left + boxW, top + boxH)

        fillPaint.color = Color.argb(238, 16, 22, 34)
        canvas.drawRoundRect(reusableRect, 10f * density, 10f * density, fillPaint)
        strokePaint.color = Color.rgb(34, 211, 238)
        strokePaint.strokeWidth = 1.2f * density
        canvas.drawRoundRect(reusableRect, 10f * density, 10f * density, strokePaint)

        textPaint.textAlign = Paint.Align.CENTER
        textPaint.textSize = 12.5f * density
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
                engine.onTouchEnd()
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
