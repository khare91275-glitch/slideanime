package com.example.ai

import android.graphics.Bitmap
import android.util.Log
import com.example.data.AiCoachResult
import com.example.data.SlideType
import com.example.data.ZoneItem
import com.example.data.ZoneType
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.GenerativeBackend
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.json.JSONObject
import java.io.IOException
import java.net.SocketTimeoutException

data class DetectedSlideLayout(
    val slideType: SlideType,
    val zones: List<ZoneItem>
)

private const val TAG = "StudioAiRepo"
private const val PRIMARY_MODEL = "gemini-4-hydrogen"
private const val FALLBACK_MODEL = "gemini-3.5-flash-lite"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L

class StudioAiRepository {

    private val zoneDetectSchema: Schema by lazy {
        Schema.obj(
            mapOf(
                "slideType" to Schema.string("Slide type: Q (Question), A (Answer/Explanation), or I (Intro/Outro)"),
                "zones" to Schema.array(
                    Schema.obj(
                        mapOf(
                            "type" to Schema.string("One of: image, question, option, answer, explanation, timer"),
                            "label" to Schema.string("Short human-readable zone label"),
                            "x" to Schema.double("Normalized left coordinate 0.0 to 1.0"),
                            "y" to Schema.double("Normalized top coordinate 0.0 to 1.0"),
                            "w" to Schema.double("Normalized width 0.05 to 1.0"),
                            "h" to Schema.double("Normalized height 0.04 to 1.0"),
                            "order" to Schema.integer("Display/highlight sequence order")
                        )
                    )
                )
            )
        )
    }

    private val voiceCoachSchema: Schema by lazy {
        Schema.obj(
            mapOf(
                "verdict" to Schema.string("PASS or RETAKE"),
                "score" to Schema.integer("Integer quality score 0 to 100"),
                "pronunciation" to Schema.string("Short Hinglish assessment of pronunciation clarity"),
                "tone" to Schema.string("Short Hinglish assessment of teacher energy and pacing"),
                "missedWords" to Schema.array(Schema.string("Any skipped or mispronounced word")),
                "sudhaarGuide" to Schema.string("Actionable 1-2 line Hinglish improvement tip or praise")
            )
        )
    }

    private val primaryZoneModel: GenerativeModel by lazy {
        buildModel(PRIMARY_MODEL, ThinkingLevel.LOW, zoneDetectSchema, 4096)
    }

    private val fallbackZoneModel: GenerativeModel by lazy {
        buildModel(FALLBACK_MODEL, ThinkingLevel.MINIMAL, zoneDetectSchema, 4096)
    }

    private val primaryCoachModel: GenerativeModel by lazy {
        buildModel(PRIMARY_MODEL, ThinkingLevel.LOW, voiceCoachSchema, 4096)
    }

    private val fallbackCoachModel: GenerativeModel by lazy {
        buildModel(FALLBACK_MODEL, ThinkingLevel.MINIMAL, voiceCoachSchema, 4096)
    }

    private fun buildModel(
        modelName: String,
        thinkingLevel: ThinkingLevel,
        schema: Schema,
        maxTokens: Int
    ): GenerativeModel {
        return Firebase.ai(backend = GenerativeBackend.googleAI()).generativeModel(
            modelName = modelName,
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = schema
                maxOutputTokens = maxTokens
                thinkingConfig = thinkingConfig {
                    this.thinkingLevel = thinkingLevel
                }
            }
        )
    }

    suspend fun autoDetectSlideZones(bitmap: Bitmap): DetectedSlideLayout = withContext(Dispatchers.IO) {
        val scaled = scaleForVision(bitmap, 1024)
        val promptContent = content {
            text(
                """
                Analyze this 16:9 educational quiz slide and return exact normalized bounding boxes (0.0 to 1.0) for its visual elements:
                - slideType: "Q" (Question slide), "A" (Answer/Explanation slide), or "I" (Intro/Outro).
                - zones: array of { type ("image"|"question"|"option"|"answer"|"explanation"|"timer"), label, x, y, w, h, order }.
                Keep boxes tight around each distinct artwork, question banner, option card, answer box, explanation block, or timer pill.
                """.trimIndent()
            )
            image(scaled)
        }

        val jsonText = generateWithFailover(primaryZoneModel, fallbackZoneModel, promptContent)
        if (scaled !== bitmap && !scaled.isRecycled) scaled.recycle()

        val root = JSONObject(jsonText)
        val slideType = SlideType.fromCode(root.optString("slideType", "Q"))
        val arr = root.optJSONArray("zones")
        val zones = mutableListOf<ZoneItem>()
        val ts = System.currentTimeMillis()
        if (arr != null) {
            for (i in 0 until arr.length()) {
                val z = arr.getJSONObject(i)
                val type = ZoneType.fromKey(z.optString("type", "option"))
                val x = z.optDouble("x", 0.05).toFloat().coerceIn(0f, 0.95f)
                val y = z.optDouble("y", 0.05).toFloat().coerceIn(0f, 0.95f)
                val w = z.optDouble("w", 0.30).toFloat().coerceIn(0.05f, 1.0f - x)
                val h = z.optDouble("h", 0.12).toFloat().coerceIn(0.04f, 1.0f - y)
                zones.add(
                    ZoneItem(
                        id = "ai_${ts}_$i",
                        type = type,
                        label = z.optString("label").ifBlank { type.label },
                        x = x,
                        y = y,
                        w = w,
                        h = h,
                        order = z.optInt("order", i)
                    )
                )
            }
        }
        DetectedSlideLayout(slideType = slideType, zones = zones)
    }

    suspend fun checkPronunciation(
        slideBitmap: Bitmap,
        wav16kBytes: ByteArray,
        slideType: SlideType,
        notes: String
    ): AiCoachResult = withContext(Dispatchers.IO) {
        val scaled = scaleForVision(slideBitmap, 960)
        val slideKind = if (slideType == SlideType.Q) "Question" else "Answer/Explanation"
        val notesLine = if (notes.isNotBlank()) "Speaker notes: \"$notes\"" else ""
        val promptText = """
            You are a friendly, strict Indian YouTube Educational Voiceover Coach.
            Compare the speaker's recorded voiceover against the Hindi/English text visible on the attached $slideKind slide.
            $notesLine
            Note: On Question slides, the speaker is SUPPOSED to read ONLY the Question (NOT options A/B/C/D).
            Return STRICT JSON with:
            - verdict: "PASS" or "RETAKE"
            - score: integer 0-100
            - pronunciation: short Hinglish assessment of pronunciation clarity
            - tone: short Hinglish assessment of teacher energy & pacing
            - missedWords: array of strings (any skipped or mispronounced words; empty if none)
            - sudhaarGuide: actionable 1-2 line Hinglish tip on how to improve (or praise if PASS).
        """.trimIndent()

        val promptContent = content {
            text(promptText)
            inlineData(wav16kBytes, "audio/wav")
            image(scaled)
        }

        val jsonText = generateWithFailover(primaryCoachModel, fallbackCoachModel, promptContent)
        if (scaled !== slideBitmap && !scaled.isRecycled) scaled.recycle()

        val obj = JSONObject(jsonText)
        val missed = mutableListOf<String>()
        val mArr = obj.optJSONArray("missedWords")
        if (mArr != null) {
            for (i in 0 until mArr.length()) {
                val word = mArr.optString(i).trim()
                if (word.isNotEmpty()) missed.add(word)
            }
        }
        val rawVerdict = obj.optString("verdict", "PASS").uppercase()
        AiCoachResult(
            verdict = if (rawVerdict.contains("RETAKE")) "RETAKE" else "PASS",
            score = obj.optInt("score", 80).coerceIn(0, 100),
            pronunciation = obj.optString("pronunciation", "Clear pronunciation."),
            tone = obj.optString("tone", "Good teacher pacing."),
            missedWords = missed,
            sudhaarGuide = obj.optString("sudhaarGuide", "Badhiya delivery hai!")
        )
    }

    private suspend fun generateWithFailover(
        primary: GenerativeModel,
        fallback: GenerativeModel,
        prompt: Content
    ): String {
        return try {
            withTimeout(PRIMARY_TIMEOUT_MS) { streamToString(primary, prompt) }
        } catch (e: CancellationException) {
            if (e is TimeoutCancellationException) {
                Log.w(TAG, "Primary model timed out, falling back to $FALLBACK_MODEL")
                withTimeout(FALLBACK_TIMEOUT_MS) { streamToString(fallback, prompt) }
            } else {
                throw e
            }
        } catch (e: Exception) {
            if (isTransient(e)) {
                Log.w(TAG, "Primary model transient error (${e.message}), falling back to $FALLBACK_MODEL")
                withTimeout(FALLBACK_TIMEOUT_MS) { streamToString(fallback, prompt) }
            } else {
                throw e
            }
        }
    }

    private suspend fun streamToString(model: GenerativeModel, prompt: Content): String {
        val sb = StringBuilder()
        model.generateContentStream(prompt).collect { chunk ->
            chunk.text?.let { sb.append(it) }
        }
        val raw = sb.toString().trim()
        if (raw.isEmpty()) throw IllegalStateException("Empty AI response received")
        return extractJsonObject(raw)
    }

    private fun extractJsonObject(raw: String): String {
        val start = raw.indexOf('{')
        val end = raw.lastIndexOf('}')
        return if (start >= 0 && end > start) raw.substring(start, end + 1) else raw
    }

    private fun isTransient(e: Throwable): Boolean {
        val msg = (e.message ?: "").lowercase()
        return e is SocketTimeoutException ||
            e is IOException ||
            msg.contains("429") ||
            msg.contains("500") ||
            msg.contains("503") ||
            msg.contains("504") ||
            msg.contains("unavailable") ||
            msg.contains("overloaded") ||
            msg.contains("timeout")
    }

    private fun scaleForVision(src: Bitmap, maxWidth: Int): Bitmap {
        if (src.width <= maxWidth) return src
        val ratio = maxWidth.toFloat() / src.width.toFloat()
        val h = (src.height * ratio).toInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(src, maxWidth, h, true)
    }
}
