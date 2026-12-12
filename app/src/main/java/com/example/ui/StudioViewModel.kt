package com.example.ui

import android.app.Application
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.ai.StudioAiRepository
import com.example.audio.AudioDspAndSfx
import com.example.audio.VoiceRecorderAndPlayer
import com.example.data.AccentTheme
import com.example.data.AnimationStyle
import com.example.data.ColorPalettePreset
import com.example.data.EntranceTransition
import com.example.data.ExportRangeMode
import com.example.data.PlaybackMode
import com.example.data.ProjectStorage
import com.example.data.QuickPreset
import com.example.data.SavedExportFile
import com.example.data.SlideItem
import com.example.data.SlideType
import com.example.data.SparkleParticle
import com.example.data.StudioSettings
import com.example.data.StudioTab
import com.example.data.ZoneItem
import com.example.data.ZoneType
import com.example.data.calculateSlideTiming
import com.example.engine.SlideFrameRenderer
import com.example.export.ExportProgress
import com.example.export.ServerHealthStatus
import com.example.export.ServerVideoExporter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import android.util.LruCache
import java.io.File

enum class ToastTone { INFO, SUCCESS, WARNING, ERROR }

data class StudioToast(
    val id: Long = System.currentTimeMillis(),
    val message: String,
    val tone: ToastTone = ToastTone.INFO
)

data class StudioUiState(
    val isLoading: Boolean = true,
    val slides: List<SlideItem> = emptyList(),
    val activeIdx: Int = 0,
    val activeTab: StudioTab = StudioTab.SLIDES,
    val settings: StudioSettings = StudioSettings(),
    val playbackMode: PlaybackMode = PlaybackMode.IDLE,
    val elapsedSec: Float = 0f,
    val particles: List<SparkleParticle> = emptyList(),
    val editZonesMode: Boolean = false,
    val selectedZoneId: String? = null,
    val countdownNumber: Int? = null,
    val recElapsedSec: Float = 0f,
    val micLevel: Float = 0f,
    val pdfImportProgress: Pair<Int, Int>? = null,
    val aiDetectBusy: Boolean = false,
    val aiDetectStatus: String? = null,
    val aiCoachBusy: Boolean = false,
    val exportRangeMode: ExportRangeMode = ExportRangeMode.ALL,
    val customRangeStart: Int = 1,
    val customRangeEnd: Int = 2,
    val exportProgress: ExportProgress? = null,
    val wavExportBusy: Boolean = false,
    val lastExportedVideo: SavedExportFile? = null,
    val lastExportedWav: SavedExportFile? = null,
    val exportSuccessDialogFile: SavedExportFile? = null,
    val lastExportError: String? = null,
    val serverHealth: ServerHealthStatus? = null,
    val serverHealthChecking: Boolean = false,
    val showResetConfirm: Boolean = false,
    val toast: StudioToast? = null
) {
    val activeSlide: SlideItem? get() = slides.getOrNull(activeIdx)
    val lockedCount: Int get() = slides.count { it.locked }
    val keepScreenOn: Boolean
        get() = playbackMode == PlaybackMode.REC_VOICE ||
            playbackMode == PlaybackMode.EXPORT ||
            countdownNumber != null ||
            exportProgress != null ||
            wavExportBusy
}

class StudioViewModel(application: Application) : AndroidViewModel(application) {

    private val storage = ProjectStorage(application)
    private val audioEngine = VoiceRecorderAndPlayer(application)
    private val aiRepo = StudioAiRepository()
    private val exporter = ServerVideoExporter(storage)
    val frameRenderer = SlideFrameRenderer()

    // Bounded LRU caches: prevents OOM on 20-50 page PDFs (~2.3 MB thumbs vs 74+ MB unbounded full bitmaps)
    private val fullBitmapCache = object : LruCache<String, Bitmap>(16 * 1024) {
        override fun sizeOf(key: String, value: Bitmap): Int = (value.byteCount / 1024).coerceAtLeast(1)
    }
    private val thumbBitmapCache = object : LruCache<String, Bitmap>(6 * 1024) {
        override fun sizeOf(key: String, value: Bitmap): Int = (value.byteCount / 1024).coerceAtLeast(1)
    }

    private val _uiState = MutableStateFlow(StudioUiState())
    val uiState: StateFlow<StudioUiState> = _uiState.asStateFlow()

    private var playbackJob: Job? = null
    private var countdownJob: Job? = null
    private var exportJob: Job? = null
    private var saveJob: Job? = null

    init {
        viewModelScope.launch {
            val loaded = storage.loadProject()
            preloadThumbnails(loaded.slides)
            _uiState.update {
                it.copy(
                    isLoading = false,
                    slides = loaded.slides,
                    activeIdx = 0,
                    settings = loaded.settings,
                    customRangeStart = 1,
                    customRangeEnd = loaded.slides.size.coerceAtLeast(1)
                )
            }
        }
    }

    fun getBitmapForSlide(path: String): Bitmap? {
        if (path.isBlank()) return null
        val cached = fullBitmapCache.get(path)
        if (cached != null && !cached.isRecycled) return cached
        val file = File(path)
        if (!file.exists()) return null
        val bmp = runCatching { BitmapFactory.decodeFile(path) }.getOrNull() ?: return null
        fullBitmapCache.put(path, bmp)
        return bmp
    }

    fun getThumbnailForSlide(path: String): Bitmap? {
        if (path.isBlank()) return null
        val cached = thumbBitmapCache.get(path)
        if (cached != null && !cached.isRecycled) return cached
        val file = File(path)
        if (!file.exists()) return null
        val opts = BitmapFactory.Options().apply {
            inSampleSize = 4 // 1280x720 -> 320x180 (~115 KB in RGB_565)
            inPreferredConfig = Bitmap.Config.RGB_565
        }
        val bmp = runCatching { BitmapFactory.decodeFile(path, opts) }.getOrNull() ?: return null
        thumbBitmapCache.put(path, bmp)
        return bmp
    }

    private suspend fun preloadThumbnails(slides: List<SlideItem>) = withContext(Dispatchers.IO) {
        slides.firstOrNull()?.let { first -> getBitmapForSlide(first.imagePath) }
        slides.forEach { s ->
            if (s.imagePath.isNotBlank() && thumbBitmapCache.get(s.imagePath) == null) {
                getThumbnailForSlide(s.imagePath)
            }
        }
    }

    private fun clearImageCachesForExport() {
        fullBitmapCache.evictAll()
    }

    private fun scheduleSave() {
        saveJob?.cancel()
        saveJob = viewModelScope.launch {
            delay(200)
            val st = _uiState.value
            storage.saveProject(st.slides, st.settings)
        }
    }

    fun showToast(message: String, tone: ToastTone = ToastTone.INFO) {
        _uiState.update { it.copy(toast = StudioToast(System.nanoTime(), message, tone)) }
    }

    fun clearToast() {
        _uiState.update { it.copy(toast = null) }
    }

    fun selectTab(tab: StudioTab) {
        _uiState.update { it.copy(activeTab = tab) }
    }

    fun selectSlide(index: Int) {
        val slides = _uiState.value.slides
        if (index !in slides.indices) return
        stopAllPlaybackAndRecording()
        _uiState.update {
            it.copy(
                activeIdx = index,
                selectedZoneId = null,
                elapsedSec = 0f,
                particles = emptyList()
            )
        }
    }

    fun moveSlide(index: Int, dir: Int) {
        val slides = _uiState.value.slides.toMutableList()
        val target = index + dir
        if (index !in slides.indices || target !in slides.indices) return
        val tmp = slides[index]
        slides[index] = slides[target]
        slides[target] = tmp
        val newActive = when (_uiState.value.activeIdx) {
            index -> target
            target -> index
            else -> _uiState.value.activeIdx
        }
        _uiState.update { it.copy(slides = slides, activeIdx = newActive) }
        scheduleSave()
    }

    fun deleteSlide(index: Int) {
        val slides = _uiState.value.slides.toMutableList()
        if (slides.size <= 1) {
            showToast("Kam se kam 1 slide zaroori hai.", ToastTone.WARNING)
            return
        }
        if (index !in slides.indices) return
        stopAllPlaybackAndRecording()
        slides.removeAt(index)
        val newIdx = _uiState.value.activeIdx.coerceIn(0, slides.lastIndex)
        _uiState.update {
            it.copy(
                slides = slides,
                activeIdx = newIdx,
                selectedZoneId = null,
                elapsedSec = 0f,
                customRangeEnd = it.customRangeEnd.coerceAtMost(slides.size)
            )
        }
        scheduleSave()
    }

    fun loadDemoSlides() {
        stopAllPlaybackAndRecording()
        viewModelScope.launch {
            val demos = storage.resetToDemoSlides()
            fullBitmapCache.evictAll()
            thumbBitmapCache.evictAll()
            preloadThumbnails(demos)
            _uiState.update {
                it.copy(
                    slides = demos,
                    activeIdx = 0,
                    selectedZoneId = null,
                    editZonesMode = false,
                    elapsedSec = 0f,
                    customRangeStart = 1,
                    customRangeEnd = demos.size,
                    showResetConfirm = false
                )
            }
            storage.saveProject(demos, _uiState.value.settings)
            showToast("2 Demo Slides load ho gayi! Play Preview ya Record Voice try karo.", ToastTone.SUCCESS)
        }
    }

    fun requestResetProject(show: Boolean) {
        _uiState.update { it.copy(showResetConfirm = show) }
    }

    fun importPdf(uri: Uri) {
        stopAllPlaybackAndRecording()
        viewModelScope.launch {
            try {
                val imported = storage.importPdf(uri) { page, total ->
                    _uiState.update { it.copy(pdfImportProgress = page to total) }
                }
                fullBitmapCache.evictAll()
                thumbBitmapCache.evictAll()
                preloadThumbnails(imported)
                _uiState.update {
                    it.copy(
                        slides = imported,
                        activeIdx = 0,
                        selectedZoneId = null,
                        editZonesMode = false,
                        elapsedSec = 0f,
                        pdfImportProgress = null,
                        customRangeStart = 1,
                        customRangeEnd = imported.size
                    )
                }
                storage.saveProject(imported, _uiState.value.settings)
                showToast("${imported.size} PDF slides Smart Zones ke saath ready hain!", ToastTone.SUCCESS)
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                _uiState.update { it.copy(pdfImportProgress = null) }
                showToast("PDF import error: ${t.message ?: t.javaClass.simpleName}", ToastTone.ERROR)
            }
        }
    }

    fun importImages(uris: List<Uri>) {
        if (uris.isEmpty()) return
        stopAllPlaybackAndRecording()
        viewModelScope.launch {
            try {
                val curSlides = _uiState.value.slides
                val isOnlyDemo = curSlides.size == 2 && curSlides.firstOrNull()?.id == "demo_1"
                val added = storage.importImages(uris, if (isOnlyDemo) 0 else curSlides.size)
                if (added.isEmpty()) {
                    showToast("Selected images load nahi ho payi.", ToastTone.WARNING)
                    return@launch
                }
                preloadThumbnails(added)
                val updated = if (isOnlyDemo) added else curSlides + added
                val nextActive = if (isOnlyDemo) 0 else curSlides.size
                _uiState.update {
                    it.copy(
                        slides = updated,
                        activeIdx = nextActive,
                        selectedZoneId = null,
                        elapsedSec = 0f,
                        customRangeEnd = updated.size
                    )
                }
                storage.saveProject(updated, _uiState.value.settings)
                showToast("${added.size} slides load ho gayi!", ToastTone.SUCCESS)
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                showToast("Image import error: ${t.message ?: t.javaClass.simpleName}", ToastTone.ERROR)
            }
        }
    }

    fun exportFullBackup() {
        viewModelScope.launch {
            try {
                showToast("Packing Full Backup (with voices)...", ToastTone.INFO)
                val saved = storage.exportFullBackup(_uiState.value.slides, _uiState.value.settings)
                showToast("Backup saved: Downloads/SlideAnimPro/${saved.displayName}", ToastTone.SUCCESS)
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                showToast("Backup error: ${t.message ?: t.javaClass.simpleName}", ToastTone.ERROR)
            }
        }
    }

    fun importFullBackup(uri: Uri) {
        stopAllPlaybackAndRecording()
        viewModelScope.launch {
            try {
                val loaded = storage.importFullBackup(uri)
                fullBitmapCache.evictAll()
                thumbBitmapCache.evictAll()
                preloadThumbnails(loaded.slides)
                _uiState.update {
                    it.copy(
                        slides = loaded.slides,
                        settings = loaded.settings,
                        activeIdx = 0,
                        selectedZoneId = null,
                        elapsedSec = 0f,
                        customRangeStart = 1,
                        customRangeEnd = loaded.slides.size
                    )
                }
                showToast("Full Backup restore ho gaya (${loaded.slides.size} slides)!", ToastTone.SUCCESS)
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                showToast("Invalid backup file: ${t.message ?: t.javaClass.simpleName}", ToastTone.ERROR)
            }
        }
    }

    // ==================== ZONE EDITOR ====================

    fun toggleEditZones(force: Boolean? = null) {
        if (_uiState.value.playbackMode != PlaybackMode.IDLE) {
            stopAllPlaybackAndRecording()
        }
        val next = force ?: !_uiState.value.editZonesMode
        _uiState.update {
            it.copy(
                editZonesMode = next,
                selectedZoneId = if (next) it.selectedZoneId else null
            )
        }
    }

    fun selectZone(zoneId: String?) {
        _uiState.update { it.copy(selectedZoneId = zoneId) }
    }

    fun updateZoneBounds(zoneId: String, x: Float, y: Float, w: Float, h: Float) {
        updateActiveSlide(recalcTiming = false) { s ->
            s.copy(
                zones = s.zones.map { z ->
                    if (z.id == zoneId) z.copy(x = x, y = y, w = w, h = h) else z
                }
            )
        }
    }

    fun commitZoneChange() {
        scheduleSave()
    }

    fun addZone(type: ZoneType) {
        val cur = _uiState.value.activeSlide ?: return
        val count = cur.zones.count { it.type == type }
        val letters = listOf("A", "B", "C", "D", "E", "F")
        val label = if (type == ZoneType.OPTION) "Option ${letters.getOrElse(count) { (count + 1).toString() }}" else type.label
        val newZone = ZoneItem(
            id = "z_${System.currentTimeMillis()}",
            type = type,
            label = label,
            x = (0.20f + (count % 3) * 0.05f).coerceAtMost(0.65f),
            y = (0.22f + (count % 3) * 0.05f).coerceAtMost(0.75f),
            w = when (type) {
                ZoneType.QUESTION -> 0.80f
                ZoneType.IMAGE -> 0.38f
                else -> 0.32f
            },
            h = if (type == ZoneType.IMAGE) 0.55f else 0.13f,
            order = cur.zones.size + 1
        )
        updateActiveSlide(recalcTiming = true) { it.copy(zones = it.zones + newZone) }
        _uiState.update { it.copy(selectedZoneId = newZone.id) }
    }

    fun deleteSelectedZone() {
        val selId = _uiState.value.selectedZoneId
        if (selId == null) {
            showToast("Pehle canvas par kisi zone ko tap karke select karo.", ToastTone.WARNING)
            return
        }
        updateActiveSlide(recalcTiming = true) { s ->
            s.copy(zones = s.zones.filterNot { it.id == selId })
        }
        _uiState.update { it.copy(selectedZoneId = null) }
    }

    fun copyZonesToNextSlide() {
        val st = _uiState.value
        if (st.activeIdx >= st.slides.lastIndex) {
            showToast("Iske aage koi slide nahi hai.", ToastTone.WARNING)
            return
        }
        val ts = System.currentTimeMillis()
        val copied = st.slides[st.activeIdx].zones.mapIndexed { i, z -> z.copy(id = "cp_${ts}_$i") }
        val updated = st.slides.toMutableList()
        updated[st.activeIdx + 1] = updated[st.activeIdx + 1].copy(zones = copied)
        _uiState.update { it.copy(slides = updated) }
        scheduleSave()
        showToast("Zones Slide ${st.activeIdx + 2} mein copy ho gaye!", ToastTone.SUCCESS)
    }

    fun clearCurrentSlideZones() {
        updateActiveSlide(recalcTiming = true) { it.copy(zones = emptyList()) }
        _uiState.update { it.copy(selectedZoneId = null) }
        showToast("Pure Full-Slide Cinematic mode active!", ToastTone.INFO)
    }

    fun applyQuickPreset(preset: QuickPreset) {
        updateActiveSlide(recalcTiming = true) { it.copy(zones = preset.buildZones()) }
        _uiState.update { it.copy(selectedZoneId = null) }
        showToast("Preset '${preset.title}' apply ho gaya!", ToastTone.SUCCESS)
    }

    // ==================== SLIDE & GLOBAL SETTINGS ====================

    fun setActiveSlideType(type: SlideType) {
        updateActiveSlide(recalcTiming = true) {
            it.copy(type = type, countdownSec = if (type == SlideType.Q) 5 else 0)
        }
    }

    fun setActiveSlideStyle(style: AnimationStyle) {
        updateActiveSlide(recalcTiming = false) { it.copy(style = style) }
    }

    fun setActiveSlideTransition(transition: EntranceTransition) {
        updateActiveSlide(recalcTiming = false) { it.copy(transition = transition) }
    }

    fun setActiveSlideDuration(duration: Float) {
        updateActiveSlide(recalcTiming = false) { it.copy(duration = duration.coerceIn(4f, 60f)) }
    }

    fun setActiveSlideCountdown(sec: Int) {
        updateActiveSlide(recalcTiming = true) { it.copy(countdownSec = sec) }
    }

    fun setActiveNotes(notes: String) {
        updateActiveSlide(recalcTiming = false) { it.copy(notes = notes) }
    }

    fun setActiveVoiceSpeed(speed: Float) {
        updateActiveSlide(recalcTiming = true) { it.copy(voiceSpeed = speed.coerceIn(1.0f, 1.15f)) }
    }

    fun updateSettings(transform: (StudioSettings) -> StudioSettings) {
        val next = transform(_uiState.value.settings)
        _uiState.update { it.copy(settings = next) }
        if (next.autoSyncTiming) {
            recalcActiveSlideTiming()
        }
        scheduleSave()
    }

    fun applyColorPalette(preset: ColorPalettePreset) {
        updateSettings {
            it.copy(
                qColor = preset.qColor,
                optColor = preset.optColor,
                ansColor = preset.ansColor,
                expColor = preset.expColor,
                highContrastRim = if (preset == ColorPalettePreset.LIGHT) true else it.highContrastRim
            )
        }
        showToast("Color Palette '${preset.label}' apply ho gaya!", ToastTone.SUCCESS)
    }

    fun importBgm(uri: Uri) {
        viewModelScope.launch {
            try {
                val (name, path) = storage.copyBgmToInternal(uri)
                updateSettings { it.copy(bgmName = name, bgmPath = path) }
                showToast("BGM '$name' load ho gaya! (Auto-duck enabled)", ToastTone.SUCCESS)
            } catch (e: Exception) {
                showToast("BGM load error: ${e.message}", ToastTone.ERROR)
            }
        }
    }

    fun clearBgm() {
        audioEngine.stopBgm()
        updateSettings { it.copy(bgmName = null, bgmPath = null) }
        showToast("BGM hata diya gaya.", ToastTone.INFO)
    }

    fun testSfx(kind: String) {
        val vol = _uiState.value.settings.sfxVol
        val samples = when (kind) {
            "whoosh" -> AudioDspAndSfx.generateWhoosh(vol)
            "pop" -> AudioDspAndSfx.generateOptionPop(vol)
            "tick" -> AudioDspAndSfx.generateTick(false, vol)
            else -> AudioDspAndSfx.generateDing(vol)
        }
        audioEngine.playSfxAsync(viewModelScope, samples)
    }

    // ==================== LOCK & RESUME ====================

    fun lockAndNextSlide() {
        val st = _uiState.value
        val cur = st.activeSlide ?: return
        val newLocked = !cur.locked
        val updated = st.slides.toMutableList()
        updated[st.activeIdx] = cur.copy(locked = newLocked)
        var nextIdx = st.activeIdx
        if (newLocked) {
            showToast("Slide ${st.activeIdx + 1} Locked (Pakka)!", ToastTone.SUCCESS)
            val found = updated.withIndex().firstOrNull { it.index > st.activeIdx && !it.value.locked }?.index
            if (found != null) nextIdx = found
        } else {
            showToast("Slide ${st.activeIdx + 1} Unlocked.", ToastTone.INFO)
        }
        _uiState.update {
            it.copy(slides = updated, activeIdx = nextIdx, selectedZoneId = null, elapsedSec = 0f)
        }
        scheduleSave()
    }

    fun resumeNextUnlocked() {
        val nextIdx = _uiState.value.slides.indexOfFirst { !it.locked }
        if (nextIdx < 0) {
            showToast("Saari slides Locked hain! Ab Export karo.", ToastTone.SUCCESS)
            return
        }
        selectSlide(nextIdx)
        showToast("Resumed at Slide ${nextIdx + 1} (${_uiState.value.slides[nextIdx].name})", ToastTone.INFO)
    }

    // ==================== PLAYBACK & SCRUBBER ====================

    fun scrubTimeline(sec: Float) {
        if (_uiState.value.playbackMode != PlaybackMode.IDLE) {
            stopAllPlaybackAndRecording()
        }
        val dur = _uiState.value.activeSlide?.duration ?: 12f
        _uiState.update { it.copy(elapsedSec = sec.coerceIn(0f, dur)) }
    }

    fun togglePlayCurrentSlide() {
        if (_uiState.value.playbackMode == PlaybackMode.PLAY_SLIDE) {
            stopAllPlaybackAndRecording()
            return
        }
        val slide = _uiState.value.activeSlide ?: return
        stopAllPlaybackAndRecording()
        val settings = _uiState.value.settings
        val initialParticles = if (slide.type == SlideType.A) {
            frameRenderer.spawnAnswerSparkles(slide, settings)
        } else emptyList()

        _uiState.update {
            it.copy(
                editZonesMode = false,
                selectedZoneId = null,
                playbackMode = PlaybackMode.PLAY_SLIDE,
                elapsedSec = 0f,
                particles = initialParticles
            )
        }

        // Start BGM & Entrance SFX & Pitch-Safe Voice
        settings.bgmPath?.let { audioEngine.startBgm(File(it), settings.bgmVol) }
        if (settings.sfxWhoosh) {
            audioEngine.playSfxAsync(viewModelScope, AudioDspAndSfx.generateWhoosh(settings.sfxVol))
        }
        if (slide.type == SlideType.A && settings.sfxDing) {
            viewModelScope.launch {
                delay(200)
                if (_uiState.value.playbackMode == PlaybackMode.PLAY_SLIDE) {
                    audioEngine.playSfxAsync(viewModelScope, AudioDspAndSfx.generateDing(settings.sfxVol))
                }
            }
        }
        slide.voicePath?.let { vp ->
            val vf = File(vp)
            if (vf.exists()) {
                audioEngine.playVoicePitchSafe(
                    scope = viewModelScope,
                    voiceFile = vf,
                    speed = slide.voiceSpeed,
                    polish = settings.voicePolish,
                    bgmBaseVol = settings.bgmVol
                )
            }
        }

        playbackJob = viewModelScope.launch {
            val tm = calculateSlideTiming(slide)
            var lastPopIdx = -1
            var lastTickSec = -1
            var lastTimeMs = System.currentTimeMillis()
            val dur = slide.duration.coerceAtLeast(1f)

            while (isActive && _uiState.value.playbackMode == PlaybackMode.PLAY_SLIDE) {
                delay(33L) // ~30 fps
                val now = System.currentTimeMillis()
                val dt = ((now - lastTimeMs) / 1000f).coerceIn(0.001f, 0.1f)
                lastTimeMs = now
                val nextElapsed = _uiState.value.elapsedSec + dt

                // Trigger Option Pops & Countdown Ticks
                if (slide.type == SlideType.Q) {
                    if (settings.sfxPop) {
                        tm.opts.forEachIndexed { i, _ ->
                            if (nextElapsed >= tm.optStart + i * tm.optStep && lastPopIdx < i) {
                                lastPopIdx = i
                                audioEngine.playSfxAsync(viewModelScope, AudioDspAndSfx.generateOptionPop(settings.sfxVol))
                            }
                        }
                    }
                    if (settings.sfxTick && tm.cd > 0 && nextElapsed >= tm.timerStart && nextElapsed < tm.timerStart + tm.cd) {
                        val secLeft = kotlin.math.ceil((tm.cd - (nextElapsed - tm.timerStart)).toDouble()).toInt()
                        if (secLeft in 1..tm.cd && secLeft != lastTickSec) {
                            lastTickSec = secLeft
                            audioEngine.playSfxAsync(viewModelScope, AudioDspAndSfx.generateTick(secLeft <= 2, settings.sfxVol))
                        }
                    }
                }

                val nextParticles = _uiState.value.particles.mapNotNull { p ->
                    val life = p.life - dt * 0.75f
                    if (life <= 0f) null
                    else p.copy(x = p.x + p.vx * dt, y = p.y + p.vy * dt, vy = p.vy + 300f * dt, life = life)
                }

                if (nextElapsed >= dur) {
                    stopAllPlaybackAndRecording()
                    break
                } else {
                    _uiState.update { it.copy(elapsedSec = nextElapsed, particles = nextParticles) }
                }
            }
        }
    }

    // ==================== UNLIMITED VOICE STUDIO ====================

    fun toggleRecordVoiceWithPermissionGranted() {
        val st = _uiState.value
        if (st.playbackMode == PlaybackMode.REC_VOICE) {
            audioEngine.stopRecording()
            return
        }
        if (st.countdownNumber != null) {
            stopAllPlaybackAndRecording()
            return
        }
        val slide = st.activeSlide ?: return
        stopAllPlaybackAndRecording()

        if (st.settings.countdownEnabled) {
            countdownJob = viewModelScope.launch {
                for (n in 3 downTo 1) {
                    _uiState.update { it.copy(countdownNumber = n) }
                    delay(850)
                }
                _uiState.update { it.copy(countdownNumber = null) }
                beginActualRecording(slide)
            }
        } else {
            beginActualRecording(slide)
        }
    }

    private fun beginActualRecording(slide: SlideItem) {
        val outFile = storage.voiceFileForSlide(slide.id)
        _uiState.update {
            it.copy(
                editZonesMode = false,
                selectedZoneId = null,
                playbackMode = PlaybackMode.REC_VOICE,
                recElapsedSec = 0f,
                micLevel = 0f
            )
        }
        audioEngine.startRecording(
            scope = viewModelScope,
            outputFile = outFile,
            onLevel = { lvl -> _uiState.update { it.copy(micLevel = lvl) } },
            onElapsed = { sec -> _uiState.update { it.copy(recElapsedSec = sec) } },
            onFinished = { result ->
                _uiState.update {
                    it.copy(playbackMode = PlaybackMode.IDLE, micLevel = 0f, recElapsedSec = 0f)
                }
                if (result == null) {
                    showToast("Voice record nahi ho payi — mic check karo.", ToastTone.ERROR)
                } else {
                    updateActiveSlide(recalcTiming = true) {
                        it.copy(
                            voicePath = result.file.absolutePath,
                            voiceDuration = result.durationSec,
                            acousticChecks = result.acousticChecks,
                            aiCheck = null
                        )
                    }
                    val cur = _uiState.value.activeSlide
                    val spd = cur?.voiceSpeed ?: 1.06f
                    val eff = result.durationSec / spd
                    showToast(
                        "Voice saved (${"%.1f".format(result.durationSec)}s -> ${"%.1f".format(eff)}s @ ${"%.2f".format(spd)}x)!",
                        ToastTone.SUCCESS
                    )
                }
            }
        )
    }

    fun previewSlideVoiceOnly() {
        val slide = _uiState.value.activeSlide ?: return
        val path = slide.voicePath ?: return
        val file = File(path)
        if (!file.exists()) return
        audioEngine.playVoicePitchSafe(
            scope = viewModelScope,
            voiceFile = file,
            speed = slide.voiceSpeed,
            polish = _uiState.value.settings.voicePolish,
            bgmBaseVol = _uiState.value.settings.bgmVol
        )
    }

    fun deleteSlideVoice() {
        val slide = _uiState.value.activeSlide ?: return
        audioEngine.stopVoice(_uiState.value.settings.bgmVol)
        slide.voicePath?.let { runCatching { File(it).delete() } }
        updateActiveSlide(recalcTiming = true) {
            it.copy(voicePath = null, voiceDuration = 0f, acousticChecks = emptyList(), aiCheck = null)
        }
        showToast("Voice delete ho gaya.", ToastTone.INFO)
    }

    // ==================== FIREBASE AI LOGIC (VISION & VOICE COACH) ====================

    fun aiAutoDetectSingleSlide() {
        val idx = _uiState.value.activeIdx
        val slide = _uiState.value.slides.getOrNull(idx) ?: return
        if (_uiState.value.aiDetectBusy) return
        viewModelScope.launch {
            _uiState.update { it.copy(aiDetectBusy = true, aiDetectStatus = "Slide ${idx + 1} scan ho raha hai...") }
            try {
                val bmp = getBitmapForSlide(slide.imagePath)
                    ?: throw IllegalStateException("Slide image missing")
                val detected = aiRepo.autoDetectSlideZones(bmp)
                applyDetectedLayout(idx, detected.slideType, detected.zones)
                _uiState.update {
                    it.copy(
                        aiDetectBusy = false,
                        aiDetectStatus = "Slide ${idx + 1}: ${detected.zones.size} zones detected!"
                    )
                }
                showToast("Slide ${idx + 1}: ${detected.zones.size} zones auto-detect ho gaye!", ToastTone.SUCCESS)
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        aiDetectBusy = false,
                        aiDetectStatus = "AI error: ${e.message?.take(70) ?: "Check network"}"
                    )
                }
                showToast("AI Auto-Detect failed: ${e.message}", ToastTone.WARNING)
            }
        }
    }

    fun aiAutoDetectAllSlides() {
        val slides = _uiState.value.slides
        if (slides.isEmpty() || _uiState.value.aiDetectBusy) return
        viewModelScope.launch {
            _uiState.update { it.copy(aiDetectBusy = true) }
            var ok = 0
            for (i in slides.indices) {
                _uiState.update { it.copy(aiDetectStatus = "Scanning Slide ${i + 1} / ${slides.size}...") }
                try {
                    val s = _uiState.value.slides.getOrNull(i) ?: continue
                    val bmp = getBitmapForSlide(s.imagePath) ?: continue
                    val detected = aiRepo.autoDetectSlideZones(bmp)
                    applyDetectedLayout(i, detected.slideType, detected.zones)
                    ok++
                } catch (_: Exception) {
                    // Continue scanning remaining slides
                }
            }
            _uiState.update {
                it.copy(
                    aiDetectBusy = false,
                    aiDetectStatus = "Done! $ok / ${slides.size} slides detected."
                )
            }
            showToast("$ok / ${slides.size} slides auto-detect ho gaye!", if (ok > 0) ToastTone.SUCCESS else ToastTone.WARNING)
        }
    }

    private fun applyDetectedLayout(idx: Int, slideType: SlideType, zones: List<ZoneItem>) {
        val slides = _uiState.value.slides.toMutableList()
        val cur = slides.getOrNull(idx) ?: return
        var updated = cur.copy(
            type = slideType,
            countdownSec = if (slideType == SlideType.Q) 5 else 0,
            zones = zones
        )
        if (_uiState.value.settings.autoSyncTiming) {
            updated = updated.copy(duration = calculateSlideTiming(updated).autoDur)
        }
        slides[idx] = updated
        _uiState.update { it.copy(slides = slides) }
        scheduleSave()
    }

    fun runAiPronunciationCoach() {
        val st = _uiState.value
        val slide = st.activeSlide ?: return
        val voicePath = slide.voicePath
        if (voicePath.isNullOrBlank() || !File(voicePath).exists()) {
            showToast("Pehle voice record karo!", ToastTone.WARNING)
            return
        }
        if (st.aiCoachBusy) return
        val targetSlideId = slide.id
        viewModelScope.launch {
            _uiState.update { it.copy(aiCoachBusy = true) }
            try {
                val bmp = getBitmapForSlide(slide.imagePath)
                    ?: throw IllegalStateException("Slide image missing")
                val wav16k = withContext(Dispatchers.IO) {
                    AudioDspAndSfx.resampleTo16kHzWavBytes(File(voicePath))
                }
                val result = aiRepo.checkPronunciation(bmp, wav16k, slide.type, slide.notes)
                val updatedSlides = _uiState.value.slides.map { s ->
                    if (s.id == targetSlideId) s.copy(aiCheck = result) else s
                }
                _uiState.update { it.copy(slides = updatedSlides, aiCoachBusy = false) }
                scheduleSave()
                showToast(
                    "AI Coach: ${result.verdict} (${result.score}/100)",
                    if (result.verdict == "PASS") ToastTone.SUCCESS else ToastTone.WARNING
                )
            } catch (e: Exception) {
                _uiState.update { it.copy(aiCoachBusy = false) }
                showToast("AI Coach error: ${e.message}", ToastTone.WARNING)
            }
        }
    }

    // ==================== EXPORT (HD MP4 & SYNCED WAV) ====================

    fun setExportRangeMode(mode: ExportRangeMode) {
        _uiState.update { it.copy(exportRangeMode = mode) }
    }

    fun setCustomRange(start: Int, end: Int) {
        val max = _uiState.value.slides.size.coerceAtLeast(1)
        val s = start.coerceIn(1, max)
        val e = end.coerceIn(s, max)
        _uiState.update { it.copy(customRangeStart = s, customRangeEnd = e) }
    }

    fun getSelectedExportIndices(): List<Int> {
        val st = _uiState.value
        if (st.slides.isEmpty()) return emptyList()
        return when (st.exportRangeMode) {
            ExportRangeMode.CURRENT -> listOf(st.activeIdx)
            ExportRangeMode.LOCKED -> st.slides.indices.filter { st.slides[it].locked }
            ExportRangeMode.CUSTOM -> {
                val s = (st.customRangeStart - 1).coerceIn(0, st.slides.lastIndex)
                val e = (st.customRangeEnd - 1).coerceIn(s, st.slides.lastIndex)
                (s..e).toList()
            }
            ExportRangeMode.ALL -> st.slides.indices.toList()
        }
    }

    fun startExportHdVideo() {
        val indices = getSelectedExportIndices()
        if (indices.isEmpty()) {
            showToast("Selected range mein koi slide nahi hai (Locked slides check karo)!", ToastTone.WARNING)
            return
        }
        runVideoExportForIndices(indices, labelPrefix = null)
    }

    fun exportSingleSlideVideo(slideIndex: Int) {
        val slides = _uiState.value.slides
        if (slideIndex !in slides.indices) return
        runVideoExportForIndices(listOf(slideIndex), labelPrefix = null)
    }

    fun effectiveRenderServerUrl(): String =
        ServerVideoExporter.resolveServerUrl(_uiState.value.settings.renderServerUrl)

    fun updateRenderServerUrl(url: String) {
        updateSettings { it.copy(renderServerUrl = url.trim()) }
        _uiState.update { it.copy(serverHealth = null) }
    }

    fun testRenderServerConnection() {
        if (_uiState.value.serverHealthChecking) return
        val url = effectiveRenderServerUrl()
        viewModelScope.launch {
            _uiState.update { it.copy(serverHealthChecking = true, serverHealth = null) }
            val result = exporter.checkServerHealth(url)
            _uiState.update { it.copy(serverHealthChecking = false, serverHealth = result) }
            showToast(
                result.message,
                if (result.connected) ToastTone.SUCCESS else ToastTone.WARNING
            )
        }
    }

    fun exportAllSlidesSeparatelyVideo() {
        if (_uiState.value.exportProgress != null) return
        val indices = getSelectedExportIndices()
        if (indices.isEmpty()) {
            showToast("Selected range mein koi slide nahi hai!", ToastTone.WARNING)
            return
        }
        stopAllPlaybackAndRecording()
        clearImageCachesForExport()
        val slides = _uiState.value.slides
        val settings = _uiState.value.settings
        _uiState.update {
            it.copy(
                editZonesMode = false,
                playbackMode = PlaybackMode.EXPORT,
                lastExportError = null,
                exportSuccessDialogFile = null,
                exportProgress = ExportProgress(1, indices.first() + 1, 1, indices.size, 0, "Connecting to FFmpeg render server...")
            )
        }
        exportJob = viewModelScope.launch {
            val startWall = System.currentTimeMillis()
            var lastSaved: SavedExportFile? = null
            var exportedCount = 0
            try {
                for ((pos, slideIdx) in indices.withIndex()) {
                    val saved = exporter.exportHdVideoViaServer(slides, listOf(slideIdx), settings) { prog ->
                        val overallPct = (((pos + prog.percent / 100f) / indices.size) * 100f).toInt().coerceIn(1, 99)
                        val elSec = ((System.currentTimeMillis() - startWall) / 1000L).toInt()
                        _uiState.update {
                            it.copy(
                                exportProgress = ExportProgress(
                                    percent = overallPct,
                                    slideNumber = slideIdx + 1,
                                    queuePosition = pos + 1,
                                    queueTotal = indices.size,
                                    elapsedSec = elSec,
                                    phaseLabel = "Slide ${slideIdx + 1} (${pos + 1}/${indices.size}): ${prog.phaseLabel}"
                                )
                            )
                        }
                    }
                    lastSaved = saved
                    exportedCount++
                }
                _uiState.update {
                    it.copy(
                        playbackMode = PlaybackMode.IDLE,
                        exportProgress = null,
                        lastExportedVideo = lastSaved,
                        exportSuccessDialogFile = lastSaved,
                        lastExportError = null
                    )
                }
                val folder = lastSaved?.folderLabel ?: "DCIM/SlideAnimPro"
                showToast("$exportedCount alag-alag FFmpeg HD MP4 Phone Gallery ($folder) mein save ho gaye!", ToastTone.SUCCESS)
            } catch (_: CancellationException) {
                _uiState.update { it.copy(playbackMode = PlaybackMode.IDLE, exportProgress = null) }
                showToast("Batch export cancel hua ($exportedCount saved).", ToastTone.WARNING)
            } catch (t: Throwable) {
                val errText = t.message ?: t.javaClass.simpleName
                _uiState.update {
                    it.copy(
                        playbackMode = PlaybackMode.IDLE,
                        exportProgress = null,
                        lastExportError = errText
                    )
                }
                showToast("Server Export error: ${errText.lineSequence().firstOrNull() ?: errText}", ToastTone.ERROR)
            }
        }
    }

    private fun runVideoExportForIndices(indices: List<Int>, labelPrefix: String?) {
        if (_uiState.value.exportProgress != null) return
        stopAllPlaybackAndRecording()
        clearImageCachesForExport()
        val slides = _uiState.value.slides
        val settings = _uiState.value.settings
        _uiState.update {
            it.copy(
                editZonesMode = false,
                playbackMode = PlaybackMode.EXPORT,
                lastExportError = null,
                exportSuccessDialogFile = null,
                exportProgress = ExportProgress(1, indices.first() + 1, 1, indices.size, 0, "Preparing upload for FFmpeg server...")
            )
        }
        exportJob = viewModelScope.launch {
            try {
                val saved = exporter.exportHdVideoViaServer(slides, indices, settings, labelPrefix) { prog ->
                    _uiState.update { it.copy(exportProgress = prog) }
                }
                _uiState.update {
                    it.copy(
                        playbackMode = PlaybackMode.IDLE,
                        exportProgress = null,
                        lastExportedVideo = saved,
                        exportSuccessDialogFile = saved,
                        lastExportError = null
                    )
                }
                showToast("Gallery mein save ho gaya: ${saved.folderLabel}/${saved.displayName}", ToastTone.SUCCESS)
            } catch (_: CancellationException) {
                _uiState.update { it.copy(playbackMode = PlaybackMode.IDLE, exportProgress = null) }
                showToast("Export cancel ho gaya.", ToastTone.WARNING)
            } catch (t: Throwable) {
                val errText = t.message ?: t.javaClass.simpleName
                _uiState.update {
                    it.copy(
                        playbackMode = PlaybackMode.IDLE,
                        exportProgress = null,
                        lastExportError = errText
                    )
                }
                showToast("Server Export error: ${errText.lineSequence().firstOrNull() ?: errText}", ToastTone.ERROR)
            }
        }
    }

    fun dismissExportSuccessDialog() {
        _uiState.update { it.copy(exportSuccessDialogFile = null) }
    }

    fun dismissExportErrorDialog() {
        _uiState.update { it.copy(lastExportError = null) }
    }

    fun saveExportedVideoCopyToUri(targetUri: Uri) {
        val file = _uiState.value.exportSuccessDialogFile ?: _uiState.value.lastExportedVideo ?: return
        viewModelScope.launch {
            try {
                storage.copyFileToUri(file.localFile, targetUri)
                showToast("MP4 ki copy selected folder mein save ho gayi!", ToastTone.SUCCESS)
            } catch (t: Throwable) {
                showToast("Copy save error: ${t.message ?: t.javaClass.simpleName}", ToastTone.ERROR)
            }
        }
    }

    fun cancelExport() {
        exportJob?.cancel()
        exportJob = null
        _uiState.update { it.copy(playbackMode = PlaybackMode.IDLE, exportProgress = null) }
    }

    fun exportSyncedMasterWav() {
        val indices = getSelectedExportIndices()
        if (indices.isEmpty()) {
            showToast("Selected range mein koi slide nahi hai!", ToastTone.WARNING)
            return
        }
        runWavExportForIndices(indices)
    }

    fun exportSingleSlideAudio(slideIndex: Int) {
        val slides = _uiState.value.slides
        if (slideIndex !in slides.indices) return
        runWavExportForIndices(listOf(slideIndex))
    }

    fun exportAllSlidesSeparatelyAudio() {
        val indices = getSelectedExportIndices()
        if (indices.isEmpty()) {
            showToast("Selected range mein koi slide nahi hai!", ToastTone.WARNING)
            return
        }
        if (_uiState.value.wavExportBusy) return
        val slides = _uiState.value.slides
        val settings = _uiState.value.settings
        viewModelScope.launch {
            _uiState.update { it.copy(wavExportBusy = true) }
            try {
                var lastSaved: SavedExportFile? = null
                for (slideIdx in indices) {
                    lastSaved = exporter.exportSyncedMasterWav(slides, listOf(slideIdx), settings)
                }
                _uiState.update { it.copy(wavExportBusy = false, lastExportedWav = lastSaved) }
                showToast("${indices.size} alag-alag Audio (.WAV) files Music/SlideAnimPro mein save ho gayi!", ToastTone.SUCCESS)
            } catch (ce: CancellationException) {
                _uiState.update { it.copy(wavExportBusy = false) }
                throw ce
            } catch (t: Throwable) {
                _uiState.update { it.copy(wavExportBusy = false) }
                showToast("Audio export error: ${t.message ?: t.javaClass.simpleName}", ToastTone.ERROR)
            }
        }
    }

    private fun runWavExportForIndices(indices: List<Int>) {
        if (_uiState.value.wavExportBusy) return
        val slides = _uiState.value.slides
        val settings = _uiState.value.settings
        viewModelScope.launch {
            _uiState.update { it.copy(wavExportBusy = true) }
            try {
                val saved = exporter.exportSyncedMasterWav(slides, indices, settings)
                _uiState.update { it.copy(wavExportBusy = false, lastExportedWav = saved) }
                showToast("Audio saved: ${saved.folderLabel}/${saved.displayName}", ToastTone.SUCCESS)
            } catch (ce: CancellationException) {
                _uiState.update { it.copy(wavExportBusy = false) }
                throw ce
            } catch (t: Throwable) {
                _uiState.update { it.copy(wavExportBusy = false) }
                showToast("WAV export error: ${t.message ?: t.javaClass.simpleName}", ToastTone.ERROR)
            }
        }
    }

    fun stopAllPlaybackAndRecording() {
        countdownJob?.cancel()
        countdownJob = null
        playbackJob?.cancel()
        playbackJob = null
        if (_uiState.value.playbackMode == PlaybackMode.REC_VOICE) {
            audioEngine.stopRecording()
        }
        audioEngine.stopBgm()
        audioEngine.stopVoice(_uiState.value.settings.bgmVol)
        _uiState.update {
            it.copy(
                playbackMode = PlaybackMode.IDLE,
                countdownNumber = null,
                micLevel = 0f
            )
        }
    }

    private fun updateActiveSlide(recalcTiming: Boolean, transform: (SlideItem) -> SlideItem) {
        val st = _uiState.value
        val cur = st.activeSlide ?: return
        var updatedSlide = transform(cur)
        if (recalcTiming && st.settings.autoSyncTiming) {
            updatedSlide = updatedSlide.copy(duration = calculateSlideTiming(updatedSlide).autoDur)
        }
        val list = st.slides.toMutableList()
        list[st.activeIdx] = updatedSlide
        _uiState.update { it.copy(slides = list) }
        scheduleSave()
    }

    private fun recalcActiveSlideTiming() {
        val st = _uiState.value
        val cur = st.activeSlide ?: return
        val tm = calculateSlideTiming(cur)
        val list = st.slides.toMutableList()
        list[st.activeIdx] = cur.copy(duration = tm.autoDur)
        _uiState.update { it.copy(slides = list) }
    }

    override fun onCleared() {
        super.onCleared()
        stopAllPlaybackAndRecording()
        exportJob?.cancel()
        audioEngine.releaseAll()
        frameRenderer.release()
        fullBitmapCache.evictAll()
        thumbBitmapCache.evictAll()
    }
}
