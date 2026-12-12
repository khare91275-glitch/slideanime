package com.example.ui.tabs

import android.widget.VideoView
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.FolderSpecial
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.data.ExportRangeMode
import com.example.data.SavedExportFile
import com.example.ui.StudioUiState
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.StudioAmber
import com.example.ui.theme.StudioEmerald
import com.example.ui.theme.StudioRose
import com.example.ui.theme.StudioSky

@Composable
fun ExportTab(
    uiState: StudioUiState,
    selectedExportCount: Int,
    effectiveServerUrl: String,
    onUpdateServerUrl: (String) -> Unit,
    onTestServerConnection: () -> Unit,
    onSetRangeMode: (ExportRangeMode) -> Unit,
    onSetCustomRange: (Int, Int) -> Unit,
    onExportVideo: () -> Unit,
    onExportWav: () -> Unit,
    onExportSingleSlideVideo: (Int) -> Unit,
    onExportSingleSlideAudio: (Int) -> Unit,
    onExportAllSeparateVideo: () -> Unit,
    onExportAllSeparateAudio: () -> Unit,
    onShareFile: (SavedExportFile, String) -> Unit,
    onOpenInGallery: (SavedExportFile, String) -> Unit
) {
    val exportBusy = uiState.exportProgress != null || uiState.wavExportBusy
    var urlDraft by remember(effectiveServerUrl) { mutableStateOf(effectiveServerUrl) }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // 0. Online FFmpeg Render Server Card (Zero Client-Side Video Rendering)
        Surface(
            color = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(16.dp),
            border = BorderStroke(
                1.dp,
                when {
                    uiState.serverHealth?.connected == true -> StudioEmerald.copy(alpha = 0.55f)
                    effectiveServerUrl.isBlank() -> StudioAmber.copy(alpha = 0.55f)
                    else -> StudioSky.copy(alpha = 0.5f)
                }
            )
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            Icons.Rounded.CloudUpload,
                            contentDescription = null,
                            tint = StudioSky,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = "ONLINE FFMPEG RENDER SERVER",
                            style = MaterialTheme.typography.titleSmall,
                            color = StudioSky
                        )
                    }
                    Text(
                        text = when {
                            uiState.serverHealth?.connected == true -> "READY"
                            effectiveServerUrl.isBlank() -> "SETUP URL"
                            else -> "CLOUD MP4"
                        },
                        fontFamily = JetBrainsMonoFamily,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (uiState.serverHealth?.connected == true) StudioEmerald else StudioAmber
                    )
                }

                OutlinedTextField(
                    value = urlDraft,
                    onValueChange = {
                        urlDraft = it
                        onUpdateServerUrl(it)
                    },
                    label = { Text("FFmpeg Server HTTPS URL") },
                    placeholder = { Text("https://your-ffmpeg-server.onrender.com") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("render_server_url_input"),
                    shape = RoundedCornerShape(12.dp)
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    FilledTonalButton(
                        onClick = onTestServerConnection,
                        enabled = !uiState.serverHealthChecking && !exportBusy,
                        modifier = Modifier
                            .height(44.dp)
                            .testTag("test_render_server_button"),
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = MaterialTheme.colorScheme.secondaryContainer,
                            contentColor = StudioSky
                        )
                    ) {
                        if (uiState.serverHealthChecking) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(15.dp),
                                strokeWidth = 2.dp,
                                color = StudioSky
                            )
                            Spacer(Modifier.width(6.dp))
                            Text("Testing...", style = MaterialTheme.typography.labelMedium)
                        } else {
                            Icon(Icons.Rounded.Wifi, contentDescription = "Test FFmpeg server", modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Test Server", style = MaterialTheme.typography.labelMedium)
                        }
                    }

                    Text(
                        text = uiState.serverHealth?.message
                            ?: "Video phone par nahi, aapke FFmpeg server par render hokar MP4 download & Gallery save hoga.",
                        style = MaterialTheme.typography.bodySmall,
                        color = when {
                            uiState.serverHealth == null -> MaterialTheme.colorScheme.onSurfaceVariant
                            uiState.serverHealth.connected -> StudioEmerald
                            else -> StudioRose
                        },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        // 1. Combined Deck / Range Export Card (Cloud FFmpeg -> Phone Gallery)
        Surface(
            color = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(16.dp),
            border = BorderStroke(1.dp, StudioEmerald.copy(alpha = 0.45f))
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(Icons.Rounded.PhotoLibrary, contentDescription = null, tint = StudioEmerald, modifier = Modifier.size(18.dp))
                        Text(
                            text = "SERVER FFMPEG HD MP4 EXPORT",
                            style = MaterialTheme.typography.titleSmall,
                            color = StudioEmerald
                        )
                    }
                    Text(
                        text = "FFmpeg • 720p24 H.264",
                        fontFamily = JetBrainsMonoFamily,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                // 4 Range Mode Chips (2x2)
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    ExportRangeMode.entries.chunked(2).forEach { row ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            row.forEach { mode ->
                                val selected = uiState.exportRangeMode == mode
                                FilterChip(
                                    selected = selected,
                                    onClick = { onSetRangeMode(mode) },
                                    label = {
                                        Text(
                                            text = mode.label,
                                            style = MaterialTheme.typography.labelSmall
                                        )
                                    },
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("export_range_${mode.key}"),
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = StudioEmerald,
                                        selectedLabelColor = MaterialTheme.colorScheme.onSecondary
                                    )
                                )
                            }
                        }
                    }
                }

                // Custom Range Steppers
                if (uiState.exportRangeMode == ExportRangeMode.CUSTOM) {
                    val maxSlide = uiState.slides.size.coerceAtLeast(1)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        RangeStepperCard(
                            label = "From Slide",
                            value = uiState.customRangeStart,
                            onMinus = { onSetCustomRange(uiState.customRangeStart - 1, uiState.customRangeEnd) },
                            onPlus = { onSetCustomRange(uiState.customRangeStart + 1, uiState.customRangeEnd) },
                            canMinus = uiState.customRangeStart > 1,
                            canPlus = uiState.customRangeStart < maxSlide,
                            modifier = Modifier.weight(1f)
                        )
                        RangeStepperCard(
                            label = "To Slide",
                            value = uiState.customRangeEnd,
                            onMinus = { onSetCustomRange(uiState.customRangeStart, uiState.customRangeEnd - 1) },
                            onPlus = { onSetCustomRange(uiState.customRangeStart, uiState.customRangeEnd + 1) },
                            canMinus = uiState.customRangeEnd > uiState.customRangeStart,
                            canPlus = uiState.customRangeEnd < maxSlide,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                Text(
                    text = "Selected: $selectedExportCount slide(s) • Project data online FFmpeg server par jayega, wahan HD MP4 render hokar app mein download & Phone Gallery (DCIM/SlideAnimPro) mein save hoga",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Button(
                    onClick = onExportVideo,
                    enabled = !exportBusy,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .testTag("export_hd_video_button"),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = StudioEmerald,
                        contentColor = MaterialTheme.colorScheme.onSecondary
                    )
                ) {
                    Icon(Icons.Rounded.CloudUpload, contentDescription = "Render HD MP4 on FFmpeg Server", modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "Render on FFmpeg Server & Save MP4",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.ExtraBold
                    )
                }

                FilledTonalButton(
                    onClick = onExportWav,
                    enabled = !exportBusy,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("export_master_wav_button"),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = StudioAmber
                    )
                ) {
                    if (uiState.wavExportBusy) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = StudioAmber
                        )
                        Spacer(Modifier.width(8.dp))
                        Text("Saving Smooth Master Audio...", style = MaterialTheme.typography.labelLarge)
                    } else {
                        Icon(Icons.Rounded.Headphones, contentDescription = "Export Master WAV", modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Save Synced Audio (.WAV to Music)", style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
        }

        // 2. Per-Slide Separate Download Card (Har Slide ka Alag MP4 & Audio!)
        Surface(
            color = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(16.dp),
            border = BorderStroke(1.dp, StudioAmber.copy(alpha = 0.45f))
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(Icons.Rounded.FolderSpecial, contentDescription = null, tint = StudioAmber, modifier = Modifier.size(18.dp))
                    Text(
                        text = "PER-SLIDE DOWNLOAD (HAR SLIDE ALAG-ALAG)",
                        style = MaterialTheme.typography.titleSmall,
                        color = StudioAmber
                    )
                }

                // Batch Separate Export Buttons
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilledTonalButton(
                        onClick = onExportAllSeparateVideo,
                        enabled = !exportBusy,
                        modifier = Modifier
                            .weight(1f)
                            .height(46.dp)
                            .testTag("export_all_separate_mp4_button"),
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 8.dp),
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = MaterialTheme.colorScheme.secondaryContainer,
                            contentColor = StudioEmerald
                        )
                    ) {
                        Icon(Icons.Rounded.Movie, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("All Separate MP4", style = MaterialTheme.typography.labelSmall)
                    }

                    FilledTonalButton(
                        onClick = onExportAllSeparateAudio,
                        enabled = !exportBusy,
                        modifier = Modifier
                            .weight(1f)
                            .height(46.dp)
                            .testTag("export_all_separate_wav_button"),
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 8.dp),
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = MaterialTheme.colorScheme.primaryContainer,
                            contentColor = StudioAmber
                        )
                    ) {
                        Icon(Icons.Rounded.Headphones, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("All Separate WAV", style = MaterialTheme.typography.labelSmall)
                    }
                }

                // Individual Per-Slide List with 1-Tap MP4 & WAV Buttons
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    uiState.slides.forEachIndexed { idx, slide ->
                        Surface(
                            color = MaterialTheme.colorScheme.background,
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(
                                1.dp,
                                if (idx == uiState.activeIdx) StudioAmber.copy(alpha = 0.6f)
                                else MaterialTheme.colorScheme.outlineVariant
                            )
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "${idx + 1}. ${slide.name}",
                                        style = MaterialTheme.typography.labelMedium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "${"%.1f".format(slide.duration)}s" +
                                            if (!slide.voicePath.isNullOrBlank()) " • Voice Ready" else " • SFX/BGM",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (!slide.voicePath.isNullOrBlank()) StudioEmerald else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }

                                FilledTonalButton(
                                    onClick = { onExportSingleSlideVideo(idx) },
                                    enabled = !exportBusy,
                                    modifier = Modifier
                                        .height(36.dp)
                                        .testTag("export_tab_slide_mp4_$idx"),
                                    shape = RoundedCornerShape(8.dp),
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                                    colors = ButtonDefaults.filledTonalButtonColors(
                                        containerColor = MaterialTheme.colorScheme.secondaryContainer,
                                        contentColor = StudioEmerald
                                    )
                                ) {
                                    Text("MP4 (A+V)", style = MaterialTheme.typography.labelSmall)
                                }

                                FilledTonalButton(
                                    onClick = { onExportSingleSlideAudio(idx) },
                                    enabled = !exportBusy,
                                    modifier = Modifier
                                        .height(36.dp)
                                        .testTag("export_tab_slide_wav_$idx"),
                                    shape = RoundedCornerShape(8.dp),
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                                    colors = ButtonDefaults.filledTonalButtonColors(
                                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                                        contentColor = StudioAmber
                                    )
                                ) {
                                    Text("Audio", style = MaterialTheme.typography.labelSmall)
                                }
                            }
                        }
                    }
                }
            }
        }

        // 3. Last Exported Video Preview & Share Card
        uiState.lastExportedVideo?.let { video ->
            val mb = video.sizeBytes / (1024f * 1024f)
            Surface(
                color = MaterialTheme.colorScheme.surface,
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, StudioEmerald.copy(alpha = 0.55f))
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = StudioEmerald, modifier = Modifier.size(16.dp))
                                Text(
                                    text = "Saved in Phone Gallery!",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = StudioEmerald
                                )
                            }
                            Text(
                                text = "${video.folderLabel}/${video.displayName} • ${"%.2f".format(mb)} MB",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = { onOpenInGallery(video, "video/mp4") },
                            modifier = Modifier
                                .weight(1f)
                                .height(44.dp)
                                .testTag("open_video_in_gallery_button"),
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = StudioEmerald,
                                contentColor = MaterialTheme.colorScheme.onSecondary
                            )
                        ) {
                            Icon(Icons.Rounded.PhotoLibrary, contentDescription = "Open in Gallery", modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(5.dp))
                            Text("Open in Gallery", style = MaterialTheme.typography.labelMedium)
                        }

                        FilledTonalButton(
                            onClick = { onShareFile(video, "video/mp4") },
                            modifier = Modifier
                                .weight(0.85f)
                                .height(44.dp)
                                .testTag("share_exported_video_button"),
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                            colors = ButtonDefaults.filledTonalButtonColors(
                                containerColor = MaterialTheme.colorScheme.primaryContainer,
                                contentColor = StudioAmber
                            )
                        ) {
                            Icon(Icons.Rounded.Share, contentDescription = "Share MP4", modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(5.dp))
                            Text("Share MP4", style = MaterialTheme.typography.labelMedium)
                        }
                    }

                    AndroidView(
                        factory = { ctx ->
                            VideoView(ctx).apply {
                                tag = video.localFile.absolutePath
                                setOnErrorListener { _, _, _ -> true }
                                setOnPreparedListener { mp ->
                                    mp.isLooping = false
                                    runCatching { seekTo(150) }
                                }
                                setOnClickListener {
                                    runCatching {
                                        if (isPlaying) pause() else start()
                                    }
                                }
                                if (video.localFile.exists()) {
                                    setVideoPath(video.localFile.absolutePath)
                                }
                            }
                        },
                        update = { vv ->
                            if (vv.tag != video.localFile.absolutePath && video.localFile.exists()) {
                                vv.tag = video.localFile.absolutePath
                                runCatching {
                                    vv.stopPlayback()
                                    vv.setVideoPath(video.localFile.absolutePath)
                                }
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(210.dp)
                            .clip(RoundedCornerShape(12.dp))
                    )
                }
            }
        }

        // 4. Last Exported Audio Card
        uiState.lastExportedWav?.let { wav ->
            val kb = wav.sizeBytes / 1024f
            Surface(
                color = MaterialTheme.colorScheme.surface,
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, StudioSky.copy(alpha = 0.45f))
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Audio Saved (Music/SlideAnimPro)", style = MaterialTheme.typography.titleSmall, color = StudioSky)
                        Text(
                            text = "${wav.displayName} (${"%.0f".format(kb)} KB)",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    FilledTonalButton(
                        onClick = { onShareFile(wav, "audio/wav") },
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Icon(Icons.Rounded.Share, contentDescription = "Share WAV", modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Share", style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
        }
    }
}

@Composable
private fun RangeStepperCard(
    label: String,
    value: Int,
    onMinus: () -> Unit,
    onPlus: () -> Unit,
    canMinus: Boolean,
    canPlus: Boolean,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        color = MaterialTheme.colorScheme.background,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 6.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            IconButton(onClick = onMinus, enabled = canMinus, modifier = Modifier.size(36.dp)) {
                Icon(Icons.Rounded.Remove, contentDescription = "Decrease $label")
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(value.toString(), fontFamily = JetBrainsMonoFamily, style = MaterialTheme.typography.titleMedium, color = StudioAmber)
            }
            IconButton(onClick = onPlus, enabled = canPlus, modifier = Modifier.size(36.dp)) {
                Icon(Icons.Rounded.Add, contentDescription = "Increase $label")
            }
        }
    }
}
