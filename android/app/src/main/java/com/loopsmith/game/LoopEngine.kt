package com.loopsmith.game

import android.content.Context
import android.content.SharedPreferences
import android.graphics.Color
import android.graphics.RectF
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

enum class EngineState {
    PLAYING,
    GAME_OVER
}

enum class NodeType(val basePoints: Int, val coinReward: Int, val radiusDp: Float) {
    CYAN(basePoints = 100, coinReward = 1, radiusDp = 12f),
    GOLD(basePoints = 350, coinReward = 4, radiusDp = 14f),
    MAGENTA_PULSE(basePoints = 200, coinReward = 2, radiusDp = 15f),
    RED_HAZARD(basePoints = 0, coinReward = 0, radiusDp = 14f)
}

enum class TempoWave {
    ESCALATING_HAZARDS,
    GOLD_RUSH
}

data class Point2D(var x: Float, var y: Float) {
    fun copyPt(): Point2D = Point2D(x, y)

    fun distanceSqTo(other: Point2D): Float {
        val dx = x - other.x
        val dy = y - other.y
        return dx * dx + dy * dy
    }

    fun distanceTo(other: Point2D): Float = kotlin.math.sqrt(distanceSqTo(other))
}

data class GameNode(
    val id: Long,
    val pos: Point2D,
    var vel: Point2D,
    var type: NodeType,
    val radius: Float,
    var phase: Float,
    var rotation: Float = 0f,
    var spawnGraceTimer: Float = 0.65f
)

data class ParticleFX(
    var x: Float,
    var y: Float,
    var vx: Float,
    var vy: Float,
    var radius: Float,
    var color: Int,
    var life: Float,
    val maxLife: Float
)

data class FloatingCallout(
    val text: String,
    var x: Float,
    var y: Float,
    var vy: Float,
    val color: Int,
    var life: Float,
    val maxLife: Float,
    val scale: Float = 1f
)

data class ShockwaveFX(
    val x: Float,
    val y: Float,
    var radius: Float,
    val maxRadius: Float,
    val color: Int,
    var life: Float,
    val maxLife: Float
)

data class ZapArcFX(
    val x1: Float,
    val y1: Float,
    val x2: Float,
    val y2: Float,
    val color: Int,
    var life: Float,
    val maxLife: Float
)

data class LoopFlashFX(
    val vertices: List<Point2D>,
    val fillColor: Int,
    val strokeColor: Int,
    var life: Float,
    val maxLife: Float
)

interface MonetizationHost {
    fun requestPurchase(productId: String)
    fun requestRewardedAction(actionType: RewardedActionType, onGranted: () -> Unit)
}

class LoopEngine(
    context: Context,
    private val density: Float,
    private val soundManager: SoundManager,
    private val hapticManager: HapticManager,
    private val monetizationManager: MonetizationManager,
    private val monetizationHost: MonetizationHost
) {

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val lock = Any()

    // Persistent metrics
    var highScore: Int = prefs.getInt(KEY_HIGH_SCORE, 0)
        private set
    var totalCoins: Int = prefs.getInt(KEY_TOTAL_COINS, 0)
        private set
    var runCount: Int = prefs.getInt(KEY_RUN_COUNT, 0)
        private set

    // Live arena dimensions
    private var width = 0f
    private var height = 0f
    private var nextNodeId = 1L

    // Game & Shop modal state
    var state: EngineState = EngineState.PLAYING
        private set
    var isShopOpen: Boolean = false
        private set
    var gameOverReason: String = ""
        private set

    var score: Int = 0
        private set
    var runCoins: Int = 0
        private set
    var combo: Int = 1
        private set
    var comboTimer: Float = 0f
    val comboWindowSec: Float = 4.0f

    // Overload & Fever
    var overloadProgress: Float = 0f
        private set
    var feverProgress: Float = 0f
        private set
    var feverTimeRemaining: Float = 0f
        private set
    val feverDurationSec: Float = 8.0f

    // Monetization & Boost states
    var reviveUsedThisRun: Boolean = false
        private set
    var coinsDoubledThisRun: Boolean = false
        private set
    var mythicArmedForNextRun: Boolean = false
        private set
    var mythicActiveThisRun: Boolean = false
        private set

    // Tempo wave cycle: 45s escalating hazards + 15s hazard-free Gold Rush
    var waveNumber: Int = 1
        private set
    var currentWave: TempoWave = TempoWave.ESCALATING_HAZARDS
        private set
    var waveTimeRemaining: Float = 45f
        private set
    private var cycleElapsedSec = 0f

    // Juice timers
    var timeSec: Float = 0f
        private set
    var hitStopTimer: Float = 0f
        private set
    var shakeAmplitude: Float = 0f
        private set
    var shakeX: Float = 0f
        private set
    var shakeY: Float = 0f

    var statusToast: String? = null
        private set
    private var statusToastTimer = 0f

    // Interactive touch bounds
    val playAgainRect = RectF()
    val muteButtonRect = RectF()
    val shopButtonRect = RectF()
    val reviveAdRect = RectF()
    val doubleCoinsAdRect = RectF()
    val mythicUpgradeGameOverRect = RectF()
    val gameOverShopRect = RectF()

    // Shop modal bounds
    val shopCloseRect = RectF()
    val shopVipRect = RectF()
    val shopSparks10Rect = RectF()
    val shopSparks50Rect = RectF()
    val shopCoins5000Rect = RectF()
    val shopMythicSparksRect = RectF()
    val shopMythicAdRect = RectF()

    // Entities & FX
    val lassoPath = ArrayList<Point2D>(256)
    val nodes = ArrayList<GameNode>(32)
    val particles = ArrayList<ParticleFX>(256)
    val callouts = ArrayList<FloatingCallout>(32)
    val shockwaves = ArrayList<ShockwaveFX>(16)
    val zapArcs = ArrayList<ZapArcFX>(24)
    val loopFlashes = ArrayList<LoopFlashFX>(12)

    private var isDrawing = false
    private var trailTickCount = 0
    private val grazedHazardIds = HashSet<Long>()
    private var nodeSpawnTimer = 0.35f
    private var hazardSpawnTimer = 1.4f

    init {
        soundManager.setMuted(prefs.getBoolean(KEY_MUTED, false))
    }

    fun isVip(): Boolean = monetizationManager.isVip()

    fun getSparks(): Int = monetizationManager.getSparksBalance()

    fun isOnline(): Boolean = monetizationManager.isOnline()

    fun isRewardedAvailable(): Boolean = monetizationManager.isRewardedActionAvailable()

    fun getPriceLabel(productId: String, fallback: String): String =
        monetizationManager.getFormattedPrice(productId, fallback)

    fun showToast(message: String) {
        synchronized(lock) {
            statusToast = message
            statusToastTimer = 2.6f
        }
    }

    fun creditPurchasedCoins(coinsDelta: Int) {
        if (coinsDelta <= 0) return
        synchronized(lock) {
            totalCoins += coinsDelta
            prefs.edit().putInt(KEY_TOTAL_COINS, totalCoins).apply()
        }
    }

    fun setArenaSize(w: Float, h: Float) {
        synchronized(lock) {
            val firstInit = (width <= 0f || height <= 0f) && w > 0f && h > 0f
            width = w
            height = h
            if (firstInit) {
                startNewRunInternal()
            }
        }
    }

    fun startNewRun() {
        synchronized(lock) {
            startNewRunInternal()
        }
    }

    private fun startNewRunInternal() {
        state = EngineState.PLAYING
        isShopOpen = false
        gameOverReason = ""
        score = 0
        runCoins = 0
        combo = 1
        comboTimer = 0f
        overloadProgress = 0f
        reviveUsedThisRun = false
        coinsDoubledThisRun = false

        mythicActiveThisRun = mythicArmedForNextRun
        mythicArmedForNextRun = false

        feverProgress = if (mythicActiveThisRun) 0.50f else 0f
        feverTimeRemaining = 0f
        waveNumber = 1
        currentWave = TempoWave.ESCALATING_HAZARDS
        cycleElapsedSec = 0f
        waveTimeRemaining = ESCALATING_WAVE_SEC
        hitStopTimer = 0f
        shakeAmplitude = 0f
        shakeX = 0f
        shakeY = 0f

        lassoPath.clear()
        nodes.clear()
        particles.clear()
        callouts.clear()
        shockwaves.clear()
        zapArcs.clear()
        loopFlashes.clear()
        grazedHazardIds.clear()
        isDrawing = false
        trailTickCount = 0
        nodeSpawnTimer = 0.25f
        hazardSpawnTimer = 1.2f

        runCount += 1
        prefs.edit().putInt(KEY_RUN_COUNT, runCount).apply()

        if (width > 0f && height > 0f) {
            repeat(6) { spawnStandardOrBonusNode() }
            repeat(2) { spawnHazardNode() }
            if (mythicActiveThisRun) {
                callouts.add(
                    FloatingCallout(
                        text = "MYTHIC OVERDRIVE 1.5x!",
                        x = width * 0.5f,
                        y = height * 0.34f,
                        vy = -28f * density,
                        color = Color.rgb(232, 121, 249),
                        life = 1.3f,
                        maxLife = 1.3f,
                        scale = 1.25f
                    )
                )
            }
        }
    }

    fun handleBackPressed(): Boolean {
        synchronized(lock) {
            if (isShopOpen) {
                isShopOpen = false
                return true
            }
            if (state == EngineState.GAME_OVER) {
                startNewRunInternal()
                return true
            }
            return false
        }
    }

    fun update(dt: Float) {
        synchronized(lock) {
            if (width <= 0f || height <= 0f) return
            timeSec += dt

            if (statusToastTimer > 0f) {
                statusToastTimer -= dt
                if (statusToastTimer <= 0f) statusToast = null
            }

            if (shakeAmplitude > 0.1f) {
                shakeX = (Random.nextFloat() * 2f - 1f) * shakeAmplitude
                shakeY = (Random.nextFloat() * 2f - 1f) * shakeAmplitude
                shakeAmplitude *= max(0f, 1f - dt * 15f)
            } else {
                shakeAmplitude = 0f
                shakeX = 0f
                shakeY = 0f
            }

            updateVisualFX(dt)

            if (state != EngineState.PLAYING || isShopOpen) return

            if (hitStopTimer > 0f) {
                hitStopTimer = max(0f, hitStopTimer - dt)
                return
            }

            if (combo > 1) {
                comboTimer -= dt
                if (comboTimer <= 0f) {
                    combo = 1
                    comboTimer = 0f
                }
            }

            if (feverTimeRemaining > 0f) {
                feverTimeRemaining = max(0f, feverTimeRemaining - dt)
                feverProgress = (feverTimeRemaining / feverDurationSec).coerceIn(0f, 1f)
            }

            cycleElapsedSec += dt
            if (cycleElapsedSec >= FULL_CYCLE_SEC) {
                cycleElapsedSec -= FULL_CYCLE_SEC
                waveNumber += 1
            }

            val prevWave = currentWave
            if (cycleElapsedSec < ESCALATING_WAVE_SEC) {
                currentWave = TempoWave.ESCALATING_HAZARDS
                waveTimeRemaining = ESCALATING_WAVE_SEC - cycleElapsedSec
            } else {
                currentWave = TempoWave.GOLD_RUSH
                waveTimeRemaining = FULL_CYCLE_SEC - cycleElapsedSec
            }

            if (prevWave != currentWave) {
                if (currentWave == TempoWave.GOLD_RUSH) {
                    convertHazardsToGold(announce = "GOLD RUSH · 15s")
                } else {
                    callouts.add(
                        FloatingCallout(
                            text = "WAVE $waveNumber",
                            x = width * 0.5f,
                            y = height * 0.30f,
                            vy = -28f * density,
                            color = Color.rgb(34, 211, 238),
                            life = 1.2f,
                            maxLife = 1.2f,
                            scale = 1.35f
                        )
                    )
                }
            }

            val nonHazardCount = nodes.count { it.type != NodeType.RED_HAZARD }
            val hazardCount = nodes.size - nonHazardCount
            val maxNonHazards = 16

            nodeSpawnTimer -= dt
            if (nodeSpawnTimer <= 0f && nonHazardCount < maxNonHazards) {
                spawnStandardOrBonusNode()
                nodeSpawnTimer = if (currentWave == TempoWave.GOLD_RUSH) {
                    0.34f
                } else {
                    max(0.45f, 0.95f - waveNumber * 0.05f)
                }
            }

            if (currentWave == TempoWave.ESCALATING_HAZARDS && feverTimeRemaining <= 0f) {
                val hazardCap = min(9, 2 + waveNumber + (cycleElapsedSec / 14f).toInt())
                hazardSpawnTimer -= dt
                if (hazardSpawnTimer <= 0f && hazardCount < hazardCap) {
                    spawnHazardNode()
                    hazardSpawnTimer = max(1.1f, 3.0f - waveNumber * 0.18f)
                }
            }

            val crowdThreshold = 7
            if (nonHazardCount > crowdThreshold) {
                val excess = nonHazardCount - crowdThreshold
                val fillRate = 0.014f + excess * 0.011f
                overloadProgress = (overloadProgress + fillRate * dt).coerceAtMost(1f)
            } else {
                overloadProgress = max(0f, overloadProgress - 0.025f * dt)
            }

            if (overloadProgress >= 1f) {
                triggerGameOver("ARENA OVERLOAD")
                return
            }

            val marginX = 28f * density
            val marginTop = 94f * density
            val marginBot = 34f * density
            val speedScale = if (currentWave == TempoWave.GOLD_RUSH) 1.15f else 1f + (waveNumber - 1) * 0.08f

            for (node in nodes) {
                if (node.spawnGraceTimer > 0f) {
                    node.spawnGraceTimer = max(0f, node.spawnGraceTimer - dt)
                }
                node.pos.x += node.vel.x * dt * speedScale
                node.pos.y += node.vel.y * dt * speedScale
                node.rotation = (node.rotation + 75f * dt) % 360f

                if (node.pos.x < marginX + node.radius) {
                    node.pos.x = marginX + node.radius
                    node.vel.x = abs(node.vel.x)
                } else if (node.pos.x > width - marginX - node.radius) {
                    node.pos.x = width - marginX - node.radius
                    node.vel.x = -abs(node.vel.x)
                }

                if (node.pos.y < marginTop + node.radius) {
                    node.pos.y = marginTop + node.radius
                    node.vel.y = abs(node.vel.y)
                } else if (node.pos.y > height - marginBot - node.radius) {
                    node.pos.y = height - marginBot - node.radius
                    node.vel.y = -abs(node.vel.y)
                }
            }

            if (isDrawing && lassoPath.isNotEmpty()) {
                checkActiveLassoHazards()
            }
        }
    }

    fun onTouchStart(x: Float, y: Float) {
        synchronized(lock) {
            if (isShopOpen) {
                handleShopTouch(x, y)
                return
            }

            if (muteButtonRect.contains(x, y)) {
                val nowMuted = soundManager.toggleMute()
                prefs.edit().putBoolean(KEY_MUTED, nowMuted).apply()
                return
            }

            if (shopButtonRect.contains(x, y)) {
                isShopOpen = true
                isDrawing = false
                lassoPath.clear()
                return
            }

            if (state == EngineState.GAME_OVER) {
                handleGameOverTouch(x, y)
                return
            }

            isDrawing = true
            lassoPath.clear()
            lassoPath.add(Point2D(x, y))
            grazedHazardIds.clear()
            trailTickCount = 0
        }
    }

    fun onTouchMove(x: Float, y: Float) {
        synchronized(lock) {
            if (state != EngineState.PLAYING || isShopOpen || !isDrawing || lassoPath.isEmpty()) return

            val pt = Point2D(x, y)
            val minSeg = 12f * density
            val last = lassoPath.last()
            if (last.distanceSqTo(pt) < minSeg * minSeg) return

            lassoPath.add(pt)
            trailTickCount++
            if (trailTickCount % 2 == 0) {
                soundManager.playTrailTick((trailTickCount / 2) % 8)
            }

            if (checkSegmentHazards(last, pt)) {
                return
            }

            val minAreaSq = (38f * density) * (38f * density)
            val snapRadius = 26f * density
            val minPerimeter = 140f * density

            val selfLoop = findSelfIntersection(lassoPath, minLoopVertices = 5, minLoopArea = minAreaSq)
            if (selfLoop != null) {
                resolveClosedLoop(selfLoop)
                return
            }

            val snapLoop = checkStartSnapClosure(lassoPath, snapRadius, minPerimeter, minAreaSq)
            if (snapLoop != null) {
                resolveClosedLoop(snapLoop)
                return
            }

            if (lassoPath.size > 160) {
                lassoPath.removeAt(0)
            }
        }
    }

    fun onTouchEnd() {
        synchronized(lock) {
            isDrawing = false
            lassoPath.clear()
            grazedHazardIds.clear()
        }
    }

    private fun handleGameOverTouch(x: Float, y: Float) {
        when {
            playAgainRect.contains(x, y) -> startNewRunInternal()
            gameOverShopRect.contains(x, y) -> isShopOpen = true
            !reviveUsedThisRun && !reviveAdRect.isEmpty && reviveAdRect.contains(x, y) -> {
                monetizationHost.requestRewardedAction(RewardedActionType.REVIVE) {
                    grantReviveInternal()
                }
            }
            !coinsDoubledThisRun && runCoins > 0 && !doubleCoinsAdRect.isEmpty && doubleCoinsAdRect.contains(x, y) -> {
                monetizationHost.requestRewardedAction(RewardedActionType.DOUBLE_COINS) {
                    grantDoubleCoinsInternal()
                }
            }
            !mythicArmedForNextRun && !mythicUpgradeGameOverRect.isEmpty && mythicUpgradeGameOverRect.contains(x, y) -> {
                monetizationHost.requestRewardedAction(RewardedActionType.MYTHIC_UPGRADE) {
                    grantMythicUpgradeInternal()
                }
            }
        }
    }

    private fun handleShopTouch(x: Float, y: Float) {
        when {
            shopCloseRect.contains(x, y) -> {
                isShopOpen = false
            }
            shopVipRect.contains(x, y) -> {
                monetizationHost.requestPurchase(MonetizationManager.PRODUCT_VIP_FOUNDER)
            }
            shopSparks10Rect.contains(x, y) -> {
                monetizationHost.requestPurchase(MonetizationManager.PRODUCT_SPARKS_10)
            }
            shopSparks50Rect.contains(x, y) -> {
                monetizationHost.requestPurchase(MonetizationManager.PRODUCT_SPARKS_50)
            }
            shopCoins5000Rect.contains(x, y) -> {
                monetizationHost.requestPurchase(MonetizationManager.PRODUCT_COINS_5000)
            }
            shopMythicSparksRect.contains(x, y) -> {
                if (mythicArmedForNextRun || mythicActiveThisRun) {
                    showToast("Mythic Overdrive already active")
                } else if (monetizationManager.spendSparks(10)) {
                    grantMythicUpgradeInternal()
                } else {
                    showToast("Need 10 Sparks")
                }
            }
            shopMythicAdRect.contains(x, y) -> {
                if (mythicArmedForNextRun || mythicActiveThisRun) {
                    showToast("Mythic Overdrive already active")
                } else {
                    monetizationHost.requestRewardedAction(RewardedActionType.MYTHIC_UPGRADE) {
                        grantMythicUpgradeInternal()
                    }
                }
            }
        }
    }

    private fun grantReviveInternal() {
        synchronized(lock) {
            if (state != EngineState.GAME_OVER || reviveUsedThisRun) return
            reviveUsedThisRun = true
            state = EngineState.PLAYING
            overloadProgress = min(overloadProgress, 0.30f)
            lassoPath.clear()
            isDrawing = false
            grazedHazardIds.clear()

            for (node in nodes) {
                if (node.type == NodeType.RED_HAZARD) {
                    node.type = NodeType.GOLD
                    node.spawnGraceTimer = 1.5f
                    spawnBurst(node.pos.x, node.pos.y, Color.rgb(250, 204, 21), 12)
                }
            }

            shockwaves.add(
                ShockwaveFX(
                    x = width * 0.5f,
                    y = height * 0.5f,
                    radius = 12f,
                    maxRadius = width * 0.7f,
                    color = Color.rgb(250, 204, 21),
                    life = 0.5f,
                    maxLife = 0.5f
                )
            )
            callouts.add(
                FloatingCallout(
                    text = "REVIVED!",
                    x = width * 0.5f,
                    y = height * 0.36f,
                    vy = -30f * density,
                    color = Color.rgb(250, 204, 21),
                    life = 1.1f,
                    maxLife = 1.1f,
                    scale = 1.3f
                )
            )
            soundManager.playFeverFanfare()
            hapticManager.vibrateLoopClosure()
        }
    }

    private fun grantDoubleCoinsInternal() {
        synchronized(lock) {
            if (coinsDoubledThisRun || runCoins <= 0) return
            coinsDoubledThisRun = true
            val bonus = runCoins
            runCoins += bonus
            totalCoins += bonus
            prefs.edit().putInt(KEY_TOTAL_COINS, totalCoins).apply()
            soundManager.playFeverFanfare()
            showToast("+$bonus Bonus Coins Added!")
        }
    }

    private fun grantMythicUpgradeInternal() {
        synchronized(lock) {
            if (state == EngineState.PLAYING) {
                mythicActiveThisRun = true
                feverProgress = max(feverProgress, 0.50f)
                showToast("Mythic Overdrive Active (1.5x Score)!")
            } else {
                mythicArmedForNextRun = true
                showToast("Mythic Overdrive Armed for Next Run!")
            }
            soundManager.playFeverFanfare()
        }
    }

    private fun checkActiveLassoHazards() {
        val tip = lassoPath.last()
        val prev = if (lassoPath.size >= 2) lassoPath[lassoPath.size - 2] else tip
        checkSegmentHazards(prev, tip)
    }

    private fun checkSegmentHazards(segA: Point2D, segB: Point2D): Boolean {
        val grazeDistance = 18f * density

        for (node in nodes) {
            if (node.type != NodeType.RED_HAZARD || node.spawnGraceTimer > 0f) continue

            val distSq = pointToSegmentDistanceSq(node.pos, segA, segB)
            val hitRadius = node.radius + 3.5f * density
            if (distSq <= hitRadius * hitRadius) {
                spawnBurst(node.pos.x, node.pos.y, Color.rgb(255, 59, 92), 28)
                triggerGameOver("HAZARD COLLISION")
                return true
            }

            val grazeOuter = node.radius + grazeDistance
            if (distSq <= grazeOuter * grazeOuter && grazedHazardIds.add(node.id)) {
                val mythicScoreMult = if (mythicActiveThisRun) 1.5f else 1f
                val grazeBonus = (75 * combo * mythicScoreMult).toInt()
                score += grazeBonus
                if (feverTimeRemaining <= 0f) {
                    addFeverCharge(0.06f)
                }
                callouts.add(
                    FloatingCallout(
                        text = "+2x GRAZE",
                        x = node.pos.x,
                        y = node.pos.y - 16f * density,
                        vy = -48f * density,
                        color = Color.rgb(250, 204, 21),
                        life = 0.85f,
                        maxLife = 0.85f,
                        scale = 1.05f
                    )
                )
                soundManager.playGrazeTick(combo)
                hapticManager.vibrateGraze()
            }
        }
        return false
    }

    private fun resolveClosedLoop(polygon: List<Point2D>) {
        val centroid = computeCentroid(polygon)
        val trailColor = getComboTrailColor()
        loopFlashes.add(
            LoopFlashFX(
                vertices = polygon,
                fillColor = Color.argb(65, Color.red(trailColor), Color.green(trailColor), Color.blue(trailColor)),
                strokeColor = Color.WHITE,
                life = 0.42f,
                maxLife = 0.42f
            )
        )

        val initiallyCaptured = ArrayList<GameNode>()
        for (i in nodes.size - 1 downTo 0) {
            val node = nodes[i]
            if (node.type != NodeType.RED_HAZARD && isPointInPolygon(node.pos, polygon)) {
                initiallyCaptured.add(node)
                nodes.removeAt(i)
            }
        }

        if (initiallyCaptured.isEmpty()) {
            soundManager.playEmptyLoop()
            lassoPath.clear()
            isDrawing = false
            grazedHazardIds.clear()
            return
        }

        val poppedAll = ArrayList<GameNode>(initiallyCaptured.size * 2)
        val pulseQueue = ArrayDeque<GameNode>()
        for (n in initiallyCaptured) {
            poppedAll.add(n)
            if (n.type == NodeType.MAGENTA_PULSE) {
                pulseQueue.addLast(n)
            }
        }

        var hadChainReaction = false
        val zapRadiusDp = if (mythicActiveThisRun) 195f else 155f
        val zapRadiusSq = (zapRadiusDp * density) * (zapRadiusDp * density)

        while (pulseQueue.isNotEmpty()) {
            val source = pulseQueue.removeFirst()
            shockwaves.add(
                ShockwaveFX(
                    x = source.pos.x,
                    y = source.pos.y,
                    radius = 10f,
                    maxRadius = zapRadiusDp * density,
                    color = Color.rgb(232, 121, 249),
                    life = 0.36f,
                    maxLife = 0.36f
                )
            )

            for (i in nodes.size - 1 downTo 0) {
                val candidate = nodes[i]
                if (candidate.type == NodeType.RED_HAZARD) continue
                if (source.pos.distanceSqTo(candidate.pos) <= zapRadiusSq) {
                    hadChainReaction = true
                    nodes.removeAt(i)
                    poppedAll.add(candidate)
                    zapArcs.add(
                        ZapArcFX(
                            x1 = source.pos.x,
                            y1 = source.pos.y,
                            x2 = candidate.pos.x,
                            y2 = candidate.pos.y,
                            color = Color.rgb(240, 171, 252),
                            life = 0.32f,
                            maxLife = 0.32f
                        )
                    )
                    if (candidate.type == NodeType.MAGENTA_PULSE) {
                        pulseQueue.addLast(candidate)
                    }
                }
            }
        }

        val totalPopped = poppedAll.size
        combo = (combo + totalPopped).coerceAtMost(30)
        comboTimer = comboWindowSec

        val feverMultiplier = if (feverTimeRemaining > 0f) 2 else 1
        val mythicScoreMult = if (mythicActiveThisRun) 1.5f else 1f
        val vipCoinMultiplier = if (monetizationManager.isVip()) 1.25f else 1f

        var rawPoints = 0
        var baseCoins = 0

        for (n in poppedAll) {
            rawPoints += n.type.basePoints
            baseCoins += n.type.coinReward
            spawnBurst(n.pos.x, n.pos.y, colorForNodeType(n.type), 16)
        }

        val totalGain = (rawPoints * combo * feverMultiplier * mythicScoreMult).toInt()
        val coinsEarned = ceil(baseCoins * feverMultiplier * vipCoinMultiplier).toInt()

        score += totalGain
        runCoins += coinsEarned
        totalCoins += coinsEarned
        if (score > highScore) {
            highScore = score
        }
        prefs.edit()
            .putInt(KEY_HIGH_SCORE, highScore)
            .putInt(KEY_TOTAL_COINS, totalCoins)
            .apply()

        val overloadDrain = 0.14f + totalPopped * 0.055f
        overloadProgress = max(0f, overloadProgress - overloadDrain)

        if (feverTimeRemaining <= 0f) {
            addFeverCharge(0.08f + totalPopped * 0.055f)
        }

        if (totalPopped >= 3 || hadChainReaction) {
            hitStopTimer = 0.040f
            shakeAmplitude = min(14f, 4f + totalPopped * 1.8f) * density
        } else {
            shakeAmplitude = 3.5f * density
        }

        shockwaves.add(
            ShockwaveFX(
                x = centroid.x,
                y = centroid.y,
                radius = 12f,
                maxRadius = (80f + totalPopped * 14f) * density,
                color = trailColor,
                life = 0.38f,
                maxLife = 0.38f
            )
        )

        val label = buildString {
            append("+").append(totalGain)
            if (combo > 1) append(" x").append(combo)
            if (hadChainReaction) append(" ZAP!")
        }
        callouts.add(
            FloatingCallout(
                text = label,
                x = centroid.x,
                y = centroid.y,
                vy = -52f * density,
                color = if (totalPopped >= 3) Color.rgb(250, 204, 21) else Color.WHITE,
                life = 0.92f,
                maxLife = 0.92f,
                scale = if (totalPopped >= 3) 1.22f else 1f
            )
        )

        soundManager.playPopChime(combo, totalPopped, hadChainReaction)
        hapticManager.vibrateLoopClosure()

        lassoPath.clear()
        isDrawing = false
        grazedHazardIds.clear()
    }

    private fun addFeverCharge(delta: Float) {
        feverProgress = (feverProgress + delta).coerceAtMost(1f)
        if (feverProgress >= 1f) {
            feverTimeRemaining = feverDurationSec
            convertHazardsToGold(announce = "FEVER MODE · 8s")
            soundManager.playFeverFanfare()
            shakeAmplitude = 10f * density
        }
    }

    private fun convertHazardsToGold(announce: String) {
        for (node in nodes) {
            if (node.type == NodeType.RED_HAZARD) {
                node.type = NodeType.GOLD
                spawnBurst(node.pos.x, node.pos.y, Color.rgb(250, 204, 21), 14)
            }
        }
        callouts.add(
            FloatingCallout(
                text = announce,
                x = width * 0.5f,
                y = height * 0.34f,
                vy = -30f * density,
                color = Color.rgb(250, 204, 21),
                life = 1.35f,
                maxLife = 1.35f,
                scale = 1.35f
            )
        )
    }

    private fun triggerGameOver(reason: String) {
        state = EngineState.GAME_OVER
        gameOverReason = reason
        isDrawing = false
        lassoPath.clear()
        grazedHazardIds.clear()
        shakeAmplitude = 18f * density

        if (score > highScore) {
            highScore = score
        }
        prefs.edit()
            .putInt(KEY_HIGH_SCORE, highScore)
            .putInt(KEY_TOTAL_COINS, totalCoins)
            .apply()

        soundManager.playGameOverThud()
        hapticManager.vibrateCollision()
    }

    private fun spawnStandardOrBonusNode() {
        val marginX = 42f * density
        val marginTop = 108f * density
        val marginBot = 50f * density
        val x = marginX + Random.nextFloat() * max(40f, width - marginX * 2f)
        val y = marginTop + Random.nextFloat() * max(40f, height - marginTop - marginBot)

        val roll = Random.nextFloat()
        val type = when {
            currentWave == TempoWave.GOLD_RUSH -> {
                if (roll < 0.55f) NodeType.GOLD
                else if (roll < 0.72f) NodeType.MAGENTA_PULSE
                else NodeType.CYAN
            }
            roll < 0.14f -> NodeType.MAGENTA_PULSE
            roll < 0.32f -> NodeType.GOLD
            else -> NodeType.CYAN
        }

        val speed = (28f + Random.nextFloat() * 38f) * density
        val angle = Random.nextFloat() * 2f * PI.toFloat()
        nodes.add(
            GameNode(
                id = nextNodeId++,
                pos = Point2D(x, y),
                vel = Point2D(cos(angle) * speed, sin(angle) * speed),
                type = type,
                radius = type.radiusDp * density,
                phase = Random.nextFloat() * 6.28f
            )
        )
    }

    private fun spawnHazardNode() {
        val marginX = 46f * density
        val marginTop = 110f * density
        val marginBot = 54f * density
        val x = marginX + Random.nextFloat() * max(40f, width - marginX * 2f)
        val y = marginTop + Random.nextFloat() * max(40f, height - marginTop - marginBot)

        val speed = (72f + Random.nextFloat() * 48f) * density
        val angle = Random.nextFloat() * 2f * PI.toFloat()
        nodes.add(
            GameNode(
                id = nextNodeId++,
                pos = Point2D(x, y),
                vel = Point2D(cos(angle) * speed, sin(angle) * speed),
                type = NodeType.RED_HAZARD,
                radius = NodeType.RED_HAZARD.radiusDp * density,
                phase = Random.nextFloat() * 6.28f
            )
        )
    }

    private fun spawnBurst(x: Float, y: Float, color: Int, count: Int) {
        for (i in 0 until count) {
            val a = Random.nextFloat() * 2f * PI.toFloat()
            val sp = (65f + Random.nextFloat() * 210f) * density
            val life = 0.25f + Random.nextFloat() * 0.34f
            particles.add(
                ParticleFX(
                    x = x,
                    y = y,
                    vx = cos(a) * sp,
                    vy = sin(a) * sp,
                    radius = (2.2f + Random.nextFloat() * 3.2f) * density,
                    color = color,
                    life = life,
                    maxLife = life
                )
            )
        }
    }

    private fun updateVisualFX(dt: Float) {
        for (i in particles.size - 1 downTo 0) {
            val p = particles[i]
            p.x += p.vx * dt
            p.y += p.vy * dt
            p.vx *= 0.93f
            p.vy *= 0.93f
            p.life -= dt
            if (p.life <= 0f) particles.removeAt(i)
        }
        for (i in callouts.size - 1 downTo 0) {
            val c = callouts[i]
            c.y += c.vy * dt
            c.life -= dt
            if (c.life <= 0f) callouts.removeAt(i)
        }
        for (i in shockwaves.size - 1 downTo 0) {
            val s = shockwaves[i]
            s.life -= dt
            val prog = 1f - (s.life / s.maxLife).coerceIn(0f, 1f)
            s.radius = s.maxRadius * prog
            if (s.life <= 0f) shockwaves.removeAt(i)
        }
        for (i in zapArcs.size - 1 downTo 0) {
            zapArcs[i].life -= dt
            if (zapArcs[i].life <= 0f) zapArcs.removeAt(i)
        }
        for (i in loopFlashes.size - 1 downTo 0) {
            loopFlashes[i].life -= dt
            if (loopFlashes[i].life <= 0f) loopFlashes.removeAt(i)
        }
    }

    fun getComboTrailColor(): Int {
        if (monetizationManager.isVip()) {
            val hue = (timeSec * 140f) % 360f
            return Color.HSVToColor(floatArrayOf(hue, 0.88f, 1.0f))
        }
        if (feverTimeRemaining > 0f || combo >= 10) return Color.rgb(232, 121, 249)
        if (combo >= 6) return Color.rgb(250, 204, 21)
        if (combo >= 3) return Color.rgb(52, 211, 153)
        return Color.rgb(34, 211, 238)
    }

    fun colorForNodeType(type: NodeType): Int = when (type) {
        NodeType.CYAN -> Color.rgb(34, 211, 238)
        NodeType.GOLD -> Color.rgb(250, 204, 21)
        NodeType.MAGENTA_PULSE -> Color.rgb(232, 121, 249)
        NodeType.RED_HAZARD -> Color.rgb(255, 59, 92)
    }

    private fun segmentsIntersect(a: Point2D, b: Point2D, c: Point2D, d: Point2D): Point2D? {
        val rx = b.x - a.x
        val ry = b.y - a.y
        val sx = d.x - c.x
        val sy = d.y - c.y
        val denom = rx * sy - ry * sx
        if (abs(denom) < 1e-5f) return null

        val qpx = c.x - a.x
        val qpy = c.y - a.y
        val t = (qpx * sy - qpy * sx) / denom
        val u = (qpx * ry - qpy * rx) / denom

        return if (t in 0f..1f && u in 0f..1f) {
            Point2D(a.x + t * rx, a.y + t * ry)
        } else {
            null
        }
    }

    private fun findSelfIntersection(
        trail: List<Point2D>,
        minLoopVertices: Int,
        minLoopArea: Float
    ): List<Point2D>? {
        val n = trail.size
        if (n < 5) return null
        val lastA = trail[n - 2]
        val lastB = trail[n - 1]
        for (i in 0..(n - 4)) {
            val hit = segmentsIntersect(trail[i], trail[i + 1], lastA, lastB)
            if (hit != null) {
                val poly = ArrayList<Point2D>(n - i + 1)
                poly.add(hit.copyPt())
                for (k in (i + 1) until (n - 1)) {
                    poly.add(trail[k].copyPt())
                }
                poly.add(hit.copyPt())
                if (poly.size - 1 >= minLoopVertices && computePolygonArea(poly) >= minLoopArea) {
                    return poly
                }
            }
        }
        return null
    }

    private fun checkStartSnapClosure(
        trail: List<Point2D>,
        snapRadius: Float,
        minPerimeter: Float,
        minLoopArea: Float
    ): List<Point2D>? {
        val n = trail.size
        if (n < 8) return null
        val first = trail[0]
        val last = trail[n - 1]
        if (first.distanceSqTo(last) > snapRadius * snapRadius) return null

        var perimeter = 0f
        for (i in 0 until n - 1) {
            perimeter += trail[i].distanceTo(trail[i + 1])
        }
        if (perimeter < minPerimeter) return null

        val poly = ArrayList<Point2D>(n + 1)
        for (p in trail) poly.add(p.copyPt())
        poly.add(first.copyPt())
        return if (computePolygonArea(poly) >= minLoopArea) poly else null
    }

    private fun computePolygonArea(polygon: List<Point2D>): Float {
        if (polygon.size < 3) return 0f
        var sum = 0f
        for (i in polygon.indices) {
            val curr = polygon[i]
            val next = polygon[(i + 1) % polygon.size]
            sum += (curr.x * next.y) - (next.x * curr.y)
        }
        return abs(sum) * 0.5f
    }

    private fun computeCentroid(polygon: List<Point2D>): Point2D {
        if (polygon.isEmpty()) return Point2D(0f, 0f)
        var signedArea = 0f
        var cx = 0f
        var cy = 0f
        for (i in polygon.indices) {
            val p0 = polygon[i]
            val p1 = polygon[(i + 1) % polygon.size]
            val cross = p0.x * p1.y - p1.x * p0.y
            signedArea += cross
            cx += (p0.x + p1.x) * cross
            cy += (p0.y + p1.y) * cross
        }
        signedArea *= 0.5f
        if (abs(signedArea) < 1e-5f) {
            var sx = 0f
            var sy = 0f
            for (p in polygon) {
                sx += p.x
                sy += p.y
            }
            return Point2D(sx / polygon.size, sy / polygon.size)
        }
        val f = 1f / (6f * signedArea)
        return Point2D(cx * f, cy * f)
    }

    private fun isPointInPolygon(point: Point2D, polygon: List<Point2D>): Boolean {
        val count = polygon.size
        if (count < 3) return false
        var inside = false
        var j = count - 1
        for (i in 0 until count) {
            val pi = polygon[i]
            val pj = polygon[j]
            val intersects = ((pi.y > point.y) != (pj.y > point.y)) &&
                (point.x < (pj.x - pi.x) * (point.y - pi.y) / ((pj.y - pi.y) + 1e-9f) + pi.x)
            if (intersects) inside = !inside
            j = i
        }
        return inside
    }

    private fun pointToSegmentDistanceSq(p: Point2D, a: Point2D, b: Point2D): Float {
        val abx = b.x - a.x
        val aby = b.y - a.y
        val lenSq = abx * abx + aby * aby
        if (lenSq < 1e-5f) return p.distanceSqTo(a)
        val apx = p.x - a.x
        val apy = p.y - a.y
        val t = max(0f, min(1f, (apx * abx + apy * aby) / lenSq))
        val px = a.x + t * abx
        val py = a.y + t * aby
        val dx = p.x - px
        val dy = p.y - py
        return dx * dx + dy * dy
    }

    companion object {
        private const val PREFS_NAME = "loopsmith_save_v1"
        private const val KEY_HIGH_SCORE = "high_score"
        private const val KEY_TOTAL_COINS = "total_coins"
        private const val KEY_RUN_COUNT = "run_count"
        private const val KEY_MUTED = "is_muted"

        private const val ESCALATING_WAVE_SEC = 45f
        private const val GOLD_RUSH_WAVE_SEC = 15f
        private const val FULL_CYCLE_SEC = ESCALATING_WAVE_SEC + GOLD_RUSH_WAVE_SEC
    }
}
