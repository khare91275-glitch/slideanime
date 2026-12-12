package com.example.data

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.min

data class LoadedProject(
    val slides: List<SlideItem>,
    val settings: StudioSettings
)

data class SavedExportFile(
    val displayName: String,
    val uri: Uri?,
    val localFile: File,
    val sizeBytes: Long,
    val folderLabel: String = "DCIM/SlideAnimPro"
)

class ProjectStorage(private val context: Context) {

    private val rootDir: File = File(context.filesDir, "slideanim_v3").apply { mkdirs() }
    val slidesDir: File = File(rootDir, "slides").apply { mkdirs() }
    val voicesDir: File = File(rootDir, "voices").apply { mkdirs() }
    val bgmDir: File = File(rootDir, "bgm").apply { mkdirs() }
    val exportsDir: File = File(context.cacheDir, "exports").apply { mkdirs() }
    private val stateFile: File = File(rootDir, "project_state.json")

    suspend fun loadProject(): LoadedProject = withContext(Dispatchers.IO) {
        if (stateFile.exists()) {
            runCatching {
                val json = JSONObject(stateFile.readText())
                val settings = decodeSettings(json.optJSONObject("settings"))
                val slidesArr = json.optJSONArray("slides") ?: JSONArray()
                val loadedSlides = mutableListOf<SlideItem>()
                for (i in 0 until slidesArr.length()) {
                    val s = decodeSlide(slidesArr.getJSONObject(i))
                    if (File(s.imagePath).exists()) {
                        loadedSlides.add(s)
                    }
                }
                if (loadedSlides.isNotEmpty()) {
                    return@withContext LoadedProject(loadedSlides, settings)
                }
            }
        }
        val demoSlides = DemoSlideGenerator.createDemoSlides(slidesDir)
        val defaultSettings = StudioSettings()
        saveProject(demoSlides, defaultSettings)
        LoadedProject(demoSlides, defaultSettings)
    }

    suspend fun saveProject(slides: List<SlideItem>, settings: StudioSettings) = withContext(Dispatchers.IO) {
        val root = JSONObject().apply {
            put("settings", encodeSettings(settings))
            val arr = JSONArray()
            slides.forEach { arr.put(encodeSlide(it)) }
            put("slides", arr)
        }
        val tmp = File(rootDir, "project_state.json.tmp")
        tmp.writeText(root.toString())
        tmp.renameTo(stateFile)
    }

    suspend fun resetToDemoSlides(): List<SlideItem> = withContext(Dispatchers.IO) {
        voicesDir.listFiles()?.forEach { it.delete() }
        DemoSlideGenerator.createDemoSlides(slidesDir)
    }

    fun voiceFileForSlide(slideId: String): File {
        voicesDir.mkdirs()
        return File(voicesDir, "${slideId}_voice.wav")
    }

    suspend fun importPdf(
        uri: Uri,
        onProgress: (page: Int, total: Int) -> Unit
    ): List<SlideItem> = withContext(Dispatchers.IO) {
        val pfd = context.contentResolver.openFileDescriptor(uri, "r")
            ?: throw IllegalStateException("PDF file could not be opened")
        val imported = mutableListOf<SlideItem>()
        val ts = System.currentTimeMillis()
        val styles = AnimationStyle.entries
        val transitions = EntranceTransition.entries

        pfd.use { descriptor ->
            PdfRenderer(descriptor).use { renderer ->
                val count = renderer.pageCount
                if (count <= 0) throw IllegalStateException("PDF has no pages")
                for (p in 0 until count) {
                    onProgress(p + 1, count)
                    renderer.openPage(p).use { page ->
                        val outBmp = Bitmap.createBitmap(1280, 720, Bitmap.Config.ARGB_8888)
                        val canvas = Canvas(outBmp)
                        canvas.drawColor(Color.parseColor("#060913"))

                        val scale = min(1280f / page.width.coerceAtLeast(1), 720f / page.height.coerceAtLeast(1))
                        val renderW = (page.width * scale).toInt().coerceAtLeast(1)
                        val renderH = (page.height * scale).toInt().coerceAtLeast(1)

                        val pageBmp = Bitmap.createBitmap(renderW, renderH, Bitmap.Config.ARGB_8888)
                        pageBmp.eraseColor(Color.WHITE)
                        page.render(pageBmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)

                        val left = (1280f - renderW) / 2f
                        val top = (720f - renderH) / 2f
                        canvas.drawBitmap(pageBmp, left, top, Paint(Paint.FILTER_BITMAP_FLAG))
                        pageBmp.recycle()

                        val slideId = "pdf_${ts}_${p + 1}"
                        val imgFile = File(slidesDir, "$slideId.jpg")
                        FileOutputStream(imgFile).use { out ->
                            outBmp.compress(Bitmap.CompressFormat.JPEG, 88, out)
                        }
                        outBmp.recycle()

                        val isOdd = (p + 1) % 2 == 1
                        val preset = if (isOdd) QuickPreset.LEFT_VERT else QuickPreset.ANS_EXP
                        imported.add(
                            SlideItem(
                                id = slideId,
                                name = "Page ${p + 1}",
                                imagePath = imgFile.absolutePath,
                                type = if (isOdd) SlideType.Q else SlideType.A,
                                style = styles[p % styles.size],
                                transition = transitions[p % transitions.size],
                                duration = if (isOdd) 12f else 8f,
                                countdownSec = if (isOdd) 5 else 0,
                                zones = preset.buildZones("pdfz_${p + 1}")
                            )
                        )
                    }
                }
            }
        }
        imported
    }

    suspend fun importImages(uris: List<Uri>, existingCount: Int): List<SlideItem> = withContext(Dispatchers.IO) {
        val named = uris.map { uri -> uri to (queryDisplayName(uri) ?: "Slide") }
            .sortedWith(compareByNaturalName())
        val ts = System.currentTimeMillis()
        val styles = AnimationStyle.entries
        val transitions = EntranceTransition.entries
        val added = mutableListOf<SlideItem>()

        named.forEachIndexed { idx, (uri, rawName) ->
            val src = context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it) }
                ?: return@forEachIndexed
            val outBmp = Bitmap.createBitmap(1280, 720, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(outBmp)
            canvas.drawColor(Color.parseColor("#060913"))
            val scale = min(1280f / src.width.coerceAtLeast(1), 720f / src.height.coerceAtLeast(1))
            val dw = src.width * scale
            val dh = src.height * scale
            val dst = RectF((1280f - dw) / 2f, (720f - dh) / 2f, (1280f + dw) / 2f, (720f + dh) / 2f)
            canvas.drawBitmap(src, null, dst, Paint(Paint.FILTER_BITMAP_FLAG))
            src.recycle()

            val slideId = "img_${ts}_$idx"
            val imgFile = File(slidesDir, "$slideId.jpg")
            FileOutputStream(imgFile).use { out ->
                outBmp.compress(Bitmap.CompressFormat.JPEG, 88, out)
            }
            outBmp.recycle()

            val idxTotal = existingCount + idx + 1
            val isOdd = idxTotal % 2 == 1
            val preset = if (isOdd) QuickPreset.LEFT_VERT else QuickPreset.ANS_EXP
            val cleanName = rawName.replace(Regex("\\.[^.]+$"), "").ifBlank { "Slide $idxTotal" }

            added.add(
                SlideItem(
                    id = slideId,
                    name = cleanName,
                    imagePath = imgFile.absolutePath,
                    type = if (isOdd) SlideType.Q else SlideType.A,
                    style = styles[idx % styles.size],
                    transition = transitions[idx % transitions.size],
                    duration = if (isOdd) 12f else 8f,
                    countdownSec = if (isOdd) 5 else 0,
                    zones = preset.buildZones("imgz_$idx")
                )
            )
        }
        added
    }

    suspend fun copyBgmToInternal(uri: Uri): Pair<String, String> = withContext(Dispatchers.IO) {
        val name = queryDisplayName(uri) ?: "BGM_Track"
        val dest = File(bgmDir, "bgm_source.audio")
        context.contentResolver.openInputStream(uri)?.use { input ->
            FileOutputStream(dest).use { output -> input.copyTo(output) }
        } ?: throw IllegalStateException("Unable to read selected audio file")
        name to dest.absolutePath
    }

    suspend fun exportFullBackup(slides: List<SlideItem>, settings: StudioSettings): SavedExportFile =
        withContext(Dispatchers.IO) {
            val packedSlides = JSONArray()
            for (s in slides) {
                val obj = encodeSlide(s)
                val imgFile = File(s.imagePath)
                if (imgFile.exists()) {
                    val b64 = Base64.encodeToString(imgFile.readBytes(), Base64.NO_WRAP)
                    obj.put("dataUrl", "data:image/jpeg;base64,$b64")
                }
                val vp = s.voicePath
                if (!vp.isNullOrBlank() && File(vp).exists()) {
                    val vb64 = Base64.encodeToString(File(vp).readBytes(), Base64.NO_WRAP)
                    obj.put("voiceDataUrl", "data:audio/wav;base64,$vb64")
                }
                packedSlides.put(obj)
            }
            val root = JSONObject().apply {
                put("slides", packedSlides)
                put("settings", encodeSettings(settings))
            }
            val dateStr = SimpleDateFormat("yyyy-MM-dd_HHmm", Locale.US).format(Date())
            val fileName = "SlideAnim_v3_FullBackup_$dateStr.json"
            val localFile = File(exportsDir, fileName)
            localFile.writeText(root.toString())
            saveToDownloads(localFile, fileName, "application/json")
        }

    suspend fun importFullBackup(uri: Uri): LoadedProject = withContext(Dispatchers.IO) {
        val raw = context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
            ?: throw IllegalStateException("Cannot read backup file")
        val json = JSONObject(raw)
        val arr = json.optJSONArray("slides") ?: throw IllegalStateException("Invalid backup format")
        val settings = decodeSettings(json.optJSONObject("settings"))
        val restored = mutableListOf<SlideItem>()
        val ts = System.currentTimeMillis()

        for (i in 0 until arr.length()) {
            val obj = arr.getJSONObject(i)
            val id = obj.optString("id").ifBlank { "bk_${ts}_$i" }
            val imgFile = File(slidesDir, "${id}.jpg")
            val dataUrl = obj.optString("dataUrl")
            if (dataUrl.contains(",")) {
                val imgBytes = Base64.decode(dataUrl.substringAfter(","), Base64.DEFAULT)
                imgFile.writeBytes(imgBytes)
            } else {
                val existingPath = obj.optString("imagePath")
                if (existingPath.isBlank() || !File(existingPath).exists()) continue
            }

            var voicePath: String? = null
            val voiceDataUrl = obj.optString("voiceDataUrl")
            if (voiceDataUrl.contains(",")) {
                val voiceBytes = Base64.decode(voiceDataUrl.substringAfter(","), Base64.DEFAULT)
                val vFile = voiceFileForSlide(id)
                vFile.writeBytes(voiceBytes)
                voicePath = vFile.absolutePath
            }

            val slide = decodeSlide(obj).copy(
                id = id,
                imagePath = if (imgFile.exists()) imgFile.absolutePath else obj.optString("imagePath"),
                voicePath = voicePath
            )
            restored.add(slide)
        }
        if (restored.isEmpty()) throw IllegalStateException("Backup contained no valid slides")
        saveProject(restored, settings)
        LoadedProject(restored, settings)
    }

    /**
     * Saves MP4 video directly into the Android Phone Gallery (DCIM/SlideAnimPro, with
     * Movies/SlideAnimPro and Movies fallbacks) via MediaStore.Video.Media.
     *
     * CRITICAL Android 11+ (API 30-36) rule:
     * NEVER write read-only system-managed columns (SIZE, DATE_ADDED, DATE_MODIFIED, WIDTH,
     * HEIGHT, DURATION) in insert()/update() — doing so throws IllegalArgumentException on
     * Android 11+ MediaProvider! MediaStore automatically scans and indexes size/resolution/
     * duration as soon as IS_PENDING is flipped from 1 to 0.
     */
    fun saveVideoToGallery(
        localFile: File,
        displayName: String,
        durationMs: Long = 0L,
        width: Int = 1280,
        height: Int = 720
    ): SavedExportFile {
        require(localFile.exists() && localFile.length() > 0L) {
            "Exported MP4 file is empty or missing"
        }
        var savedUri: Uri? = null
        var savedFolder = "DCIM/SlideAnimPro"

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val resolver = context.contentResolver
            val collection = MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            val candidateDirs = listOf(
                Environment.DIRECTORY_DCIM + "/SlideAnimPro",
                Environment.DIRECTORY_MOVIES + "/SlideAnimPro",
                Environment.DIRECTORY_DCIM + "/Camera",
                Environment.DIRECTORY_MOVIES
            )
            var lastErr: Throwable? = null
            for (relDir in candidateDirs) {
                val values = ContentValues().apply {
                    put(MediaStore.Video.Media.DISPLAY_NAME, displayName)
                    put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
                    put(MediaStore.Video.Media.RELATIVE_PATH, relDir)
                    put(MediaStore.Video.Media.IS_PENDING, 1)
                }
                val uri = runCatching { resolver.insert(collection, values) }
                    .onFailure { lastErr = it }
                    .getOrNull()
                if (uri != null) {
                    try {
                        resolver.openOutputStream(uri, "w")?.use { out ->
                            localFile.inputStream().use { input -> input.copyTo(out) }
                            out.flush()
                        } ?: throw IllegalStateException("Could not open Gallery output stream")

                        val doneValues = ContentValues().apply {
                            put(MediaStore.Video.Media.IS_PENDING, 0)
                        }
                        resolver.update(uri, doneValues, null, null)

                        // Trigger MediaScanner on resolved path so OEM Gallery apps show the video immediately
                        runCatching {
                            resolver.query(uri, arrayOf(MediaStore.Video.Media.DATA), null, null, null)?.use { c ->
                                if (c.moveToFirst()) {
                                    val path = c.getString(0)
                                    if (!path.isNullOrBlank()) {
                                        android.media.MediaScannerConnection.scanFile(
                                            context,
                                            arrayOf(path),
                                            arrayOf("video/mp4"),
                                            null
                                        )
                                    }
                                }
                            }
                        }

                        savedUri = uri
                        savedFolder = relDir
                        break
                    } catch (t: Throwable) {
                        lastErr = t
                        runCatching { resolver.delete(uri, null, null) }
                    }
                }
            }
            if (savedUri == null) {
                throw IllegalStateException(
                    "Phone Gallery mein save nahi ho paya: ${lastErr?.message ?: "MediaStore insert failed"}"
                )
            }
        } else {
            val moviesDir = File(context.getExternalFilesDir(Environment.DIRECTORY_MOVIES), "SlideAnimPro").apply { mkdirs() }
            val dest = File(moviesDir, displayName)
            localFile.copyTo(dest, overwrite = true)
            savedFolder = "Movies/SlideAnimPro"
            android.media.MediaScannerConnection.scanFile(
                context,
                arrayOf(dest.absolutePath),
                arrayOf("video/mp4"),
                null
            )
        }
        return SavedExportFile(
            displayName = displayName,
            uri = savedUri,
            localFile = localFile,
            sizeBytes = localFile.length(),
            folderLabel = savedFolder
        )
    }

    suspend fun copyFileToUri(sourceFile: File, targetUri: Uri) = withContext(Dispatchers.IO) {
        require(sourceFile.exists() && sourceFile.length() > 0L) { "Exported file missing" }
        context.contentResolver.openOutputStream(targetUri, "w")?.use { out ->
            sourceFile.inputStream().use { input -> input.copyTo(out) }
            out.flush()
        } ?: throw IllegalStateException("Selected folder writable nahi hai")
    }

    /**
     * Saves Audio (.wav / .m4a) directly into Music/SlideAnimPro via MediaStore.Audio.Media
     * so it is immediately playable in phone Music / Files apps.
     */
    fun saveAudioToMusic(localFile: File, displayName: String, mimeType: String = "audio/wav"): SavedExportFile {
        require(localFile.exists() && localFile.length() > 0L) {
            "Exported audio file is empty or missing"
        }
        var savedUri: Uri? = null
        var savedFolder = "Music/SlideAnimPro"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val resolver = context.contentResolver
            val collection = MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            val candidateDirs = listOf(
                Environment.DIRECTORY_MUSIC + "/SlideAnimPro",
                Environment.DIRECTORY_MUSIC
            )
            var lastErr: Throwable? = null
            for (relDir in candidateDirs) {
                val values = ContentValues().apply {
                    put(MediaStore.Audio.Media.DISPLAY_NAME, displayName)
                    put(MediaStore.Audio.Media.MIME_TYPE, mimeType)
                    put(MediaStore.Audio.Media.RELATIVE_PATH, relDir)
                    put(MediaStore.Audio.Media.IS_MUSIC, 1)
                    put(MediaStore.Audio.Media.IS_PENDING, 1)
                }
                val uri = runCatching { resolver.insert(collection, values) }
                    .onFailure { lastErr = it }
                    .getOrNull()
                if (uri != null) {
                    try {
                        resolver.openOutputStream(uri, "w")?.use { out ->
                            localFile.inputStream().use { it.copyTo(out) }
                            out.flush()
                        } ?: throw IllegalStateException("Could not open Music output stream")
                        val doneValues = ContentValues().apply {
                            put(MediaStore.Audio.Media.IS_PENDING, 0)
                        }
                        resolver.update(uri, doneValues, null, null)
                        savedUri = uri
                        savedFolder = relDir
                        break
                    } catch (t: Throwable) {
                        lastErr = t
                        runCatching { resolver.delete(uri, null, null) }
                    }
                }
            }
            if (savedUri == null) {
                throw IllegalStateException(
                    "Audio Music folder mein save nahi ho paya: ${lastErr?.message ?: "MediaStore insert failed"}"
                )
            }
        } else {
            val musicDir = File(context.getExternalFilesDir(Environment.DIRECTORY_MUSIC), "SlideAnimPro").apply { mkdirs() }
            val dest = File(musicDir, displayName)
            localFile.copyTo(dest, overwrite = true)
            android.media.MediaScannerConnection.scanFile(
                context,
                arrayOf(dest.absolutePath),
                arrayOf(mimeType),
                null
            )
        }
        return SavedExportFile(
            displayName = displayName,
            uri = savedUri,
            localFile = localFile,
            sizeBytes = localFile.length(),
            folderLabel = savedFolder
        )
    }

    fun saveToDownloads(localFile: File, displayName: String, mimeType: String): SavedExportFile {
        var savedUri: Uri? = null
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, displayName)
                put(MediaStore.Downloads.MIME_TYPE, mimeType)
                put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/SlideAnimPro")
                put(MediaStore.Downloads.IS_PENDING, 1)
            }
            val resolver = context.contentResolver
            val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
            if (uri != null) {
                resolver.openOutputStream(uri, "w")?.use { out ->
                    localFile.inputStream().use { it.copyTo(out) }
                    out.flush()
                }
                values.clear()
                values.put(MediaStore.Downloads.IS_PENDING, 0)
                resolver.update(uri, values, null, null)
                savedUri = uri
            }
        }
        return SavedExportFile(
            displayName = displayName,
            uri = savedUri,
            localFile = localFile,
            sizeBytes = localFile.length(),
            folderLabel = "Downloads/SlideAnimPro"
        )
    }

    private fun queryDisplayName(uri: Uri): String? {
        return context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
    }

    private fun compareByNaturalName(): Comparator<Pair<Uri, String>> = Comparator { a, b ->
        val s1 = a.second.lowercase(Locale.US)
        val s2 = b.second.lowercase(Locale.US)
        val regex = Regex("\\d+|\\D+")
        val p1 = regex.findAll(s1).map { it.value }.toList()
        val p2 = regex.findAll(s2).map { it.value }.toList()
        val len = min(p1.size, p2.size)
        for (i in 0 until len) {
            val n1 = p1[i].toLongOrNull()
            val n2 = p2[i].toLongOrNull()
            val cmp = if (n1 != null && n2 != null) n1.compareTo(n2) else p1[i].compareTo(p2[i])
            if (cmp != 0) return@Comparator cmp
        }
        p1.size.compareTo(p2.size)
    }

    private fun encodeSettings(s: StudioSettings): JSONObject = JSONObject().apply {
        put("accentTheme", s.accentTheme.key)
        put("autoVary", s.autoVary)
        put("autoSyncTiming", s.autoSyncTiming)
        put("edgeFeather", s.edgeFeather)
        put("glowIntensity", s.glowIntensity.toDouble())
        put("highContrastRim", s.highContrastRim)
        put("qColor", s.qColor)
        put("optColor", s.optColor)
        put("ansColor", s.ansColor)
        put("expColor", s.expColor)
        put("showBottomTimer", s.showBottomTimer)
        put("voicePolish", s.voicePolish)
        put("countdownEnabled", s.countdownEnabled)
        put("sfxWhoosh", s.sfxWhoosh)
        put("sfxPop", s.sfxPop)
        put("sfxTick", s.sfxTick)
        put("sfxDing", s.sfxDing)
        put("sfxVol", s.sfxVol.toDouble())
        put("bgmVol", s.bgmVol.toDouble())
        put("bgmName", s.bgmName ?: JSONObject.NULL)
        put("bgmPath", s.bgmPath ?: JSONObject.NULL)
        put("renderServerUrl", s.renderServerUrl)
    }

    private fun decodeSettings(obj: JSONObject?): StudioSettings {
        if (obj == null) return StudioSettings()
        val bgmPath = obj.optString("bgmPath").takeIf { it.isNotBlank() && it != "null" && File(it).exists() }
        val bgmName = if (bgmPath != null) obj.optString("bgmName").takeIf { it.isNotBlank() && it != "null" } else null
        return StudioSettings(
            accentTheme = AccentTheme.fromKey(obj.optString("accentTheme", "gold")),
            autoVary = obj.optBoolean("autoVary", true),
            autoSyncTiming = obj.optBoolean("autoSyncTiming", true),
            edgeFeather = obj.optInt("edgeFeather", 18),
            glowIntensity = obj.optDouble("glowIntensity", 1.10).toFloat(),
            highContrastRim = obj.optBoolean("highContrastRim", true),
            qColor = obj.optString("qColor", "#FACC15"),
            optColor = obj.optString("optColor", "#38BDF8"),
            ansColor = obj.optString("ansColor", "#10B981"),
            expColor = obj.optString("expColor", "#F97316"),
            showBottomTimer = obj.optBoolean("showBottomTimer", true),
            voicePolish = obj.optBoolean("voicePolish", true),
            countdownEnabled = obj.optBoolean("countdownEnabled", true),
            sfxWhoosh = obj.optBoolean("sfxWhoosh", true),
            sfxPop = obj.optBoolean("sfxPop", true),
            sfxTick = obj.optBoolean("sfxTick", true),
            sfxDing = obj.optBoolean("sfxDing", true),
            sfxVol = obj.optDouble("sfxVol", 0.65).toFloat(),
            bgmVol = obj.optDouble("bgmVol", 0.12).toFloat(),
            bgmName = bgmName,
            bgmPath = bgmPath,
            renderServerUrl = obj.optString("renderServerUrl", "").trim()
        )
    }

    private fun encodeSlide(s: SlideItem): JSONObject = JSONObject().apply {
        put("id", s.id)
        put("name", s.name)
        put("imagePath", s.imagePath)
        put("type", s.type.code)
        put("style", s.style.key)
        put("transition", s.transition.key)
        put("duration", s.duration.toDouble())
        put("countdownSec", s.countdownSec)
        put("locked", s.locked)
        put("notes", s.notes)
        put("voicePath", s.voicePath ?: JSONObject.NULL)
        put("voiceDuration", s.voiceDuration.toDouble())
        put("voiceSpeed", s.voiceSpeed.toDouble())

        val acArr = JSONArray()
        s.acousticChecks.forEach { c ->
            acArr.put(JSONObject().apply {
                put("key", c.key)
                put("name", c.name)
                put("pass", c.pass)
                put("val", c.valueText)
            })
        }
        put("acousticChecks", acArr)

        s.aiCheck?.let { a ->
            put("aiCheck", JSONObject().apply {
                put("verdict", a.verdict)
                put("score", a.score)
                put("pronunciation", a.pronunciation)
                put("tone", a.tone)
                put("missedWords", JSONArray(a.missedWords))
                put("sudhaarGuide", a.sudhaarGuide)
            })
        }

        val zArr = JSONArray()
        s.zones.forEach { z ->
            zArr.put(JSONObject().apply {
                put("id", z.id)
                put("type", z.type.key)
                put("label", z.label)
                put("x", z.x.toDouble())
                put("y", z.y.toDouble())
                put("w", z.w.toDouble())
                put("h", z.h.toDouble())
                put("order", z.order)
            })
        }
        put("zones", zArr)
    }

    private fun decodeSlide(obj: JSONObject): SlideItem {
        val rawVoicePath = obj.optString("voicePath").takeIf { it.isNotBlank() && it != "null" && File(it).exists() }
        val acList = mutableListOf<AcousticCheck>()
        val acArr = obj.optJSONArray("acousticChecks")
        if (acArr != null) {
            for (i in 0 until acArr.length()) {
                val c = acArr.getJSONObject(i)
                acList.add(
                    AcousticCheck(
                        key = c.optString("key", c.optString("name", "check")),
                        name = c.optString("name", "Check"),
                        pass = c.optBoolean("pass", true),
                        valueText = c.optString("val", "")
                    )
                )
            }
        }
        val aiObj = obj.optJSONObject("aiCheck")
        val aiResult = aiObj?.let { a ->
            val missed = mutableListOf<String>()
            val mArr = a.optJSONArray("missedWords")
            if (mArr != null) {
                for (i in 0 until mArr.length()) missed.add(mArr.optString(i))
            }
            AiCoachResult(
                verdict = a.optString("verdict", "PASS"),
                score = a.optInt("score", 80),
                pronunciation = a.optString("pronunciation", ""),
                tone = a.optString("tone", ""),
                missedWords = missed,
                sudhaarGuide = a.optString("sudhaarGuide", "")
            )
        }
        val zList = mutableListOf<ZoneItem>()
        val zArr = obj.optJSONArray("zones")
        if (zArr != null) {
            for (i in 0 until zArr.length()) {
                val z = zArr.getJSONObject(i)
                zList.add(
                    ZoneItem(
                        id = z.optString("id", "z_$i"),
                        type = ZoneType.fromKey(z.optString("type", "option")),
                        label = z.optString("label", "Zone"),
                        x = z.optDouble("x", 0.1).toFloat().coerceIn(0f, 0.95f),
                        y = z.optDouble("y", 0.1).toFloat().coerceIn(0f, 0.95f),
                        w = z.optDouble("w", 0.3).toFloat().coerceIn(0.04f, 1f),
                        h = z.optDouble("h", 0.12).toFloat().coerceIn(0.04f, 1f),
                        order = z.optInt("order", i)
                    )
                )
            }
        }
        return SlideItem(
            id = obj.optString("id", "s_${System.currentTimeMillis()}"),
            name = obj.optString("name", "Slide"),
            imagePath = obj.optString("imagePath", ""),
            type = SlideType.fromCode(obj.optString("type", "Q")),
            style = AnimationStyle.fromKey(obj.optString("style", "combo")),
            transition = EntranceTransition.fromKey(obj.optString("transition", "fadezoom")),
            duration = obj.optDouble("duration", 12.0).toFloat().coerceIn(4f, 60f),
            countdownSec = obj.optInt("countdownSec", 5),
            locked = obj.optBoolean("locked", false),
            notes = obj.optString("notes", ""),
            voicePath = rawVoicePath,
            voiceDuration = if (rawVoicePath != null) obj.optDouble("voiceDuration", 0.0).toFloat() else 0f,
            voiceSpeed = obj.optDouble("voiceSpeed", 1.06).toFloat().coerceIn(1.0f, 1.15f),
            acousticChecks = if (rawVoicePath != null) acList else emptyList(),
            aiCheck = if (rawVoicePath != null) aiResult else null,
            zones = zList
        )
    }
}
