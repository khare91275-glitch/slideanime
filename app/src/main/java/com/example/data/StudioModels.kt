package com.example.data

import android.graphics.Color as AndroidColor
import kotlin.math.max
import kotlin.math.roundToInt

enum class ZoneType(val key: String, val label: String, val colorHex: String) {
    IMAGE("image", "Image", "#38BDF8"),
    QUESTION("question", "Question", "#FBBF24"),
    OPTION("option", "Option", "#818CF8"),
    ANSWER("answer", "Answer", "#34D399"),
    EXPLANATION("explanation", "Explanation", "#FB923C"),
    TIMER("timer", "Timer", "#F43F5E");

    val colorInt: Int get() = AndroidColor.parseColor(colorHex)

    companion object {
        fun fromKey(key: String?): ZoneType =
            entries.firstOrNull { it.key.equals(key, ignoreCase = true) } ?: OPTION
    }
}

enum class SlideType(val code: String, val title: String) {
    Q("Q", "Question"),
    A("A", "Answer"),
    I("I", "Intro/Out");

    companion object {
        fun fromCode(code: String?): SlideType =
            entries.firstOrNull { it.code.equals(code, ignoreCase = true) } ?: Q
    }
}

enum class AccentTheme(
    val key: String,
    val displayName: String,
    val primaryHex: String,
    val secondaryHex: String,
    val answerHex: String,
    val sparkleHexes: List<String>
) {
    GOLD(
        "gold", "Royal Gold (History / Hindi)",
        "#FBBF24", "#F43F5E", "#34D399",
        listOf("#FBBF24", "#34D399", "#FFFFFF", "#F59E0B")
    ),
    TEAL(
        "teal", "Cyber Teal (Physics / Chem)",
        "#38BDF8", "#06B6D4", "#2DD4BF",
        listOf("#38BDF8", "#2DD4BF", "#FFFFFF", "#0EA5E9")
    ),
    EMERALD(
        "emerald", "Forest Emerald (Biology)",
        "#34D399", "#10B981", "#10B981",
        listOf("#34D399", "#A7F3D0", "#FFFFFF", "#FBBF24")
    ),
    CRIMSON(
        "crimson", "Sunset Crimson (Kavya / Lit)",
        "#FB7185", "#F97316", "#34D399",
        listOf("#FB7185", "#FB923C", "#FFFFFF", "#FDE047")
    ),
    INDIGO(
        "indigo", "Electric Indigo (English / GK)",
        "#818CF8", "#A855F7", "#34D399",
        listOf("#818CF8", "#C084FC", "#FFFFFF", "#38BDF8")
    );

    val primaryColorInt: Int get() = AndroidColor.parseColor(primaryHex)
    val secondaryColorInt: Int get() = AndroidColor.parseColor(secondaryHex)
    val sparkleColorInts: List<Int> get() = sparkleHexes.map { AndroidColor.parseColor(it) }

    companion object {
        fun fromKey(key: String?): AccentTheme =
            entries.firstOrNull { it.key.equals(key, ignoreCase = true) } ?: GOLD
    }
}

enum class AnimationStyle(val key: String, val displayName: String) {
    COMBO("combo", "Ultra Pro All-in-One (Best)"),
    SHEEN("sheen", "Luminous Rim + Sheen"),
    SPOTLIGHT("spotlight", "Cinematic Spotlight Focus"),
    POPLIFT("poplift", "Bold Pop-Lift + Glow"),
    HALO("halo", "Radiant Halo + Reading Bar");

    companion object {
        fun fromKey(key: String?): AnimationStyle =
            entries.firstOrNull { it.key.equals(key, ignoreCase = true) } ?: COMBO
    }
}

enum class EntranceTransition(val key: String, val displayName: String) {
    FADEZOOM("fadezoom", "Fade-Zoom"),
    GLIDE("glide", "Soft Glide Left"),
    CROSSFADE("crossfade", "Cinema Cross-Fade"),
    RISE("rise", "Gentle Rise");

    companion object {
        fun fromKey(key: String?): EntranceTransition =
            entries.firstOrNull { it.key.equals(key, ignoreCase = true) } ?: FADEZOOM
    }
}

enum class ColorPalettePreset(
    val key: String,
    val label: String,
    val qColor: String,
    val optColor: String,
    val ansColor: String,
    val expColor: String
) {
    DARK("dark", "Dark BG", "#FACC15", "#38BDF8", "#10B981", "#F97316"),
    LIGHT("light", "Light BG", "#D97706", "#2563EB", "#059669", "#DC2626"),
    NEON("neon", "Neon", "#FDE047", "#E879F9", "#22C55E", "#06B6D4")
}

enum class QuickPreset(val key: String, val title: String) {
    LEFT_VERT("left_vert", "Left Art + 4 Vertical Options"),
    LEFT_GRID("left_grid", "Left Art + 2x2 Grid Options"),
    RIGHT_ART("right_art", "Right Art + Left Options"),
    ANS_EXP("ans_exp", "Answer + Explanation Layout"),
    PURE("pure", "Pure Full-Slide (No Zones)");

    fun buildZones(prefix: String = "pr"): List<ZoneItem> {
        val ts = System.currentTimeMillis()
        return when (this) {
            LEFT_VERT -> listOf(
                ZoneItem("${prefix}_${ts}_0", ZoneType.QUESTION, "Question", 0.02f, 0.015f, 0.96f, 0.135f, 1),
                ZoneItem("${prefix}_${ts}_1", ZoneType.IMAGE, "Artwork", 0.035f, 0.175f, 0.43f, 0.76f, 0),
                ZoneItem("${prefix}_${ts}_2", ZoneType.OPTION, "Option A", 0.50f, 0.19f, 0.47f, 0.13f, 2),
                ZoneItem("${prefix}_${ts}_3", ZoneType.OPTION, "Option B", 0.50f, 0.35f, 0.47f, 0.13f, 3),
                ZoneItem("${prefix}_${ts}_4", ZoneType.OPTION, "Option C", 0.50f, 0.51f, 0.47f, 0.13f, 4),
                ZoneItem("${prefix}_${ts}_5", ZoneType.OPTION, "Option D", 0.50f, 0.67f, 0.47f, 0.13f, 5),
                ZoneItem("${prefix}_${ts}_6", ZoneType.TIMER, "Timer", 0.78f, 0.87f, 0.19f, 0.08f, 6)
            )
            LEFT_GRID -> listOf(
                ZoneItem("${prefix}_${ts}_0", ZoneType.QUESTION, "Question", 0.02f, 0.015f, 0.96f, 0.135f, 1),
                ZoneItem("${prefix}_${ts}_1", ZoneType.IMAGE, "Artwork", 0.035f, 0.175f, 0.42f, 0.76f, 0),
                ZoneItem("${prefix}_${ts}_2", ZoneType.OPTION, "Option A", 0.49f, 0.22f, 0.23f, 0.16f, 2),
                ZoneItem("${prefix}_${ts}_3", ZoneType.OPTION, "Option B", 0.74f, 0.22f, 0.23f, 0.16f, 3),
                ZoneItem("${prefix}_${ts}_4", ZoneType.OPTION, "Option C", 0.49f, 0.41f, 0.23f, 0.16f, 4),
                ZoneItem("${prefix}_${ts}_5", ZoneType.OPTION, "Option D", 0.74f, 0.41f, 0.23f, 0.16f, 5)
            )
            RIGHT_ART -> listOf(
                ZoneItem("${prefix}_${ts}_0", ZoneType.QUESTION, "Question", 0.02f, 0.015f, 0.96f, 0.135f, 1),
                ZoneItem("${prefix}_${ts}_1", ZoneType.IMAGE, "Artwork", 0.53f, 0.175f, 0.43f, 0.76f, 0),
                ZoneItem("${prefix}_${ts}_2", ZoneType.OPTION, "Option A", 0.03f, 0.20f, 0.47f, 0.13f, 2),
                ZoneItem("${prefix}_${ts}_3", ZoneType.OPTION, "Option B", 0.03f, 0.36f, 0.47f, 0.13f, 3),
                ZoneItem("${prefix}_${ts}_4", ZoneType.OPTION, "Option C", 0.03f, 0.52f, 0.47f, 0.13f, 4),
                ZoneItem("${prefix}_${ts}_5", ZoneType.OPTION, "Option D", 0.03f, 0.68f, 0.47f, 0.13f, 5)
            )
            ANS_EXP -> listOf(
                ZoneItem("${prefix}_${ts}_0", ZoneType.IMAGE, "Artwork", 0.035f, 0.175f, 0.43f, 0.76f, 0),
                ZoneItem("${prefix}_${ts}_1", ZoneType.ANSWER, "Correct Ans", 0.73f, 0.21f, 0.24f, 0.17f, 1),
                ZoneItem("${prefix}_${ts}_2", ZoneType.EXPLANATION, "Explanation", 0.49f, 0.62f, 0.48f, 0.31f, 2)
            )
            PURE -> emptyList()
        }
    }
}

enum class ExportRangeMode(val key: String, val label: String) {
    CURRENT("current", "Current Slide Only"),
    LOCKED("locked", "Locked Slides Only"),
    CUSTOM("custom", "Custom Range (From - To)"),
    ALL("all", "Full Deck (All Slides)")
}

enum class StudioTab(val label: String) {
    SLIDES("Slides"),
    ANIMATE("Animate"),
    VOICE("Voice"),
    MIXER("Mixer"),
    EXPORT("Export")
}

enum class PlaybackMode {
    IDLE,
    PLAY_SLIDE,
    REC_VOICE,
    EXPORT
}

data class ZoneItem(
    val id: String,
    val type: ZoneType,
    val label: String,
    val x: Float,
    val y: Float,
    val w: Float,
    val h: Float,
    val order: Int
)

data class AcousticCheck(
    val key: String,
    val name: String,
    val pass: Boolean,
    val valueText: String
)

data class AiCoachResult(
    val verdict: String,
    val score: Int,
    val pronunciation: String,
    val tone: String,
    val missedWords: List<String>,
    val sudhaarGuide: String
)

data class SlideItem(
    val id: String,
    val name: String,
    val imagePath: String,
    val type: SlideType = SlideType.Q,
    val style: AnimationStyle = AnimationStyle.COMBO,
    val transition: EntranceTransition = EntranceTransition.FADEZOOM,
    val duration: Float = 12f,
    val countdownSec: Int = 5,
    val locked: Boolean = false,
    val notes: String = "",
    val voicePath: String? = null,
    val voiceDuration: Float = 0f,
    val voiceSpeed: Float = 1.06f,
    val acousticChecks: List<AcousticCheck> = emptyList(),
    val aiCheck: AiCoachResult? = null,
    val zones: List<ZoneItem> = emptyList()
)

data class StudioSettings(
    val accentTheme: AccentTheme = AccentTheme.GOLD,
    val autoVary: Boolean = true,
    val autoSyncTiming: Boolean = true,
    val edgeFeather: Int = 18,
    val glowIntensity: Float = 1.10f,
    val highContrastRim: Boolean = true,
    val qColor: String = "#FACC15",
    val optColor: String = "#38BDF8",
    val ansColor: String = "#10B981",
    val expColor: String = "#F97316",
    val showBottomTimer: Boolean = true,
    val voicePolish: Boolean = true,
    val countdownEnabled: Boolean = true,
    val sfxWhoosh: Boolean = true,
    val sfxPop: Boolean = true,
    val sfxTick: Boolean = true,
    val sfxDing: Boolean = true,
    val sfxVol: Float = 0.65f,
    val bgmVol: Float = 0.12f,
    val bgmName: String? = null,
    val bgmPath: String? = null,
    val renderServerUrl: String = ""
)

data class SlideTiming(
    val effVoice: Float,
    val qEnd: Float,
    val optStart: Float,
    val optStep: Float,
    val optsEnd: Float,
    val timerStart: Float,
    val expEnd: Float,
    val cd: Int,
    val autoDur: Float,
    val opts: List<ZoneItem>
)

data class SparkleParticle(
    val x: Float,
    val y: Float,
    val vx: Float,
    val vy: Float,
    val size: Float,
    val colorInt: Int,
    val life: Float
)

fun calculateSlideTiming(slide: SlideItem): SlideTiming {
    val speed = slide.voiceSpeed.coerceIn(1.0f, 1.15f)
    val effVoice = if (!slide.voicePath.isNullOrBlank() && slide.voiceDuration > 0f) {
        slide.voiceDuration / speed
    } else 0f
    val opts = slide.zones.filter { it.type == ZoneType.OPTION }.sortedBy { it.order }
    val cd = if (slide.type == SlideType.Q) slide.countdownSec else 0

    return when (slide.type) {
        SlideType.Q -> {
            val qEnd = max(2.6f, if (effVoice > 0f) effVoice + 0.35f else 2.6f)
            val optStart = qEnd
            val optStep = 0.75f
            val optsEnd = optStart + opts.size * optStep
            val timerStart = optsEnd + 0.1f
            val autoDur = ((timerStart + cd + 0.4f) * 10f).roundToInt() / 10f
            SlideTiming(
                effVoice = effVoice,
                qEnd = qEnd,
                optStart = optStart,
                optStep = optStep,
                optsEnd = optsEnd,
                timerStart = timerStart,
                expEnd = 0f,
                cd = cd,
                autoDur = autoDur,
                opts = opts
            )
        }
        SlideType.A -> {
            val expEnd = max(5.5f, if (effVoice > 0f) effVoice + 0.5f else 5.5f)
            val rawDur = max(6.5f, if (effVoice > 0f) effVoice + 0.9f else 8.0f)
            val autoDur = (rawDur * 10f).roundToInt() / 10f
            SlideTiming(
                effVoice = effVoice,
                qEnd = 0f,
                optStart = 0f,
                optStep = 0.75f,
                optsEnd = 0f,
                timerStart = 0f,
                expEnd = expEnd,
                cd = 0,
                autoDur = autoDur,
                opts = emptyList()
            )
        }
        SlideType.I -> {
            val rawDur = max(6.0f, if (effVoice > 0f) effVoice + 0.8f else 8.0f)
            val autoDur = (rawDur * 10f).roundToInt() / 10f
            SlideTiming(
                effVoice = effVoice,
                qEnd = 0f,
                optStart = 0f,
                optStep = 0.75f,
                optsEnd = 0f,
                timerStart = 0f,
                expEnd = 0f,
                cd = 0,
                autoDur = autoDur,
                opts = emptyList()
            )
        }
    }
}

fun parseHexColorSafe(hex: String, fallback: Int): Int =
    runCatching { AndroidColor.parseColor(hex) }.getOrDefault(fallback)
