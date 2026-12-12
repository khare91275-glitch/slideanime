package com.example

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.graphics.Bitmap
import android.graphics.Canvas
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.MediaStore
import androidx.test.core.app.ApplicationProvider
import com.example.audio.AudioDspAndSfx
import com.example.data.AnimationStyle
import com.example.data.EntranceTransition
import com.example.data.ProjectStorage
import com.example.data.QuickPreset
import com.example.data.SlideItem
import com.example.data.SlideType
import com.example.data.StudioSettings
import com.example.engine.SlideFrameRenderer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExportPipelineRobolectricTest {

    @Test
    fun `20 slide deck audio mix and animated frame rendering completes cleanly without error`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val tempDir = File(context.cacheDir, "test_slides_20").apply { mkdirs() }
        val slides = (0 until 20).map { i ->
            val isOdd = (i + 1) % 2 == 1
            val preset = if (isOdd) QuickPreset.LEFT_VERT else QuickPreset.ANS_EXP
            SlideItem(
                id = "pdf_test_${i + 1}",
                name = "Page ${i + 1}",
                imagePath = File(tempDir, "p_${i + 1}.jpg").absolutePath,
                type = if (isOdd) SlideType.Q else SlideType.A,
                style = AnimationStyle.entries[i % AnimationStyle.entries.size],
                transition = EntranceTransition.entries[i % EntranceTransition.entries.size],
                duration = if (isOdd) 12f else 8f,
                countdownSec = if (isOdd) 5 else 0,
                zones = preset.buildZones("z_$i")
            )
        }
        val settings = StudioSettings()

        // 1. Mix full 20-slide master track (200 seconds) without OOM
        val mixed = AudioDspAndSfx.mixMasterTrack(slides, slides.indices.toList(), settings)
        assertEquals(200 * AudioDspAndSfx.SAMPLE_RATE, mixed.size)
        assertTrue("Mixed audio should contain SFX energy", mixed.any { kotlin.math.abs(it) > 0.01f })

        // 2. Render animated Q and A frames via SlideFrameRenderer across timeline
        val renderer = SlideFrameRenderer()
        val slideBmp = Bitmap.createBitmap(1280, 720, Bitmap.Config.ARGB_8888)
        val outBmp = Bitmap.createBitmap(1280, 720, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(outBmp)
        try {
            val qSlide = slides[0]
            val aSlide = slides[1]
            val aParticles = renderer.spawnAnswerSparkles(aSlide, settings)

            listOf(0f, 0.3f, 2.5f, 6.0f, 9.5f, 11.8f).forEach { t ->
                renderer.drawFrame(
                    canvas = canvas,
                    slide = qSlide,
                    slideBitmap = slideBmp,
                    settings = settings,
                    t = t,
                    slideIndex = 0,
                    isPlaying = true,
                    particles = emptyList(),
                    showZoneEditorOverlay = false,
                    selectedZoneId = null
                )
            }
            listOf(0f, 0.5f, 2.0f, 5.0f, 7.8f).forEach { t ->
                renderer.drawFrame(
                    canvas = canvas,
                    slide = aSlide,
                    slideBitmap = slideBmp,
                    settings = settings,
                    t = t,
                    slideIndex = 1,
                    isPlaying = true,
                    particles = aParticles,
                    showZoneEditorOverlay = false,
                    selectedZoneId = null
                )
            }
        } finally {
            renderer.release()
            slideBmp.recycle()
            outBmp.recycle()
        }
    }

    @Test
    fun `saveVideoToGallery and saveAudioToMusic never write Android 11+ read-only MediaStore columns`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val fakeProvider = StrictAndroid11MediaProvider()
        Robolectric.buildContentProvider(StrictAndroid11MediaProvider::class.java)
            .create(MediaStore.AUTHORITY)
            .also {
                StrictAndroid11MediaProvider.backingDir = File(context.cacheDir, "fake_mediastore").apply { mkdirs() }
                StrictAndroid11MediaProvider.lastInsertedValues = null
                StrictAndroid11MediaProvider.lastUpdatedValues = null
            }

        val storage = ProjectStorage(context)
        val sampleMp4 = File(storage.exportsDir, "test_slide.mp4").apply {
            writeBytes(ByteArray(4096) { 0x42 })
        }

        val savedVideo = storage.saveVideoToGallery(
            localFile = sampleMp4,
            displayName = "Slide_01_Test.mp4",
            durationMs = 12_000L,
            width = 1280,
            height = 720
        )

        assertNotNull("Video URI must be returned", savedVideo.uri)
        assertEquals(4096L, savedVideo.sizeBytes)
        val inserted = StrictAndroid11MediaProvider.lastInsertedValues
        val updated = StrictAndroid11MediaProvider.lastUpdatedValues
        assertNotNull(inserted)
        assertNotNull(updated)
        assertFalse("Must NOT write read-only SIZE on insert", inserted!!.containsKey(MediaStore.MediaColumns.SIZE))
        assertFalse("Must NOT write read-only SIZE on update", updated!!.containsKey(MediaStore.MediaColumns.SIZE))
        assertEquals(0, updated.getAsInteger(MediaStore.MediaColumns.IS_PENDING))

        val sampleWav = File(storage.exportsDir, "test_slide.wav").apply {
            writeBytes(ByteArray(2048) { 0x11 })
        }
        val savedAudio = storage.saveAudioToMusic(sampleWav, "Slide_01_Test.wav", "audio/wav")
        assertNotNull("Audio URI must be returned", savedAudio.uri)
        assertEquals(0, StrictAndroid11MediaProvider.lastUpdatedValues!!.getAsInteger(MediaStore.MediaColumns.IS_PENDING))
        assertFalse(StrictAndroid11MediaProvider.lastUpdatedValues!!.containsKey(MediaStore.MediaColumns.SIZE))
    }

    @Test
    fun `ServerVideoExporter uploads project, polls FFmpeg server, downloads MP4, and saves to Gallery`() = kotlinx.coroutines.test.runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        Robolectric.buildContentProvider(StrictAndroid11MediaProvider::class.java)
            .create(MediaStore.AUTHORITY)
            .also {
                StrictAndroid11MediaProvider.backingDir = File(context.cacheDir, "fake_mediastore_server").apply { mkdirs() }
                StrictAndroid11MediaProvider.lastInsertedValues = null
                StrictAndroid11MediaProvider.lastUpdatedValues = null
            }

        // Valid minimal MP4 header with 'ftyp' box
        val validMp4Bytes = ByteArray(2048) { 0x00 }.apply {
            this[3] = 0x18
            this[4] = 'f'.code.toByte()
            this[5] = 't'.code.toByte()
            this[6] = 'y'.code.toByte()
            this[7] = 'p'.code.toByte()
            this[8] = 'i'.code.toByte()
            this[9] = 's'.code.toByte()
            this[10] = 'o'.code.toByte()
            this[11] = 'm'.code.toByte()
        }

        var receivedUploadBodySize = 0
        var statusPollCount = 0
        val server = com.sun.net.httpserver.HttpServer.create(java.net.InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/health") { exchange ->
            val resp = """{"ok":true,"ffmpegAvailable":true,"ffmpegVersion":"ffmpeg version 6.1"}""".toByteArray()
            exchange.responseHeaders.add("Content-Type", "application/json")
            exchange.sendResponseHeaders(200, resp.size.toLong())
            exchange.responseBody.use { it.write(resp) }
        }
        server.createContext("/api/render") { exchange ->
            val path = exchange.requestURI.path
            when {
                exchange.requestMethod == "POST" && path == "/api/render" -> {
                    receivedUploadBodySize = exchange.requestBody.readBytes().size
                    val resp = """{"jobId":"11111111-2222-3333-4444-555555555555","status":"queued"}""".toByteArray()
                    exchange.responseHeaders.add("Content-Type", "application/json")
                    exchange.sendResponseHeaders(202, resp.size.toLong())
                    exchange.responseBody.use { it.write(resp) }
                }
                path.endsWith("/status") -> {
                    statusPollCount++
                    val resp = """{"jobId":"11111111-2222-3333-4444-555555555555","status":"completed","progress":100,"phase":"Render complete!"}""".toByteArray()
                    exchange.responseHeaders.add("Content-Type", "application/json")
                    exchange.sendResponseHeaders(200, resp.size.toLong())
                    exchange.responseBody.use { it.write(resp) }
                }
                path.endsWith("/download") -> {
                    exchange.responseHeaders.add("Content-Type", "video/mp4")
                    exchange.sendResponseHeaders(200, validMp4Bytes.size.toLong())
                    exchange.responseBody.use { it.write(validMp4Bytes) }
                }
                else -> {
                    exchange.sendResponseHeaders(404, -1)
                    exchange.close()
                }
            }
        }
        server.start()
        try {
            val baseUrl = "http://127.0.0.1:${server.address.port}"
            val storage = ProjectStorage(context)
            val exporter = com.example.export.ServerVideoExporter(storage)

            // 1. Health check succeeds
            val health = exporter.checkServerHealth(baseUrl)
            assertTrue("Health check should pass", health.connected)
            assertTrue(health.message.contains("ffmpeg"))

            // 2. Non-HTTPS remote URL must be rejected
            val badHealth = exporter.checkServerHealth("http://example.com")
            assertFalse("Non-HTTPS remote URL must be blocked", badHealth.connected)

            // 3. Full export: upload -> poll -> download MP4 -> save to Phone Gallery
            val slideImg = File(context.cacheDir, "slide_upload_test.jpg").apply {
                writeBytes(ByteArray(512) { 0x55 })
            }
            val slide = SlideItem(
                id = "s_server_1",
                name = "Quiz Slide 1",
                imagePath = slideImg.absolutePath,
                type = SlideType.Q,
                style = AnimationStyle.COMBO,
                transition = EntranceTransition.FADEZOOM,
                duration = 5f,
                countdownSec = 3,
                zones = QuickPreset.LEFT_VERT.buildZones("srv")
            )
            val settings = StudioSettings(renderServerUrl = baseUrl)
            val reportedPhases = mutableListOf<String>()

            val saved = exporter.exportHdVideoViaServer(
                slides = listOf(slide),
                indices = listOf(0),
                settings = settings
            ) { prog ->
                reportedPhases.add(prog.phaseLabel)
            }

            assertTrue("Multipart upload must contain project + audio + image", receivedUploadBodySize > 40_000)
            assertTrue("Status endpoint must be polled", statusPollCount >= 1)
            assertNotNull("Saved Gallery URI must be non-null", saved.uri)
            assertEquals(validMp4Bytes.size.toLong(), saved.sizeBytes)
            assertTrue("Should report upload/download/gallery phases", reportedPhases.size >= 3)
            assertEquals(0, StrictAndroid11MediaProvider.lastUpdatedValues!!.getAsInteger(MediaStore.MediaColumns.IS_PENDING))
        } finally {
            server.stop(0)
        }
    }

    /**
     * Simulates Android 11+ (API 30-36) MediaProvider strict validation:
     * throws IllegalArgumentException if an app attempts to mutate read-only _size / date_added / width / height / duration.
     */
    class StrictAndroid11MediaProvider : ContentProvider() {
        companion object {
            lateinit var backingDir: File
            var lastInsertedValues: ContentValues? = null
            var lastUpdatedValues: ContentValues? = null
            private var counter = 0
        }

        private val forbiddenCols = setOf(
            MediaStore.MediaColumns.SIZE,
            MediaStore.MediaColumns.DATE_ADDED,
            MediaStore.MediaColumns.DATE_MODIFIED,
            MediaStore.MediaColumns.WIDTH,
            MediaStore.MediaColumns.HEIGHT,
            MediaStore.MediaColumns.DURATION
        )

        override fun onCreate(): Boolean = true

        override fun insert(uri: Uri, values: ContentValues?): Uri {
            if (values != null) {
                for (col in forbiddenCols) {
                    if (values.containsKey(col)) {
                        throw IllegalArgumentException("Mutation of $col is not allowed")
                    }
                }
            }
            lastInsertedValues = values?.let { ContentValues(it) }
            val id = ++counter
            val file = File(backingDir, "item_$id.bin").apply { createNewFile() }
            return Uri.withAppendedPath(uri, id.toString()).also {
                file.writeBytes(ByteArray(0))
            }
        }

        override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int {
            if (values != null) {
                for (col in forbiddenCols) {
                    if (values.containsKey(col)) {
                        throw IllegalArgumentException("Mutation of $col is not allowed")
                    }
                }
            }
            lastUpdatedValues = values?.let { ContentValues(it) }
            return 1
        }

        override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
            val id = uri.lastPathSegment ?: "0"
            val file = File(backingDir, "item_$id.bin").apply {
                parentFile?.mkdirs()
                if (!exists()) createNewFile()
            }
            return ParcelFileDescriptor.open(
                file,
                ParcelFileDescriptor.MODE_READ_WRITE or ParcelFileDescriptor.MODE_CREATE or ParcelFileDescriptor.MODE_TRUNCATE
            )
        }

        override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 1
        override fun query(uri: Uri, p: Array<out String>?, s: String?, sa: Array<out String>?, so: String?): Cursor? = null
        override fun getType(uri: Uri): String = "video/mp4"
    }
}
