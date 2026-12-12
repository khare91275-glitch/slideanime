package com.example.ui

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.PlaybackMode
import com.example.data.SavedExportFile
import com.example.data.StudioTab
import com.example.export.ExportProgress
import com.example.ui.components.StagePreviewPanel
import com.example.ui.tabs.AnimateTab
import com.example.ui.tabs.ExportTab
import com.example.ui.tabs.MixerTab
import com.example.ui.tabs.SlidesTab
import com.example.ui.tabs.VoiceTab
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.StudioAmber
import com.example.ui.theme.StudioEmerald
import com.example.ui.theme.StudioRose
import com.example.ui.theme.StudioSky

@Composable
fun StudioAppScreen(
    viewModel: StudioViewModel,
    onKeepScreenOnChanged: (Boolean) -> Unit
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(uiState.keepScreenOn) {
        onKeepScreenOnChanged(uiState.keepScreenOn)
    }

    LaunchedEffect(uiState.toast?.id) {
        val t = uiState.toast ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(t.message)
        viewModel.clearToast()
    }

    // Runtime RECORD_AUDIO permission launcher
    val recordAudioPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            viewModel.toggleRecordVoiceWithPermissionGranted()
        } else {
            viewModel.showToast("Mic permission zaroori hai voice recording ke liye.", ToastTone.WARNING)
        }
    }

    fun requestOrToggleRecord() {
        val granted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        if (granted) {
            viewModel.toggleRecordVoiceWithPermissionGranted()
        } else {
            recordAudioPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    // Zero-permission Pickers (Android Photo Picker + SAF)
    val pdfPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) viewModel.importPdf(uri)
    }
    val imagePicker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickMultipleVisualMedia(maxItems = 50)
    ) { uris ->
        if (uris.isNotEmpty()) viewModel.importImages(uris)
    }
    val bgmPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) viewModel.importBgm(uri)
    }
    val backupImportPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) viewModel.importFullBackup(uri)
    }
    val saveVideoCopyLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("video/mp4")) { uri ->
        if (uri != null) viewModel.saveExportedVideoCopyToUri(uri)
    }

    if (uiState.isLoading) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background),
            contentAlignment = Alignment.Center
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                CircularProgressIndicator(color = StudioAmber)
                Text("Loading SlideAnim Studio Pro...", style = MaterialTheme.typography.titleSmall)
            }
        }
        return
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val isExpanded = maxWidth >= 840.dp

        Scaffold(
            modifier = Modifier.fillMaxSize(),
            containerColor = MaterialTheme.colorScheme.background,
            snackbarHost = {
                SnackbarHost(hostState = snackbarHostState) { data ->
                    Snackbar(
                        snackbarData = data,
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                        contentColor = MaterialTheme.colorScheme.onSurface,
                        shape = RoundedCornerShape(12.dp)
                    )
                }
            },
            topBar = {
                StudioTopHeaderBar(
                    lockedCount = uiState.lockedCount,
                    totalCount = uiState.slides.size,
                    keepScreenOn = uiState.keepScreenOn,
                    onResumeUnlocked = viewModel::resumeNextUnlocked,
                    onSaveBackup = viewModel::exportFullBackup,
                    onLoadBackup = { backupImportPicker.launch(arrayOf("application/json", "*/*")) },
                    onResetClick = { viewModel.requestResetProject(true) }
                )
            },
            bottomBar = {
                if (!isExpanded) {
                    StudioBottomNavBar(
                        activeTab = uiState.activeTab,
                        onSelectTab = viewModel::selectTab
                    )
                }
            }
        ) { innerPadding ->
            if (isExpanded) {
                // Expanded / Tablet Layout: NavigationRail + Stage Left + Scrollable Inspector Right
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                ) {
                    StudioNavigationRail(
                        activeTab = uiState.activeTab,
                        onSelectTab = viewModel::selectTab
                    )
                    Column(
                        modifier = Modifier
                            .weight(1.15f)
                            .fillMaxHeight()
                            .padding(12.dp)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        StageAndTransportSection(
                            uiState = uiState,
                            viewModel = viewModel,
                            onRecordClick = ::requestOrToggleRecord
                        )
                    }
                    Column(
                        modifier = Modifier
                            .weight(0.85f)
                            .fillMaxHeight()
                            .padding(top = 12.dp, end = 12.dp, bottom = 12.dp)
                            .verticalScroll(rememberScrollState())
                    ) {
                        ActiveTabContent(
                            uiState = uiState,
                            viewModel = viewModel,
                            onPickPdf = { pdfPicker.launch(arrayOf("application/pdf")) },
                            onPickImages = {
                                imagePicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                            },
                            onPickBgm = { bgmPicker.launch(arrayOf("audio/*")) },
                            onRetakeVoice = ::requestOrToggleRecord,
                            onShareFile = { file, mime -> shareExportedFile(context, file, mime) },
                            onOpenInGallery = { file, mime -> openExportedFileInGallery(context, file, mime) }
                        )
                    }
                }
            } else {
                // CapCut/VN Mobile-First Layout: Fixed 16:9 Stage + Timeline/Transport + Scrollable Tab Sheet
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                        .padding(horizontal = 10.dp)
                ) {
                    Spacer(Modifier.height(6.dp))
                    StageAndTransportSection(
                        uiState = uiState,
                        viewModel = viewModel,
                        onRecordClick = ::requestOrToggleRecord
                    )
                    Spacer(Modifier.height(8.dp))
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState())
                            .padding(bottom = 14.dp)
                    ) {
                        ActiveTabContent(
                            uiState = uiState,
                            viewModel = viewModel,
                            onPickPdf = { pdfPicker.launch(arrayOf("application/pdf")) },
                            onPickImages = {
                                imagePicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                            },
                            onPickBgm = { bgmPicker.launch(arrayOf("audio/*")) },
                            onRetakeVoice = ::requestOrToggleRecord,
                            onShareFile = { file, mime -> shareExportedFile(context, file, mime) },
                            onOpenInGallery = { file, mime -> openExportedFileInGallery(context, file, mime) }
                        )
                    }
                }
            }
        }
    }

    // Export Progress Modal Dialog
    uiState.exportProgress?.let { prog ->
        ExportProgressDialog(
            progress = prog,
            onCancel = viewModel::cancelExport
        )
    }

    // Export Success Confirmation Dialog (Open in Gallery / Save Copy / Share)
    uiState.exportSuccessDialogFile?.let { savedVideo ->
        val mb = savedVideo.sizeBytes / (1024f * 1024f)
        AlertDialog(
            onDismissRequest = viewModel::dismissExportSuccessDialog,
            title = {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = StudioEmerald)
                    Text("Video Gallery Mein Save Ho Gaya!", style = MaterialTheme.typography.titleMedium, color = StudioEmerald)
                }
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "${savedVideo.folderLabel}/${savedVideo.displayName}",
                        fontFamily = JetBrainsMonoFamily,
                        style = MaterialTheme.typography.labelSmall,
                        color = StudioAmber
                    )
                    Text(
                        text = "Size: ${"%.2f".format(mb)} MB • 1280x720 HD Animated Video + Smooth Stereo Audio (.MP4)",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = "Tip: Phone Gallery ya Google Photos mein Albums / Library -> SlideAnimPro folder check karein, ya neeche 'Open in Gallery' tap karein.",
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.dismissExportSuccessDialog()
                        openExportedFileInGallery(context, savedVideo, "video/mp4")
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = StudioEmerald,
                        contentColor = MaterialTheme.colorScheme.onSecondary
                    )
                ) {
                    Text("Open in Gallery")
                }
            },
            dismissButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(onClick = { saveVideoCopyLauncher.launch(savedVideo.displayName) }) {
                        Text("Save Copy")
                    }
                    TextButton(onClick = {
                        viewModel.dismissExportSuccessDialog()
                        shareExportedFile(context, savedVideo, "video/mp4")
                    }) {
                        Text("Share")
                    }
                    TextButton(onClick = viewModel::dismissExportSuccessDialog) {
                        Text("OK")
                    }
                }
            }
        )
    }

    // Export Error Diagnostic Dialog (shows exact failure reason instead of disappearing snackbar)
    uiState.lastExportError?.let { errMsg ->
        AlertDialog(
            onDismissRequest = viewModel::dismissExportErrorDialog,
            title = { Text("Video Export Error", style = MaterialTheme.typography.titleMedium, color = StudioRose) },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "Video export fail hua. Niche exact reason hai:",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Surface(
                        color = MaterialTheme.colorScheme.background,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, StudioRose.copy(alpha = 0.45f))
                    ) {
                        Text(
                            text = errMsg,
                            fontFamily = JetBrainsMonoFamily,
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = viewModel::dismissExportErrorDialog,
                    colors = ButtonDefaults.buttonColors(containerColor = StudioAmber, contentColor = MaterialTheme.colorScheme.onPrimary)
                ) {
                    Text("Close")
                }
            }
        )
    }

    // Reset Project Confirmation Dialog
    if (uiState.showResetConfirm) {
        AlertDialog(
            onDismissRequest = { viewModel.requestResetProject(false) },
            title = { Text("Reset Project?", style = MaterialTheme.typography.titleMedium) },
            text = {
                Text(
                    "Saari slides, zones aur recordings reset ho jayengi aur 2 demo slides wapas load hongi. Continue karein?",
                    style = MaterialTheme.typography.bodyMedium
                )
            },
            confirmButton = {
                Button(
                    onClick = viewModel::loadDemoSlides,
                    colors = ButtonDefaults.buttonColors(containerColor = StudioRose)
                ) {
                    Text("Reset", color = Color.White)
                }
            },
            dismissButton = {
                TextButton(onClick = { viewModel.requestResetProject(false) }) {
                    Text("Cancel")
                }
            }
        )
    }
}

@Composable
private fun StudioTopHeaderBar(
    lockedCount: Int,
    totalCount: Int,
    keepScreenOn: Boolean,
    onResumeUnlocked: () -> Unit,
    onSaveBackup: () -> Unit,
    onLoadBackup: () -> Unit,
    onResetClick: () -> Unit
) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 2.dp
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.weight(1f)
            ) {
                Surface(
                    color = StudioAmber,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.size(32.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.AutoAwesome,
                            contentDescription = "SlideAnim Pro",
                            tint = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
                Column {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = "SlideAnim Pro",
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Surface(
                            color = MaterialTheme.colorScheme.secondaryContainer,
                            shape = RoundedCornerShape(999.dp)
                        ) {
                            Text(
                                text = "$lockedCount/$totalCount",
                                fontFamily = JetBrainsMonoFamily,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = StudioEmerald,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                        if (keepScreenOn) {
                            Surface(
                                color = MaterialTheme.colorScheme.primaryContainer,
                                shape = RoundedCornerShape(999.dp)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    Icon(
                                        Icons.Rounded.WbSunny,
                                        contentDescription = "Screen Awake",
                                        tint = StudioAmber,
                                        modifier = Modifier.size(11.dp)
                                    )
                                    Text("Awake", style = MaterialTheme.typography.labelSmall, color = StudioAmber)
                                }
                            }
                        }
                    }
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(
                    onClick = onResumeUnlocked,
                    modifier = Modifier.testTag("resume_unlocked_button")
                ) {
                    Icon(Icons.Rounded.SkipNext, contentDescription = "Resume next unlocked slide", tint = StudioAmber)
                }
                IconButton(
                    onClick = onSaveBackup,
                    modifier = Modifier.testTag("save_backup_button")
                ) {
                    Icon(Icons.Rounded.Save, contentDescription = "Save full project backup", tint = MaterialTheme.colorScheme.onSurface)
                }
                IconButton(
                    onClick = onLoadBackup,
                    modifier = Modifier.testTag("load_backup_button")
                ) {
                    Icon(Icons.Rounded.FolderOpen, contentDescription = "Load full project backup", tint = MaterialTheme.colorScheme.onSurface)
                }
                IconButton(
                    onClick = onResetClick,
                    modifier = Modifier.testTag("reset_project_button")
                ) {
                    Icon(Icons.Rounded.DeleteForever, contentDescription = "Reset project", tint = StudioRose)
                }
            }
        }
    }
}

@Composable
private fun StageAndTransportSection(
    uiState: StudioUiState,
    viewModel: StudioViewModel,
    onRecordClick: () -> Unit
) {
    val activeSlide = uiState.activeSlide
    val dur = activeSlide?.duration ?: 12f
    val isPlaying = uiState.playbackMode == PlaybackMode.PLAY_SLIDE
    val isRecording = uiState.playbackMode == PlaybackMode.REC_VOICE
    val isLocked = activeSlide?.locked == true

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        StagePreviewPanel(
            uiState = uiState,
            renderer = viewModel.frameRenderer,
            getSlideBitmap = viewModel::getBitmapForSlide,
            onToggleEditZones = { viewModel.toggleEditZones() },
            onSelectZone = viewModel::selectZone,
            onUpdateZoneBounds = viewModel::updateZoneBounds,
            onCommitZoneChange = viewModel::commitZoneChange,
            onAddZone = viewModel::addZone,
            onDeleteSelectedZone = viewModel::deleteSelectedZone,
            onCopyZonesNext = viewModel::copyZonesToNextSlide,
            onClearZones = viewModel::clearCurrentSlideZones,
            onApplyPreset = viewModel::applyQuickPreset
        )

        // Compact Timeline Scrubber
        Surface(
            color = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(14.dp),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 6.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "${"%.1f".format(uiState.elapsedSec)}s / ${"%.1f".format(dur)}s",
                        fontFamily = JetBrainsMonoFamily,
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = if (uiState.settings.autoSyncTiming) "Auto-Timing ON" else "Manual Timing",
                        style = MaterialTheme.typography.labelSmall,
                        color = StudioAmber
                    )
                }
                Slider(
                    value = uiState.elapsedSec.coerceIn(0f, dur),
                    onValueChange = viewModel::scrubTimeline,
                    valueRange = 0f..dur.coerceAtLeast(1f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(28.dp)
                        .testTag("timeline_scrubber"),
                    colors = SliderDefaults.colors(
                        thumbColor = StudioAmber,
                        activeTrackColor = StudioAmber
                    )
                )

                // Primary 3-Button CapCut/VN Transport Row
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp, bottom = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = viewModel::togglePlayCurrentSlide,
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("play_preview_button"),
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 8.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = StudioAmber,
                            contentColor = MaterialTheme.colorScheme.onPrimary
                        )
                    ) {
                        Icon(
                            imageVector = if (isPlaying) Icons.Rounded.Stop else Icons.Rounded.PlayArrow,
                            contentDescription = if (isPlaying) "Stop" else "Play preview",
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(if (isPlaying) "Stop" else "Play", style = MaterialTheme.typography.labelLarge)
                    }

                    Button(
                        onClick = onRecordClick,
                        modifier = Modifier
                            .weight(1.35f)
                            .height(48.dp)
                            .testTag("record_voice_button"),
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 8.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (isRecording) Color.White else StudioRose,
                            contentColor = if (isRecording) StudioRose else Color.White
                        )
                    ) {
                        Icon(
                            imageVector = if (isRecording) Icons.Rounded.Stop else Icons.Rounded.Mic,
                            contentDescription = if (isRecording) "Stop recording" else "Record voice",
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = if (isRecording) "Stop (${"%.0f".format(uiState.recElapsedSec)}s)" else "Rec Voice",
                            style = MaterialTheme.typography.labelLarge,
                            maxLines = 1
                        )
                    }

                    Button(
                        onClick = viewModel::lockAndNextSlide,
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("lock_next_button"),
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 8.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = StudioEmerald,
                            contentColor = MaterialTheme.colorScheme.onSecondary
                        )
                    ) {
                        Icon(
                            imageVector = if (isLocked) Icons.Rounded.LockOpen else Icons.Rounded.CheckCircle,
                            contentDescription = if (isLocked) "Unlock slide" else "Lock and next",
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = if (isLocked) "Unlock" else "Lock",
                            style = MaterialTheme.typography.labelLarge
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ActiveTabContent(
    uiState: StudioUiState,
    viewModel: StudioViewModel,
    onPickPdf: () -> Unit,
    onPickImages: () -> Unit,
    onPickBgm: () -> Unit,
    onRetakeVoice: () -> Unit,
    onShareFile: (SavedExportFile, String) -> Unit,
    onOpenInGallery: (SavedExportFile, String) -> Unit
) {
    when (uiState.activeTab) {
        StudioTab.SLIDES -> SlidesTab(
            uiState = uiState,
            getSlideBitmap = viewModel::getThumbnailForSlide,
            onPickPdf = onPickPdf,
            onPickImages = onPickImages,
            onLoadDemoSlides = viewModel::loadDemoSlides,
            onSelectSlide = viewModel::selectSlide,
            onMoveSlide = viewModel::moveSlide,
            onDeleteSlide = viewModel::deleteSlide,
            onExportSlideVideo = viewModel::exportSingleSlideVideo,
            onExportSlideAudio = viewModel::exportSingleSlideAudio
        )
        StudioTab.ANIMATE -> AnimateTab(
            uiState = uiState,
            onAiDetectSingle = viewModel::aiAutoDetectSingleSlide,
            onAiDetectAll = viewModel::aiAutoDetectAllSlides,
            onSetSlideType = viewModel::setActiveSlideType,
            onSetSlideStyle = viewModel::setActiveSlideStyle,
            onSetSlideTransition = viewModel::setActiveSlideTransition,
            onSetSlideDuration = viewModel::setActiveSlideDuration,
            onSetSlideCountdown = viewModel::setActiveSlideCountdown,
            onApplyColorPalette = viewModel::applyColorPalette,
            onUpdateSettings = viewModel::updateSettings
        )
        StudioTab.VOICE -> VoiceTab(
            uiState = uiState,
            onUpdateNotes = viewModel::setActiveNotes,
            onSetVoiceSpeed = viewModel::setActiveVoiceSpeed,
            onUpdateSettings = viewModel::updateSettings,
            onListenVoice = viewModel::previewSlideVoiceOnly,
            onRetakeVoice = onRetakeVoice,
            onDeleteVoice = viewModel::deleteSlideVoice,
            onSaveSlideAudio = { viewModel.exportSingleSlideAudio(uiState.activeIdx) },
            onSaveSlideVideo = { viewModel.exportSingleSlideVideo(uiState.activeIdx) },
            onRunAiCoach = viewModel::runAiPronunciationCoach
        )
        StudioTab.MIXER -> MixerTab(
            uiState = uiState,
            onUpdateSettings = viewModel::updateSettings,
            onTestSfx = viewModel::testSfx,
            onPickBgm = onPickBgm,
            onClearBgm = viewModel::clearBgm
        )
        StudioTab.EXPORT -> ExportTab(
            uiState = uiState,
            selectedExportCount = viewModel.getSelectedExportIndices().size,
            effectiveServerUrl = viewModel.effectiveRenderServerUrl(),
            onUpdateServerUrl = viewModel::updateRenderServerUrl,
            onTestServerConnection = viewModel::testRenderServerConnection,
            onSetRangeMode = viewModel::setExportRangeMode,
            onSetCustomRange = viewModel::setCustomRange,
            onExportVideo = viewModel::startExportHdVideo,
            onExportWav = viewModel::exportSyncedMasterWav,
            onExportSingleSlideVideo = viewModel::exportSingleSlideVideo,
            onExportSingleSlideAudio = viewModel::exportSingleSlideAudio,
            onExportAllSeparateVideo = viewModel::exportAllSlidesSeparatelyVideo,
            onExportAllSeparateAudio = viewModel::exportAllSlidesSeparatelyAudio,
            onShareFile = onShareFile,
            onOpenInGallery = onOpenInGallery
        )
    }
}

@Composable
private fun StudioBottomNavBar(
    activeTab: StudioTab,
    onSelectTab: (StudioTab) -> Unit
) {
    NavigationBar(
        modifier = Modifier.navigationBarsPadding(),
        containerColor = MaterialTheme.colorScheme.surface,
        tonalElevation = 4.dp
    ) {
        StudioTab.entries.forEach { tab ->
            NavigationBarItem(
                selected = activeTab == tab,
                onClick = { onSelectTab(tab) },
                modifier = Modifier.testTag("nav_tab_${tab.name.lowercase()}"),
                icon = {
                    Icon(
                        imageVector = tabIcon(tab),
                        contentDescription = tab.label,
                        modifier = Modifier.size(22.dp)
                    )
                },
                label = {
                    Text(
                        text = tab.label,
                        style = MaterialTheme.typography.labelSmall,
                        maxLines = 1
                    )
                },
                colors = NavigationBarItemDefaults.colors(
                    selectedIconColor = MaterialTheme.colorScheme.onPrimary,
                    selectedTextColor = StudioAmber,
                    indicatorColor = StudioAmber,
                    unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                )
            )
        }
    }
}

@Composable
private fun StudioNavigationRail(
    activeTab: StudioTab,
    onSelectTab: (StudioTab) -> Unit
) {
    NavigationRail(containerColor = MaterialTheme.colorScheme.surface) {
        StudioTab.entries.forEach { tab ->
            NavigationRailItem(
                selected = activeTab == tab,
                onClick = { onSelectTab(tab) },
                icon = { Icon(tabIcon(tab), contentDescription = tab.label) },
                label = { Text(tab.label, style = MaterialTheme.typography.labelSmall) },
                colors = NavigationRailItemDefaults.colors(
                    selectedIconColor = MaterialTheme.colorScheme.onPrimary,
                    selectedTextColor = StudioAmber,
                    indicatorColor = StudioAmber
                )
            )
        }
    }
}

private fun tabIcon(tab: StudioTab): ImageVector = when (tab) {
    StudioTab.SLIDES -> Icons.Rounded.Layers
    StudioTab.ANIMATE -> Icons.Rounded.Tune
    StudioTab.VOICE -> Icons.Rounded.Mic
    StudioTab.MIXER -> Icons.Rounded.GraphicEq
    StudioTab.EXPORT -> Icons.Rounded.Movie
}

@Composable
private fun ExportProgressDialog(
    progress: ExportProgress,
    onCancel: () -> Unit
) {
    val mm = progress.elapsedSec / 60
    val ss = progress.elapsedSec % 60
    AlertDialog(
        onDismissRequest = {},
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(10.dp)
                        .clip(CircleShape)
                        .background(StudioRose)
                )
                Text("FFmpeg Server Video Export...", style = MaterialTheme.typography.titleMedium)
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(progress.phaseLabel, style = MaterialTheme.typography.bodySmall)
                    Text(
                        text = "${progress.percent}% • %02d:%02d".format(mm, ss),
                        fontFamily = JetBrainsMonoFamily,
                        style = MaterialTheme.typography.labelSmall,
                        color = StudioEmerald
                    )
                }
                LinearProgressIndicator(
                    progress = { (progress.percent / 100f).coerceIn(0f, 1f) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(10.dp)
                        .clip(RoundedCornerShape(999.dp)),
                    color = StudioEmerald,
                    trackColor = MaterialTheme.colorScheme.background
                )
                Text(
                    text = "Screen Awake active hai — Project data online FFmpeg server par render hokar MP4 download hoga aur seedha Phone Gallery (DCIM/SlideAnimPro) mein save hoga.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        confirmButton = {
            FilledTonalButton(
                onClick = onCancel,
                colors = ButtonDefaults.filledTonalButtonColors(
                    containerColor = MaterialTheme.colorScheme.errorContainer,
                    contentColor = StudioRose
                )
            ) {
                Text("Cancel Export")
            }
        }
    )
}

private fun shareExportedFile(context: Context, file: SavedExportFile, mimeType: String) {
    runCatching {
        val uri = file.uri ?: FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file.localFile
        )
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = mimeType
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_TITLE, file.displayName)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, "Share ${file.displayName}"))
    }
}

private fun openExportedFileInGallery(context: Context, file: SavedExportFile, mimeType: String) {
    runCatching {
        val uri = file.uri ?: FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file.localFile
        )
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, mimeType)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, "Open in Gallery / Player"))
    }
}
