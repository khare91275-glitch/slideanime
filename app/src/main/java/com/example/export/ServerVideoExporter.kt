package com.example.export

import com.example.BuildConfig
import com.example.audio.AudioDspAndSfx
import com.example.data.ProjectStorage
import com.example.data.SavedExportFile
import com.example.data.SlideItem
import com.example.data.StudioSettings
import com.example.data.calculateSlideTiming
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.net.URI
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.coroutines.coroutineContext

data class ExportProgress(
    val percent: Int,
    val slideNumber: Int,
    val queuePosition: Int,
    val queueTotal: Int,
    val elapsedSec: Int,
    val phaseLabel: String
)

data class ServerHealthStatus(
    val connected: Boolean,
    val ffmpegVersion: String? = null,
    val message: String
)

/**
 * Pure Server-Side FFmpeg Video Exporter.
 *
 * Client-side video rendering (MediaCodec / EGL / MediaMuxer) has been completely removed.
 * On Export:
 * 1. Packages project animation JSON + slide images + synced smooth studio WAV audio.
 * 2. Uploads to the online FFmpeg render server (POST /api/render).
 * 3. Polls live FFmpeg render progress (GET /api/render/{jobId}/status).
 * 4. Streams the rendered H.264 + AAC MP4 back to the phone (GET /api/render/{jobId}/download).
 * 5. Verifies the MP4 container header and saves directly to the Phone Gallery via MediaStore.
 */
class ServerVideoExporter(
    private val storage: ProjectStorage,
    private val httpClient: OkHttpClient = defaultHttpClient()
) {

    companion object {
        private const val VIDEO_WIDTH = 1280
        private const val VIDEO_HEIGHT = 720
        private const val FPS = 24
        private const val AUDIO_SAMPLE_RATE = AudioDspAndSfx.SAMPLE_RATE
        private const val POLL_INTERVAL_MS = 1200L
        private const val MAX_POLL_ATTEMPTS = 450 // Up to ~9 minutes for large 20-50 slide decks

        private const val PLACEHOLDER_URL = "YOUR_RENDER_SERVER_URL"
        private const val PLACEHOLDER_KEY = "YOUR_RENDER_API_KEY"

        fun defaultHttpClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(30, TimeUnit.SECONDS)
            .writeTimeout(180, TimeUnit.SECONDS)
            .readTimeout(180, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .build()

        fun buildConfigServerUrl(): String {
            val raw = BuildConfig.RENDER_SERVER_URL.trim()
            return if (raw.isBlank() || raw == PLACEHOLDER_URL) "" else raw.trimEnd('/')
        }

        private fun buildConfigApiKey(): String {
            val raw = BuildConfig.RENDER_API_KEY.trim()
            return if (raw.isBlank() || raw == PLACEHOLDER_KEY) "" else raw
        }

        fun resolveServerUrl(settingsUrl: String): String {
            val userUrl = settingsUrl.trim().trimEnd('/')
            return if (userUrl.isNotBlank()) userUrl else buildConfigServerUrl()
        }

        /**
         * Validates and normalizes the render server base URL.
         * Enforces HTTPS for remote servers (allows HTTP only on local loopback for development/testing).
         */
        fun validateServerBaseUrl(rawUrl: String): String {
            val trimmed = rawUrl.trim().trimEnd('/')
            if (trimmed.isBlank()) {
                throw IllegalStateException(
                    "Online FFmpeg Render Server URL set nahi hai.\n\n" +
                        "Export tab mein apna deployed FFmpeg Render Server HTTPS URL enter karein " +
                        "(ya AI Studio Secrets mein RENDER_SERVER_URL set karein). " +
                        "Project ke /render-server folder mein ready-to-deploy FFmpeg server code diya gaya hai."
                )
            }
            val uri = runCatching { URI(trimmed) }.getOrNull()
                ?: throw IllegalArgumentException("Invalid Render Server URL format.")
            val scheme = uri.scheme?.lowercase(Locale.US)
            val host = uri.host?.lowercase(Locale.US)
                ?: throw IllegalArgumentException("Render Server URL mein valid host nahi hai.")
            val isLocalLoopback = host == "127.0.0.1" || host == "localhost" || host == "10.0.2.2"
            if (scheme != "https" && !(scheme == "http" && isLocalLoopback)) {
                throw IllegalArgumentException(
                    "Security ke liye online FFmpeg server URL 'https://' se start hona chahiye."
                )
            }
            return trimmed
        }
    }

    private fun sanitizeFileName(raw: String): String =
        raw.replace(Regex("[^a-zA-Z0-9_-]"), "_").replace(Regex("_+"), "_").trim('_').take(28)

    private fun Request.Builder.applyOptionalAuth(): Request.Builder {
        val key = buildConfigApiKey()
        if (key.isNotEmpty()) {
            header("Authorization", "Bearer $key")
        }
        return this
    }

    /**
     * Verifies connectivity and FFmpeg availability on the configured online render server.
     */
    suspend fun checkServerHealth(serverUrlRaw: String): ServerHealthStatus = withContext(Dispatchers.IO) {
        val baseUrl = try {
            validateServerBaseUrl(serverUrlRaw)
        } catch (t: Throwable) {
            return@withContext ServerHealthStatus(
                connected = false,
                message = t.message ?: "Invalid server URL"
            )
        }

        val req = Request.Builder()
            .url("$baseUrl/health")
            .applyOptionalAuth()
            .get()
            .build()

        try {
            httpClient.newCall(req).execute().use { resp ->
                val bodyStr = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    return@withContext ServerHealthStatus(
                        connected = false,
                        message = "Server HTTP ${resp.code}: ${extractErrorMessage(bodyStr, resp.message)}"
                    )
                }
                val json = runCatching { JSONObject(bodyStr) }.getOrNull()
                val ffmpegOk = json?.optBoolean("ffmpegAvailable", true) ?: true
                val version = json?.optString("ffmpegVersion", "")?.takeIf { it.isNotBlank() }
                if (!ffmpegOk) {
                    return@withContext ServerHealthStatus(
                        connected = false,
                        message = "Server online hai par FFmpeg installed nahi mila."
                    )
                }
                ServerHealthStatus(
                    connected = true,
                    ffmpegVersion = version,
                    message = if (version != null) "Connected • $version" else "Connected • FFmpeg Server Ready"
                )
            }
        } catch (t: Throwable) {
            ServerHealthStatus(
                connected = false,
                message = "Server se connect nahi ho paya: ${t.message ?: t.javaClass.simpleName}"
            )
        }
    }

    /**
     * Exports synced studio audio (.WAV) for any slide list (single slide OR multi-slide range)
     * directly to Phone Music/SlideAnimPro via MediaStore.Audio.Media.
     */
    suspend fun exportSyncedMasterWav(
        slides: List<SlideItem>,
        indices: List<Int>,
        settings: StudioSettings,
        customPrefix: String? = null,
        onStatus: (String) -> Unit = {}
    ): SavedExportFile = withContext(Dispatchers.IO) {
        onStatus("Mixing ${indices.size} slide(s) studio audio...")
        storage.exportsDir.mkdirs()
        val mix = AudioDspAndSfx.mixMasterTrack(slides, indices, settings, AUDIO_SAMPLE_RATE)
        val wavBytes = AudioDspAndSfx.encodeWav16Bit(mix, AUDIO_SAMPLE_RATE)
        val dateStr = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val base = when {
            !customPrefix.isNullOrBlank() -> sanitizeFileName(customPrefix)
            indices.size == 1 -> {
                val idx = indices.first()
                "Slide_${"%02d".format(idx + 1)}_${sanitizeFileName(slides[idx].name)}"
            }
            else -> "SlideAnim_MasterAudio_${indices.size}Slides"
        }
        val fileName = "${base}_$dateStr.wav"
        val outFile = File(storage.exportsDir, fileName)
        outFile.writeBytes(wavBytes)
        storage.saveAudioToMusic(outFile, fileName, "audio/wav")
    }

    /**
     * Sends project data + slide images + synced audio to the online FFmpeg render server,
     * polls server-side FFmpeg rendering progress, downloads the completed H.264 MP4,
     * and saves it directly into the Phone Gallery (DCIM/SlideAnimPro).
     */
    suspend fun exportHdVideoViaServer(
        slides: List<SlideItem>,
        indices: List<Int>,
        settings: StudioSettings,
        customPrefix: String? = null,
        onProgress: (ExportProgress) -> Unit
    ): SavedExportFile = withContext(Dispatchers.IO) {
        val startWallMs = System.currentTimeMillis()
        val baseUrl = validateServerBaseUrl(resolveServerUrl(settings.renderServerUrl))
        require(indices.isNotEmpty()) { "Export ke liye kam se kam 1 slide select karein." }

        storage.exportsDir.mkdirs()
        pruneOldCachedExports()

        fun elapsedSec(): Int = ((System.currentTimeMillis() - startWallMs) / 1000L).toInt()

        onProgress(
            ExportProgress(
                percent = 4,
                slideNumber = indices.first() + 1,
                queuePosition = 1,
                queueTotal = indices.size,
                elapsedSec = elapsedSec(),
                phaseLabel = "Preparing project & smooth studio audio..."
            )
        )

        val dateStr = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val baseName = when {
            !customPrefix.isNullOrBlank() -> sanitizeFileName(customPrefix)
            indices.size == 1 -> {
                val idx = indices.first()
                "Slide_${"%02d".format(idx + 1)}_${sanitizeFileName(slides[idx].name)}"
            }
            else -> "SlideAnim_HD_${indices.size}Slides"
        }
        val outputFileName = "${baseName}_$dateStr.mp4"
        val totalDurationMs = (indices.sumOf { slides[it].duration.toDouble() } * 1000.0)
            .toLong()
            .coerceAtLeast(1000L)

        // Step 1: Mix smooth studio audio WAV locally (proven zero-robotic audio) to upload to FFmpeg server
        val tempAudioFile = File(storage.exportsDir, "upload_audio_${System.currentTimeMillis()}.wav")
        val downloadedMp4File = File(storage.exportsDir, outputFileName)

        try {
            val mixFloat = AudioDspAndSfx.mixMasterTrack(slides, indices, settings, AUDIO_SAMPLE_RATE)
            val wavBytes = AudioDspAndSfx.encodeWav16Bit(mixFloat, AUDIO_SAMPLE_RATE)
            tempAudioFile.writeBytes(wavBytes)

            coroutineContext.ensureActive()

            // Step 2: Build complete project animation JSON payload
            val projectJson = buildServerProjectPayload(
                slides = slides,
                indices = indices,
                settings = settings,
                outputFileName = outputFileName
            )

            onProgress(
                ExportProgress(
                    percent = 14,
                    slideNumber = indices.first() + 1,
                    queuePosition = 1,
                    queueTotal = indices.size,
                    elapsedSec = elapsedSec(),
                    phaseLabel = "Uploading ${indices.size} slide(s) to FFmpeg server..."
                )
            )

            // Step 3: Multipart POST to online FFmpeg server
            val jobId = submitRenderJob(
                baseUrl = baseUrl,
                projectJson = projectJson,
                slides = slides,
                indices = indices,
                audioFile = tempAudioFile
            )

            // Temp audio no longer needed once uploaded
            runCatching { tempAudioFile.delete() }

            // Step 4: Poll server-side FFmpeg render status until completed
            var downloadUrlPath = "/api/render/$jobId/download"
            var completed = false
            for (attempt in 0 until MAX_POLL_ATTEMPTS) {
                coroutineContext.ensureActive()
                val statusJson = fetchJobStatus(baseUrl, jobId)
                val state = statusJson.optString("status", "processing").lowercase(Locale.US)
                val serverPct = statusJson.optInt("progress", 0).coerceIn(0, 100)
                val serverPhase = statusJson.optString("phase", "FFmpeg server rendering video...")
                val curSlidePos = statusJson.optInt("currentSlide", 1).coerceIn(1, indices.size)
                val mappedPct = 22 + (serverPct * 0.62f).toInt().coerceIn(0, 62)

                onProgress(
                    ExportProgress(
                        percent = mappedPct,
                        slideNumber = indices[(curSlidePos - 1).coerceIn(indices.indices)] + 1,
                        queuePosition = curSlidePos,
                        queueTotal = indices.size,
                        elapsedSec = elapsedSec(),
                        phaseLabel = serverPhase
                    )
                )

                when (state) {
                    "completed", "done" -> {
                        val customPath = statusJson.optString("downloadPath", "").trim()
                        if (customPath.startsWith("/api/render/")) {
                            downloadUrlPath = customPath
                        }
                        completed = true
                        break
                    }
                    "failed", "error" -> {
                        val serverErr = statusJson.optString("error", "Unknown server FFmpeg error")
                        throw IllegalStateException("FFmpeg server render fail hua: $serverErr")
                    }
                }
                delay(POLL_INTERVAL_MS)
            }

            if (!completed) {
                throw IllegalStateException("FFmpeg server render time-out ho gaya. Please dubara try karein.")
            }

            // Step 5: Download rendered MP4 file from server with progress streaming
            onProgress(
                ExportProgress(
                    percent = 86,
                    slideNumber = indices.last() + 1,
                    queuePosition = indices.size,
                    queueTotal = indices.size,
                    elapsedSec = elapsedSec(),
                    phaseLabel = "Downloading rendered MP4 from server..."
                )
            )

            downloadRenderedMp4(
                baseUrl = baseUrl,
                downloadPath = downloadUrlPath,
                destFile = downloadedMp4File
            ) { dlPct ->
                val pct = 86 + (dlPct * 0.10f).toInt().coerceIn(0, 10)
                onProgress(
                    ExportProgress(
                        percent = pct,
                        slideNumber = indices.last() + 1,
                        queuePosition = indices.size,
                        queueTotal = indices.size,
                        elapsedSec = elapsedSec(),
                        phaseLabel = "Downloading MP4 ($dlPct%)..."
                    )
                )
            }

            verifyValidMp4File(downloadedMp4File)

            // Step 6: Save downloaded MP4 directly into Phone Gallery via MediaStore
            onProgress(
                ExportProgress(
                    percent = 97,
                    slideNumber = indices.last() + 1,
                    queuePosition = indices.size,
                    queueTotal = indices.size,
                    elapsedSec = elapsedSec(),
                    phaseLabel = "Saving MP4 to Phone Gallery..."
                )
            )

            storage.saveVideoToGallery(
                localFile = downloadedMp4File,
                displayName = outputFileName,
                durationMs = totalDurationMs,
                width = VIDEO_WIDTH,
                height = VIDEO_HEIGHT
            )
        } catch (ce: CancellationException) {
            runCatching { downloadedMp4File.delete() }
            throw ce
        } finally {
            runCatching { tempAudioFile.delete() }
        }
    }

    private fun buildServerProjectPayload(
        slides: List<SlideItem>,
        indices: List<Int>,
        settings: StudioSettings,
        outputFileName: String
    ): JSONObject {
        val slidesArr = JSONArray()
        indices.forEachIndexed { pos, slideIdx ->
            val s = slides[slideIdx]
            val timing = calculateSlideTiming(s)
            val zonesArr = JSONArray()
            s.zones.forEach { z ->
                zonesArr.put(
                    JSONObject().apply {
                        put("id", z.id)
                        put("type", z.type.key)
                        put("label", z.label)
                        put("x", z.x.toDouble())
                        put("y", z.y.toDouble())
                        put("w", z.w.toDouble())
                        put("h", z.h.toDouble())
                        put("order", z.order)
                    }
                )
            }
            slidesArr.put(
                JSONObject().apply {
                    put("index", slideIdx)
                    put("imageField", "slide_$pos")
                    put("id", s.id)
                    put("name", s.name)
                    put("type", s.type.code)
                    put("style", s.style.key)
                    put("transition", s.transition.key)
                    put("duration", s.duration.toDouble())
                    put("countdownSec", s.countdownSec)
                    put("timing", JSONObject().apply {
                        put("qEnd", timing.qEnd.toDouble())
                        put("optStart", timing.optStart.toDouble())
                        put("optStep", timing.optStep.toDouble())
                        put("optsEnd", timing.optsEnd.toDouble())
                        put("timerStart", timing.timerStart.toDouble())
                        put("expEnd", timing.expEnd.toDouble())
                        put("cd", timing.cd)
                    })
                    put("zones", zonesArr)
                }
            )
        }

        return JSONObject().apply {
            put("width", VIDEO_WIDTH)
            put("height", VIDEO_HEIGHT)
            put("fps", FPS)
            put("outputFileName", outputFileName)
            put("settings", JSONObject().apply {
                put("accentTheme", settings.accentTheme.key)
                put("accentColor", settings.accentTheme.primaryHex)
                put("edgeFeather", settings.edgeFeather)
                put("glowIntensity", settings.glowIntensity.toDouble())
                put("highContrastRim", settings.highContrastRim)
                put("qColor", settings.qColor)
                put("optColor", settings.optColor)
                put("ansColor", settings.ansColor)
                put("expColor", settings.expColor)
                put("showBottomTimer", settings.showBottomTimer)
            })
            put("slides", slidesArr)
        }
    }

    private fun submitRenderJob(
        baseUrl: String,
        projectJson: JSONObject,
        slides: List<SlideItem>,
        indices: List<Int>,
        audioFile: File
    ): String {
        val multipartBuilder = MultipartBody.Builder()
            .setType(MultipartBody.FORM)
            .addFormDataPart(
                "project",
                "project.json",
                projectJson.toString().toRequestBody("application/json; charset=utf-8".toMediaType())
            )
            .addFormDataPart(
                "audio",
                "master_audio.wav",
                audioFile.asRequestBody("audio/wav".toMediaType())
            )

        indices.forEachIndexed { pos, slideIdx ->
            val imgFile = File(slides[slideIdx].imagePath)
            if (!imgFile.exists()) {
                throw IllegalStateException("Slide ${slideIdx + 1} ki image file missing hai.")
            }
            multipartBuilder.addFormDataPart(
                "slide_$pos",
                "slide_$pos.jpg",
                imgFile.asRequestBody("image/jpeg".toMediaType())
            )
        }

        val req = Request.Builder()
            .url("$baseUrl/api/render")
            .applyOptionalAuth()
            .post(multipartBuilder.build())
            .build()

        httpClient.newCall(req).execute().use { resp ->
            val bodyStr = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                throw IllegalStateException(
                    "FFmpeg server upload failed (HTTP ${resp.code}): ${extractErrorMessage(bodyStr, resp.message)}"
                )
            }
            val json = JSONObject(bodyStr)
            val jobId = json.optString("jobId", "").trim()
            if (jobId.isBlank()) {
                throw IllegalStateException("Server ne valid jobId return nahi kiya.")
            }
            return jobId
        }
    }

    private fun fetchJobStatus(baseUrl: String, jobId: String): JSONObject {
        val req = Request.Builder()
            .url("$baseUrl/api/render/$jobId/status")
            .applyOptionalAuth()
            .get()
            .build()

        httpClient.newCall(req).execute().use { resp ->
            val bodyStr = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                throw IllegalStateException(
                    "Render status check failed (HTTP ${resp.code}): ${extractErrorMessage(bodyStr, resp.message)}"
                )
            }
            return JSONObject(bodyStr)
        }
    }

    private fun downloadRenderedMp4(
        baseUrl: String,
        downloadPath: String,
        destFile: File,
        onPercent: (Int) -> Unit
    ) {
        val req = Request.Builder()
            .url("$baseUrl$downloadPath")
            .applyOptionalAuth()
            .get()
            .build()

        httpClient.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) {
                val errBody = resp.body?.string().orEmpty()
                throw IllegalStateException(
                    "MP4 download failed (HTTP ${resp.code}): ${extractErrorMessage(errBody, resp.message)}"
                )
            }
            val body = resp.body ?: throw IllegalStateException("Server ne empty MP4 response bheja.")
            val totalBytes = body.contentLength()
            var copiedBytes = 0L
            var lastReportedPct = -1

            if (destFile.exists()) destFile.delete()
            body.byteStream().use { input ->
                FileOutputStream(destFile).use { output ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        val read = input.read(buffer)
                        if (read <= 0) break
                        output.write(buffer, 0, read)
                        copiedBytes += read
                        if (totalBytes > 0L) {
                            val pct = ((copiedBytes * 100L) / totalBytes).toInt().coerceIn(0, 100)
                            if (pct != lastReportedPct) {
                                lastReportedPct = pct
                                onPercent(pct)
                            }
                        }
                    }
                    output.flush()
                }
            }
        }
    }

    private fun verifyValidMp4File(file: File) {
        if (!file.exists() || file.length() < 32L) {
            throw IllegalStateException("Downloaded MP4 file empty ya incomplete hai (${file.length()} bytes).")
        }
        val header = ByteArray(16)
        file.inputStream().use { it.read(header) }
        val boxType = String(header, 4, 4, Charsets.US_ASCII)
        if (boxType != "ftyp" && boxType != "moov" && boxType != "mdat" && boxType != "wide") {
            throw IllegalStateException(
                "Server ne valid MP4 video return nahi kiya (header='$boxType'). Server logs check karein."
            )
        }
    }

    private fun extractErrorMessage(body: String, fallback: String): String {
        val parsed = runCatching { JSONObject(body).optString("error", "") }.getOrNull()
        if (!parsed.isNullOrBlank()) return parsed
        val trimmed = body.trim().take(200)
        return trimmed.ifBlank { fallback.ifBlank { "Unknown error" } }
    }

    private fun pruneOldCachedExports() {
        runCatching {
            val files = storage.exportsDir.listFiles()
                ?.filter { it.isFile && (it.name.endsWith(".mp4") || it.name.endsWith(".wav")) }
                ?.sortedByDescending { it.lastModified() }
                ?: return
            files.drop(4).forEach { runCatching { it.delete() } }
        }
    }
}
