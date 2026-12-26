package com.loopsmith.game

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.RectF
import android.os.Build
import android.provider.MediaStore
import java.util.Calendar
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

data class DailyStreakSnapshot(
    val activeCycleDay: Int,
    val brokenFromDay: Int,
    val isClaimableToday: Boolean,
    val isBroken: Boolean,
    val canRestoreWithAd: Boolean,
    val claimedDaysCompleted: Int,
    val baseCoins: Int,
    val hoursUntilNextClaim: Int,
    val dayCooldownProgress: Float
)

enum class MissionType {
    SCORE_SINGLE_RUN,
    COLLECT_COINS_TOTAL,
    SURVIVE_SECONDS_RUN,
    COMPLETE_RUNS,
    TRIGGER_REVIVE,
    POP_NODES_TOTAL,
    REACH_COMBO
}

data class MissionTemplate(
    val id: String,
    val type: MissionType,
    val title: String,
    val target: Int,
    val rewardCoins: Int
)

data class ActiveMission(
    val slotIndex: Int,
    val templateId: String,
    val type: MissionType,
    val title: String,
    val target: Int,
    val progress: Int,
    val rewardCoins: Int,
    val completed: Boolean
)

enum class EngineState {
    TITLE,
    HOME,
    PLAYING,
    PAUSED,
    REVIVE_PROMPT,
    GAME_OVER,
    SHOP
}

enum class AdBreakPhase {
    NONE,
    WARNING_PILL,
    PRE_AD_COUNTDOWN,
    AD_SHOWING
}

enum class PendingRewardSource {
    NONE,
    VIP_MODE,
    SUPPLY_DROP,
    MEGA_PACK_CLAIM,
    MEGA_PACK_SKIP
}

enum class GameMode(val label: String) {
    ENDLESS("ENDLESS"),
    DAILY("DAILY 60s"),
    ZEN("ZEN")
}

enum class DrawerTab(val label: String) {
    UPGRADES("UPGRADES"),
    TRIALS("TRIALS"),
    THEMES("THEMES"),
    STORE("STORE")
}

data class NodeThemePalette(
    val fillTop: Int,
    val fillMid: Int,
    val fillBot: Int,
    val core: Int,
    val rim: Int,
    val halo: Int,
    val shard: Int
)

enum class VisualThemeId(
    val id: String,
    val displayName: String,
    val audioLabel: String,
    val cost: Int,
    val isLight: Boolean,
    val audioTheme: AudioThemeId,
    val bg: Int,
    val bgGlowCenter: Int,
    val bgGlowMid: Int,
    val polarityGlow: Int,
    val pulseGlow: Int,
    val textPrimary: Int,
    val textSecondary: Int,
    val textMuted: Int,
    val accent: Int,
    val accentSoft: Int,
    val lassoStart: Int,
    val lassoMid: Int,
    val lassoEnd: Int,
    val rippleColor: Int,
    val uiSurface: Int,
    val uiSurfaceStrong: Int,
    val uiBorder: Int,
    val uiBorderStrong: Int,
    val ctaBg: Int,
    val ctaText: Int,
    val swatchA: Int,
    val swatchB: Int,
    val swatchC: Int,
    val shareGlow: Int
) {
    OBSIDIAN_SLATE(
        id = "obsidian_slate",
        displayName = "Obsidian Slate",
        audioLabel = "GLASS HARP",
        cost = 0,
        isLight = false,
        audioTheme = AudioThemeId.OBSIDIAN_SLATE,
        bg = Color.rgb(18, 22, 30),
        bgGlowCenter = Color.argb(62, 66, 86, 118),
        bgGlowMid = Color.argb(36, 28, 36, 52),
        polarityGlow = Color.argb(46, 116, 98, 180),
        pulseGlow = Color.argb(44, 184, 146, 86),
        textPrimary = Color.rgb(247, 243, 234),
        textSecondary = Color.argb(184, 247, 243, 234),
        textMuted = Color.argb(122, 247, 243, 234),
        accent = Color.rgb(245, 196, 105),
        accentSoft = Color.argb(42, 245, 196, 105),
        lassoStart = Color.rgb(248, 250, 252),
        lassoMid = Color.rgb(248, 222, 162),
        lassoEnd = Color.rgb(245, 196, 105),
        rippleColor = Color.rgb(245, 238, 224),
        uiSurface = Color.argb(164, 18, 24, 34),
        uiSurfaceStrong = Color.argb(218, 15, 20, 29),
        uiBorder = Color.argb(34, 255, 255, 255),
        uiBorderStrong = Color.argb(58, 255, 255, 255),
        ctaBg = Color.rgb(246, 240, 228),
        ctaText = Color.rgb(20, 24, 33),
        swatchA = Color.rgb(18, 22, 30),
        swatchB = Color.rgb(110, 231, 245),
        swatchC = Color.rgb(245, 196, 105),
        shareGlow = Color.rgb(245, 196, 105)
    ),
    DAYLIGHT_PAPER(
        id = "daylight_paper",
        displayName = "Daylight Paper",
        audioLabel = "MARIMBA",
        cost = 1500,
        isLight = true,
        audioTheme = AudioThemeId.DAYLIGHT_PAPER,
        bg = Color.rgb(244, 241, 234),
        bgGlowCenter = Color.argb(190, 255, 253, 248),
        bgGlowMid = Color.argb(90, 236, 229, 214),
        polarityGlow = Color.argb(34, 130, 120, 168),
        pulseGlow = Color.argb(34, 196, 136, 78),
        textPrimary = Color.rgb(30, 34, 41),
        textSecondary = Color.argb(184, 30, 34, 41),
        textMuted = Color.argb(128, 30, 34, 41),
        accent = Color.rgb(182, 99, 53),
        accentSoft = Color.argb(34, 182, 99, 53),
        lassoStart = Color.rgb(38, 44, 54),
        lassoMid = Color.rgb(146, 98, 52),
        lassoEnd = Color.rgb(188, 114, 42),
        rippleColor = Color.rgb(48, 54, 66),
        uiSurface = Color.argb(208, 250, 247, 240),
        uiSurfaceStrong = Color.argb(238, 248, 244, 236),
        uiBorder = Color.argb(36, 30, 34, 41),
        uiBorderStrong = Color.argb(62, 30, 34, 41),
        ctaBg = Color.rgb(30, 34, 41),
        ctaText = Color.rgb(244, 241, 234),
        swatchA = Color.rgb(244, 241, 234),
        swatchB = Color.rgb(44, 122, 134),
        swatchC = Color.rgb(166, 58, 43),
        shareGlow = Color.rgb(201, 138, 58)
    ),
    BRUSHED_BRASS(
        id = "brushed_brass",
        displayName = "Brushed Brass",
        audioLabel = "RHODES",
        cost = 3000,
        isLight = false,
        audioTheme = AudioThemeId.BRUSHED_BRASS,
        bg = Color.rgb(24, 25, 28),
        bgGlowCenter = Color.argb(56, 128, 108, 78),
        bgGlowMid = Color.argb(36, 48, 44, 38),
        polarityGlow = Color.argb(36, 218, 198, 162),
        pulseGlow = Color.argb(38, 212, 162, 92),
        textPrimary = Color.rgb(243, 236, 224),
        textSecondary = Color.argb(178, 243, 236, 224),
        textMuted = Color.argb(122, 243, 236, 224),
        accent = Color.rgb(223, 189, 130),
        accentSoft = Color.argb(42, 223, 189, 130),
        lassoStart = Color.rgb(245, 236, 218),
        lassoMid = Color.rgb(226, 194, 132),
        lassoEnd = Color.rgb(204, 158, 86),
        rippleColor = Color.rgb(232, 206, 156),
        uiSurface = Color.argb(178, 24, 25, 29),
        uiSurfaceStrong = Color.argb(226, 20, 21, 25),
        uiBorder = Color.argb(52, 223, 189, 130),
        uiBorderStrong = Color.argb(86, 223, 189, 130),
        ctaBg = Color.rgb(223, 189, 130),
        ctaText = Color.rgb(24, 25, 28),
        swatchA = Color.rgb(24, 25, 28),
        swatchB = Color.rgb(223, 189, 130),
        swatchC = Color.rgb(239, 230, 213),
        shareGlow = Color.rgb(223, 189, 130)
    ),
    DEEP_SEA_GLASS(
        id = "deep_sea_glass",
        displayName = "Deep Sea Glass",
        audioLabel = "VIBRAPHONE",
        cost = 5000,
        isLight = false,
        audioTheme = AudioThemeId.DEEP_SEA_GLASS,
        bg = Color.rgb(13, 27, 34),
        bgGlowCenter = Color.argb(66, 38, 112, 128),
        bgGlowMid = Color.argb(46, 18, 52, 64),
        polarityGlow = Color.argb(38, 138, 226, 218),
        pulseGlow = Color.argb(34, 240, 146, 128),
        textPrimary = Color.rgb(238, 246, 246),
        textSecondary = Color.argb(184, 238, 246, 246),
        textMuted = Color.argb(122, 238, 246, 246),
        accent = Color.rgb(126, 224, 214),
        accentSoft = Color.argb(42, 126, 224, 214),
        lassoStart = Color.rgb(238, 249, 248),
        lassoMid = Color.rgb(164, 234, 224),
        lassoEnd = Color.rgb(245, 198, 134),
        rippleColor = Color.rgb(158, 232, 226),
        uiSurface = Color.argb(174, 13, 27, 34),
        uiSurfaceStrong = Color.argb(226, 10, 22, 28),
        uiBorder = Color.argb(48, 126, 224, 214),
        uiBorderStrong = Color.argb(82, 126, 224, 214),
        ctaBg = Color.rgb(235, 245, 244),
        ctaText = Color.rgb(13, 27, 34),
        swatchA = Color.rgb(13, 27, 34),
        swatchB = Color.rgb(109, 228, 216),
        swatchC = Color.rgb(242, 146, 126),
        shareGlow = Color.rgb(242, 201, 125)
    );

    fun nodePalette(type: NodeType): NodeThemePalette = when (this) {
        OBSIDIAN_SLATE -> when (type) {
            NodeType.CYAN -> NodeThemePalette(
                Color.argb(122, 218, 248, 255), Color.argb(62, 92, 206, 226), Color.argb(88, 32, 92, 114),
                Color.rgb(110, 231, 245), Color.argb(144, 210, 250, 255), Color.argb(92, 110, 231, 245), Color.rgb(148, 238, 250)
            )
            NodeType.GOLD -> NodeThemePalette(
                Color.argb(128, 255, 240, 212), Color.argb(66, 245, 176, 86), Color.argb(92, 128, 74, 28),
                Color.rgb(251, 191, 99), Color.argb(144, 255, 232, 192), Color.argb(92, 251, 191, 99), Color.rgb(255, 212, 138)
            )
            NodeType.MAGENTA_PULSE -> NodeThemePalette(
                Color.argb(128, 240, 228, 255), Color.argb(66, 174, 138, 242), Color.argb(92, 84, 58, 138),
                Color.rgb(196, 165, 250), Color.argb(144, 232, 218, 255), Color.argb(92, 196, 165, 250), Color.rgb(216, 194, 255)
            )
            NodeType.PRISM -> NodeThemePalette(
                Color.argb(184, 255, 255, 255), Color.argb(86, 210, 240, 255), Color.argb(74, 220, 200, 255),
                Color.rgb(255, 255, 255), Color.argb(235, 255, 255, 255), Color.argb(148, 226, 242, 255), Color.rgb(245, 250, 255)
            )
            NodeType.RED_HAZARD -> NodeThemePalette(
                Color.argb(142, 148, 56, 70), Color.argb(190, 88, 24, 34), Color.argb(226, 38, 10, 16),
                Color.rgb(224, 82, 99), Color.argb(132, 235, 118, 130), Color.argb(68, 224, 82, 99), Color.rgb(235, 100, 114)
            )
        }
        DAYLIGHT_PAPER -> when (type) {
            NodeType.CYAN -> NodeThemePalette(
                Color.argb(235, 218, 240, 242), Color.argb(184, 104, 168, 178), Color.argb(200, 54, 114, 124),
                Color.rgb(44, 122, 134), Color.argb(214, 255, 255, 255), Color.argb(52, 44, 122, 134), Color.rgb(72, 142, 152)
            )
            NodeType.GOLD -> NodeThemePalette(
                Color.argb(240, 252, 238, 212), Color.argb(200, 214, 156, 86), Color.argb(210, 164, 102, 40),
                Color.rgb(186, 109, 40), Color.argb(220, 255, 250, 238), Color.argb(52, 186, 109, 40), Color.rgb(204, 136, 62)
            )
            NodeType.MAGENTA_PULSE -> NodeThemePalette(
                Color.argb(240, 234, 226, 246), Color.argb(194, 154, 132, 188), Color.argb(210, 102, 82, 142),
                Color.rgb(106, 83, 148), Color.argb(216, 252, 248, 255), Color.argb(46, 106, 83, 148), Color.rgb(128, 104, 168)
            )
            NodeType.PRISM -> NodeThemePalette(
                Color.argb(242, 255, 255, 255), Color.argb(184, 222, 232, 240), Color.argb(164, 204, 198, 224),
                Color.rgb(71, 85, 105), Color.argb(245, 255, 255, 255), Color.argb(56, 71, 85, 105), Color.rgb(100, 116, 139)
            )
            NodeType.RED_HAZARD -> NodeThemePalette(
                Color.argb(235, 196, 98, 76), Color.argb(242, 156, 56, 40), Color.argb(250, 98, 30, 22),
                Color.rgb(166, 58, 43), Color.argb(158, 238, 182, 164), Color.argb(52, 166, 58, 43), Color.rgb(176, 68, 52)
            )
        }
        BRUSHED_BRASS -> when (type) {
            NodeType.CYAN -> NodeThemePalette(
                Color.argb(142, 248, 244, 236), Color.argb(72, 214, 202, 182), Color.argb(92, 116, 104, 86),
                Color.rgb(239, 230, 213), Color.argb(158, 255, 248, 236), Color.argb(76, 239, 230, 213), Color.rgb(245, 236, 218)
            )
            NodeType.GOLD -> NodeThemePalette(
                Color.argb(138, 255, 234, 198), Color.argb(72, 218, 164, 88), Color.argb(96, 112, 74, 30),
                Color.rgb(228, 174, 94), Color.argb(152, 255, 228, 180), Color.argb(92, 228, 174, 94), Color.rgb(238, 192, 120)
            )
            NodeType.MAGENTA_PULSE -> NodeThemePalette(
                Color.argb(128, 238, 226, 210), Color.argb(72, 178, 146, 118), Color.argb(96, 92, 70, 54),
                Color.rgb(207, 169, 134), Color.argb(144, 244, 224, 202), Color.argb(82, 207, 169, 134), Color.rgb(224, 190, 158)
            )
            NodeType.PRISM -> NodeThemePalette(
                Color.argb(188, 255, 250, 240), Color.argb(82, 235, 220, 190), Color.argb(72, 182, 162, 132),
                Color.rgb(255, 248, 234), Color.argb(235, 255, 246, 224), Color.argb(122, 245, 224, 178), Color.rgb(252, 242, 220)
            )
            NodeType.RED_HAZARD -> NodeThemePalette(
                Color.argb(148, 154, 62, 54), Color.argb(194, 92, 28, 24), Color.argb(230, 40, 12, 10),
                Color.rgb(216, 95, 82), Color.argb(132, 230, 130, 118), Color.argb(66, 216, 95, 82), Color.rgb(228, 114, 102)
            )
        }
        DEEP_SEA_GLASS -> when (type) {
            NodeType.CYAN -> NodeThemePalette(
                Color.argb(128, 208, 250, 246), Color.argb(66, 82, 204, 196), Color.argb(96, 22, 88, 92),
                Color.rgb(109, 228, 216), Color.argb(148, 196, 250, 244), Color.argb(92, 109, 228, 216), Color.rgb(138, 240, 230)
            )
            NodeType.GOLD -> NodeThemePalette(
                Color.argb(132, 255, 228, 218), Color.argb(72, 242, 138, 118), Color.argb(96, 126, 52, 46),
                Color.rgb(242, 146, 126), Color.argb(148, 255, 218, 206), Color.argb(92, 242, 146, 126), Color.rgb(250, 174, 156)
            )
            NodeType.MAGENTA_PULSE -> NodeThemePalette(
                Color.argb(138, 244, 248, 248), Color.argb(72, 196, 216, 222), Color.argb(96, 88, 114, 124),
                Color.rgb(228, 238, 240), Color.argb(164, 246, 252, 252), Color.argb(82, 228, 238, 240), Color.rgb(238, 246, 248)
            )
            NodeType.PRISM -> NodeThemePalette(
                Color.argb(184, 255, 255, 255), Color.argb(86, 176, 240, 238), Color.argb(72, 196, 220, 242),
                Color.rgb(246, 255, 255), Color.argb(240, 234, 255, 255), Color.argb(132, 154, 242, 238), Color.rgb(222, 255, 252)
            )
            NodeType.RED_HAZARD -> NodeThemePalette(
                Color.argb(148, 164, 58, 56), Color.argb(198, 98, 24, 28), Color.argb(235, 42, 10, 14),
                Color.rgb(232, 94, 84), Color.argb(132, 242, 128, 120), Color.argb(72, 232, 94, 84), Color.rgb(240, 114, 104)
            )
        }
    }

    companion object {
        fun fromId(id: String?): VisualThemeId =
            entries.firstOrNull { it.id == id } ?: OBSIDIAN_SLATE
    }
}

data class PeakLoopNode(val x: Float, val y: Float, val type: NodeType)

data class PeakLoopSnapshot(
    val polygons: List<List<Point2D>>,
    val nodes: List<PeakLoopNode>,
    val score: Int,
    val hadPrism: Boolean,
    val isDual: Boolean
)

data class PrismBeamFX(
    val x1: Float,
    val y1: Float,
    val x2: Float,
    val y2: Float,
    val color: Int,
    var life: Float,
    val maxLife: Float
)

enum class NodeType(
    val basePoints: Int,
    val coinReward: Int,
    val radiusDp: Float,
    val hitRadiusDp: Float
) {
    CYAN(basePoints = 100, coinReward = 0, radiusDp = 10.5f, hitRadiusDp = 22f),
    GOLD(basePoints = 350, coinReward = 2, radiusDp = 11.2f, hitRadiusDp = 23f),
    MAGENTA_PULSE(basePoints = 200, coinReward = 0, radiusDp = 11.5f, hitRadiusDp = 24f),
    PRISM(basePoints = 0, coinReward = 0, radiusDp = 12.2f, hitRadiusDp = 24f),
    RED_HAZARD(basePoints = 0, coinReward = 0, radiusDp = 11.2f, hitRadiusDp = 11.2f)
}

enum class OuterRingColor {
    AMBER,
    TEAL,
    CORAL
}

enum class TempoWave {
    FLOW,
    POLARITY,
    PULSE
}

enum class TrailGlow(
    val id: String,
    val displayName: String,
    val rarity: String,
    val coinCost: Int,
    val previewColor: Int,
    val secondaryColor: Int
) {
    CYBER_CYAN(
        id = "cyber_cyan",
        displayName = "Cyber Cyan",
        rarity = "STARTER",
        coinCost = 0,
        previewColor = Color.rgb(0, 240, 255),
        secondaryColor = Color.rgb(255, 255, 255)
    ),
    SOLAR_FLARE_GOLD(
        id = "solar_flare_gold",
        displayName = "Solar Flare Gold",
        rarity = "RARE",
        coinCost = 1500,
        previewColor = Color.rgb(255, 184, 0),
        secondaryColor = Color.rgb(255, 107, 0)
    ),
    VOID_PULSE(
        id = "void_pulse",
        displayName = "Void Pulse",
        rarity = "EPIC",
        coinCost = 3500,
        previewColor = Color.rgb(232, 121, 249),
        secondaryColor = Color.rgb(124, 58, 237)
    ),
    EMERALD_MATRIX(
        id = "emerald_matrix",
        displayName = "Emerald Matrix",
        rarity = "MYTHIC",
        coinCost = 7500,
        previewColor = Color.rgb(52, 211, 153),
        secondaryColor = Color.rgb(0, 240, 255)
    );

    companion object {
        fun fromId(id: String?): TrailGlow {
            return when (id) {
                "electric_cyan" -> CYBER_CYAN
                "solar_gold", "prismatic" -> SOLAR_FLARE_GOLD
                "plasma_magenta" -> VOID_PULSE
                else -> entries.firstOrNull { it.id == id } ?: CYBER_CYAN
            }
        }
    }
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
    var radius: Float,
    var hitRadius: Float,
    var phase: Float,
    var rotation: Float = 0f,
    var spawnGraceTimer: Float = 0.65f,
    var telegraphTimer: Float = 0f,
    var pulseActiveTimer: Float = 0f,
    var pulseCooldown: Float = 3.5f + Random.nextFloat() * 3.0f,
    var nearMissGlow: Float = 0f,
    var outerRing: OuterRingColor = OuterRingColor.AMBER,
    var outerRingAlpha: Float = 0f,
    var isPhaseNode: Boolean = false,
    var phaseArmed: Boolean = false,
    var phaseTimer: Float = 2.5f,
    var phaseTickTimer: Float = 0.6f
)

data class ParticleFX(
    var x: Float,
    var y: Float,
    var vx: Float,
    var vy: Float,
    var radius: Float,
    var color: Int,
    var life: Float,
    val maxLife: Float,
    val isShard: Boolean = false,
    var angle: Float = 0f,
    val spin: Float = 0f,
    val aspect: Float = 0.55f
)

data class RippleFX(
    val x: Float,
    val y: Float,
    var radius: Float,
    val maxRadius: Float,
    var delay: Float,
    var life: Float,
    val maxLife: Float,
    val alpha: Float,
    val color: Int
)

data class CapturedImplosionFX(
    val startX: Float,
    val startY: Float,
    val targetX: Float,
    val targetY: Float,
    val type: NodeType,
    val radius: Float,
    val rotation: Float,
    var delay: Float = 0f,
    var life: Float,
    val maxLife: Float,
    var shattered: Boolean = false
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
    fun requestRewardedAction(
        actionType: RewardedActionType,
        onGranted: () -> Unit,
        onUnavailable: () -> Unit = {}
    )
    fun requestPostRunInterstitial(watchedRewardedAdInRound: Boolean)
    fun requestScheduledInterstitialBreak(onAdClosed: () -> Unit)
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

    // Persistent metrics (new players start at 50 C)
    var highScore: Int = prefs.getInt(KEY_HIGH_SCORE, 0)
        private set
    var bestWave: Int = prefs.getInt(KEY_BEST_WAVE, 1)
        private set
    var runStartHighScore: Int = highScore
        private set
    var totalCoins: Int = prefs.getInt(KEY_TOTAL_COINS, 50)
        private set
    var runCount: Int = prefs.getInt(KEY_RUN_COUNT, 0)
        private set
    var hasSeenTutorial: Boolean = prefs.getBoolean(KEY_HAS_SEEN_TUTORIAL, false)
        private set
    var hapticsEnabled: Boolean = prefs.getBoolean(KEY_HAPTICS_ENABLED, true)
        private set
    var selectedMode: GameMode = GameMode.ENDLESS
        private set
    var drawerTab: DrawerTab = DrawerTab.UPGRADES
    var drawerExpanded: Boolean = true
    var settingsOpen: Boolean = false

    // Store consumable boosts & daily coin cache
    var aegisShieldCount: Int = prefs.getInt(KEY_BOOST_AEGIS, 0)
        private set
    var overdriveStartCount: Int = prefs.getInt(KEY_BOOST_OVERDRIVE, 0)
        private set
    private var coinCacheDateKey: String = prefs.getString(KEY_COIN_CACHE_DATE, "") ?: ""
    private var coinCacheUsedToday: Int = prefs.getInt(KEY_COIN_CACHE_USED, 0)

    // Unlockable visual + audio themes
    private val unlockedThemeIds: MutableSet<String> = HashSet<String>().apply {
        add(VisualThemeId.OBSIDIAN_SLATE.id)
        prefs.getStringSet(KEY_UNLOCKED_THEMES, emptySet())?.forEach { saved ->
            add(VisualThemeId.fromId(saved).id)
        }
    }
    var equippedTheme: VisualThemeId = VisualThemeId.fromId(prefs.getString(KEY_EQUIPPED_THEME, null))
        private set

    // Daily 60s Challenge deterministic Mulberry32 state
    var dailySeedDate: String = getTodayDateKey()
        private set
    private var dailyRngState: Long = hashDateSeed(dailySeedDate)
    var dailyRemainingSec: Float = 60f
        private set
    var runRazorCloseCount: Int = 0
        private set
    var peakLoop: PeakLoopSnapshot? = null
        private set
    var dailyBestScore: Int = prefs.getInt(KEY_DAILY_BEST_PREFIX + getTodayDateKey(), 0)
        private set

    private val unlockedTrails: MutableSet<String> = HashSet<String>().apply {
        add(TrailGlow.CYBER_CYAN.id)
        prefs.getStringSet(KEY_UNLOCKED_TRAILS, emptySet())?.forEach { savedId ->
            add(TrailGlow.fromId(savedId).id)
        }
    }
    var equippedTrail: TrailGlow = TrailGlow.fromId(prefs.getString(KEY_EQUIPPED_TRAIL, null))
        private set
    private var hasExplicitTrailChoice: Boolean = prefs.getBoolean(KEY_EXPLICIT_TRAIL_CHOICE, false)
    var trialTrail: TrailGlow? = null
        private set
    var previousEquippedTrail: TrailGlow? = null
        private set
    private var previousExplicitTrailChoice: Boolean = false
    var trialRunConsumedOnGameOver: TrailGlow? = null
        private set

    // Armory Upgrade levels (0..5)
    private val upgradeLevels = IntArray(ArmoryUpgrade.entries.size) { idx ->
        val upg = ArmoryUpgrade.entries[idx]
        prefs.getInt(KEY_UPGRADE_PREFIX + upg.id, 0).coerceIn(0, ArmoryUpgrade.MAX_LEVEL)
    }

    // 7-Day Escalating Daily Streak state (saved locally using local device dates)
    private var streakClaimedDayCount: Int = prefs.getInt(KEY_STREAK_CLAIMED_DAY_COUNT, 0).coerceIn(0, 7)
    private var streakLastClaimDay: Long = prefs.getLong(KEY_STREAK_LAST_CLAIM_DAY, -1L)
    private var streakRestoreUsedInCycle: Boolean = prefs.getBoolean(KEY_STREAK_RESTORE_USED_CYCLE, false)
    var isDailyStreakModalOpen: Boolean = false
        private set

    // Mega Vault (+400 C, 15-min cooldown)
    private var megaVaultNextReadyAtMs: Long = prefs.getLong(KEY_MEGA_VAULT_NEXT_AT_MS, 0L)

    // 3 Active Mini-Missions state
    private val activeMissions = ArrayList<ActiveMission>(3)
    private var runSurvivalSec: Float = 0f
    private var lastMissionSurvivalSec: Int = 0

    // Live arena dimensions
    private var width = 0f
    private var height = 0f
    private var nextNodeId = 1L

    // Game & Shop screen state
    var state: EngineState = EngineState.TITLE
        private set
    private var previousStateBeforeShop: EngineState = EngineState.TITLE
    var homeRevealProgress: Float = 1f
        private set
    val isShopOpen: Boolean
        get() = state == EngineState.SHOP
    val shopScreen = ShopScreen(density, soundManager, hapticManager)
    var gameOverReason: String = ""
        private set

    // Conditional Ghost-Loop Tutorial state
    var isTutorialActive: Boolean = false
        private set
    var tutorialOverlayAlpha: Float = 0f
        private set
    private var tutorialOverlayFading: Boolean = false
    var tutorialTargetCenter: Point2D = Point2D(0f, 0f)
        private set
    var tutorialTargetRadius: Float = 86f * density
        private set

    var score: Int = 0
        private set
    var lastScoreGain: Int = 0
        private set
    var lastScoreGainTimer: Float = 0f
        private set
    var runCoins: Int = 0
        private set
    var combo: Int = 1
        private set
    var loopStreak: Int = 0
        private set
    var comboTimer: Float = 0f
    val comboWindowSec: Float = 4.2f
    var shieldCharges: Int = 0
        private set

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
    private var rewardedAdShownThisRun: Boolean = false
    var mythicArmedForNextRun: Boolean = false
        private set
    var mythicActiveThisRun: Boolean = false
        private set

    // High-stakes SYSTEM BREACH revive & post-revive 3s invulnerability shield
    var reviveCountdownSec: Float = REVIVE_COUNTDOWN_SEC
        private set
    var isWaitingForReviveAd: Boolean = false
        private set
    var reviveInvulnTimer: Float = 0f
        private set
    private var pendingBreachReason: String = "HAZARD COLLISION"
    private var breachPoint: Point2D? = null

    // Scheduled 180s interstitial break & non-blocking 30s warning pop-up
    var activeGameplaySec: Float = 0f
        private set
    var adBreakPhase: AdBreakPhase = AdBreakPhase.NONE
        private set
    var adWarningRemainingSec: Float = 0f
        private set
    var adWarningSlideProgress: Float = 0f
        private set
    var adPreCountdownSec: Float = 0f
        private set
    val adWatchNowRect = RectF()
    private var wasMutedBeforeScheduledAd: Boolean = false
    private var pendingRewardSource: PendingRewardSource = PendingRewardSource.NONE
    private var wasMutedBeforeRewardedAd: Boolean = false

    // VIP Elite Ability Suite states
    var empUsedThisRun: Boolean = false
        private set
    private var lastArenaTapMs: Long = 0L
    private var lastArenaTapPt: Point2D = Point2D(0f, 0f)
    var slowMoTimer: Float = 0f
        private set
    private var slowMoCooldown: Float = 0f
    var dronePos: Point2D = Point2D(0f, 0f)
        private set
    var droneAngle: Float = 0f
        private set
    var droneInitialized: Boolean = false
        private set
    private var dronePulseCooldown: Float = 2.6f

    // Tempo wave cycle: 45s escalating hazards + 15s hazard-free Gold Rush
    var waveNumber: Int = 1
        private set
    var currentWave: TempoWave = TempoWave.FLOW
        private set
    var waveTimeRemaining: Float = WAVE_DURATION_SEC
        private set
    var syncChain: Int = 0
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

    // Interactive HUD & Home touch bounds
    val muteButtonRect = RectF()
    val pauseButtonRect = RectF()
    val shopButtonRect = RectF()

    val titleStartRect = RectF()
    val titleSafeZoneRect = RectF()
    val homePlayRect = RectF()
    val homeShopRect = RectF()
    val homeVipRect = RectF()
    val homeHowToPlayRect = RectF()
    val homeDailyStreakRect = RectF()
    val homeDailyRewardRect = RectF()
    val homeSafeZoneRect = RectF()
    val dailyStreakCardRect = RectF()
    val dailyStreakCloseRect = RectF()
    val dailyStreakPrimaryRect = RectF()
    val dailyStreakSecondaryRect = RectF()

    // Pause overlay touch bounds
    val pauseResumeRect = RectF()
    val pauseMuteRect = RectF()
    val pausePlayAgainRect = RectF()
    val pauseHomeRect = RectF()

    // SYSTEM BREACH revive overlay touch bounds
    val reviveWatchAdRect = RectF()
    val reviveEndRunRect = RectF()

    // Game Over touch bounds
    val playAgainRect = RectF()
    val gameOverHomeRect = RectF()
    val gameOverShareRect = RectF()
    val reviveAdRect = RectF()
    val doubleCoinsAdRect = RectF()
    val mythicUpgradeGameOverRect = RectF()
    val gameOverShopRect = RectF()

    // Modern Home Arena & Frosted-Glass Bottom Drawer touch bounds
    val homeGearRect = RectF()
    val modeSegmentRects = Array(3) { RectF() }
    val drawerCardRect = RectF()
    val drawerHandleRect = RectF()
    val drawerTabRects = Array(4) { RectF() }
    val drawerItemActionRects = Array(6) { RectF() }
    val drawerStoreVipAdRect = RectF()
    val drawerStoreCacheAdRect = RectF()
    val drawerStoreAegisRect = RectF()
    val drawerStoreOverdriveRect = RectF()
    val drawerStoreDailyClaimRect = RectF()
    val drawerStoreDailyDoubleRect = RectF()
    val settingsPanelRect = RectF()
    val settingsSoundRect = RectF()
    val settingsHapticsRect = RectF()
    val settingsCloseRect = RectF()

    // 3 Active Mini-Missions touch bounds (shared by HOME & GAME_OVER)
    val missionRerollRects = Array(3) { RectF() }
    val missionClaimRects = Array(3) { RectF() }
    val missionDoubleClaimRects = Array(3) { RectF() }

    // Entities & FX
    val lassoPath = ArrayList<Point2D>(256)
    val nodes = ArrayList<GameNode>(32)
    val particles = ArrayList<ParticleFX>(256)
    val ripples = ArrayList<RippleFX>(32)
    val implosions = ArrayList<CapturedImplosionFX>(24)
    val callouts = ArrayList<FloatingCallout>(32)
    val shockwaves = ArrayList<ShockwaveFX>(16)
    val zapArcs = ArrayList<ZapArcFX>(24)
    val prismBeams = ArrayList<PrismBeamFX>(24)
    val loopFlashes = ArrayList<LoopFlashFX>(12)

    private var isDrawing = false
    private var trailTickCount = 0
    private val grazedHazardIds = HashSet<Long>()
    private val grazedHazardPositions = HashMap<Long, Point2D>()
    private var nodeSpawnTimer = 0.35f
    private var hazardSpawnTimer = 1.4f
    private var isHomeAmbientDrawing = false

    init {
        soundManager.setMuted(prefs.getBoolean(KEY_MUTED, false))
        soundManager.setTheme(equippedTheme.audioTheme)
        refreshDailyCoinCacheIfNeeded()
        loadOrInitMissions()
    }

    fun getActiveTheme(): VisualThemeId = equippedTheme

    fun isThemeUnlocked(theme: VisualThemeId): Boolean = synchronized(lock) {
        theme.cost == 0 || unlockedThemeIds.contains(theme.id)
    }

    fun isZenUnlocked(): Boolean = bestWave >= 3

    fun getDailyCoinCacheRemaining(): Int = synchronized(lock) {
        refreshDailyCoinCacheIfNeeded()
        (COIN_CACHE_MAX_DAILY - coinCacheUsedToday).coerceAtLeast(0)
    }

    private fun refreshDailyCoinCacheIfNeeded() {
        val today = getTodayDateKey()
        if (coinCacheDateKey != today) {
            coinCacheDateKey = today
            coinCacheUsedToday = 0
            prefs.edit()
                .putString(KEY_COIN_CACHE_DATE, coinCacheDateKey)
                .putInt(KEY_COIN_CACHE_USED, 0)
                .apply()
        }
    }

    private fun getTodayDateKey(): String {
        val cal = Calendar.getInstance()
        return String.format(
            Locale.US,
            "%04d-%02d-%02d",
            cal.get(Calendar.YEAR),
            cal.get(Calendar.MONTH) + 1,
            cal.get(Calendar.DAY_OF_MONTH)
        )
    }

    private fun hashDateSeed(dateKey: String): Long {
        var h = 2166136261L
        for (ch in dateKey) {
            h = h xor ch.code.toLong()
            h = (h * 16777619L) and 0xFFFFFFFFL
        }
        return h
    }

    private fun nextRunRand(): Float {
        if (selectedMode == GameMode.DAILY && state == EngineState.PLAYING) {
            var a = (dailyRngState + 0x6D2B79F5L) and 0xFFFFFFFFL
            dailyRngState = a
            var t = a xor (a ushr 15)
            t = (t * (a or 1L)) and 0xFFFFFFFFL
            val t2 = t xor (t ushr 7)
            t = (t xor ((t2 * (t or 61L)) and 0xFFFFFFFFL)) and 0xFFFFFFFFL
            val out = (t xor (t ushr 14)) and 0xFFFFFFFFL
            return out.toFloat() / 4294967296f
        }
        return Random.nextFloat()
    }

    fun selectMode(mode: GameMode) {
        synchronized(lock) {
            if (mode == GameMode.ZEN && !isZenUnlocked()) {
                showToast("Reach Wave 03 to unlock Zen Mode")
                return
            }
            selectedMode = mode
            soundManager.playUiTap()
            if (hapticsEnabled) hapticManager.vibrateGraze()
        }
    }

    fun purchaseOrEquipTheme(theme: VisualThemeId): Boolean {
        synchronized(lock) {
            if (isThemeUnlocked(theme)) {
                equippedTheme = theme
                soundManager.setTheme(theme.audioTheme)
                prefs.edit().putString(KEY_EQUIPPED_THEME, theme.id).apply()
                soundManager.playUiTap()
                if (hapticsEnabled) hapticManager.vibrateGraze()
                showToast("${theme.displayName} equipped")
                return true
            }
            if (totalCoins < theme.cost) {
                showToast("Need ${theme.cost - totalCoins} more Coins")
                return false
            }
            totalCoins -= theme.cost
            unlockedThemeIds.add(theme.id)
            equippedTheme = theme
            soundManager.setTheme(theme.audioTheme)
            prefs.edit()
                .putInt(KEY_TOTAL_COINS, totalCoins)
                .putStringSet(KEY_UNLOCKED_THEMES, HashSet(unlockedThemeIds))
                .putString(KEY_EQUIPPED_THEME, theme.id)
                .apply()
            soundManager.playFeverFanfare()
            if (hapticsEnabled) hapticManager.vibrateLoopClosure()
            showToast("${theme.displayName} unlocked!")
            return true
        }
    }

    fun buyStoreBoost(isAegis: Boolean): Boolean {
        synchronized(lock) {
            val cost = if (isAegis) AEGIS_SHIELD_COST else OVERDRIVE_START_COST
            if (totalCoins < cost) {
                showToast("Need ${cost - totalCoins} more Coins")
                return false
            }
            totalCoins -= cost
            if (isAegis) {
                aegisShieldCount += 1
                prefs.edit()
                    .putInt(KEY_TOTAL_COINS, totalCoins)
                    .putInt(KEY_BOOST_AEGIS, aegisShieldCount)
                    .apply()
                showToast("Aegis Shield stored ($aegisShieldCount owned)")
            } else {
                overdriveStartCount += 1
                prefs.edit()
                    .putInt(KEY_TOTAL_COINS, totalCoins)
                    .putInt(KEY_BOOST_OVERDRIVE, overdriveStartCount)
                    .apply()
                showToast("Overdrive Start stored ($overdriveStartCount owned)")
            }
            soundManager.playPopChime(combo = 3, nodeCount = 2, isChainPulse = false)
            if (hapticsEnabled) hapticManager.vibrateLoopClosure()
            return true
        }
    }

    fun requestStoreVipAd() {
        if (monetizationManager.isVip()) {
            showToast("VIP Pass active (${monetizationManager.getVipCompactCountdownLabel()})")
            return
        }
        monetizationHost.requestRewardedAction(
            actionType = RewardedActionType.VIP_TRIAL_AD,
            onGranted = {
                synchronized(lock) {
                    val activated = monetizationManager.recordVipStampAdCompleted()
                    soundManager.playFeverFanfare()
                    if (hapticsEnabled) hapticManager.vibrateLoopClosure()
                    if (activated) {
                        showToast("24H VIP Pass Activated!")
                    } else {
                        showToast("VIP Progress: ${monetizationManager.getVipAdStamps()}/5")
                    }
                }
            }
        )
    }

    fun requestStoreCoinCacheAd() {
        if (getDailyCoinCacheRemaining() <= 0) {
            showToast("Daily Coin Cache claimed (0/3)")
            return
        }
        monetizationHost.requestRewardedAction(
            actionType = RewardedActionType.FREE_COINS_150,
            onGranted = {
                synchronized(lock) {
                    refreshDailyCoinCacheIfNeeded()
                    if (coinCacheUsedToday >= COIN_CACHE_MAX_DAILY) return@synchronized
                    coinCacheUsedToday += 1
                    totalCoins += COIN_CACHE_REWARD
                    rewardedAdShownThisRun = true
                    prefs.edit()
                        .putInt(KEY_TOTAL_COINS, totalCoins)
                        .putString(KEY_COIN_CACHE_DATE, coinCacheDateKey)
                        .putInt(KEY_COIN_CACHE_USED, coinCacheUsedToday)
                        .apply()
                    soundManager.playFeverFanfare()
                    if (hapticsEnabled) hapticManager.vibrateLoopClosure()
                    showToast("+$COIN_CACHE_REWARD C Coin Cache!")
                }
            }
        )
    }

    fun requestStoreDailyDoubleAd() {
        val snap = getDailyStreakSnapshot()
        if (!snap.isClaimableToday) return
        monetizationHost.requestRewardedAction(
            actionType = RewardedActionType.DOUBLE_COINS,
            onGranted = {
                synchronized(lock) {
                    grantDailyStreakRewardInternal(doubledByAd = true)
                }
            }
        )
    }

    fun shareRunCardBitmap(context: Context, bitmap: Bitmap) {
        val modeLabel = when (selectedMode) {
            GameMode.DAILY -> "LoopSmith Daily ($dailySeedDate)"
            GameMode.ZEN -> "LoopSmith Zen"
            GameMode.ENDLESS -> "LoopSmith"
        }
        val shareText = "$modeLabel — ${String.format(Locale.US, "%,d", score)} pts • Wave ${String.format(Locale.US, "%02d", bestWave.coerceAtLeast(waveNumber))}"
        val fileName = if (selectedMode == GameMode.DAILY) {
            "loopsmith-daily-$dailySeedDate.png"
        } else {
            "loopsmith-$score.png"
        }
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.Images.Media.DISPLAY_NAME, fileName)
                    put(MediaStore.Images.Media.MIME_TYPE, "image/png")
                    put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/LoopSmith")
                    put(MediaStore.Images.Media.IS_PENDING, 1)
                }
                val resolver = context.contentResolver
                val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                if (uri != null) {
                    resolver.openOutputStream(uri)?.use { out ->
                        bitmap.compress(Bitmap.CompressFormat.PNG, 95, out)
                    }
                    values.clear()
                    values.put(MediaStore.Images.Media.IS_PENDING, 0)
                    resolver.update(uri, values, null, null)
                    val intent = Intent(Intent.ACTION_SEND).apply {
                        type = "image/png"
                        putExtra(Intent.EXTRA_STREAM, uri)
                        putExtra(Intent.EXTRA_TEXT, shareText)
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                    context.startActivity(Intent.createChooser(intent, "Share LoopSmith Card"))
                    showToast("Share card ready")
                    return
                }
            }
        } catch (_: Throwable) {
            // Fall through safely to text share if MediaStore is unavailable
        }
        try {
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_TEXT, shareText)
            }
            context.startActivity(Intent.createChooser(intent, "Share LoopSmith Score"))
        } catch (_: Throwable) {
            showToast("Unable to open share sheet")
        }
    }

    fun hasReadyTrialOrStoreDot(): Pair<Boolean, Boolean> = synchronized(lock) {
        val trialReady = activeMissions.any { it.completed }
        val storeReady = getDailyStreakSnapshotLocked(currentLocalDayNumber()).isClaimableToday ||
            getDailyCoinCacheRemaining() > 0
        Pair(trialReady, storeReady)
    }

    fun isVip(): Boolean = monetizationManager.isVip()

    fun getVipAdStamps(): Int = monetizationManager.getVipAdStamps()

    fun getVipCountdownLabel(): String = monetizationManager.getVipCountdownLabel()

    fun getVipCompactCountdownLabel(): String = monetizationManager.getVipCompactCountdownLabel()

    fun getMegaVaultCooldownRemainingMs(): Long =
        (megaVaultNextReadyAtMs - System.currentTimeMillis()).coerceAtLeast(0L)

    fun getMegaVaultCooldownLabel(): String {
        val remMs = getMegaVaultCooldownRemainingMs()
        if (remMs <= 0L) return "READY"
        val totalSec = ((remMs + 999L) / 1000L).toInt().coerceAtLeast(1)
        val mins = totalSec / 60
        val secs = totalSec % 60
        return String.format(java.util.Locale.US, "%02d:%02d", mins, secs)
    }

    fun getMissionsSnapshot(): List<ActiveMission> = synchronized(lock) {
        activeMissions.toList()
    }

    fun getSparks(): Int = monetizationManager.getSparksBalance()

    fun isOnline(): Boolean = monetizationManager.isOnline()

    fun isReviveReady(): Boolean = monetizationManager.isReviveReady()

    fun isRewardedReady(): Boolean = monetizationManager.isRewardedReady()

    fun isCloseToHighScore(): Boolean {
        if (runStartHighScore <= 0 || score <= 0) return false
        return score < runStartHighScore && score >= (runStartHighScore * 0.80f)
    }

    fun isRewardedAvailable(
        actionType: RewardedActionType = RewardedActionType.FREE_COINS_150
    ): Boolean = monetizationManager.isRewardedActionAvailable(actionType)

    fun getBillingStatusLabel(): String = monetizationManager.getBillingStatusLabel()

    fun getPriceLabel(productId: String, fallback: String): String =
        monetizationManager.getFormattedPrice(productId, fallback)

    fun getUpgradeLevel(upgrade: ArmoryUpgrade): Int = synchronized(lock) {
        upgradeLevels[upgrade.ordinal]
    }

    fun isTrailUnlocked(trail: TrailGlow): Boolean = synchronized(lock) {
        trail.coinCost == 0 ||
            unlockedTrails.contains(trail.id) ||
            (trail == TrailGlow.SOLAR_FLARE_GOLD && monetizationManager.isVip())
    }

    fun getEffectiveEquippedTrail(): TrailGlow = synchronized(lock) {
        trialTrail ?: if (monetizationManager.isVip() && !hasExplicitTrailChoice) {
            TrailGlow.SOLAR_FLARE_GOLD
        } else {
            equippedTrail
        }
    }

    fun isUsingGoldStarTrail(): Boolean =
        getEffectiveEquippedTrail() == TrailGlow.SOLAR_FLARE_GOLD || monetizationManager.isVip()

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

    private fun computeVisualRadius(type: NodeType): Float {
        if (width <= 0f) return type.radiusDp * density * 1.25f
        val cellW = width / 6f
        val cellRatio = when (type) {
            NodeType.CYAN -> 0.24f
            NodeType.GOLD -> 0.255f
            NodeType.MAGENTA_PULSE -> 0.26f
            NodeType.PRISM -> 0.275f
            NodeType.RED_HAZARD -> 0.235f
        }
        return min(type.radiusDp * density * 1.28f, cellW * cellRatio)
    }

    private fun computeHitRadius(type: NodeType, visualRadius: Float): Float {
        return if (type == NodeType.RED_HAZARD) {
            visualRadius
        } else {
            max(type.hitRadiusDp * density, visualRadius * 1.65f)
        }
    }

    fun setArenaSize(w: Float, h: Float) {
        synchronized(lock) {
            val firstInit = (width <= 0f || height <= 0f) && w > 0f && h > 0f
            width = w
            height = h
            if (firstInit) {
                initTitleShowcaseInternal()
            } else if (w > 0f) {
                for (node in nodes) {
                    val vr = computeVisualRadius(node.type)
                    node.radius = vr
                    node.hitRadius = computeHitRadius(node.type, vr)
                }
            }
        }
    }

    fun startNewRun(forceTutorial: Boolean = false) {
        synchronized(lock) {
            startNewRunInternal(forceTutorial)
        }
    }

    private fun initTitleShowcaseInternal() {
        initHomeShowcaseInternal()
    }

    private fun transitionTitleToHomeInternal() {
        if (state != EngineState.TITLE) return
        soundManager.playStartTransition()
        hapticManager.vibrateGraze()
        monetizationManager.preloadAllAdsIfNeeded()
        state = EngineState.HOME
        previousStateBeforeShop = EngineState.HOME
        homeRevealProgress = 0f
        if (nodes.isEmpty() && width > 0f && height > 0f) {
            initHomeShowcaseInternal()
        } else if (width > 0f && height > 0f) {
            repeat(3) { spawnHazardNode() }
            positionHomeShowcaseNodesOuterMargins()
        }
    }

    private fun positionHomeShowcaseNodesOuterMargins() {
        if (width <= 0f || height <= 0f) return
        val safeL = if (!homeSafeZoneRect.isEmpty) homeSafeZoneRect.left else width * 0.12f
        val safeR = if (!homeSafeZoneRect.isEmpty) homeSafeZoneRect.right else width * 0.88f
        val safeT = if (!homeSafeZoneRect.isEmpty) homeSafeZoneRect.top else height * 0.14f
        val maxY = max(safeT + 20f * density, height - 56f * density)
        for (idx in nodes.indices) {
            val n = nodes[idx]
            when (idx % 3) {
                0 -> {
                    n.pos.x = (safeL * 0.5f).coerceAtLeast(18f * density)
                    n.pos.y = min(n.pos.y, maxY)
                }
                1 -> {
                    n.pos.y = max(36f * density, safeT * 0.56f)
                }
                else -> {
                    n.pos.x = (width - (width - safeR) * 0.5f).coerceAtMost(width - 18f * density)
                    n.pos.y = min(n.pos.y, maxY)
                }
            }
        }
    }

    private fun initHomeShowcaseInternal() {
        state = EngineState.HOME
        previousStateBeforeShop = EngineState.HOME
        homeRevealProgress = 1f
        isTutorialActive = false
        tutorialOverlayAlpha = 0f
        tutorialOverlayFading = false
        isDrawing = false
        lassoPath.clear()
        nodes.clear()
        particles.clear()
        callouts.clear()
        shockwaves.clear()
        zapArcs.clear()
        loopFlashes.clear()
        grazedHazardIds.clear()
        overloadProgress = 0f
        feverProgress = 0f
        feverTimeRemaining = 0f
        combo = 1
        shieldCharges = 0
        empUsedThisRun = false
        slowMoTimer = 0f
        slowMoCooldown = 0f
        droneInitialized = false
        clearTransientAdBreakOverlay()

        if (width > 0f && height > 0f) {
            repeat(7) { spawnStandardOrBonusNode() }
            repeat(3) { spawnHazardNode() }
            positionHomeShowcaseNodesOuterMargins()
        }
    }

    private fun startNewRunInternal(forceTutorial: Boolean = false) {
        state = EngineState.PLAYING
        previousStateBeforeShop = EngineState.PLAYING
        isDailyStreakModalOpen = false
        settingsOpen = false
        isHomeAmbientDrawing = false
        gameOverReason = ""
        runStartHighScore = highScore
        score = 0
        runCoins = 0
        runSurvivalSec = 0f
        lastMissionSurvivalSec = 0
        runRazorCloseCount = 0
        peakLoop = null
        combo = 1
        comboTimer = 0f
        overloadProgress = 0f

        dailySeedDate = getTodayDateKey()
        dailyBestScore = prefs.getInt(KEY_DAILY_BEST_PREFIX + dailySeedDate, 0)
        if (selectedMode == GameMode.DAILY) {
            dailyRngState = hashDateSeed(dailySeedDate)
            dailyRemainingSec = DAILY_DURATION_SEC
        } else {
            dailyRemainingSec = DAILY_DURATION_SEC
        }

        // Shields: VIP grants +1 free Aegis on Endless; consume stacked Aegis boost on non-Zen runs
        var startShields = if (upgradeLevels[ArmoryUpgrade.SHIELD_MATRIX.ordinal] > 0) 1 else 0
        if (selectedMode == GameMode.ENDLESS && monetizationManager.isVip()) {
            startShields += 1
        }
        if (selectedMode != GameMode.ZEN && aegisShieldCount > 0) {
            startShields += 1
            aegisShieldCount -= 1
            prefs.edit().putInt(KEY_BOOST_AEGIS, aegisShieldCount).apply()
        }
        shieldCharges = if (selectedMode == GameMode.ZEN) 0 else startShields

        // Overdrive Start boost: launches Endless straight into Wave 02 POLARITY at x2
        var consumedOverdrive = false
        if (selectedMode == GameMode.ENDLESS && overdriveStartCount > 0) {
            overdriveStartCount -= 1
            prefs.edit().putInt(KEY_BOOST_OVERDRIVE, overdriveStartCount).apply()
            consumedOverdrive = true
        }

        reviveUsedThisRun = false
        coinsDoubledThisRun = false
        rewardedAdShownThisRun = false
        trialRunConsumedOnGameOver = null
        monetizationManager.onRoundStarted()
        reviveCountdownSec = REVIVE_COUNTDOWN_SEC
        isWaitingForReviveAd = false
        reviveInvulnTimer = 0f
        breachPoint = null
        clearTransientAdBreakOverlay()

        empUsedThisRun = false
        lastArenaTapMs = 0L
        slowMoTimer = 0f
        slowMoCooldown = 0f
        dronePulseCooldown = 2.6f
        if (width > 0f && height > 0f) {
            dronePos = Point2D(width * 0.5f, height * 0.52f)
            droneInitialized = true
        } else {
            droneInitialized = false
        }

        mythicActiveThisRun = mythicArmedForNextRun
        mythicArmedForNextRun = false

        feverProgress = if (mythicActiveThisRun) 0.50f else 0f
        feverTimeRemaining = 0f
        if (consumedOverdrive) {
            waveNumber = 2
            currentWave = TempoWave.POLARITY
            combo = 2
            loopStreak = 2
            comboTimer = 6.0f
        } else {
            waveNumber = 1
            currentWave = TempoWave.FLOW
            loopStreak = 0
        }
        cycleElapsedSec = 0f
        waveTimeRemaining = WAVE_DURATION_SEC
        syncChain = 0
        hitStopTimer = 0f
        shakeAmplitude = 0f
        shakeX = 0f
        shakeY = 0f

        lastScoreGain = 0
        lastScoreGainTimer = 0f
        lassoPath.clear()
        nodes.clear()
        particles.clear()
        ripples.clear()
        implosions.clear()
        callouts.clear()
        shockwaves.clear()
        zapArcs.clear()
        prismBeams.clear()
        loopFlashes.clear()
        grazedHazardIds.clear()
        grazedHazardPositions.clear()
        isDrawing = false
        trailTickCount = 0
        nodeSpawnTimer = 0.25f
        hazardSpawnTimer = 0.85f

        runCount += 1
        prefs.edit().putInt(KEY_RUN_COUNT, runCount).apply()

        val shouldShowTutorial = !consumedOverdrive && selectedMode == GameMode.ENDLESS && (forceTutorial || !hasSeenTutorial)
        isTutorialActive = shouldShowTutorial
        tutorialOverlayAlpha = if (shouldShowTutorial) 1f else 0f
        tutorialOverlayFading = false

        if (width > 0f && height > 0f) {
            if (shouldShowTutorial) {
                setupTutorialArenaNodes()
            } else {
                repeat(if (selectedMode == GameMode.ZEN) 8 else 6) { spawnStandardOrBonusNode() }
                if (selectedMode != GameMode.ZEN) {
                    repeat(2) { spawnHazardNode() }
                }
            }
            if (consumedOverdrive) {
                for (n in nodes) {
                    if (n.type != NodeType.RED_HAZARD && n.type != NodeType.PRISM) {
                        n.isPhaseNode = false
                        n.phaseArmed = false
                        n.outerRing = pickContrastingOuterRing(n.type)
                        n.outerRingAlpha = 1f
                    }
                }
                callouts.add(
                    FloatingCallout(
                        text = "OVERDRIVE • WAVE 02 • x2",
                        x = width * 0.5f,
                        y = height * 0.34f,
                        vy = -22f * density,
                        color = Color.rgb(245, 196, 105),
                        life = 1.4f,
                        maxLife = 1.4f,
                        scale = 1.08f
                    )
                )
            } else if (shieldCharges > 0) {
                callouts.add(
                    FloatingCallout(
                        text = if (shieldCharges > 1) "AEGIS SHIELD ×$shieldCharges" else "AEGIS SHIELD ACTIVE",
                        x = width * 0.5f,
                        y = height * 0.34f,
                        vy = -22f * density,
                        color = Color.rgb(110, 231, 245),
                        life = 1.25f,
                        maxLife = 1.25f,
                        scale = 1.0f
                    )
                )
            }
            if (mythicActiveThisRun) {
                callouts.add(
                    FloatingCallout(
                        text = "MYTHIC OVERDRIVE 1.5x!",
                        x = width * 0.5f,
                        y = height * 0.39f,
                        vy = -28f * density,
                        color = Color.rgb(232, 121, 249),
                        life = 1.3f,
                        maxLife = 1.3f,
                        scale = 1.15f
                    )
                )
            }
        }
    }

    private fun setupTutorialArenaNodes() {
        val cx = width * 0.5f
        val cy = height * 0.54f
        val cellW = width / 6f
        tutorialTargetCenter = Point2D(cx, cy)
        tutorialTargetRadius = max(72f * density, cellW * 1.35f)

        val cyanR = computeVisualRadius(NodeType.CYAN)
        val goldR = computeVisualRadius(NodeType.GOLD)
        val hazardR = computeVisualRadius(NodeType.RED_HAZARD)

        // Two primary cyan/gold target nodes circled by the dotted ghost loop
        nodes.add(
            GameNode(
                id = nextNodeId++,
                pos = Point2D(cx - cellW * 0.52f, cy - cellW * 0.14f),
                vel = Point2D(10f * density, 6f * density),
                type = NodeType.CYAN,
                radius = cyanR,
                hitRadius = computeHitRadius(NodeType.CYAN, cyanR),
                phase = 0.2f,
                spawnGraceTimer = 0f
            )
        )
        nodes.add(
            GameNode(
                id = nextNodeId++,
                pos = Point2D(cx + cellW * 0.52f, cy + cellW * 0.14f),
                vel = Point2D(-10f * density, -6f * density),
                type = NodeType.GOLD,
                radius = goldR,
                hitRadius = computeHitRadius(NodeType.GOLD, goldR),
                phase = 1.8f,
                spawnGraceTimer = 0f
            )
        )

        repeat(4) { spawnStandardOrBonusNode() }

        // Frozen red hazards positioned cleanly away from the center tutorial ring
        val leftX = max(36f * density, cx - cellW * 1.9f)
        val rightX = min(width - 36f * density, cx + cellW * 1.9f)
        val topY = max(112f * density, cy - cellW * 2.1f)
        val botY = min(height - 64f * density, cy + cellW * 2.1f)

        nodes.add(
            GameNode(
                id = nextNodeId++,
                pos = Point2D(leftX, topY),
                vel = Point2D(48f * density, 35f * density),
                type = NodeType.RED_HAZARD,
                radius = hazardR,
                hitRadius = computeHitRadius(NodeType.RED_HAZARD, hazardR),
                phase = 0.5f,
                spawnGraceTimer = 0f
            )
        )
        nodes.add(
            GameNode(
                id = nextNodeId++,
                pos = Point2D(rightX, botY),
                vel = Point2D(-46f * density, -36f * density),
                type = NodeType.RED_HAZARD,
                radius = hazardR,
                hitRadius = computeHitRadius(NodeType.RED_HAZARD, hazardR),
                phase = 2.4f,
                spawnGraceTimer = 0f
            )
        )
    }

    fun handleBackPressed(): Boolean {
        synchronized(lock) {
            return when (state) {
                EngineState.SHOP -> {
                    closeShopInternal()
                    true
                }
                EngineState.PLAYING -> {
                    if (adBreakPhase == AdBreakPhase.PRE_AD_COUNTDOWN || adBreakPhase == AdBreakPhase.AD_SHOWING) {
                        true
                    } else {
                        state = EngineState.PAUSED
                        isDrawing = false
                        lassoPath.clear()
                        true
                    }
                }
                EngineState.PAUSED -> {
                    state = EngineState.PLAYING
                    true
                }
                EngineState.REVIVE_PROMPT -> {
                    declineReviveAndEndRun()
                    true
                }
                EngineState.GAME_OVER -> {
                    initHomeShowcaseInternal()
                    true
                }
                EngineState.HOME -> {
                    if (isDailyStreakModalOpen) {
                        isDailyStreakModalOpen = false
                        true
                    } else {
                        false
                    }
                }
                EngineState.TITLE -> false
            }
        }
    }

    fun onAppBackgrounded() {
        synchronized(lock) {
            if (state == EngineState.PLAYING) {
                state = EngineState.PAUSED
                isDrawing = false
                lassoPath.clear()
                grazedHazardIds.clear()
                grazedHazardPositions.clear()
            }
        }
    }

    private fun completeTutorialIfActive() {
        if (isTutorialActive) {
            isTutorialActive = false
            tutorialOverlayFading = false
            hasSeenTutorial = true
            prefs.edit().putBoolean(KEY_HAS_SEEN_TUTORIAL, true).apply()
        }
    }

    fun update(dt: Float) {
        synchronized(lock) {
            if (width <= 0f || height <= 0f) return
            timeSec += dt
            if (homeRevealProgress < 1f) {
                homeRevealProgress = min(1f, homeRevealProgress + dt * 3.2f)
            }

            if (statusToastTimer > 0f) {
                statusToastTimer -= dt
                if (statusToastTimer <= 0f) statusToast = null
            }

            if (state == EngineState.SHOP) {
                shopScreen.update(dt, totalCoins)
                return
            }

            if ((!isTutorialActive || tutorialOverlayFading) && tutorialOverlayAlpha > 0f) {
                tutorialOverlayAlpha = max(0f, tutorialOverlayAlpha - dt * 3.0f)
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

            // Ambient live background animation on TITLE & HOME screens
            if (state == EngineState.TITLE) {
                stepNodePhysics(dt, speedScale = 0.48f, freezeHazards = false, isHomeShowcase = true)
                return
            }
            if (state == EngineState.HOME) {
                stepNodePhysics(dt, speedScale = 0.65f, freezeHazards = false, isHomeShowcase = true)
                return
            }

            if (state == EngineState.REVIVE_PROMPT) {
                if (!isWaitingForReviveAd) {
                    reviveCountdownSec -= dt
                    if (reviveCountdownSec <= 0f) {
                        declineReviveAndEndRun()
                    }
                }
                return
            }

            if (state != EngineState.PLAYING) return

            if (adBreakPhase == AdBreakPhase.PRE_AD_COUNTDOWN) {
                adPreCountdownSec -= dt
                if (adPreCountdownSec <= 0f) {
                    adPreCountdownSec = 0f
                    adBreakPhase = AdBreakPhase.AD_SHOWING
                    monetizationHost.requestScheduledInterstitialBreak {
                        onScheduledInterstitialClosed()
                    }
                }
                return
            }

            if (adBreakPhase == AdBreakPhase.AD_SHOWING) {
                return
            }

            if (!isTutorialActive) {
                if (isVip()) {
                    if (adBreakPhase == AdBreakPhase.WARNING_PILL) {
                        clearTransientAdBreakOverlay()
                    }
                } else if (adBreakPhase == AdBreakPhase.WARNING_PILL) {
                    adWarningSlideProgress = min(1f, adWarningSlideProgress + dt * 6f)
                    adWarningRemainingSec -= dt
                    if (adWarningRemainingSec <= 0f) {
                        beginScheduledAdFreezeAndCountdownInternal(awardWatchNowBonus = false)
                        return
                    }
                } else {
                    activeGameplaySec += dt
                    if (activeGameplaySec >= SCHEDULED_AD_INTERVAL_SEC) {
                        if (monetizationManager.isInterstitialReady()) {
                            adBreakPhase = AdBreakPhase.WARNING_PILL
                            adWarningRemainingSec = SCHEDULED_AD_WARNING_SEC
                            adWarningSlideProgress = 0f
                        } else {
                            monetizationManager.preloadInterstitial()
                        }
                    }
                }
            }

            if (reviveInvulnTimer > 0f) {
                reviveInvulnTimer = max(0f, reviveInvulnTimer - dt)
            }
            if (slowMoCooldown > 0f) {
                slowMoCooldown = max(0f, slowMoCooldown - dt)
            }
            if (slowMoTimer > 0f) {
                slowMoTimer = max(0f, slowMoTimer - dt)
            }

            if (hitStopTimer > 0f) {
                hitStopTimer = max(0f, hitStopTimer - dt)
                return
            }

            if (!isTutorialActive && isVip()) {
                updateVipCyberDrone(dt)
                if (isDrawing && lassoPath.size >= 2 && slowMoTimer <= 0f && slowMoCooldown <= 0f && reviveInvulnTimer <= 0f) {
                    checkVipReflexSlowMo()
                }
            }

            val simDt = if (slowMoTimer > 0f && isVip()) dt * 0.36f else dt

            if (!isTutorialActive) {
                runSurvivalSec += simDt
                val survivalWholeSec = runSurvivalSec.toInt()
                if (survivalWholeSec > lastMissionSurvivalSec) {
                    lastMissionSurvivalSec = survivalWholeSec
                    updateMissionsForType(MissionType.SURVIVE_SECONDS_RUN, survivalWholeSec, isCumulative = false)
                }

                if (combo > 1 || loopStreak > 0) {
                    comboTimer -= simDt
                    if (comboTimer <= 0f) {
                        combo = 1
                        loopStreak = 0
                        syncChain = 0
                        comboTimer = 0f
                    }
                }

                if (feverTimeRemaining > 0f) {
                    feverTimeRemaining = max(0f, feverTimeRemaining - simDt)
                    feverProgress = (feverTimeRemaining / feverDurationSec).coerceIn(0f, 1f)
                }

                if (selectedMode == GameMode.DAILY) {
                    dailyRemainingSec = max(0f, dailyRemainingSec - simDt)
                    val nextWave = when {
                        dailyRemainingSec > 40f -> TempoWave.FLOW
                        dailyRemainingSec > 20f -> TempoWave.POLARITY
                        else -> TempoWave.PULSE
                    }
                    if (nextWave != currentWave) {
                        currentWave = nextWave
                        waveNumber = when (nextWave) {
                            TempoWave.FLOW -> 1
                            TempoWave.POLARITY -> 2
                            TempoWave.PULSE -> 3
                        }
                        syncChain = 0
                        emitRipples(width * 0.5f, height * 0.5f, rings = 2, maxRadiusDp = max(width, height) / density * 0.56f, alpha = 0.24f, color = equippedTheme.accent)
                        soundManager.playWaveChord()
                        val candidates = nodes.filter { it.type != NodeType.RED_HAZARD && it.type != NodeType.PRISM }
                        if (nextWave == TempoWave.POLARITY) {
                            for (cand in candidates) {
                                cand.isPhaseNode = false
                                cand.phaseArmed = false
                                cand.outerRing = pickContrastingOuterRing(cand.type)
                            }
                        } else if (nextWave == TempoWave.PULSE) {
                            val targetCount = min(4, max(3, candidates.size / 2))
                            for ((idx, cand) in candidates.withIndex()) {
                                cand.isPhaseNode = idx < targetCount
                                cand.phaseArmed = idx % 2 == 1
                                cand.phaseTimer = PHASE_STATE_SEC - (idx % 2) * 0.9f
                                cand.phaseTickTimer = 0.5f
                            }
                        }
                    }
                    waveTimeRemaining = (dailyRemainingSec % WAVE_DURATION_SEC)
                    if (dailyRemainingSec <= 0f) {
                        if (score > dailyBestScore) {
                            dailyBestScore = score
                            prefs.edit().putInt(KEY_DAILY_BEST_PREFIX + dailySeedDate, dailyBestScore).apply()
                        }
                        finalizeGameOver("DAILY COMPLETE")
                        return
                    }
                } else if (selectedMode == GameMode.ZEN) {
                    currentWave = TempoWave.FLOW
                    waveTimeRemaining = WAVE_DURATION_SEC
                } else {
                    cycleElapsedSec += simDt
                    if (cycleElapsedSec >= WAVE_DURATION_SEC) {
                        cycleElapsedSec -= WAVE_DURATION_SEC
                        waveNumber += 1
                        if (waveNumber > bestWave) {
                            bestWave = waveNumber
                            prefs.edit().putInt(KEY_BEST_WAVE, bestWave).apply()
                        }
                        val waveCycle = TempoWave.entries.toTypedArray()
                        val nextWave = waveCycle[(waveNumber - 1) % waveCycle.size]
                        currentWave = nextWave
                        syncChain = 0
                        grantWaveClearCoins()

                        emitRipples(
                            width * 0.5f,
                            height * 0.5f,
                            rings = 2,
                            maxRadiusDp = max(width, height) / density * 0.56f,
                            alpha = 0.26f,
                            color = equippedTheme.accent
                        )
                        soundManager.playWaveChord()

                        val candidates = nodes.filter { it.type != NodeType.RED_HAZARD && it.type != NodeType.PRISM }
                        when (nextWave) {
                            TempoWave.POLARITY -> {
                                for (cand in candidates) {
                                    cand.isPhaseNode = false
                                    cand.phaseArmed = false
                                    cand.outerRing = pickContrastingOuterRing(cand.type)
                                }
                            }
                            TempoWave.PULSE -> {
                                val targetCount = min(4, max(3, candidates.size / 2))
                                for ((idx, cand) in candidates.withIndex()) {
                                    cand.isPhaseNode = idx < targetCount
                                    cand.phaseArmed = idx % 2 == 1
                                    cand.phaseTimer = PHASE_STATE_SEC - (idx % 2) * 0.9f
                                    cand.phaseTickTimer = 0.5f
                                }
                            }
                            TempoWave.FLOW -> {
                                for (cand in candidates) {
                                    cand.isPhaseNode = false
                                    cand.phaseArmed = false
                                }
                            }
                        }
                    }
                    waveTimeRemaining = max(0f, WAVE_DURATION_SEC - cycleElapsedSec)
                }

                val nonHazardCount = nodes.count { it.type != NodeType.RED_HAZARD }
                val hazardCount = nodes.size - nonHazardCount
                val cycleBoost = ((waveNumber - 1) / 3) * 0.14f

                nodeSpawnTimer -= simDt
                if (nodeSpawnTimer <= 0f && nonHazardCount < 14) {
                    spawnStandardOrBonusNode()
                    nodeSpawnTimer = max(0.42f, (if (selectedMode == GameMode.ZEN) 0.72f else 0.85f) - cycleBoost * 0.35f)
                }

                if (selectedMode != GameMode.ZEN && currentWave == TempoWave.PULSE) {
                    val phaseCount = nodes.count { it.isPhaseNode && it.type != NodeType.RED_HAZARD && it.type != NodeType.PRISM }
                    if (phaseCount < 3) {
                        val pool = nodes.firstOrNull { !it.isPhaseNode && it.type != NodeType.RED_HAZARD && it.type != NodeType.PRISM }
                        if (pool != null) {
                            pool.isPhaseNode = true
                            pool.phaseArmed = false
                            pool.phaseTimer = PHASE_STATE_SEC
                            pool.phaseTickTimer = 0.5f
                        }
                    }
                }

                if (selectedMode != GameMode.ZEN && feverTimeRemaining <= 0f) {
                    val baseCap = when (currentWave) {
                        TempoWave.PULSE -> 2
                        TempoWave.POLARITY -> 3
                        TempoWave.FLOW -> 2
                    }
                    val hazardCap = min(8, baseCap + ((waveNumber - 1) / 3))
                    hazardSpawnTimer -= simDt
                    if (hazardSpawnTimer <= 0f && hazardCount < hazardCap) {
                        spawnHazardNode()
                        hazardSpawnTimer = max(0.95f, 1.85f - cycleBoost * 0.45f)
                    }
                }

                if (selectedMode == GameMode.ZEN) {
                    overloadProgress = 0f
                } else {
                    val crowdThreshold = 8
                    if (nonHazardCount > crowdThreshold) {
                        val excess = nonHazardCount - crowdThreshold
                        val shieldFactor = max(
                            0.45f,
                            1f - upgradeLevels[ArmoryUpgrade.SHIELD_MATRIX.ordinal] * 0.08f
                        )
                        val fillRate = (0.012f + excess * 0.010f) * shieldFactor
                        overloadProgress = (overloadProgress + fillRate * simDt).coerceAtMost(1f)
                    } else {
                        overloadProgress = max(0f, overloadProgress - 0.025f * simDt)
                    }

                    if (overloadProgress >= 1f) {
                        handleDefeatBreach("ARENA OVERLOAD", Point2D(width * 0.5f, height * 0.5f))
                        return
                    }
                }
            }

            val cycleSpeed = 1f + ((waveNumber - 1) / 3) * 0.14f
            val speedScale = if (isTutorialActive) 0.35f else cycleSpeed
            stepNodePhysics(simDt, speedScale = speedScale, freezeHazards = isTutorialActive, isHomeShowcase = false)

            if (isDrawing && lassoPath.isNotEmpty()) {
                checkActiveLassoHazards()
            }
        }
    }

    private fun stepNodePhysics(
        dt: Float,
        speedScale: Float,
        freezeHazards: Boolean,
        isHomeShowcase: Boolean
    ) {
        val marginX = 16f * density
        val marginTop = 76f * density
        val marginBot = if (isHomeShowcase && state == EngineState.HOME) 54f * density else 24f * density
        val trailTip = if (!isHomeShowcase && isDrawing && lassoPath.isNotEmpty()) lassoPath.last() else null

        for (node in nodes) {
            if (node.spawnGraceTimer > 0f) {
                node.spawnGraceTimer = max(0f, node.spawnGraceTimer - dt)
            }
            if (node.nearMissGlow > 0f) {
                node.nearMissGlow = max(0f, node.nearMissGlow - dt * 2.4f)
            }
            if (node.type != NodeType.RED_HAZARD && !node.isPhaseNode) {
                val targetAlpha = if (currentWave == TempoWave.POLARITY) 1f else 0f
                val diff = targetAlpha - node.outerRingAlpha
                node.outerRingAlpha = if (abs(diff) > 0.005f) {
                    node.outerRingAlpha + diff * min(1f, dt * 4.2f)
                } else {
                    targetAlpha
                }
            }
            if (!isHomeShowcase && state == EngineState.PLAYING && node.isPhaseNode && node.type != NodeType.RED_HAZARD) {
                node.phaseTimer -= dt
                if (node.phaseTimer <= 0f) {
                    node.phaseArmed = !node.phaseArmed
                    node.phaseTimer = PHASE_STATE_SEC
                    node.phaseTickTimer = 0.05f
                }
                if (node.phaseArmed) {
                    node.phaseTickTimer -= dt
                    if (node.phaseTickTimer <= 0f) {
                        node.phaseTickTimer = 0.62f
                        soundManager.playPulseTick()
                    }
                }
            }
            if (freezeHazards && node.type == NodeType.RED_HAZARD) {
                continue
            }

            if (!isHomeShowcase && node.type == NodeType.RED_HAZARD) {
                node.rotation = (node.rotation + 95f * dt) % 360f

                // Ensure every hazard retains steady Wave 1 base velocity (~54-72 dp/s)
                val curSpd = kotlin.math.sqrt(node.vel.x * node.vel.x + node.vel.y * node.vel.y)
                if (curSpd < 34f * density) {
                    val fallbackAngle = (0.35f + Random.nextFloat() * 0.78f) + Random.nextInt(4) * (PI.toFloat() * 0.5f)
                    val targetSpd = (54f + Random.nextFloat() * 18f) * density
                    node.vel.x = cos(fallbackAngle) * targetSpd
                    node.vel.y = sin(fallbackAngle) * targetSpd
                }

                // Gradual +10% per wave, capped strictly at 1.8x Wave 1 speed
                val waveMult = min(1.80f, 1.0f + (waveNumber - 1) * 0.10f)

                // Waves 2-3: smooth curved diagonal patrols; Waves 4+: moderate weave, pulses & gentle trail pressure
                val turnRad = when {
                    waveNumber <= 1 -> 0f
                    waveNumber <= 3 -> sin(timeSec * 2.0f + node.phase) * 0.75f * dt
                    else -> (sin(timeSec * 2.8f + node.phase) + 0.55f * cos(timeSec * 4.6f + node.phase * 1.7f)) * 1.05f * dt
                }
                if (turnRad != 0f) {
                    val c = cos(turnRad)
                    val s = sin(turnRad)
                    val nvx = node.vel.x * c - node.vel.y * s
                    val nvy = node.vel.x * s + node.vel.y * c
                    node.vel.x = nvx
                    node.vel.y = nvy
                }

                var surgeMult = 1.0f
                if (waveNumber >= 4) {
                    if (node.telegraphTimer > 0f) {
                        node.telegraphTimer -= dt
                        if (node.telegraphTimer <= 0f) {
                            node.telegraphTimer = 0f
                            node.pulseActiveTimer = 1.05f
                        }
                    } else if (node.pulseActiveTimer > 0f) {
                        node.pulseActiveTimer = max(0f, node.pulseActiveTimer - dt)
                    } else {
                        node.pulseCooldown -= dt
                        if (node.pulseCooldown <= 0f) {
                            node.telegraphTimer = 0.85f
                            node.pulseCooldown = 2.8f + Random.nextFloat() * 2.0f
                        }
                    }

                    // Soft homing pressure toward active loop trails without snapping
                    if (trailTip != null && node.spawnGraceTimer <= 0f) {
                        val dx = trailTip.x - node.pos.x
                        val dy = trailTip.y - node.pos.y
                        val dist = kotlin.math.sqrt(dx * dx + dy * dy)
                        if (dist in (28f * density)..(185f * density)) {
                            val pull = 14f * density
                            node.vel.x += (dx / dist) * pull * dt
                            node.vel.y += (dy / dist) * pull * dt
                            val maxBaseSpd = 72f * density
                            val spdAfterPull = kotlin.math.sqrt(node.vel.x * node.vel.x + node.vel.y * node.vel.y)
                            if (spdAfterPull > maxBaseSpd) {
                                node.vel.x = (node.vel.x / spdAfterPull) * maxBaseSpd
                                node.vel.y = (node.vel.y / spdAfterPull) * maxBaseSpd
                            }
                        }
                    }
                    surgeMult = 1f + 0.08f * sin(timeSec * 3.6f + node.phase)
                }

                val moveMult = min(1.80f, waveMult * surgeMult)
                node.pos.x += node.vel.x * dt * moveMult
                node.pos.y += node.vel.y * dt * moveMult
            } else {
                node.pos.x += node.vel.x * dt * speedScale
                node.pos.y += node.vel.y * dt * speedScale
                node.rotation = (node.rotation + 75f * dt) % 360f

                // VIP Fever Overdrive: pull all active GOLD coins smoothly toward player's trail/cursor
                if (!isHomeShowcase && isVip() && feverTimeRemaining > 0f && node.type == NodeType.GOLD) {
                    val target = trailTip ?: if (droneInitialized) dronePos else Point2D(width * 0.5f, height * 0.5f)
                    val dx = target.x - node.pos.x
                    val dy = target.y - node.pos.y
                    val dist = sqrt(dx * dx + dy * dy)
                    if (dist > 6f * density) {
                        val magnetPull = 195f * density
                        node.pos.x += (dx / dist) * magnetPull * dt
                        node.pos.y += (dy / dist) * magnetPull * dt
                    }
                }
            }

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

            val activeSafeZone = if (state == EngineState.TITLE) titleSafeZoneRect else homeSafeZoneRect
            if (isHomeShowcase && !activeSafeZone.isEmpty) {
                val pad = node.radius + 4f * density
                val sL = activeSafeZone.left - pad
                val sT = activeSafeZone.top - pad
                val sR = activeSafeZone.right + pad
                val sB = activeSafeZone.bottom + pad
                if (node.pos.x > sL && node.pos.x < sR && node.pos.y > sT && node.pos.y < sB) {
                    val penL = node.pos.x - sL
                    val penR = sR - node.pos.x
                    val penT = node.pos.y - sT
                    val penB = sB - node.pos.y
                    val minPen = min(min(penL, penR), min(penT, penB))
                    when (minPen) {
                        penL -> {
                            node.pos.x = sL
                            node.vel.x = -abs(node.vel.x)
                        }
                        penR -> {
                            node.pos.x = sR
                            node.vel.x = abs(node.vel.x)
                        }
                        penT -> {
                            node.pos.y = sT
                            node.vel.y = -abs(node.vel.y)
                        }
                        else -> {
                            node.pos.y = sB
                            node.vel.y = abs(node.vel.y)
                        }
                    }
                }
            }
        }
    }

    fun onTouchStart(x: Float, y: Float) {
        synchronized(lock) {
            if (state == EngineState.SHOP) {
                shopScreen.onTouchStart(x, y)
                return
            }

            if (state == EngineState.HOME && isDailyStreakModalOpen) {
                handleDailyStreakModalTouch(x, y)
                return
            }

            if (state == EngineState.TITLE) {
                if (!titleStartRect.isEmpty && titleStartRect.contains(x, y)) {
                    transitionTitleToHomeInternal()
                }
                return
            }

            if (muteButtonRect.contains(x, y)) {
                val nowMuted = soundManager.toggleMute()
                prefs.edit().putBoolean(KEY_MUTED, nowMuted).apply()
                return
            }

            when (state) {
                EngineState.TITLE -> return
                EngineState.HOME -> {
                    if (handleHomeTouch(x, y)) return
                    // Allow drawing tactile ambient loops right on the live home arena
                    isHomeAmbientDrawing = true
                    emitRipples(x, y, rings = 2, maxRadiusDp = 64f, alpha = 0.16f, color = equippedTheme.rippleColor)
                    isDrawing = true
                    lassoPath.clear()
                    lassoPath.add(Point2D(x, y))
                    trailTickCount = 0
                    return
                }
                EngineState.PAUSED -> {
                    handlePauseTouch(x, y)
                    return
                }
                EngineState.REVIVE_PROMPT -> {
                    handleRevivePromptTouch(x, y)
                    return
                }
                EngineState.GAME_OVER -> {
                    if (shopButtonRect.contains(x, y)) {
                        openShopInternal()
                        return
                    }
                    handleGameOverTouch(x, y)
                    return
                }
                EngineState.PLAYING -> {
                    if (adBreakPhase == AdBreakPhase.PRE_AD_COUNTDOWN || adBreakPhase == AdBreakPhase.AD_SHOWING) {
                        return
                    }
                    if (adBreakPhase == AdBreakPhase.WARNING_PILL &&
                        !adWatchNowRect.isEmpty &&
                        adWatchNowRect.contains(x, y)
                    ) {
                        beginScheduledAdFreezeAndCountdownInternal(awardWatchNowBonus = true)
                        return
                    }
                    if (pauseButtonRect.contains(x, y)) {
                        state = EngineState.PAUSED
                        isDrawing = false
                        lassoPath.clear()
                        return
                    }
                    if (shopButtonRect.contains(x, y)) {
                        openShopInternal()
                        return
                    }
                }
                EngineState.SHOP -> return
            }

            // Keep tutorial active (hazards frozen) during the first drag while fading the ghost hint
            if (isTutorialActive) {
                tutorialOverlayFading = true
            } else if (isVip() && !empUsedThisRun) {
                // VIP EMP Pulse (Active Ability): double-tap arena once per run
                val nowMs = System.currentTimeMillis()
                val tapPt = Point2D(x, y)
                val maxTapDist = 48f * density
                if (nowMs - lastArenaTapMs in 40L..320L &&
                    lastArenaTapPt.distanceSqTo(tapPt) <= maxTapDist * maxTapDist
                ) {
                    triggerVipEmpPulse(tapPt)
                    lastArenaTapMs = 0L
                } else {
                    lastArenaTapMs = nowMs
                    lastArenaTapPt = tapPt
                }
            }

            emitRipples(x, y, rings = 2, maxRadiusDp = 74f, alpha = 0.18f, color = Color.rgb(248, 250, 252))
            isDrawing = true
            lassoPath.clear()
            lassoPath.add(Point2D(x, y))
            grazedHazardIds.clear()
            grazedHazardPositions.clear()
            trailTickCount = 0
        }
    }

    fun onTouchMove(x: Float, y: Float) {
        synchronized(lock) {
            if (state == EngineState.SHOP) {
                shopScreen.onTouchMove(x, y)
                return
            }

            if (state == EngineState.HOME && isHomeAmbientDrawing && isDrawing && lassoPath.isNotEmpty()) {
                val pt = Point2D(x, y)
                val minSeg = 12f * density
                val last = lassoPath.last()
                if (last.distanceSqTo(pt) < minSeg * minSeg) return
                lassoPath.add(pt)
                trailTickCount++
                if (trailTickCount % 3 == 0) {
                    soundManager.playTrailTick((trailTickCount / 3) % 8)
                }
                val minAreaSq = (38f * density) * (38f * density)
                val selfLoop = findSelfIntersection(lassoPath, minLoopVertices = 5, minLoopArea = minAreaSq)
                    ?: checkStartSnapClosure(lassoPath, 28f * density, 130f * density, minAreaSq)
                if (selfLoop != null) {
                    val c = computeCentroid(selfLoop)
                    loopFlashes.add(
                        LoopFlashFX(
                            vertices = selfLoop,
                            fillColor = Color.argb(46, Color.red(equippedTheme.accent), Color.green(equippedTheme.accent), Color.blue(equippedTheme.accent)),
                            strokeColor = equippedTheme.lassoEnd,
                            life = 0.42f,
                            maxLife = 0.42f
                        )
                    )
                    emitRipples(c.x, c.y, rings = 2, maxRadiusDp = 96f, alpha = 0.22f, color = equippedTheme.accent)
                    soundManager.playPopChime(combo = 2, nodeCount = 2, isChainPulse = false)
                    if (hapticsEnabled) hapticManager.vibrateGraze()
                    lassoPath.clear()
                    isDrawing = false
                    isHomeAmbientDrawing = false
                    return
                }
                if (lassoPath.size > 140) lassoPath.removeAt(0)
                return
            }

            if (state != EngineState.PLAYING ||
                adBreakPhase == AdBreakPhase.PRE_AD_COUNTDOWN ||
                adBreakPhase == AdBreakPhase.AD_SHOWING ||
                !isDrawing ||
                lassoPath.isEmpty()
            ) return

            val pt = Point2D(x, y)
            val minSeg = 12f * density
            val last = lassoPath.last()
            if (last.distanceSqTo(pt) < minSeg * minSeg) return

            lassoPath.add(pt)
            trailTickCount++
            if (trailTickCount % 2 == 0) {
                soundManager.playTrailTick((trailTickCount / 2) % 8)
            }

            if (selectedMode != GameMode.ZEN && checkSegmentHazards(last, pt)) {
                return
            }

            val minAreaSq = (38f * density) * (38f * density)
            val snapRadius = 28f * density
            val minPerimeter = 140f * density

            // Check Figure-8 Dual Sync lobes when enough vertices exist
            if (lassoPath.size >= 12) {
                val fig8 = findFigureEightLoops(lassoPath, minLoopVertices = 5, minLoopArea = minAreaSq)
                if (fig8 != null) {
                    resolveDualLoop(fig8.first, fig8.second)
                    return
                }
            }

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

    fun onTouchEnd(x: Float, y: Float) {
        synchronized(lock) {
            if (state == EngineState.SHOP) {
                shopScreen.onTouchEnd(x, y, this)
                return
            }
            if (state == EngineState.PLAYING &&
                (adBreakPhase == AdBreakPhase.PRE_AD_COUNTDOWN || adBreakPhase == AdBreakPhase.AD_SHOWING)
            ) {
                return
            }
            if (state == EngineState.PLAYING && isDrawing && lassoPath.size >= 12) {
                val minAreaSq = (38f * density) * (38f * density)
                val fig8 = findFigureEightLoops(lassoPath, minLoopVertices = 5, minLoopArea = minAreaSq)
                if (fig8 != null) {
                    resolveDualLoop(fig8.first, fig8.second)
                    return
                }
            }
            val wasDrawing = isDrawing
            isDrawing = false
            isHomeAmbientDrawing = false
            lassoPath.clear()
            grazedHazardIds.clear()
            grazedHazardPositions.clear()
            if (wasDrawing && state == EngineState.PLAYING) {
                completeTutorialIfActive()
            }
        }
    }

    fun closeShop() {
        synchronized(lock) {
            closeShopInternal()
        }
    }

    private fun openShopInternal(initialTab: ShopTab = ShopTab.UPGRADES) {
        if (state != EngineState.SHOP) {
            previousStateBeforeShop = state
        }
        isDailyStreakModalOpen = false
        state = EngineState.SHOP
        isDrawing = false
        lassoPath.clear()
        shopScreen.onEnter(totalCoins, initialTab)
    }

    private fun closeShopInternal() {
        if (state == EngineState.SHOP) {
            state = previousStateBeforeShop
        }
    }

    private fun handleHomeTouch(x: Float, y: Float): Boolean {
        if (settingsOpen) {
            when {
                !settingsSoundRect.isEmpty && settingsSoundRect.contains(x, y) -> {
                    val nowMuted = soundManager.toggleMute()
                    prefs.edit().putBoolean(KEY_MUTED, nowMuted).apply()
                    soundManager.playUiTap()
                }
                !settingsHapticsRect.isEmpty && settingsHapticsRect.contains(x, y) -> {
                    hapticsEnabled = !hapticsEnabled
                    prefs.edit().putBoolean(KEY_HAPTICS_ENABLED, hapticsEnabled).apply()
                    if (hapticsEnabled) hapticManager.vibrateGraze()
                    soundManager.playUiTap()
                }
                !settingsCloseRect.isEmpty && settingsCloseRect.contains(x, y) -> {
                    settingsOpen = false
                }
                !settingsPanelRect.isEmpty && !settingsPanelRect.contains(x, y) -> {
                    settingsOpen = false
                }
            }
            return true
        }

        if (!homeGearRect.isEmpty && homeGearRect.contains(x, y)) {
            settingsOpen = true
            soundManager.playUiTap()
            return true
        }

        if (!homeVipRect.isEmpty && homeVipRect.contains(x, y)) {
            drawerExpanded = true
            drawerTab = DrawerTab.STORE
            soundManager.playUiTap()
            return true
        }

        if (!homePlayRect.isEmpty && homePlayRect.contains(x, y)) {
            startNewRunInternal(forceTutorial = false)
            return true
        }

        for (i in 0 until 3) {
            if (!modeSegmentRects[i].isEmpty && modeSegmentRects[i].contains(x, y)) {
                selectMode(GameMode.entries[i])
                return true
            }
        }

        if (!drawerHandleRect.isEmpty && drawerHandleRect.contains(x, y)) {
            drawerExpanded = !drawerExpanded
            soundManager.playUiTap()
            return true
        }

        for (i in 0 until 4) {
            if (!drawerTabRects[i].isEmpty && drawerTabRects[i].contains(x, y)) {
                drawerTab = DrawerTab.entries[i]
                drawerExpanded = true
                soundManager.playUiTap()
                return true
            }
        }

        if (drawerExpanded && !drawerCardRect.isEmpty && drawerCardRect.contains(x, y)) {
            when (drawerTab) {
                DrawerTab.UPGRADES -> {
                    val upgrades = ArmoryUpgrade.entries
                    for (i in upgrades.indices) {
                        if (!drawerItemActionRects[i].isEmpty && drawerItemActionRects[i].contains(x, y)) {
                            purchaseArmoryUpgrade(upgrades[i])
                            return true
                        }
                    }
                }
                DrawerTab.TRIALS -> {
                    handleMissionTouch(x, y)
                }
                DrawerTab.THEMES -> {
                    val themes = VisualThemeId.entries
                    for (i in themes.indices) {
                        if (!drawerItemActionRects[i].isEmpty && drawerItemActionRects[i].contains(x, y)) {
                            purchaseOrEquipTheme(themes[i])
                            return true
                        }
                    }
                }
                DrawerTab.STORE -> {
                    when {
                        !drawerStoreVipAdRect.isEmpty && drawerStoreVipAdRect.contains(x, y) -> requestStoreVipAd()
                        !drawerStoreCacheAdRect.isEmpty && drawerStoreCacheAdRect.contains(x, y) -> requestStoreCoinCacheAd()
                        !drawerStoreAegisRect.isEmpty && drawerStoreAegisRect.contains(x, y) -> buyStoreBoost(isAegis = true)
                        !drawerStoreOverdriveRect.isEmpty && drawerStoreOverdriveRect.contains(x, y) -> buyStoreBoost(isAegis = false)
                        !drawerStoreDailyDoubleRect.isEmpty && drawerStoreDailyDoubleRect.contains(x, y) -> requestStoreDailyDoubleAd()
                        !drawerStoreDailyClaimRect.isEmpty && drawerStoreDailyClaimRect.contains(x, y) -> grantDailyStreakRewardInternal(doubledByAd = false)
                    }
                }
            }
            return true
        }

        return false
    }

    private fun handleDailyStreakModalTouch(x: Float, y: Float) {
        val snap = getDailyStreakSnapshot()
        when {
            !dailyStreakCloseRect.isEmpty && dailyStreakCloseRect.contains(x, y) -> {
                isDailyStreakModalOpen = false
                soundManager.playTrailTick(0)
            }
            !dailyStreakPrimaryRect.isEmpty && dailyStreakPrimaryRect.contains(x, y) -> {
                if (snap.isBroken && snap.canRestoreWithAd) {
                    requestRestoreStreakViaAd()
                } else if (snap.isClaimableToday && monetizationManager.isRewardedReady()) {
                    requestDoubleDailyClaimViaAd()
                }
            }
            !dailyStreakSecondaryRect.isEmpty && dailyStreakSecondaryRect.contains(x, y) -> {
                if (snap.isClaimableToday) {
                    grantDailyStreakRewardInternal(doubledByAd = false)
                } else {
                    isDailyStreakModalOpen = false
                }
            }
            !dailyStreakCardRect.isEmpty && !dailyStreakCardRect.contains(x, y) -> {
                isDailyStreakModalOpen = false
            }
        }
    }

    private fun handlePauseTouch(x: Float, y: Float) {
        when {
            pauseResumeRect.contains(x, y) -> state = EngineState.PLAYING
            !pauseMuteRect.isEmpty && pauseMuteRect.contains(x, y) -> {
                val nowMuted = soundManager.toggleMute()
                prefs.edit().putBoolean(KEY_MUTED, nowMuted).apply()
            }
            pausePlayAgainRect.contains(x, y) -> startNewRunInternal(forceTutorial = false)
            pauseHomeRect.contains(x, y) -> initHomeShowcaseInternal()
        }
    }

    private fun handleRevivePromptTouch(x: Float, y: Float) {
        if (isWaitingForReviveAd) return
        when {
            !reviveWatchAdRect.isEmpty && reviveWatchAdRect.contains(x, y) -> {
                isWaitingForReviveAd = true
                monetizationHost.requestRewardedAction(
                    actionType = RewardedActionType.REVIVE,
                    onGranted = {
                        grantReviveInternal()
                    },
                    onUnavailable = {
                        synchronized(lock) {
                            isWaitingForReviveAd = false
                        }
                    }
                )
            }
            !reviveEndRunRect.isEmpty && reviveEndRunRect.contains(x, y) -> {
                declineReviveAndEndRun()
            }
        }
    }

    private fun handleGameOverTouch(x: Float, y: Float) {
        if (handleMissionTouch(x, y)) return
        when {
            playAgainRect.contains(x, y) -> startNewRunInternal(forceTutorial = false)
            gameOverHomeRect.contains(x, y) -> initHomeShowcaseInternal()
            gameOverShopRect.contains(x, y) -> openShopInternal()
            !reviveUsedThisRun && !reviveAdRect.isEmpty && reviveAdRect.contains(x, y) -> {
                monetizationHost.requestRewardedAction(
                    actionType = RewardedActionType.REVIVE,
                    onGranted = { grantReviveInternal() }
                )
            }
            !coinsDoubledThisRun && runCoins > 0 && !doubleCoinsAdRect.isEmpty && doubleCoinsAdRect.contains(x, y) -> {
                monetizationHost.requestRewardedAction(
                    actionType = RewardedActionType.DOUBLE_COINS,
                    onGranted = { grantDoubleCoinsInternal() }
                )
            }
            !mythicArmedForNextRun && !mythicUpgradeGameOverRect.isEmpty && mythicUpgradeGameOverRect.contains(x, y) -> {
                monetizationHost.requestRewardedAction(
                    actionType = RewardedActionType.MYTHIC_UPGRADE,
                    onGranted = { grantMythicUpgradeInternal() }
                )
            }
        }
    }

    fun purchaseArmoryUpgrade(upgrade: ArmoryUpgrade): Boolean {
        val current = upgradeLevels[upgrade.ordinal]
        if (current >= ArmoryUpgrade.MAX_LEVEL) {
            showToast("${upgrade.title} already MAX!")
            return false
        }
        val cost = upgrade.nextLevelCost(current)
        if (totalCoins < cost) {
            showToast("Need ${cost - totalCoins} more Coins")
            return false
        }
        totalCoins -= cost
        val nextLevel = current + 1
        upgradeLevels[upgrade.ordinal] = nextLevel
        prefs.edit()
            .putInt(KEY_TOTAL_COINS, totalCoins)
            .putInt(KEY_UPGRADE_PREFIX + upgrade.id, nextLevel)
            .apply()

        if (nextLevel == ArmoryUpgrade.MAX_LEVEL) {
            soundManager.playFeverFanfare()
        } else {
            soundManager.playPopChime(combo = 3 + nextLevel, nodeCount = 2, isChainPulse = false)
        }
        hapticManager.vibrateLoopClosure()
        showToast("${upgrade.title} LVL $nextLevel!")
        return true
    }

    fun requestVipStampFromArmory() {
        if (monetizationManager.isVip()) {
            showToast("24-Hour VIP Pass already active!")
            return
        }
        if (!monetizationManager.isRewardedReady()) {
            monetizationManager.preloadRewarded()
            showToast("Ad not ready — try again")
            return
        }
        pendingRewardSource = PendingRewardSource.VIP_MODE
        wasMutedBeforeRewardedAd = soundManager.isMuted()
        soundManager.setMuted(true)
        monetizationHost.requestRewardedAction(
            actionType = RewardedActionType.VIP_TRIAL_AD,
            onGranted = {
                synchronized(lock) {
                    soundManager.setMuted(wasMutedBeforeRewardedAd)
                    if (pendingRewardSource != PendingRewardSource.VIP_MODE) return@synchronized
                    pendingRewardSource = PendingRewardSource.NONE
                    val activated24h = monetizationManager.recordVipStampAdCompleted()
                    rewardedAdShownThisRun = true
                    val count = monetizationManager.getVipAdStamps()
                    shopScreen.triggerVipStampProgressFX(count, activated24h)
                    if (activated24h) {
                        soundManager.playFeverFanfare()
                        hapticManager.vibrateLoopClosure()
                    } else {
                        soundManager.playPopChime(combo = 3 + count, nodeCount = 2, isChainPulse = false)
                        hapticManager.vibrateGraze()
                    }
                }
            },
            onUnavailable = {
                synchronized(lock) {
                    soundManager.setMuted(wasMutedBeforeRewardedAd)
                    if (pendingRewardSource == PendingRewardSource.VIP_MODE) {
                        pendingRewardSource = PendingRewardSource.NONE
                    }
                }
            }
        )
    }

    fun requestSupplyDropFromArmory() {
        if (!monetizationManager.isRewardedReady()) {
            monetizationManager.preloadRewarded()
            showToast("Ad not ready — try again")
            return
        }
        pendingRewardSource = PendingRewardSource.SUPPLY_DROP
        wasMutedBeforeRewardedAd = soundManager.isMuted()
        soundManager.setMuted(true)
        monetizationHost.requestRewardedAction(
            actionType = RewardedActionType.FREE_COINS_150,
            onGranted = {
                synchronized(lock) {
                    soundManager.setMuted(wasMutedBeforeRewardedAd)
                    if (pendingRewardSource != PendingRewardSource.SUPPLY_DROP) return@synchronized
                    pendingRewardSource = PendingRewardSource.NONE
                    rewardedAdShownThisRun = true
                    creditPurchasedCoins(150)
                    shopScreen.triggerSupplyDropRewardFX(150)
                    soundManager.playFeverFanfare()
                    hapticManager.vibrateLoopClosure()
                    showToast("+150 Supply Drop Coins!")
                }
            },
            onUnavailable = {
                synchronized(lock) {
                    soundManager.setMuted(wasMutedBeforeRewardedAd)
                    if (pendingRewardSource == PendingRewardSource.SUPPLY_DROP) {
                        pendingRewardSource = PendingRewardSource.NONE
                    }
                }
            }
        )
    }

    fun requestMegaVaultFromArmory() {
        val remMs = getMegaVaultCooldownRemainingMs()
        if (remMs > 0L) {
            showToast("Mega Vault ready in ${getMegaVaultCooldownLabel()}")
            return
        }
        if (!monetizationManager.isRewardedReady()) {
            monetizationManager.preloadRewarded()
            showToast("Ad not ready — try again")
            return
        }
        pendingRewardSource = PendingRewardSource.MEGA_PACK_CLAIM
        wasMutedBeforeRewardedAd = soundManager.isMuted()
        soundManager.setMuted(true)
        monetizationHost.requestRewardedAction(
            actionType = RewardedActionType.FREE_COINS_150,
            onGranted = {
                synchronized(lock) {
                    soundManager.setMuted(wasMutedBeforeRewardedAd)
                    if (pendingRewardSource != PendingRewardSource.MEGA_PACK_CLAIM) return@synchronized
                    pendingRewardSource = PendingRewardSource.NONE
                    rewardedAdShownThisRun = true
                    megaVaultNextReadyAtMs = System.currentTimeMillis() + MEGA_VAULT_COOLDOWN_MS
                    prefs.edit().putLong(KEY_MEGA_VAULT_NEXT_AT_MS, megaVaultNextReadyAtMs).apply()
                    creditPurchasedCoins(400)
                    shopScreen.triggerMegaVaultRewardFX(400)
                    soundManager.playFeverFanfare()
                    hapticManager.vibrateLoopClosure()
                    showToast("+400 Mega Vault Coins!")
                }
            },
            onUnavailable = {
                synchronized(lock) {
                    soundManager.setMuted(wasMutedBeforeRewardedAd)
                    if (pendingRewardSource == PendingRewardSource.MEGA_PACK_CLAIM) {
                        pendingRewardSource = PendingRewardSource.NONE
                    }
                }
            }
        )
    }

    fun requestSkipMegaVaultCooldownFromArmory() {
        val remMs = getMegaVaultCooldownRemainingMs()
        if (remMs <= 0L) {
            showToast("Mega Vault ready to claim!")
            return
        }
        if (!monetizationManager.isRewardedReady()) {
            monetizationManager.preloadRewarded()
            showToast("Ad not ready — try again")
            return
        }
        pendingRewardSource = PendingRewardSource.MEGA_PACK_SKIP
        wasMutedBeforeRewardedAd = soundManager.isMuted()
        soundManager.setMuted(true)
        monetizationHost.requestRewardedAction(
            actionType = RewardedActionType.MEGA_PACK_SKIP,
            onGranted = {
                synchronized(lock) {
                    soundManager.setMuted(wasMutedBeforeRewardedAd)
                    if (pendingRewardSource != PendingRewardSource.MEGA_PACK_SKIP) return@synchronized
                    pendingRewardSource = PendingRewardSource.NONE
                    rewardedAdShownThisRun = true
                    megaVaultNextReadyAtMs = 0L
                    prefs.edit().putLong(KEY_MEGA_VAULT_NEXT_AT_MS, 0L).apply()
                    shopScreen.triggerMegaVaultSkipCooldownFX()
                    soundManager.playPopChime(combo = 4, nodeCount = 2, isChainPulse = false)
                    hapticManager.vibrateLoopClosure()
                    showToast("Cooldown cleared! Mega Vault ready!")
                }
            },
            onUnavailable = {
                synchronized(lock) {
                    soundManager.setMuted(wasMutedBeforeRewardedAd)
                    if (pendingRewardSource == PendingRewardSource.MEGA_PACK_SKIP) {
                        pendingRewardSource = PendingRewardSource.NONE
                    }
                }
            }
        )
    }

    private fun handleMissionTouch(x: Float, y: Float): Boolean {
        for (i in 0 until 3) {
            if (!missionDoubleClaimRects[i].isEmpty && missionDoubleClaimRects[i].contains(x, y)) {
                requestDoubleMissionClaim(i)
                return true
            }
            if (!missionClaimRects[i].isEmpty && missionClaimRects[i].contains(x, y)) {
                claimMissionSlotInternal(i, doubledByAd = false)
                return true
            }
            if (!missionRerollRects[i].isEmpty && missionRerollRects[i].contains(x, y)) {
                requestRerollMissionSlot(i)
                return true
            }
        }
        return false
    }

    private fun requestRerollMissionSlot(slotIndex: Int) {
        if (slotIndex !in activeMissions.indices) return
        if (activeMissions[slotIndex].completed) return
        if (!monetizationManager.isRewardedReady()) {
            showToast("Rewarded ad loading, try again shortly")
            return
        }
        monetizationHost.requestRewardedAction(
            actionType = RewardedActionType.FREE_COINS_150,
            onGranted = {
                synchronized(lock) {
                    if (slotIndex in activeMissions.indices && !activeMissions[slotIndex].completed) {
                        rewardedAdShownThisRun = true
                        val fresh = pickReplacementMission(slotIndex)
                        activeMissions[slotIndex] = fresh
                        saveMissionSlot(slotIndex, fresh)
                        soundManager.playPopChime(combo = 3, nodeCount = 2, isChainPulse = false)
                        hapticManager.vibrateGraze()
                        showToast("Mission Rerolled: ${fresh.title}")
                    }
                }
            }
        )
    }

    private fun requestDoubleMissionClaim(slotIndex: Int) {
        if (slotIndex !in activeMissions.indices) return
        if (!activeMissions[slotIndex].completed) return
        if (!monetizationManager.isRewardedReady()) {
            showToast("Rewarded ad loading, try again shortly")
            return
        }
        monetizationHost.requestRewardedAction(
            actionType = RewardedActionType.FREE_COINS_150,
            onGranted = {
                synchronized(lock) {
                    claimMissionSlotInternal(slotIndex, doubledByAd = true)
                }
            }
        )
    }

    private fun claimMissionSlotInternal(slotIndex: Int, doubledByAd: Boolean) {
        if (slotIndex !in activeMissions.indices) return
        val mission = activeMissions[slotIndex]
        if (!mission.completed) return

        val payout = mission.rewardCoins * if (doubledByAd) 2 else 1
        totalCoins += payout
        if (doubledByAd) {
            rewardedAdShownThisRun = true
        }
        prefs.edit().putInt(KEY_TOTAL_COINS, totalCoins).apply()

        val nextMission = pickReplacementMission(slotIndex)
        activeMissions[slotIndex] = nextMission
        saveMissionSlot(slotIndex, nextMission)

        soundManager.playFeverFanfare()
        hapticManager.vibrateLoopClosure()
        showToast(
            if (doubledByAd) "2× Mission Payout! +$payout Coins"
            else "Mission Claimed! +$payout Coins"
        )
    }

    private fun loadOrInitMissions() {
        activeMissions.clear()
        val editor = prefs.edit()
        var dirty = false
        for (slot in 0 until 3) {
            val savedId = prefs.getString(KEY_MISSION_ID_PREFIX + slot, null)
            val tmpl = MISSION_POOL.firstOrNull { it.id == savedId }
            if (tmpl != null && activeMissions.none { it.templateId == tmpl.id }) {
                val savedProg = prefs.getInt(KEY_MISSION_PROG_PREFIX + slot, 0).coerceIn(0, tmpl.target)
                activeMissions.add(
                    ActiveMission(
                        slotIndex = slot,
                        templateId = tmpl.id,
                        type = tmpl.type,
                        title = tmpl.title,
                        target = tmpl.target,
                        progress = savedProg,
                        rewardCoins = tmpl.rewardCoins,
                        completed = savedProg >= tmpl.target
                    )
                )
            } else {
                val picked = pickReplacementTemplate(excludingIds = activeMissions.map { it.templateId }.toSet(), excludingTypes = activeMissions.map { it.type }.toSet())
                val fresh = ActiveMission(
                    slotIndex = slot,
                    templateId = picked.id,
                    type = picked.type,
                    title = picked.title,
                    target = picked.target,
                    progress = 0,
                    rewardCoins = picked.rewardCoins,
                    completed = false
                )
                activeMissions.add(fresh)
                editor.putString(KEY_MISSION_ID_PREFIX + slot, fresh.templateId)
                editor.putInt(KEY_MISSION_PROG_PREFIX + slot, 0)
                dirty = true
            }
        }
        if (dirty) editor.apply()
    }

    private fun pickReplacementMission(slotIndex: Int): ActiveMission {
        val otherIds = HashSet<String>()
        val otherTypes = HashSet<MissionType>()
        for (i in activeMissions.indices) {
            if (i != slotIndex) {
                otherIds.add(activeMissions[i].templateId)
                otherTypes.add(activeMissions[i].type)
            }
        }
        otherIds.add(activeMissions[slotIndex].templateId)
        val picked = pickReplacementTemplate(otherIds, otherTypes)
        return ActiveMission(
            slotIndex = slotIndex,
            templateId = picked.id,
            type = picked.type,
            title = picked.title,
            target = picked.target,
            progress = 0,
            rewardCoins = picked.rewardCoins,
            completed = false
        )
    }

    private fun pickReplacementTemplate(excludingIds: Set<String>, excludingTypes: Set<MissionType>): MissionTemplate {
        val diffTypePool = MISSION_POOL.filter { it.id !in excludingIds && it.type !in excludingTypes }
        if (diffTypePool.isNotEmpty()) {
            return diffTypePool[Random.nextInt(diffTypePool.size)]
        }
        val diffIdPool = MISSION_POOL.filter { it.id !in excludingIds }
        if (diffIdPool.isNotEmpty()) {
            return diffIdPool[Random.nextInt(diffIdPool.size)]
        }
        return MISSION_POOL[Random.nextInt(MISSION_POOL.size)]
    }

    private fun saveMissionSlot(slot: Int, mission: ActiveMission) {
        prefs.edit()
            .putString(KEY_MISSION_ID_PREFIX + slot, mission.templateId)
            .putInt(KEY_MISSION_PROG_PREFIX + slot, mission.progress)
            .apply()
    }

    private fun updateMissionsForType(type: MissionType, value: Int, isCumulative: Boolean) {
        if (value <= 0) return
        var editor: SharedPreferences.Editor? = null
        for (i in activeMissions.indices) {
            val m = activeMissions[i]
            if (m.type != type || m.completed) continue
            val newProg = if (isCumulative) {
                (m.progress + value).coerceAtMost(m.target)
            } else {
                max(m.progress, value).coerceAtMost(m.target)
            }
            if (newProg != m.progress) {
                val nowDone = newProg >= m.target
                val updated = m.copy(progress = newProg, completed = nowDone)
                activeMissions[i] = updated
                if (editor == null) editor = prefs.edit()
                editor.putInt(KEY_MISSION_PROG_PREFIX + i, newProg)
                if (nowDone) {
                    showToast("MISSION COMPLETE: ${m.title}!")
                }
            }
        }
        editor?.apply()
    }

    fun requestTrialSkinFromShop(trail: TrailGlow, skinIndex: Int) {
        synchronized(lock) {
            if (isTrailUnlocked(trail)) {
                showToast("${trail.displayName} already unlocked!")
                return
            }
            if (trialTrail == trail) {
                showToast("${trail.displayName} trial already active!")
                return
            }
        }
        if (!monetizationManager.isRewardedReady()) {
            showToast("Rewarded ad loading, try again shortly")
            return
        }
        monetizationHost.requestRewardedAction(
            actionType = RewardedActionType.FREE_COINS_150,
            onGranted = {
                grantTrialSkinInternal(trail, skinIndex)
            }
        )
    }

    private fun grantTrialSkinInternal(trail: TrailGlow, skinIndex: Int) {
        synchronized(lock) {
            if (isTrailUnlocked(trail)) return
            rewardedAdShownThisRun = true
            if (trialTrail == null) {
                previousEquippedTrail = equippedTrail
                previousExplicitTrailChoice = hasExplicitTrailChoice
            }
            trialTrail = trail
            trialRunConsumedOnGameOver = null
            shopScreen.triggerSkinTrialActivatedFX(skinIndex)
            soundManager.playFeverFanfare()
            hapticManager.vibrateLoopClosure()
            showToast("TRIAL ACTIVE: ${trail.displayName} (Next Run)")
        }
    }

    fun getDailyStreakBaseCoins(day: Int): Int {
        return when (day) {
            1 -> 50
            2 -> 100
            3 -> 150
            4 -> 200
            5 -> 300
            6 -> 400
            7 -> 750
            else -> 50
        }
    }

    private fun currentLocalDayNumber(): Long {
        val cal = Calendar.getInstance()
        val year = cal.get(Calendar.YEAR)
        val month = cal.get(Calendar.MONTH) + 1
        val day = cal.get(Calendar.DAY_OF_MONTH)
        val a = (14 - month) / 12
        val y = year + 4800 - a
        val m = month + 12 * a - 3
        return (day + (153 * m + 2) / 5 + 365 * y + y / 4 - y / 100 + y / 400 - 32045).toLong()
    }

    fun getDailyStreakSnapshot(): DailyStreakSnapshot = synchronized(lock) {
        getDailyStreakSnapshotLocked(currentLocalDayNumber())
    }

    private fun getDailyStreakSnapshotLocked(today: Long): DailyStreakSnapshot {
        val cal = Calendar.getInstance()
        val elapsedSecToday = cal.get(Calendar.HOUR_OF_DAY) * 3600 +
            cal.get(Calendar.MINUTE) * 60 +
            cal.get(Calendar.SECOND)
        val remainingSec = (86_400 - elapsedSecToday).coerceIn(0, 86_400)
        val hoursUntilNext = ceil(remainingSec / 3600.0).toInt().coerceIn(1, 24)
        val dayProgress = (elapsedSecToday / 86_400f).coerceIn(0.05f, 1f)

        return when {
            streakLastClaimDay < 0L -> {
                DailyStreakSnapshot(
                    activeCycleDay = 1,
                    brokenFromDay = 0,
                    isClaimableToday = true,
                    isBroken = false,
                    canRestoreWithAd = false,
                    claimedDaysCompleted = 0,
                    baseCoins = getDailyStreakBaseCoins(1),
                    hoursUntilNextClaim = hoursUntilNext,
                    dayCooldownProgress = dayProgress
                )
            }
            streakLastClaimDay > today -> {
                val safeDay = streakClaimedDayCount.coerceIn(1, 7)
                DailyStreakSnapshot(
                    activeCycleDay = safeDay,
                    brokenFromDay = 0,
                    isClaimableToday = false,
                    isBroken = false,
                    canRestoreWithAd = false,
                    claimedDaysCompleted = streakClaimedDayCount,
                    baseCoins = getDailyStreakBaseCoins(safeDay),
                    hoursUntilNextClaim = hoursUntilNext,
                    dayCooldownProgress = dayProgress
                )
            }
            streakLastClaimDay == today -> {
                val safeDay = streakClaimedDayCount.coerceIn(1, 7)
                DailyStreakSnapshot(
                    activeCycleDay = safeDay,
                    brokenFromDay = 0,
                    isClaimableToday = false,
                    isBroken = false,
                    canRestoreWithAd = false,
                    claimedDaysCompleted = streakClaimedDayCount,
                    baseCoins = getDailyStreakBaseCoins(safeDay),
                    hoursUntilNextClaim = hoursUntilNext,
                    dayCooldownProgress = dayProgress
                )
            }
            streakLastClaimDay == today - 1L -> {
                val nextDay = if (streakClaimedDayCount in 1..6) streakClaimedDayCount + 1 else 1
                DailyStreakSnapshot(
                    activeCycleDay = nextDay,
                    brokenFromDay = 0,
                    isClaimableToday = true,
                    isBroken = false,
                    canRestoreWithAd = false,
                    claimedDaysCompleted = if (nextDay == 1) 0 else streakClaimedDayCount,
                    baseCoins = getDailyStreakBaseCoins(nextDay),
                    hoursUntilNextClaim = hoursUntilNext,
                    dayCooldownProgress = dayProgress
                )
            }
            else -> {
                val hasRestorableStreak = streakClaimedDayCount in 2..6 && !streakRestoreUsedInCycle
                DailyStreakSnapshot(
                    activeCycleDay = 1,
                    brokenFromDay = if (hasRestorableStreak) streakClaimedDayCount else 0,
                    isClaimableToday = true,
                    isBroken = hasRestorableStreak,
                    canRestoreWithAd = hasRestorableStreak && monetizationManager.isRewardedReady(),
                    claimedDaysCompleted = 0,
                    baseCoins = getDailyStreakBaseCoins(1),
                    hoursUntilNextClaim = hoursUntilNext,
                    dayCooldownProgress = dayProgress
                )
            }
        }
    }

    private fun requestDoubleDailyClaimViaAd() {
        val snap = getDailyStreakSnapshotLocked(currentLocalDayNumber())
        if (!snap.isClaimableToday || snap.isBroken) return
        if (!monetizationManager.isRewardedReady()) {
            showToast("Rewarded ad loading, try again shortly")
            return
        }
        monetizationHost.requestRewardedAction(
            actionType = RewardedActionType.FREE_COINS_150,
            onGranted = {
                synchronized(lock) {
                    grantDailyStreakRewardInternal(doubledByAd = true)
                }
            }
        )
    }

    private fun requestRestoreStreakViaAd() {
        val snap = getDailyStreakSnapshotLocked(currentLocalDayNumber())
        if (!snap.isBroken || streakRestoreUsedInCycle) return
        if (!monetizationManager.isRewardedReady()) {
            showToast("Rewarded ad loading, try again shortly")
            return
        }
        monetizationHost.requestRewardedAction(
            actionType = RewardedActionType.FREE_COINS_150,
            onGranted = {
                synchronized(lock) {
                    restoreBrokenStreakInternal()
                }
            }
        )
    }

    private fun restoreBrokenStreakInternal() {
        val today = currentLocalDayNumber()
        val snap = getDailyStreakSnapshotLocked(today)
        if (!snap.isBroken || streakRestoreUsedInCycle) return

        rewardedAdShownThisRun = true
        streakLastClaimDay = today - 1L
        streakRestoreUsedInCycle = true

        prefs.edit()
            .putLong(KEY_STREAK_LAST_CLAIM_DAY, streakLastClaimDay)
            .putBoolean(KEY_STREAK_RESTORE_USED_CYCLE, true)
            .apply()

        soundManager.playFeverFanfare()
        hapticManager.vibrateLoopClosure()
        val nextDay = (streakClaimedDayCount + 1).coerceIn(2, 7)
        showToast("Streak restored! Day $nextDay ready to claim")
    }

    private fun grantDailyStreakRewardInternal(doubledByAd: Boolean) {
        val today = currentLocalDayNumber()
        val snap = getDailyStreakSnapshotLocked(today)
        if (!snap.isClaimableToday) return

        val targetDay = snap.activeCycleDay
        val base = getDailyStreakBaseCoins(targetDay)
        val mysteryBonus = if (targetDay == 7) {
            (3 + Random.nextInt(5)) * 50
        } else {
            0
        }
        val multiplier = if (doubledByAd) 2 else 1
        val totalAwarded = (base + mysteryBonus) * multiplier

        streakClaimedDayCount = targetDay
        streakLastClaimDay = today
        if (targetDay == 1) {
            streakRestoreUsedInCycle = false
        }
        totalCoins += totalAwarded
        if (doubledByAd) {
            rewardedAdShownThisRun = true
        }

        prefs.edit()
            .putInt(KEY_STREAK_CLAIMED_DAY_COUNT, streakClaimedDayCount)
            .putLong(KEY_STREAK_LAST_CLAIM_DAY, streakLastClaimDay)
            .putBoolean(KEY_STREAK_RESTORE_USED_CYCLE, streakRestoreUsedInCycle)
            .putInt(KEY_TOTAL_COINS, totalCoins)
            .apply()

        isDailyStreakModalOpen = false
        soundManager.playFeverFanfare()
        hapticManager.vibrateLoopClosure()

        val msg = when {
            targetDay == 7 && doubledByAd ->
                "DAY 7 2×! +$totalAwarded Coins (+${mysteryBonus * 2} Mystery!)"
            targetDay == 7 ->
                "DAY 7! +$totalAwarded Coins (+$mysteryBonus Mystery Drop!)"
            doubledByAd ->
                "DAY $targetDay 2× STREAK! +$totalAwarded Coins"
            else ->
                "DAY $targetDay STREAK! +$totalAwarded Coins"
        }
        showToast(msg)
    }

    fun handleTrailPurchaseOrEquip(trail: TrailGlow): Boolean {
        val unlocked = isTrailUnlocked(trail)
        if (unlocked) {
            trialTrail = null
            previousEquippedTrail = null
            previousExplicitTrailChoice = false
            trialRunConsumedOnGameOver = null
            equippedTrail = trail
            hasExplicitTrailChoice = true
            prefs.edit()
                .putString(KEY_EQUIPPED_TRAIL, trail.id)
                .putBoolean(KEY_EXPLICIT_TRAIL_CHOICE, true)
                .apply()
            soundManager.playPopChime(combo = 3, nodeCount = 2, isChainPulse = false)
            hapticManager.vibrateGraze()
            showToast("Equipped ${trail.displayName}")
            return true
        }

        if (totalCoins >= trail.coinCost) {
            totalCoins -= trail.coinCost
            unlockedTrails.add(trail.id)
            trialTrail = null
            previousEquippedTrail = null
            previousExplicitTrailChoice = false
            trialRunConsumedOnGameOver = null
            equippedTrail = trail
            hasExplicitTrailChoice = true
            prefs.edit()
                .putInt(KEY_TOTAL_COINS, totalCoins)
                .putStringSet(KEY_UNLOCKED_TRAILS, unlockedTrails.toSet())
                .putString(KEY_EQUIPPED_TRAIL, trail.id)
                .putBoolean(KEY_EXPLICIT_TRAIL_CHOICE, true)
                .apply()
            soundManager.playFeverFanfare()
            hapticManager.vibrateLoopClosure()
            showToast("Unlocked ${trail.displayName}!")
            return true
        } else {
            val missing = trail.coinCost - totalCoins
            showToast("Need $missing more Coins")
            return false
        }
    }

    private fun grantReviveInternal() {
        synchronized(lock) {
            if ((state != EngineState.REVIVE_PROMPT && state != EngineState.GAME_OVER) || reviveUsedThisRun) {
                isWaitingForReviveAd = false
                return
            }
            val wasAlreadyGameOver = state == EngineState.GAME_OVER
            reviveUsedThisRun = true
            rewardedAdShownThisRun = true
            isWaitingForReviveAd = false
            state = EngineState.PLAYING
            reviveInvulnTimer = 3.0f
            overloadProgress = min(overloadProgress, 0.30f)
            lassoPath.clear()
            isDrawing = false
            grazedHazardIds.clear()
            updateMissionsForType(MissionType.TRIGGER_REVIVE, 1, isCumulative = true)

            if (wasAlreadyGameOver && runCoins > 0) {
                // Unbank runCoins back into risk if revived from Game Over fallback
                totalCoins = max(0, totalCoins - runCoins)
                prefs.edit().putInt(KEY_TOTAL_COINS, totalCoins).apply()
            }

            val blastCenter = breachPoint ?: Point2D(width * 0.5f, height * 0.5f)
            val blastRadius = max(width * 0.65f, 220f * density)
            val blastRadiusSq = blastRadius * blastRadius

            // Clear nearby red hazards with a cyan shockwave burst
            for (i in nodes.size - 1 downTo 0) {
                val node = nodes[i]
                if (node.type == NodeType.RED_HAZARD && node.pos.distanceSqTo(blastCenter) <= blastRadiusSq) {
                    spawnBurst(node.pos.x, node.pos.y, Color.rgb(0, 240, 255), 16)
                    nodes.removeAt(i)
                }
            }

            shockwaves.add(
                ShockwaveFX(
                    x = blastCenter.x,
                    y = blastCenter.y,
                    radius = 12f,
                    maxRadius = blastRadius,
                    color = Color.rgb(0, 240, 255),
                    life = 0.55f,
                    maxLife = 0.55f
                )
            )
            callouts.add(
                FloatingCallout(
                    text = "SHIELD ACTIVE · 3s",
                    x = width * 0.5f,
                    y = height * 0.36f,
                    vy = -30f * density,
                    color = Color.rgb(0, 240, 255),
                    life = 1.2f,
                    maxLife = 1.2f,
                    scale = 1.25f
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
            rewardedAdShownThisRun = true
            val bonus = runCoins
            runCoins += bonus
            totalCoins += bonus
            prefs.edit().putInt(KEY_TOTAL_COINS, totalCoins).apply()
            if (width > 0f && height > 0f) {
                spawnBurst(width * 0.5f, height * 0.40f, Color.rgb(255, 184, 0), 26)
                spawnBurst(width * 0.5f, height * 0.40f, Color.rgb(52, 211, 153), 14)
                callouts.add(
                    FloatingCallout(
                        text = "+$bonus BONUS COINS!",
                        x = width * 0.5f,
                        y = height * 0.34f,
                        vy = -34f * density,
                        color = Color.rgb(255, 184, 0),
                        life = 1.25f,
                        maxLife = 1.25f,
                        scale = 1.25f
                    )
                )
            }
            soundManager.playFeverFanfare()
            hapticManager.vibrateLoopClosure()
            showToast("+$bonus Bonus Coins Added!")
        }
    }

    private fun grantMythicUpgradeInternal() {
        synchronized(lock) {
            rewardedAdShownThisRun = true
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
        val streakMult = loopStreak.coerceIn(1, 5)
        val nearInnerMargin = 15f * density
        val nearOuterMargin = 45f * density

        for (node in nodes) {
            val isArmedPhase = node.isPhaseNode && node.phaseArmed
            if ((node.type != NodeType.RED_HAZARD && !isArmedPhase) || node.spawnGraceTimer > 0f) continue

            val distSq = pointToSegmentDistanceSq(node.pos, segA, segB)
            val pulseMult = if (!isArmedPhase && node.pulseActiveTimer > 0f) 1.55f else 1f
            val lethalRadius = node.radius * pulseMult + 2.5f * density
            if (distSq <= lethalRadius * lethalRadius) {
                if (reviveInvulnTimer > 0f) {
                    if (grazedHazardIds.add(node.id)) {
                        spawnBurst(node.pos.x, node.pos.y, Color.rgb(0, 240, 255), 10)
                    }
                    continue
                }
                if (shieldCharges > 0) {
                    shieldCharges -= 1
                    val shieldLvl = upgradeLevels[ArmoryUpgrade.SHIELD_MATRIX.ordinal]
                    node.type = NodeType.GOLD
                    val vr = computeVisualRadius(NodeType.GOLD)
                    node.radius = vr
                    node.hitRadius = computeHitRadius(NodeType.GOLD, vr)
                    node.spawnGraceTimer = 1.2f + shieldLvl * 0.25f
                    node.telegraphTimer = 0f
                    node.pulseActiveTimer = 0f
                    node.nearMissGlow = 0f
                    spawnBurst(node.pos.x, node.pos.y, Color.rgb(0, 240, 255), 22, glassShatter = true)
                    shockwaves.add(
                        ShockwaveFX(
                            x = node.pos.x,
                            y = node.pos.y,
                            radius = 12f,
                            maxRadius = 110f * density,
                            color = Color.rgb(0, 240, 255),
                            life = 0.42f,
                            maxLife = 0.42f
                        )
                    )
                    callouts.add(
                        FloatingCallout(
                            text = "SHIELD DEFLECT!",
                            x = node.pos.x,
                            y = node.pos.y - 16f * density,
                            vy = -44f * density,
                            color = Color.rgb(0, 240, 255),
                            life = 0.95f,
                            maxLife = 0.95f,
                            scale = 1.15f
                        )
                    )
                    soundManager.playFeverFanfare()
                    hapticManager.vibrateLoopClosure()
                    return false
                }

                // Daily 60s hazard hit applies a -5.0s time penalty
                if (selectedMode == GameMode.DAILY) {
                    dailyRemainingSec = max(0f, dailyRemainingSec - DAILY_HAZARD_PENALTY_SEC)
                }
                node.nearMissGlow = 1f
                val stride = max(1, lassoPath.size / 10)
                var idx = 0
                while (idx < lassoPath.size) {
                    val lp = lassoPath[idx]
                    spawnBurst(
                        lp.x,
                        lp.y,
                        if (idx % 2 == 0) Color.rgb(220, 71, 90) else Color.rgb(248, 250, 252),
                        4,
                        glassShatter = true
                    )
                    idx += stride
                }
                spawnBurst(node.pos.x, node.pos.y, Color.rgb(220, 71, 90), 16, glassShatter = true)
                emitRipples(node.pos.x, node.pos.y, rings = 2, maxRadiusDp = 86f, alpha = 0.28f, color = Color.rgb(220, 71, 90))
                shakeAmplitude = 9.5f * density
                combo = 1
                loopStreak = 0
                syncChain = 0
                comboTimer = 0f
                isDrawing = false
                lassoPath.clear()
                grazedHazardIds.clear()
                grazedHazardPositions.clear()
                soundManager.playLassoShatterThud()
                if (hapticsEnabled) hapticManager.vibrateCollision()
                callouts.add(
                    FloatingCallout(
                        text = if (selectedMode == GameMode.DAILY) "-5.0s • SHATTERED" else "SHATTERED",
                        x = node.pos.x,
                        y = node.pos.y - 20f * density,
                        vy = -34f * density,
                        color = Color.rgb(242, 109, 125),
                        life = 0.88f,
                        maxLife = 0.88f,
                        scale = 0.98f
                    )
                )
                return true
            }

            val nearInner = lethalRadius + nearInnerMargin
            val nearOuter = lethalRadius + nearOuterMargin
            if (distSq >= nearInner * nearInner && distSq <= nearOuter * nearOuter) {
                node.nearMissGlow = 1f
                if (grazedHazardIds.add(node.id)) {
                    soundManager.playGrazeTick(streakMult)
                    hapticManager.vibrateGraze()
                }
                grazedHazardPositions[node.id] = node.pos.copyPt()
            }
        }
        return false
    }

    private fun triggerVipEmpPulse(center: Point2D) {
        empUsedThisRun = true
        val blastRadius = 185f * density
        val blastRadiusSq = blastRadius * blastRadius
        val pullRadius = 260f * density
        val pullRadiusSq = pullRadius * pullRadius

        shockwaves.add(
            ShockwaveFX(
                x = center.x,
                y = center.y,
                radius = 12f * density,
                maxRadius = blastRadius,
                color = Color.rgb(255, 184, 0),
                life = 0.48f,
                maxLife = 0.48f
            )
        )
        shockwaves.add(
            ShockwaveFX(
                x = center.x,
                y = center.y,
                radius = 8f * density,
                maxRadius = blastRadius * 0.74f,
                color = Color.rgb(0, 240, 255),
                life = 0.36f,
                maxLife = 0.36f
            )
        )
        spawnBurst(center.x, center.y, Color.rgb(255, 184, 0), 22)
        spawnBurst(center.x, center.y, Color.rgb(0, 240, 255), 14)

        var destroyedHazards = 0
        for (i in nodes.size - 1 downTo 0) {
            val node = nodes[i]
            val distSq = node.pos.distanceSqTo(center)
            if (node.type == NodeType.RED_HAZARD && distSq <= blastRadiusSq) {
                nodes.removeAt(i)
                destroyedHazards++
                score += 120 * combo
                spawnBurst(node.pos.x, node.pos.y, Color.rgb(255, 59, 92), 18)
                spawnBurst(node.pos.x, node.pos.y, Color.rgb(255, 184, 0), 8)
                zapArcs.add(
                    ZapArcFX(
                        x1 = center.x,
                        y1 = center.y,
                        x2 = node.pos.x,
                        y2 = node.pos.y,
                        color = Color.rgb(255, 184, 0),
                        life = 0.32f,
                        maxLife = 0.32f
                    )
                )
            } else if (node.type != NodeType.RED_HAZARD && distSq <= pullRadiusSq) {
                val dist = sqrt(distSq)
                if (dist > 22f * density) {
                    val nx = (center.x - node.pos.x) / dist
                    val ny = (center.y - node.pos.y) / dist
                    val pullStep = min(dist - 22f * density, dist * 0.56f)
                    node.pos.x += nx * pullStep
                    node.pos.y += ny * pullStep
                    val spd = sqrt(node.vel.x * node.vel.x + node.vel.y * node.vel.y).coerceAtLeast(36f * density)
                    node.vel.x = nx * spd * 0.7f
                    node.vel.y = ny * spd * 0.7f
                }
            }
        }

        if (score > highScore) {
            highScore = score
            prefs.edit().putInt(KEY_HIGH_SCORE, highScore).apply()
        }

        shakeAmplitude = 12f * density
        hitStopTimer = 0.032f
        soundManager.playFeverFanfare()
        hapticManager.vibrateLoopClosure()

        val calloutText = if (destroyedHazards > 0) {
            "EMP PULSE · $destroyedHazards CLEARED!"
        } else {
            "EMP PULSE!"
        }
        callouts.add(
            FloatingCallout(
                text = calloutText,
                x = center.x.coerceIn(72f * density, max(72f * density, width - 72f * density)),
                y = (center.y - 24f * density).coerceAtLeast(80f * density),
                vy = -38f * density,
                color = Color.rgb(255, 184, 0),
                life = 1.05f,
                maxLife = 1.05f,
                scale = 1.24f
            )
        )
    }

    private fun updateVipCyberDrone(dt: Float) {
        if (width <= 0f || height <= 0f) return
        val anchor = if (isDrawing && lassoPath.isNotEmpty()) {
            lassoPath.last()
        } else if (droneInitialized) {
            Point2D(width * 0.5f, height * 0.52f)
        } else {
            Point2D(width * 0.5f, height * 0.52f)
        }

        droneAngle = (droneAngle + 2.85f * dt) % (2f * PI.toFloat())
        val orbitR = if (isDrawing && lassoPath.isNotEmpty()) 44f * density else 68f * density
        val targetX = (anchor.x + cos(droneAngle) * orbitR).coerceIn(22f * density, width - 22f * density)
        val targetY = (anchor.y + sin(droneAngle) * orbitR).coerceIn(82f * density, height - 30f * density)

        if (!droneInitialized) {
            dronePos = Point2D(targetX, targetY)
            droneInitialized = true
        } else {
            val follow = min(1f, dt * 8.5f)
            dronePos.x += (targetX - dronePos.x) * follow
            dronePos.y += (targetY - dronePos.y) * follow
        }

        // Automatically collect GOLD coins the drone touches
        val coinSurgeLvl = upgradeLevels[ArmoryUpgrade.COIN_SURGE.ordinal]
        val comboMultLvl = upgradeLevels[ArmoryUpgrade.COMBO_MULTIPLIER.ordinal]
        val feverMult = if (feverTimeRemaining > 0f) 2 else 1
        val mythicScoreMult = if (mythicActiveThisRun) 1.5f else 1f
        val upgradeScoreMult = 1f + comboMultLvl * 0.10f
        val vipFeverCoinMult = if (feverTimeRemaining > 0f) 3f else 1f
        val upgradeCoinMult = 1f + coinSurgeLvl * 0.15f

        for (i in nodes.size - 1 downTo 0) {
            val node = nodes[i]
            if (node.type != NodeType.GOLD) continue
            val collectR = node.hitRadius + 14f * density
            if (dronePos.distanceSqTo(node.pos) <= collectR * collectR) {
                nodes.removeAt(i)
                val pts = (node.type.basePoints * combo * feverMult * mythicScoreMult * upgradeScoreMult).toInt()
                val coinsEarned = ceil(1f * 1.25f * vipFeverCoinMult * upgradeCoinMult).toInt().coerceAtLeast(1)
                score += pts
                runCoins += coinsEarned
                if (score > highScore) {
                    highScore = score
                    prefs.edit().putInt(KEY_HIGH_SCORE, highScore).apply()
                }
                spawnBurst(node.pos.x, node.pos.y, Color.rgb(255, 184, 0), 12)
                callouts.add(
                    FloatingCallout(
                        text = "+${coinsEarned}C DRONE",
                        x = node.pos.x,
                        y = node.pos.y - 12f * density,
                        vy = -40f * density,
                        color = Color.rgb(255, 184, 0),
                        life = 0.78f,
                        maxLife = 0.78f,
                        scale = 0.96f
                    )
                )
                soundManager.playGrazeTick(combo)
                hapticManager.vibrateGraze()
            }
        }

        // Fire miniature pulse every few seconds to vaporize nearby small hazards
        dronePulseCooldown -= dt
        if (dronePulseCooldown <= 0f) {
            val pulseRangeSq = (86f * density) * (86f * density)
            var bestIdx = -1
            var bestDistSq = Float.MAX_VALUE
            for (i in nodes.indices) {
                val n = nodes[i]
                if (n.type != NodeType.RED_HAZARD || n.spawnGraceTimer > 0f) continue
                val dSq = dronePos.distanceSqTo(n.pos)
                if (dSq <= pulseRangeSq && dSq < bestDistSq) {
                    bestDistSq = dSq
                    bestIdx = i
                }
            }
            if (bestIdx >= 0) {
                val target = nodes.removeAt(bestIdx)
                score += 100 * combo
                if (score > highScore) {
                    highScore = score
                    prefs.edit().putInt(KEY_HIGH_SCORE, highScore).apply()
                }
                zapArcs.add(
                    ZapArcFX(
                        x1 = dronePos.x,
                        y1 = dronePos.y,
                        x2 = target.pos.x,
                        y2 = target.pos.y,
                        color = Color.rgb(0, 240, 255),
                        life = 0.28f,
                        maxLife = 0.28f
                    )
                )
                shockwaves.add(
                    ShockwaveFX(
                        x = target.pos.x,
                        y = target.pos.y,
                        radius = 4f * density,
                        maxRadius = 38f * density,
                        color = Color.rgb(255, 184, 0),
                        life = 0.28f,
                        maxLife = 0.28f
                    )
                )
                spawnBurst(target.pos.x, target.pos.y, Color.rgb(255, 59, 92), 14)
                callouts.add(
                    FloatingCallout(
                        text = "DRONE ZAP!",
                        x = target.pos.x,
                        y = target.pos.y - 10f * density,
                        vy = -34f * density,
                        color = Color.rgb(0, 240, 255),
                        life = 0.72f,
                        maxLife = 0.72f,
                        scale = 0.92f
                    )
                )
                soundManager.playGrazeTick(combo + 2)
                hapticManager.vibrateGraze()
                dronePulseCooldown = 4.2f
            } else {
                dronePulseCooldown = 0.25f
            }
        }
    }

    private fun checkVipReflexSlowMo() {
        val lastIdx = lassoPath.lastIndex
        if (lastIdx < 1) return
        val startCheck = max(0, lastIdx - 12)
        val extraDanger = 28f * density

        for (node in nodes) {
            if (node.type != NodeType.RED_HAZARD || node.spawnGraceTimer > 0f) continue
            val pulseMult = if (node.pulseActiveTimer > 0f) 1.55f else 1f
            val threshold = node.radius * pulseMult + extraDanger
            val thresholdSq = threshold * threshold

            for (i in startCheck until lastIdx) {
                val distSq = pointToSegmentDistanceSq(node.pos, lassoPath[i], lassoPath[i + 1])
                if (distSq <= thresholdSq) {
                    slowMoTimer = 0.50f
                    slowMoCooldown = 6.0f
                    callouts.add(
                        FloatingCallout(
                            text = "REFLEX SLOW-MO",
                            x = width * 0.5f,
                            y = height * 0.28f,
                            vy = -24f * density,
                            color = Color.rgb(0, 240, 255),
                            life = 0.75f,
                            maxLife = 0.75f,
                            scale = 1.08f
                        )
                    )
                    soundManager.playGrazeTick(combo + 1)
                    hapticManager.vibrateGraze()
                    return
                }
            }
        }
    }

    private fun resolveClosedLoop(polygon: List<Point2D>) {
        val activeStreakTier = loopStreak.coerceIn(1, 5)
        val edgeMagnetPx = (6f + (activeStreakTier - 1) * 5.5f) * density

        val centroid = computeCentroid(polygon)
        val trappedArmed = nodes.firstOrNull {
            it.isPhaseNode && it.phaseArmed && isNodeCapturedByPolygon(it.pos, it.hitRadius, polygon, 2f * density)
        }
        if (trappedArmed != null) {
            trappedArmed.nearMissGlow = 1f
            spawnBurst(trappedArmed.pos.x, trappedArmed.pos.y, Color.rgb(220, 71, 90), 16, glassShatter = true)
            emitRipples(trappedArmed.pos.x, trappedArmed.pos.y, rings = 2, maxRadiusDp = 86f, alpha = 0.28f, color = Color.rgb(220, 71, 90))
            shakeAmplitude = 9.5f * density
            combo = 1
            loopStreak = 0
            syncChain = 0
            comboTimer = 0f
            isDrawing = false
            lassoPath.clear()
            grazedHazardIds.clear()
            grazedHazardPositions.clear()
            soundManager.playLassoShatterThud()
            callouts.add(
                FloatingCallout(
                    text = "ARMED • SHATTERED",
                    x = trappedArmed.pos.x,
                    y = trappedArmed.pos.y - 20f * density,
                    vy = -34f * density,
                    color = Color.rgb(242, 109, 125),
                    life = 0.85f,
                    maxLife = 0.85f,
                    scale = 0.94f
                )
            )
            return
        }

        val initiallyCaptured = ArrayList<GameNode>()
        for (i in nodes.size - 1 downTo 0) {
            val node = nodes[i]
            if (node.type != NodeType.RED_HAZARD &&
                isNodeCapturedByPolygon(node.pos, node.hitRadius, polygon, edgeMagnetPx)
            ) {
                initiallyCaptured.add(node)
                nodes.removeAt(i)
            }
        }

        val prismNodes = initiallyCaptured.filter { it.type == NodeType.PRISM }
        val nonPrismCaptured = initiallyCaptured.filter { it.type != NodeType.PRISM }

        // Encircling a Prism orb alone yields 0 points and gently releases it back into the arena
        if (prismNodes.isNotEmpty() && nonPrismCaptured.isEmpty()) {
            for (pr in prismNodes) {
                pr.spawnGraceTimer = 0.35f
                nodes.add(pr)
                emitRipples(pr.pos.x, pr.pos.y, rings = 2, maxRadiusDp = 72f, alpha = 0.24f, color = Color.WHITE)
                callouts.add(
                    FloatingCallout(
                        text = "PRISM • +ORB",
                        x = pr.pos.x,
                        y = pr.pos.y - 18f * density,
                        vy = -26f * density,
                        color = Color.rgb(226, 242, 255),
                        life = 0.95f,
                        maxLife = 0.95f,
                        scale = 0.92f
                    )
                )
            }
            soundManager.playEmptyLoop()
            lassoPath.clear()
            isDrawing = false
            grazedHazardIds.clear()
            grazedHazardPositions.clear()
            return
        }

        val hadPrismAmplifier = prismNodes.isNotEmpty() && nonPrismCaptured.isNotEmpty()

        if (initiallyCaptured.isEmpty()) {
            soundManager.playEmptyLoop()
            loopStreak = 0
            syncChain = 0
            combo = 1
            comboTimer = 0f
            lassoPath.clear()
            isDrawing = false
            grazedHazardIds.clear()
            grazedHazardPositions.clear()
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
        val magnetLvl = upgradeLevels[ArmoryUpgrade.FEVER_MAGNET.ordinal]
        val zapRadiusDp = (if (mythicActiveThisRun) 195f else 155f) + magnetLvl * 12f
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
        val comboMultLvl = upgradeLevels[ArmoryUpgrade.COMBO_MULTIPLIER.ordinal]
        val coinSurgeLvl = upgradeLevels[ArmoryUpgrade.COIN_SURGE.ordinal]
        loopStreak += 1
        val streakMult = loopStreak.coerceIn(1, 5)
        val momentumT = (streakMult - 1) / 4f
        combo = (combo + totalPopped).coerceAtMost(30)
        comboTimer = comboWindowSec + comboMultLvl * 0.5f

        val feverMultiplier = if (feverTimeRemaining > 0f) 2 else 1
        val mythicScoreMult = if (mythicActiveThisRun) 1.5f else 1f
        val upgradeScoreMult = 1f + comboMultLvl * 0.10f
        val vipCoinMultiplier = if (monetizationManager.isVip()) 1.25f else 1f
        val vipFeverCoinMult = if (monetizationManager.isVip() && feverTimeRemaining > 0f) 3f else 1f
        val upgradeCoinMult = 1f + coinSurgeLvl * 0.15f

        var polaritySynced = false
        var polarityMismatch = false
        if (currentWave == TempoWave.POLARITY) {
            val ringSet = HashSet<OuterRingColor>()
            for (n in initiallyCaptured) {
                if (!n.isPhaseNode) ringSet.add(n.outerRing)
            }
            if (initiallyCaptured.size >= 2 && ringSet.size == 1) {
                polaritySynced = true
                syncChain = (syncChain + 1).coerceAtMost(5)
                for (i in 0 until initiallyCaptured.size - 1) {
                    zapArcs.add(
                        ZapArcFX(
                            x1 = initiallyCaptured[i].pos.x,
                            y1 = initiallyCaptured[i].pos.y,
                            x2 = initiallyCaptured[i + 1].pos.x,
                            y2 = initiallyCaptured[i + 1].pos.y,
                            color = Color.rgb(255, 243, 214),
                            life = 0.44f,
                            maxLife = 0.44f
                        )
                    )
                }
                soundManager.playSyncChime(syncChain)
            } else if (ringSet.size >= 2) {
                polarityMismatch = true
                syncChain = 0
            }
        }

        var rawPoints = 0
        var goldCount = 0
        var dormantPhaseBonus = 0
        val staggerSec = if (totalPopped > 1) min(0.032f, 0.09f / totalPopped) else 0f

        for ((idx, n) in poppedAll.withIndex()) {
            if (n.isPhaseNode && !n.phaseArmed) {
                rawPoints += 300
                dormantPhaseBonus += 300
            } else {
                rawPoints += n.type.basePoints
            }
            if (n.type == NodeType.GOLD) {
                goldCount++
            }
            implosions.add(
                CapturedImplosionFX(
                    startX = n.pos.x,
                    startY = n.pos.y,
                    targetX = centroid.x,
                    targetY = centroid.y,
                    type = n.type,
                    radius = n.radius,
                    rotation = n.rotation,
                    delay = idx * staggerSec,
                    life = 0.12f,
                    maxLife = 0.12f
                )
            )
        }

        val syncMult = if (polaritySynced) max(2, syncChain + 1) else 1
        val effectiveSyncMult = if (polaritySynced) max(combo, syncMult) + syncChain else 1
        val prismMultiplier = if (hadPrismAmplifier) 2 else 1
        if (hadPrismAmplifier) {
            val prism = prismNodes.first()
            for (target in poppedAll) {
                if (target.type == NodeType.PRISM) continue
                prismBeams.add(
                    PrismBeamFX(
                        x1 = prism.pos.x,
                        y1 = prism.pos.y,
                        x2 = target.pos.x,
                        y2 = target.pos.y,
                        color = Color.rgb(235, 248, 255),
                        life = 0.56f,
                        maxLife = 0.56f
                    )
                )
            }
        }
        val loopGain = if (polarityMismatch) {
            rawPoints * prismMultiplier
        } else {
            val mult = if (polaritySynced) effectiveSyncMult else combo
            (rawPoints * mult * prismMultiplier * feverMultiplier * mythicScoreMult * upgradeScoreMult).toInt()
        }
        var nearMissBonus = 0
        if (grazedHazardPositions.isNotEmpty()) {
            runRazorCloseCount += grazedHazardPositions.size
        }
        for ((_, hPos) in grazedHazardPositions) {
            nearMissBonus += 500
            callouts.add(
                FloatingCallout(
                    text = "RAZOR CLOSE • +500",
                    x = hPos.x,
                    y = hPos.y - 24f * density,
                    vy = -32f * density,
                    color = Color.rgb(245, 196, 105),
                    life = 1.05f,
                    maxLife = 1.05f,
                    scale = 0.90f
                )
            )
            emitRipples(hPos.x, hPos.y, rings = 1, maxRadiusDp = 78f, alpha = 0.25f, color = Color.rgb(245, 196, 105))
        }
        val totalGain = loopGain + nearMissBonus

        // Tighter skill-based coin drops: exclusively from Gold stars or 5x+ combo chains (+1 C to +3 C scaled)
        val comboCoinBase = when {
            combo >= 12 -> 3
            combo >= 8 -> 2
            combo >= 5 -> 1
            else -> 0
        }
        val rawCoinDrops = goldCount + comboCoinBase
        val coinsEarned = if (rawCoinDrops > 0) {
            ceil(rawCoinDrops * vipCoinMultiplier * vipFeverCoinMult * upgradeCoinMult).toInt().coerceAtLeast(1)
        } else {
            0
        }

        score += totalGain
        lastScoreGain = totalGain
        lastScoreGainTimer = 2.2f
        runCoins += coinsEarned
        if (score > highScore) {
            highScore = score
            prefs.edit().putInt(KEY_HIGH_SCORE, highScore).apply()
        }
        completeTutorialIfActive()
        if (!isTutorialActive) {
            updateMissionsForType(MissionType.SCORE_SINGLE_RUN, score, isCumulative = false)
            updateMissionsForType(MissionType.POP_NODES_TOTAL, totalPopped, isCumulative = true)
            updateMissionsForType(MissionType.REACH_COMBO, combo, isCumulative = false)
            if (coinsEarned > 0) {
                updateMissionsForType(MissionType.COLLECT_COINS_TOTAL, coinsEarned, isCumulative = true)
            }
        }

        val overloadDrain = 0.14f + totalPopped * 0.055f
        overloadProgress = max(0f, overloadProgress - overloadDrain)

        if (feverTimeRemaining <= 0f) {
            addFeverCharge(0.08f + totalPopped * 0.055f)
        }

        hitStopTimer = 0.030f
        shakeAmplitude = min(7.0f, 2.0f + totalPopped * 0.75f + momentumT * 1.4f) * density

        loopFlashes.add(
            LoopFlashFX(
                vertices = polygon,
                fillColor = Color.argb(((0.13f + momentumT * 0.16f) * 255).toInt(), 245, 196, 105),
                strokeColor = if (momentumT > 0.35f) Color.argb(240, 245, 196, 105) else Color.argb(215, 248, 250, 252),
                life = 0.36f + momentumT * 0.12f,
                maxLife = 0.36f + momentumT * 0.12f
            )
        )

        emitRipples(
            centroid.x,
            centroid.y,
            rings = 3,
            maxRadiusDp = min(172f, 92f + totalPopped * 16f + momentumT * 18f),
            alpha = 0.24f + momentumT * 0.08f,
            color = Color.rgb(245, 196, 105)
        )

        val calloutText = when {
            hadPrismAmplifier && polaritySynced -> String.format(Locale.US, "+%,d • x%d +2× PRISM", loopGain, effectiveSyncMult)
            hadPrismAmplifier -> String.format(Locale.US, "+%,d • +2× PRISM", loopGain)
            polaritySynced -> String.format(Locale.US, "+%,d • x%d", loopGain, effectiveSyncMult)
            dormantPhaseBonus > 0 -> String.format(Locale.US, "+%,d • DORMANT", loopGain)
            !polarityMismatch && streakMult >= 2 -> String.format(Locale.US, "+%,d • x%d", loopGain, streakMult)
            else -> String.format(Locale.US, "+%,d", loopGain)
        }
        val calloutColor = when {
            hadPrismAmplifier -> Color.rgb(235, 248, 255)
            polaritySynced -> Color.rgb(255, 243, 214)
            polarityMismatch -> Color.rgb(203, 213, 225)
            streakMult >= 2 -> equippedTheme.accent
            else -> equippedTheme.textPrimary
        }
        callouts.add(
            FloatingCallout(
                text = calloutText,
                x = centroid.x,
                y = centroid.y,
                vy = -36f * density,
                color = calloutColor,
                life = 0.96f,
                maxLife = 0.96f,
                scale = if (hadPrismAmplifier || polaritySynced || totalPopped >= 3 || streakMult >= 3) 1.12f else 0.98f
            )
        )

        recordPeakLoopIfHigher(
            polygons = listOf(polygon),
            capturedNodes = poppedAll,
            loopScore = totalGain,
            hadPrism = hadPrismAmplifier,
            isDual = false
        )

        if (hadPrismAmplifier) {
            soundManager.playPrismShimmer()
        } else {
            soundManager.playPopChime(streakMult, totalPopped, hadChainReaction)
        }
        if (hapticsEnabled) hapticManager.vibrateLoopClosure()

        lassoPath.clear()
        isDrawing = false
        grazedHazardIds.clear()
        grazedHazardPositions.clear()
    }

    private fun resolveDualLoop(polyA: List<Point2D>, polyB: List<Point2D>) {
        val edgeMagnetPx = (8f + loopStreak.coerceIn(1, 5) * 4.5f) * density
        val capturedA = ArrayList<GameNode>()
        val capturedB = ArrayList<GameNode>()
        val capturedIds = HashSet<Long>()
        for (i in nodes.size - 1 downTo 0) {
            val n = nodes[i]
            if (n.type == NodeType.RED_HAZARD) continue
            val inA = isNodeCapturedByPolygon(n.pos, n.hitRadius, polyA, edgeMagnetPx)
            val inB = !inA && isNodeCapturedByPolygon(n.pos, n.hitRadius, polyB, edgeMagnetPx)
            if (inA || inB) {
                if (inA) capturedA.add(n) else capturedB.add(n)
                capturedIds.add(n.id)
                nodes.removeAt(i)
            }
        }
        val combined = ArrayList<GameNode>(capturedA.size + capturedB.size)
        combined.addAll(capturedA)
        combined.addAll(capturedB)
        if (capturedA.isEmpty() || capturedB.isEmpty()) {
            // Re-insert captured nodes so standard single-loop closure evaluates cleanly
            nodes.addAll(combined)
            val fallback = if (polyA.size >= polyB.size) polyA else polyB
            resolveClosedLoop(fallback)
            return
        }

        val hadPrism = combined.any { it.type == NodeType.PRISM }
        val nonPrism = combined.filter { it.type != NodeType.PRISM }
        if (nonPrism.isEmpty()) {
            nodes.addAll(combined)
            lassoPath.clear()
            isDrawing = false
            return
        }

        val cA = computeCentroid(polyA)
        val cB = computeCentroid(polyB)
        val midX = (cA.x + cB.x) * 0.5f
        val midY = (cA.y + cB.y) * 0.5f

        var rawPts = 0
        var goldCount = 0
        for ((idx, n) in combined.withIndex()) {
            rawPts += if (n.isPhaseNode && !n.phaseArmed) 300 else n.type.basePoints
            if (n.type == NodeType.GOLD) goldCount++
            implosions.add(
                CapturedImplosionFX(
                    startX = n.pos.x,
                    startY = n.pos.y,
                    targetX = if (capturedA.contains(n)) cA.x else cB.x,
                    targetY = if (capturedA.contains(n)) cA.y else cB.y,
                    type = n.type,
                    radius = n.radius,
                    rotation = n.rotation,
                    delay = min(0.08f, idx * 0.02f),
                    life = 0.14f,
                    maxLife = 0.14f
                )
            )
        }
        if (hadPrism) {
            val prism = combined.first { it.type == NodeType.PRISM }
            for (target in nonPrism) {
                prismBeams.add(PrismBeamFX(prism.pos.x, prism.pos.y, target.pos.x, target.pos.y, Color.rgb(235, 248, 255), 0.62f, 0.62f))
            }
        }

        loopStreak += 2
        combo = (combo + combined.size + 1).coerceAtMost(30)
        comboTimer = comboWindowSec + upgradeLevels[ArmoryUpgrade.COMBO_MULTIPLIER.ordinal] * 0.5f
        val dualMult = max(combo, 3) + 2
        val prismMult = if (hadPrism) 2 else 1
        val totalGain = (rawPts * dualMult * prismMult * (if (feverTimeRemaining > 0f) 2 else 1)).toInt()

        score += totalGain
        lastScoreGain = totalGain
        lastScoreGainTimer = 2.4f
        val coinBonus = goldCount + 2
        runCoins += ceil(coinBonus * (if (monetizationManager.isVip()) 1.25f else 1f)).toInt()
        if (score > highScore) {
            highScore = score
            prefs.edit().putInt(KEY_HIGH_SCORE, highScore).apply()
        }
        completeTutorialIfActive()
        overloadProgress = max(0f, overloadProgress - (0.24f + combined.size * 0.06f))
        if (feverTimeRemaining <= 0f) addFeverCharge(0.18f + combined.size * 0.06f)

        hitStopTimer = 0.036f
        shakeAmplitude = 8.5f * density
        loopFlashes.add(LoopFlashFX(polyA, Color.argb(56, 245, 196, 105), Color.rgb(245, 196, 105), 0.45f, 0.45f))
        loopFlashes.add(LoopFlashFX(polyB, Color.argb(56, 245, 196, 105), Color.rgb(245, 196, 105), 0.45f, 0.45f))
        emitRipples(midX, midY, rings = 3, maxRadiusDp = 185f, alpha = 0.30f, color = Color.rgb(245, 196, 105))

        callouts.add(
            FloatingCallout(
                text = if (hadPrism) "DUAL SYNC • +2× PRISM" else "DUAL SYNC • +${String.format(Locale.US, "%,d", totalGain)}",
                x = midX,
                y = midY,
                vy = -34f * density,
                color = Color.rgb(255, 240, 195),
                life = 1.2f,
                maxLife = 1.2f,
                scale = 1.2f
            )
        )

        recordPeakLoopIfHigher(
            polygons = listOf(polyA, polyB),
            capturedNodes = combined,
            loopScore = totalGain,
            hadPrism = hadPrism,
            isDual = true
        )

        if (hadPrism) soundManager.playPrismShimmer()
        soundManager.playDualSyncChord()
        if (hapticsEnabled) hapticManager.vibrateLoopClosure()

        lassoPath.clear()
        isDrawing = false
        grazedHazardIds.clear()
        grazedHazardPositions.clear()
    }

    private fun recordPeakLoopIfHigher(
        polygons: List<List<Point2D>>,
        capturedNodes: List<GameNode>,
        loopScore: Int,
        hadPrism: Boolean,
        isDual: Boolean
    ) {
        val current = peakLoop
        if (current != null && loopScore <= current.score) return
        val sampledPolys = polygons.map { poly ->
            if (poly.size <= 56) poly.map { it.copyPt() }
            else {
                val step = poly.size.toFloat() / 56f
                List(56) { i -> poly[(i * step).toInt().coerceIn(0, poly.lastIndex)].copyPt() }
            }
        }
        var minX = Float.POSITIVE_INFINITY
        var maxX = Float.NEGATIVE_INFINITY
        var minY = Float.POSITIVE_INFINITY
        var maxY = Float.NEGATIVE_INFINITY
        for (poly in sampledPolys) {
            for (p in poly) {
                if (p.x < minX) minX = p.x
                if (p.x > maxX) maxX = p.x
                if (p.y < minY) minY = p.y
                if (p.y > maxY) maxY = p.y
            }
        }
        for (n in capturedNodes) {
            if (n.pos.x < minX) minX = n.pos.x
            if (n.pos.x > maxX) maxX = n.pos.x
            if (n.pos.y < minY) minY = n.pos.y
            if (n.pos.y > maxY) maxY = n.pos.y
        }
        if (!minX.isFinite() || !maxX.isFinite()) return
        val span = max(1f, max(maxX - minX, maxY - minY))
        val padX = (span - (maxX - minX)) * 0.5f
        val padY = (span - (maxY - minY)) * 0.5f
        peakLoop = PeakLoopSnapshot(
            polygons = sampledPolys.map { poly -> poly.map { Point2D((it.x - minX + padX) / span, (it.y - minY + padY) / span) } },
            nodes = capturedNodes.map { PeakLoopNode((it.pos.x - minX + padX) / span, (it.pos.y - minY + padY) / span, it.type) },
            score = loopScore,
            hadPrism = hadPrism,
            isDual = isDual
        )
    }

    private fun grantWaveClearCoins() {
        val coinSurgeLvl = upgradeLevels[ArmoryUpgrade.COIN_SURGE.ordinal]
        val vipCoinMultiplier = if (monetizationManager.isVip()) 1.25f else 1f
        val upgradeCoinMult = 1f + coinSurgeLvl * 0.15f
        val waveCoins = ceil(2f * vipCoinMultiplier * upgradeCoinMult).toInt().coerceIn(2, 5)
        runCoins += waveCoins
        updateMissionsForType(MissionType.COLLECT_COINS_TOTAL, waveCoins, isCumulative = true)
        callouts.add(
            FloatingCallout(
                text = "WAVE CLEAR +$waveCoins C",
                x = width * 0.5f,
                y = height * 0.25f,
                vy = -30f * density,
                color = Color.rgb(255, 184, 0),
                life = 1.25f,
                maxLife = 1.25f,
                scale = 1.2f
            )
        )
    }

    private fun addFeverCharge(delta: Float) {
        val magnetBonus = 1f + upgradeLevels[ArmoryUpgrade.FEVER_MAGNET.ordinal] * 0.12f
        val vipBonus = if (monetizationManager.isVip()) 2.0f else 1.0f
        val scaledDelta = delta * magnetBonus * vipBonus
        feverProgress = (feverProgress + scaledDelta).coerceAtMost(1f)
        if (feverProgress >= 1f) {
            feverTimeRemaining = feverDurationSec
            val announce = if (isVip()) "FEVER OVERDRIVE · 3x COINS" else "FEVER MODE · 8s"
            convertHazardsToGold(announce = announce)
            soundManager.playFeverFanfare()
            shakeAmplitude = 10f * density
        }
    }

    private fun convertHazardsToGold(announce: String) {
        for (node in nodes) {
            if (node.type == NodeType.RED_HAZARD) {
                node.type = NodeType.GOLD
                val vr = computeVisualRadius(NodeType.GOLD)
                node.radius = vr
                node.hitRadius = computeHitRadius(NodeType.GOLD, vr)
                spawnBurst(node.pos.x, node.pos.y, Color.rgb(255, 184, 0), 14)
            }
        }
        callouts.add(
            FloatingCallout(
                text = announce,
                x = width * 0.5f,
                y = height * 0.34f,
                vy = -30f * density,
                color = Color.rgb(255, 184, 0),
                life = 1.35f,
                maxLife = 1.35f,
                scale = 1.35f
            )
        )
    }

    private fun handleDefeatBreach(reason: String, hitPos: Point2D) {
        isDrawing = false
        lassoPath.clear()
        grazedHazardIds.clear()
        shakeAmplitude = 18f * density
        soundManager.playGameOverThud()
        hapticManager.vibrateCollision()

        if (!reviveUsedThisRun && monetizationManager.isReviveReady()) {
            pendingBreachReason = reason
            breachPoint = hitPos
            reviveCountdownSec = REVIVE_COUNTDOWN_SEC
            isWaitingForReviveAd = false
            state = EngineState.REVIVE_PROMPT
        } else {
            finalizeGameOver(reason)
        }
    }

    private fun declineReviveAndEndRun() {
        isWaitingForReviveAd = false
        finalizeGameOver(pendingBreachReason)
    }

    private fun finalizeGameOver(reason: String) {
        state = EngineState.GAME_OVER
        gameOverReason = reason
        isDrawing = false
        lassoPath.clear()
        grazedHazardIds.clear()
        clearTransientAdBreakOverlay()

        val activeTrial = trialTrail
        if (activeTrial != null) {
            equippedTrail = previousEquippedTrail ?: TrailGlow.CYBER_CYAN
            hasExplicitTrailChoice = previousExplicitTrailChoice
            trialRunConsumedOnGameOver = activeTrial
            trialTrail = null
            previousEquippedTrail = null
            previousExplicitTrailChoice = false
        }

        if (runCoins > 0) {
            totalCoins += runCoins
        }
        if (score > highScore) {
            highScore = score
        }
        if (waveNumber > bestWave) {
            bestWave = waveNumber
        }
        if (selectedMode == GameMode.DAILY && score > dailyBestScore) {
            dailyBestScore = score
            prefs.edit().putInt(KEY_DAILY_BEST_PREFIX + dailySeedDate, dailyBestScore).apply()
        }
        prefs.edit()
            .putInt(KEY_HIGH_SCORE, highScore)
            .putInt(KEY_BEST_WAVE, bestWave)
            .putInt(KEY_TOTAL_COINS, totalCoins)
            .apply()

        updateMissionsForType(MissionType.COMPLETE_RUNS, 1, isCumulative = true)

        if (selectedMode != GameMode.ZEN) {
            monetizationHost.requestPostRunInterstitial(rewardedAdShownThisRun)
        }
    }

    private fun clearTransientAdBreakOverlay() {
        adBreakPhase = AdBreakPhase.NONE
        adWarningRemainingSec = 0f
        adWarningSlideProgress = 0f
        adPreCountdownSec = 0f
        adWatchNowRect.setEmpty()
        if (activeGameplaySec > SCHEDULED_AD_INTERVAL_SEC) {
            activeGameplaySec = SCHEDULED_AD_INTERVAL_SEC
        }
    }

    private fun beginScheduledAdFreezeAndCountdownInternal(awardWatchNowBonus: Boolean) {
        isDrawing = false
        lassoPath.clear()
        grazedHazardIds.clear()
        adWatchNowRect.setEmpty()

        if (awardWatchNowBonus) {
            totalCoins += WATCH_NOW_BONUS_COINS
            prefs.edit().putInt(KEY_TOTAL_COINS, totalCoins).apply()
            hapticManager.vibrateLoopClosure()
            showToast("+${WATCH_NOW_BONUS_COINS} Coins! Starting Ad Break...")
        }

        wasMutedBeforeScheduledAd = soundManager.isMuted()
        soundManager.setMuted(true)
        adBreakPhase = AdBreakPhase.PRE_AD_COUNTDOWN
        adPreCountdownSec = SCHEDULED_AD_MODAL_SEC
        adWarningRemainingSec = 0f
        adWarningSlideProgress = 0f
    }

    private fun onScheduledInterstitialClosed() {
        synchronized(lock) {
            soundManager.setMuted(wasMutedBeforeScheduledAd)
            activeGameplaySec = 0f
            adBreakPhase = AdBreakPhase.NONE
            adWarningRemainingSec = 0f
            adWarningSlideProgress = 0f
            adPreCountdownSec = 0f
            adWatchNowRect.setEmpty()
            if (state == EngineState.PLAYING) {
                reviveInvulnTimer = max(reviveInvulnTimer, 1.5f)
            }
            monetizationManager.preloadInterstitial()
        }
    }

    private fun spawnStandardOrBonusNode() {
        val marginX = 28f * density
        val marginTop = 86f * density
        val marginBot = 36f * density
        val x = marginX + nextRunRand() * max(40f, width - marginX * 2f)
        val y = marginTop + nextRunRand() * max(40f, height - marginTop - marginBot)

        val prismCount = nodes.count { it.type == NodeType.PRISM }
        val maxPrisms = if (selectedMode == GameMode.ZEN) 2 else 1
        val prismChance = if (selectedMode == GameMode.ZEN) 0.16f else 0.085f
        val roll = nextRunRand()
        val type = when {
            prismCount < maxPrisms && state == EngineState.PLAYING && roll < prismChance -> NodeType.PRISM
            roll < 0.22f -> NodeType.MAGENTA_PULSE
            roll < 0.42f -> NodeType.GOLD
            else -> NodeType.CYAN
        }

        val speed = (36f + nextRunRand() * 44f) * density
        val angle = nextRunRand() * 2f * PI.toFloat()
        val vr = computeVisualRadius(type)
        val shouldPhase = selectedMode != GameMode.ZEN &&
            type != NodeType.PRISM &&
            currentWave == TempoWave.PULSE &&
            nodes.count { it.isPhaseNode } < 4 &&
            nextRunRand() < 0.45f
        nodes.add(
            GameNode(
                id = nextNodeId++,
                pos = Point2D(x, y),
                vel = Point2D(cos(angle) * speed, sin(angle) * speed),
                type = type,
                radius = vr,
                hitRadius = computeHitRadius(type, vr),
                phase = nextRunRand() * 6.28f,
                outerRing = pickContrastingOuterRing(type),
                outerRingAlpha = if (type != NodeType.PRISM && currentWave == TempoWave.POLARITY) 0.1f else 0f,
                isPhaseNode = shouldPhase,
                phaseArmed = false,
                phaseTimer = PHASE_STATE_SEC,
                phaseTickTimer = 0.6f
            )
        )
    }

    private fun pickContrastingOuterRing(type: NodeType): OuterRingColor {
        val pool = when (type) {
            NodeType.CYAN -> arrayOf(OuterRingColor.AMBER, OuterRingColor.CORAL)
            NodeType.GOLD -> arrayOf(OuterRingColor.TEAL, OuterRingColor.CORAL)
            else -> arrayOf(OuterRingColor.AMBER, OuterRingColor.TEAL, OuterRingColor.CORAL)
        }
        return pool[Random.nextInt(pool.size)]
    }

    private fun spawnHazardNode() {
        val marginX = 32f * density
        val marginTop = 94f * density
        val marginBot = 42f * density
        val minSpacing = if (waveNumber <= 2) {
            max(84f * density, width * 0.24f)
        } else {
            max(54f * density, width * 0.16f)
        }
        val minSpacingSq = minSpacing * minSpacing

        var x = marginX + nextRunRand() * max(40f, width - marginX * 2f)
        var y = marginTop + nextRunRand() * max(40f, height - marginTop - marginBot)

        // Pick well-spaced hazard spawn coordinate
        for (attempt in 0 until 8) {
            val cx = marginX + nextRunRand() * max(40f, width - marginX * 2f)
            val cy = marginTop + nextRunRand() * max(40f, height - marginTop - marginBot)
            val candidate = Point2D(cx, cy)
            val tooClose = nodes.any {
                it.type == NodeType.RED_HAZARD && it.pos.distanceSqTo(candidate) < minSpacingSq
            }
            x = cx
            y = cy
            if (!tooClose) break
        }

        // Fair, readable Wave 1 base speed (~54-72 dp/s, crossing arena in ~3.5-4.5s)
        val speed = (54f + nextRunRand() * 18f) * density
        val angle = (0.35f + nextRunRand() * 0.78f) + (nextRunRand() * 4f).toInt().coerceIn(0, 3) * (PI.toFloat() * 0.5f)
        val vr = computeVisualRadius(NodeType.RED_HAZARD)
        nodes.add(
            GameNode(
                id = nextNodeId++,
                pos = Point2D(x, y),
                vel = Point2D(cos(angle) * speed, sin(angle) * speed),
                type = NodeType.RED_HAZARD,
                radius = vr,
                hitRadius = computeHitRadius(NodeType.RED_HAZARD, vr),
                phase = Random.nextFloat() * 6.28f
            )
        )
    }

    private fun emitRipples(x: Float, y: Float, rings: Int, maxRadiusDp: Float, alpha: Float, color: Int) {
        var factor = 1f
        for (i in 0 until rings) {
            val life = 0.85f + i * 0.18f
            ripples.add(
                RippleFX(
                    x = x,
                    y = y,
                    radius = (6f + i * 4f) * density,
                    maxRadius = (maxRadiusDp + i * 34f) * density,
                    delay = i * 0.11f,
                    life = life,
                    maxLife = life,
                    alpha = alpha * factor,
                    color = color
                )
            )
            factor *= 0.76f
        }
    }

    private fun spawnBurst(x: Float, y: Float, color: Int, count: Int, glassShatter: Boolean = false) {
        for (i in 0 until count) {
            val a = Random.nextFloat() * 2f * PI.toFloat()
            val isShard = glassShatter && (i % 3 != 0)
            val sp = (if (isShard) 52f + Random.nextFloat() * 145f else 42f + Random.nextFloat() * 115f) * density
            val life = if (isShard) 0.36f + Random.nextFloat() * 0.38f else 0.26f + Random.nextFloat() * 0.32f
            particles.add(
                ParticleFX(
                    x = x,
                    y = y,
                    vx = cos(a) * sp,
                    vy = sin(a) * sp,
                    radius = (if (isShard) 3.2f + Random.nextFloat() * 3.8f else 1.6f + Random.nextFloat() * 2.2f) * density,
                    color = if (isShard && i % 2 == 0) Color.rgb(248, 250, 252) else color,
                    life = life,
                    maxLife = life,
                    isShard = isShard,
                    angle = Random.nextFloat() * 360f,
                    spin = (Random.nextFloat() - 0.5f) * 520f,
                    aspect = 0.45f + Random.nextFloat() * 0.38f
                )
            )
        }
    }

    private fun updateVisualFX(dt: Float) {
        if (lastScoreGainTimer > 0f) {
            lastScoreGainTimer = max(0f, lastScoreGainTimer - dt)
        }
        for (i in particles.size - 1 downTo 0) {
            val p = particles[i]
            p.x += p.vx * dt
            p.y += p.vy * dt
            val damp = if (p.isShard) 0.945f else 0.93f
            p.vx *= damp
            p.vy *= damp
            if (p.isShard) {
                p.angle += p.spin * dt
            }
            p.life -= dt
            if (p.life <= 0f) particles.removeAt(i)
        }
        for (i in ripples.size - 1 downTo 0) {
            val rp = ripples[i]
            if (rp.delay > 0f) {
                rp.delay -= dt
                continue
            }
            rp.life -= dt
            val prog = 1f - (rp.life / rp.maxLife).coerceIn(0f, 1f)
            val inv = 1f - prog
            val eased = 1f - inv * inv
            rp.radius = rp.maxRadius * eased
            if (rp.life <= 0f) ripples.removeAt(i)
        }
        for (i in implosions.size - 1 downTo 0) {
            val imp = implosions[i]
            if (imp.delay > 0f) {
                imp.delay = max(0f, imp.delay - dt)
                continue
            }
            imp.life -= dt
            if (imp.life <= 0f) {
                if (!imp.shattered) {
                    imp.shattered = true
                    spawnBurst(imp.targetX, imp.targetY, colorForNodeType(imp.type), 12, glassShatter = true)
                    emitRipples(imp.targetX, imp.targetY, rings = 1, maxRadiusDp = 68f + imp.radius / density * 2.4f, alpha = 0.20f, color = colorForNodeType(imp.type))
                }
                implosions.removeAt(i)
            }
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
        for (i in prismBeams.size - 1 downTo 0) {
            prismBeams[i].life -= dt
            if (prismBeams[i].life <= 0f) prismBeams.removeAt(i)
        }
        for (i in loopFlashes.size - 1 downTo 0) {
            loopFlashes[i].life -= dt
            if (loopFlashes[i].life <= 0f) loopFlashes.removeAt(i)
        }
    }

    fun getComboTrailColor(): Int {
        val activeTrail = getEffectiveEquippedTrail()
        if (activeTrail != TrailGlow.CYBER_CYAN) {
            return activeTrail.previewColor
        }
        return equippedTheme.accent
    }

    fun colorForNodeType(type: NodeType): Int = equippedTheme.nodePalette(type).core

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

    private fun findFigureEightLoops(
        trail: List<Point2D>,
        minLoopVertices: Int,
        minLoopArea: Float
    ): Pair<List<Point2D>, List<Point2D>>? {
        val n = trail.size
        if (n < 12) return null
        val crossings = ArrayList<Triple<Int, Int, Point2D>>()
        for (i in 0 until n - 3) {
            for (j in i + 2 until n - 1) {
                if (i == 0 && j == n - 2) continue
                val hit = segmentsIntersect(trail[i], trail[i + 1], trail[j], trail[j + 1])
                if (hit != null) {
                    crossings.add(Triple(i, j, hit))
                }
            }
        }
        if (crossings.isEmpty()) return null
        fun buildLobe(pt: Point2D, from: Int, to: Int): List<Point2D>? {
            if (to < from) return null
            val poly = ArrayList<Point2D>(to - from + 3)
            poly.add(pt.copyPt())
            for (k in from..to) poly.add(trail[k].copyPt())
            poly.add(pt.copyPt())
            return if (poly.size - 1 >= minLoopVertices && computePolygonArea(poly) >= minLoopArea) poly else null
        }
        val minSepSq = (34f * density) * (34f * density)
        for (c in crossings) {
            val lA = buildLobe(c.third, 0, c.first)
            val lB = buildLobe(c.third, c.second + 1, n - 1)
            if (lA != null && lB != null) {
                val sepSq = computeCentroid(lA).distanceSqTo(computeCentroid(lB))
                if (sepSq >= minSepSq) return Pair(lA, lB)
            }
        }
        if (crossings.size >= 2) {
            for (a in crossings.indices) {
                for (b in a + 1 until crossings.size) {
                    val c1 = crossings[a]
                    val c2 = crossings[b]
                    if (c2.first <= c1.first + 2 && c2.second <= c1.second + 2) continue
                    val l1 = buildLobe(c1.third, c1.first + 1, c1.second) ?: continue
                    val l2 = buildLobe(c2.third, c2.first + 1, c2.second) ?: continue
                    val overlap = max(0, min(c1.second, c2.second) - max(c1.first, c2.first))
                    val shorter = min(c1.second - c1.first, c2.second - c2.first)
                    if (shorter > 0 && overlap.toFloat() / shorter.toFloat() > 0.35f) continue
                    if (computeCentroid(l1).distanceSqTo(computeCentroid(l2)) >= minSepSq) {
                        return Pair(l1, l2)
                    }
                }
            }
        }
        return null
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

    private fun isNodeCapturedByPolygon(
        center: Point2D,
        hitRadius: Float,
        polygon: List<Point2D>,
        edgeMagnetPx: Float = 0f
    ): Boolean {
        if (isPointInPolygon(center, polygon)) return true
        val probe = hitRadius * 0.60f
        if (probe > 0f) {
            val probePoints = arrayOf(
                Point2D(center.x + probe, center.y),
                Point2D(center.x - probe, center.y),
                Point2D(center.x, center.y + probe),
                Point2D(center.x, center.y - probe)
            )
            for (pt in probePoints) {
                if (isPointInPolygon(pt, polygon)) return true
            }
        }
        if (edgeMagnetPx > 0f && polygon.size >= 3) {
            val maxSq = edgeMagnetPx * edgeMagnetPx
            for (i in polygon.indices) {
                val a = polygon[i]
                val b = polygon[(i + 1) % polygon.size]
                if (pointToSegmentDistanceSq(center, a, b) <= maxSq) return true
            }
        }
        return false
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
        private const val KEY_BEST_WAVE = "best_wave_v1"
        private const val KEY_TOTAL_COINS = "total_coins"
        private const val KEY_RUN_COUNT = "run_count"
        private const val KEY_MUTED = "is_muted"
        private const val KEY_HAPTICS_ENABLED = "haptics_enabled_v1"
        private const val KEY_HAS_SEEN_TUTORIAL = "has_seen_tutorial"
        private const val KEY_UNLOCKED_TRAILS = "unlocked_trails"
        private const val KEY_EQUIPPED_TRAIL = "equipped_trail"
        private const val KEY_EXPLICIT_TRAIL_CHOICE = "explicit_trail_choice"
        private const val KEY_UNLOCKED_THEMES = "unlocked_themes_v1"
        private const val KEY_EQUIPPED_THEME = "equipped_theme_v1"
        private const val KEY_BOOST_AEGIS = "store_boost_aegis_v1"
        private const val KEY_BOOST_OVERDRIVE = "store_boost_overdrive_v1"
        private const val KEY_COIN_CACHE_DATE = "store_coin_cache_date_v1"
        private const val KEY_COIN_CACHE_USED = "store_coin_cache_used_v1"
        private const val KEY_DAILY_BEST_PREFIX = "daily_best_"
        private const val KEY_UPGRADE_PREFIX = "armory_upgrade_"
        private const val KEY_STREAK_CLAIMED_DAY_COUNT = "daily_streak_day_count"
        private const val KEY_STREAK_LAST_CLAIM_DAY = "daily_streak_last_claim_day"
        private const val KEY_STREAK_RESTORE_USED_CYCLE = "daily_streak_restore_used_cycle"
        private const val KEY_MEGA_VAULT_NEXT_AT_MS = "mega_vault_next_at_ms"
        private const val KEY_MISSION_ID_PREFIX = "mission_slot_id_"
        private const val KEY_MISSION_PROG_PREFIX = "mission_slot_prog_"

        const val COIN_CACHE_MAX_DAILY = 3
        const val COIN_CACHE_REWARD = 350
        const val AEGIS_SHIELD_COST = 400
        const val OVERDRIVE_START_COST = 600
        const val DAILY_DURATION_SEC = 60f
        const val DAILY_HAZARD_PENALTY_SEC = 5.0f
        private const val MEGA_VAULT_COOLDOWN_MS = 15L * 60L * 1000L
        const val WAVE_DURATION_SEC = 20f
        const val PHASE_STATE_SEC = 2.5f
        const val PHASE_TELEGRAPH_SEC = 0.5f
        const val REVIVE_COUNTDOWN_SEC = 3.0f
        const val SCHEDULED_AD_INTERVAL_SEC = 180f
        const val SCHEDULED_AD_WARNING_SEC = 30f
        const val SCHEDULED_AD_MODAL_SEC = 3.0f
        const val WATCH_NOW_BONUS_COINS = 50

        private val MISSION_POOL = listOf(
            MissionTemplate("score_1500", MissionType.SCORE_SINGLE_RUN, "Score 1,500 in 1 run", 1500, 60),
            MissionTemplate("score_3000", MissionType.SCORE_SINGLE_RUN, "Score 3,000 in 1 run", 3000, 90),
            MissionTemplate("score_6000", MissionType.SCORE_SINGLE_RUN, "Score 6,000 in 1 run", 6000, 140),
            MissionTemplate("coins_20", MissionType.COLLECT_COINS_TOTAL, "Collect 20 coins", 20, 65),
            MissionTemplate("coins_50", MissionType.COLLECT_COINS_TOTAL, "Collect 50 coins", 50, 110),
            MissionTemplate("coins_90", MissionType.COLLECT_COINS_TOTAL, "Collect 90 coins", 90, 150),
            MissionTemplate("survive_30", MissionType.SURVIVE_SECONDS_RUN, "Survive 30s in 1 run", 30, 60),
            MissionTemplate("survive_60", MissionType.SURVIVE_SECONDS_RUN, "Survive 60s in 1 run", 60, 110),
            MissionTemplate("survive_90", MissionType.SURVIVE_SECONDS_RUN, "Survive 90s in 1 run", 90, 160),
            MissionTemplate("runs_2", MissionType.COMPLETE_RUNS, "Complete 2 runs", 2, 60),
            MissionTemplate("runs_4", MissionType.COMPLETE_RUNS, "Complete 4 runs", 4, 100),
            MissionTemplate("revive_1", MissionType.TRIGGER_REVIVE, "Trigger Close-Call Revive", 1, 100),
            MissionTemplate("pop_30", MissionType.POP_NODES_TOTAL, "Pop 30 nodes in loops", 30, 65),
            MissionTemplate("combo_5", MissionType.REACH_COMBO, "Reach a x5 combo", 5, 85)
        )
    }
}
