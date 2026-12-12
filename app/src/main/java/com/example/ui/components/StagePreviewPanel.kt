package com.example.ui.components

import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.PlaybackMode
import com.example.data.QuickPreset
import com.example.data.ZoneItem
import com.example.data.ZoneType
import com.example.engine.SlideFrameRenderer
import com.example.ui.StudioUiState
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.StudioAmber
import com.example.ui.theme.StudioEmerald
import com.example.ui.theme.StudioRose
import kotlin.math.abs

private enum class DragAction { MOVE, NW, N, NE, E, SE, S, SW, W }

@Composable
fun StagePreviewPanel(
    uiState: StudioUiState,
    renderer: SlideFrameRenderer,
    getSlideBitmap: (String) -> Bitmap?,
    onToggleEditZones: () -> Unit,
    onSelectZone: (String?) -> Unit,
    onUpdateZoneBounds: (String, Float, Float, Float, Float) -> Unit,
    onCommitZoneChange: () -> Unit,
    onAddZone: (ZoneType) -> Unit,
    onDeleteSelectedZone: () -> Unit,
    onCopyZonesNext: () -> Unit,
    onClearZones: () -> Unit,
    onApplyPreset: (QuickPreset) -> Unit,
    modifier: Modifier = Modifier
) {
    val activeSlide = uiState.activeSlide
    val latestSlide by rememberUpdatedState(activeSlide)
    val latestEditMode by rememberUpdatedState(uiState.editZonesMode)
    val latestPlaybackMode by rememberUpdatedState(uiState.playbackMode)
    val latestSelectedZoneId by rememberUpdatedState(uiState.selectedZoneId)

    // Reusable 1280x720 offscreen frame buffer for live Compose rendering
    val previewBuffer = remember {
        Bitmap.createBitmap(SlideFrameRenderer.WIDTH, SlideFrameRenderer.HEIGHT, Bitmap.Config.ARGB_8888)
    }
    val previewCanvas = remember(previewBuffer) { AndroidCanvas(previewBuffer) }
    DisposableEffect(previewBuffer) {
        onDispose {
            if (!previewBuffer.isRecycled) previewBuffer.recycle()
        }
    }

    Surface(
        modifier = modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier.padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Stage Status Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    val dotColor = when (uiState.playbackMode) {
                        PlaybackMode.REC_VOICE -> StudioRose
                        PlaybackMode.PLAY_SLIDE -> StudioAmber
                        PlaybackMode.EXPORT -> StudioRose
                        PlaybackMode.IDLE -> StudioEmerald
                    }
                    val statusText = when (uiState.playbackMode) {
                        PlaybackMode.REC_VOICE -> "REC"
                        PlaybackMode.PLAY_SLIDE -> "Playing"
                        PlaybackMode.EXPORT -> "Exporting"
                        PlaybackMode.IDLE -> "Zero-Line"
                    }
                    Surface(
                        color = MaterialTheme.colorScheme.background,
                        shape = RoundedCornerShape(8.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(dotColor)
                            )
                            Text(
                                text = statusText,
                                style = MaterialTheme.typography.labelMedium,
                                color = dotColor
                            )
                        }
                    }

                    Text(
                        text = "${uiState.activeIdx + 1}/${uiState.slides.size}",
                        fontFamily = JetBrainsMonoFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp,
                        color = StudioAmber
                    )

                    val isLocked = activeSlide?.locked == true
                    Surface(
                        color = if (isLocked) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
                        shape = RoundedCornerShape(999.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Icon(
                                imageVector = if (isLocked) Icons.Rounded.Lock else Icons.Rounded.LockOpen,
                                contentDescription = if (isLocked) "Slide locked" else "Slide draft",
                                tint = if (isLocked) StudioEmerald else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(12.dp)
                            )
                            Text(
                                text = if (isLocked) "Locked" else "Draft",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (isLocked) StudioEmerald else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                FilledTonalButton(
                    onClick = onToggleEditZones,
                    modifier = Modifier.testTag("toggle_edit_zones_button"),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = if (uiState.editZonesMode) StudioAmber else MaterialTheme.colorScheme.surfaceContainerHigh,
                        contentColor = if (uiState.editZonesMode) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface
                    )
                ) {
                    Icon(
                        imageVector = if (uiState.editZonesMode) Icons.Rounded.Check else Icons.Rounded.Edit,
                        contentDescription = "Edit zones",
                        modifier = Modifier.size(15.dp)
                    )
                    Spacer(Modifier.width(5.dp))
                    Text(
                        text = if (uiState.editZonesMode) "Done" else "Edit Zones",
                        style = MaterialTheme.typography.labelMedium
                    )
                }
            }

            // 16:9 Interactive Zero-Line Preview Canvas
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(16f / 9f)
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color.Black)
                    .border(
                        width = if (uiState.editZonesMode) 2.dp else 1.dp,
                        color = if (uiState.editZonesMode) StudioAmber else MaterialTheme.colorScheme.outline,
                        shape = RoundedCornerShape(12.dp)
                    )
                    .pointerInput(Unit) {
                        detectTapGestures { offset ->
                            if (!latestEditMode || latestPlaybackMode != PlaybackMode.IDLE) return@detectTapGestures
                            val slide = latestSlide ?: return@detectTapGestures
                            val nx = (offset.x / size.width).coerceIn(0f, 1f)
                            val ny = (offset.y / size.height).coerceIn(0f, 1f)
                            val hit = slide.zones.lastOrNull { z ->
                                nx >= z.x && nx <= z.x + z.w && ny >= z.y && ny <= z.y + z.h
                            }
                            onSelectZone(hit?.id)
                        }
                    }
                    .pointerInput(Unit) {
                        var activeDragZone: ZoneItem? = null
                        var dragAction: DragAction? = null
                        var startNx = 0f
                        var startNy = 0f
                        var origX = 0f
                        var origY = 0f
                        var origW = 0f
                        var origH = 0f

                        detectDragGestures(
                            onDragStart = { startOffset ->
                                if (!latestEditMode || latestPlaybackMode != PlaybackMode.IDLE) return@detectDragGestures
                                val slide = latestSlide ?: return@detectDragGestures
                                val nx = (startOffset.x / size.width).coerceIn(0f, 1f)
                                val ny = (startOffset.y / size.height).coerceIn(0f, 1f)

                                val sel = slide.zones.firstOrNull { it.id == latestSelectedZoneId }
                                if (sel != null) {
                                    val handle = hitTestHandle(sel, nx, ny)
                                    if (handle != null) {
                                        activeDragZone = sel
                                        dragAction = handle
                                        startNx = nx
                                        startNy = ny
                                        origX = sel.x; origY = sel.y; origW = sel.w; origH = sel.h
                                        return@detectDragGestures
                                    }
                                }

                                val hit = slide.zones.lastOrNull { z ->
                                    nx >= z.x && nx <= z.x + z.w && ny >= z.y && ny <= z.y + z.h
                                }
                                if (hit != null) {
                                    onSelectZone(hit.id)
                                    activeDragZone = hit
                                    dragAction = DragAction.MOVE
                                    startNx = nx
                                    startNy = ny
                                    origX = hit.x; origY = hit.y; origW = hit.w; origH = hit.h
                                } else {
                                    activeDragZone = null
                                    dragAction = null
                                }
                            },
                            onDrag = { change, _ ->
                                val z = activeDragZone ?: return@detectDragGestures
                                val action = dragAction ?: return@detectDragGestures
                                change.consume()
                                val nx = (change.position.x / size.width).coerceIn(0f, 1f)
                                val ny = (change.position.y / size.height).coerceIn(0f, 1f)
                                val dx = nx - startNx
                                val dy = ny - startNy

                                if (action == DragAction.MOVE) {
                                    val newX = (origX + dx).coerceIn(0f, (1f - origW).coerceAtLeast(0f))
                                    val newY = (origY + dy).coerceIn(0f, (1f - origH).coerceAtLeast(0f))
                                    onUpdateZoneBounds(z.id, newX, newY, origW, origH)
                                } else {
                                    var x1 = origX
                                    var y1 = origY
                                    var x2 = origX + origW
                                    var y2 = origY + origH
                                    if (action in listOf(DragAction.NW, DragAction.W, DragAction.SW)) {
                                        x1 = (origX + dx).coerceIn(0f, x2 - 0.04f)
                                    }
                                    if (action in listOf(DragAction.NE, DragAction.E, DragAction.SE)) {
                                        x2 = (origX + origW + dx).coerceIn(x1 + 0.04f, 1f)
                                    }
                                    if (action in listOf(DragAction.NW, DragAction.N, DragAction.NE)) {
                                        y1 = (origY + dy).coerceIn(0f, y2 - 0.04f)
                                    }
                                    if (action in listOf(DragAction.SW, DragAction.S, DragAction.SE)) {
                                        y2 = (origY + origH + dy).coerceIn(y1 + 0.04f, 1f)
                                    }
                                    onUpdateZoneBounds(z.id, x1, y1, x2 - x1, y2 - y1)
                                }
                            },
                            onDragEnd = {
                                if (activeDragZone != null) {
                                    activeDragZone = null
                                    dragAction = null
                                    onCommitZoneChange()
                                }
                            },
                            onDragCancel = {
                                activeDragZone = null
                                dragAction = null
                            }
                        )
                    }
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    if (activeSlide != null) {
                        val bmp = getSlideBitmap(activeSlide.imagePath)
                        val t = if (uiState.playbackMode == PlaybackMode.REC_VOICE) 0f else uiState.elapsedSec
                        val isPlaying = uiState.playbackMode == PlaybackMode.PLAY_SLIDE ||
                            uiState.playbackMode == PlaybackMode.EXPORT
                        val showOverlay = uiState.editZonesMode && uiState.playbackMode == PlaybackMode.IDLE

                        renderer.drawFrame(
                            canvas = previewCanvas,
                            slide = activeSlide,
                            slideBitmap = bmp,
                            settings = uiState.settings,
                            t = t,
                            slideIndex = uiState.activeIdx,
                            isPlaying = isPlaying,
                            particles = uiState.particles,
                            showZoneEditorOverlay = showOverlay,
                            selectedZoneId = uiState.selectedZoneId
                        )
                        drawImage(
                            image = previewBuffer.asImageBitmap(),
                            dstOffset = IntOffset.Zero,
                            dstSize = IntSize(size.width.toInt().coerceAtLeast(1), size.height.toInt().coerceAtLeast(1))
                        )
                    }
                }

                // Live Recording Badge
                if (uiState.playbackMode == PlaybackMode.REC_VOICE) {
                    Surface(
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(10.dp),
                        color = StudioRose,
                        shape = RoundedCornerShape(999.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(Color.White)
                            )
                            Text(
                                text = "REC ${"%.1f".format(uiState.recElapsedSec)}s",
                                color = Color.White,
                                fontFamily = JetBrainsMonoFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 11.sp
                            )
                        }
                    }
                }

                // 3-2-1 Countdown Overlay
                if (uiState.countdownNumber != null) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(MaterialTheme.colorScheme.background.copy(alpha = 0.86f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                text = "GET READY - MIC LIVE IN",
                                style = MaterialTheme.typography.labelMedium,
                                color = StudioAmber
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = uiState.countdownNumber.toString(),
                                fontFamily = JetBrainsMonoFamily,
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 58.sp,
                                color = Color.White
                            )
                        }
                    }
                }
            }

            // Interactive Zone Editor Toolbar (ONLY when Edit Zones ON)
            if (uiState.editZonesMode) {
                ZoneEditorToolbar(
                    hasSelectedZone = uiState.selectedZoneId != null,
                    onAddZone = onAddZone,
                    onDeleteSelected = onDeleteSelectedZone,
                    onCopyNext = onCopyZonesNext,
                    onClearZones = onClearZones,
                    onApplyPreset = onApplyPreset
                )
            }
        }
    }
}

@Composable
private fun ZoneEditorToolbar(
    hasSelectedZone: Boolean,
    onAddZone: (ZoneType) -> Unit,
    onDeleteSelected: () -> Unit,
    onCopyNext: () -> Unit,
    onClearZones: () -> Unit,
    onApplyPreset: (QuickPreset) -> Unit
) {
    var presetMenuOpen by remember { mutableStateOf(false) }

    Surface(
        color = MaterialTheme.colorScheme.background,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, StudioAmber.copy(alpha = 0.45f))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = "Drag karke move aur corners se resize karo (Export mein ZERO lines!)",
                style = MaterialTheme.typography.bodySmall,
                color = StudioAmber
            )

            // Add Zone Row
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                ZoneType.entries.forEach { type ->
                    val tint = Color(type.colorInt)
                    OutlinedButton(
                        onClick = { onAddZone(type) },
                        modifier = Modifier.testTag("add_zone_${type.key}"),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                        border = BorderStroke(1.dp, tint.copy(alpha = 0.6f))
                    ) {
                        Text(
                            text = "+ ${type.label}",
                            style = MaterialTheme.typography.labelMedium,
                            color = tint
                        )
                    }
                }
            }

            // Action & Quick Preset Row
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                FilledTonalButton(
                    onClick = onDeleteSelected,
                    enabled = hasSelectedZone,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = MaterialTheme.colorScheme.errorContainer,
                        contentColor = MaterialTheme.colorScheme.onErrorContainer
                    )
                ) {
                    Icon(Icons.Rounded.Delete, contentDescription = "Delete zone", modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Delete", style = MaterialTheme.typography.labelMedium)
                }

                FilledTonalButton(
                    onClick = onCopyNext,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                ) {
                    Icon(Icons.Rounded.ContentCopy, contentDescription = "Copy zones to next slide", modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Copy Next", style = MaterialTheme.typography.labelMedium)
                }

                FilledTonalButton(
                    onClick = onClearZones,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                ) {
                    Icon(Icons.Rounded.CleaningServices, contentDescription = "Pure slide", modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Pure Slide", style = MaterialTheme.typography.labelMedium)
                }

                Box {
                    OutlinedButton(
                        onClick = { presetMenuOpen = true },
                        modifier = Modifier.testTag("zone_presets_button"),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                        border = BorderStroke(1.dp, StudioAmber.copy(alpha = 0.5f))
                    ) {
                        Icon(Icons.Rounded.AutoFixHigh, contentDescription = "Quick presets", tint = StudioAmber, modifier = Modifier.size(14.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Quick Presets", style = MaterialTheme.typography.labelMedium, color = StudioAmber)
                    }
                    DropdownMenu(
                        expanded = presetMenuOpen,
                        onDismissRequest = { presetMenuOpen = false }
                    ) {
                        QuickPreset.entries.forEach { preset ->
                            DropdownMenuItem(
                                text = { Text(preset.title, style = MaterialTheme.typography.bodyMedium) },
                                onClick = {
                                    presetMenuOpen = false
                                    onApplyPreset(preset)
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun hitTestHandle(z: ZoneItem, nx: Float, ny: Float): DragAction? {
    val tolX = 0.045f
    val tolY = 0.065f
    val handles = listOf(
        DragAction.NW to (z.x to z.y),
        DragAction.N to (z.x + z.w / 2f to z.y),
        DragAction.NE to (z.x + z.w to z.y),
        DragAction.E to (z.x + z.w to z.y + z.h / 2f),
        DragAction.SE to (z.x + z.w to z.y + z.h),
        DragAction.S to (z.x + z.w / 2f to z.y + z.h),
        DragAction.SW to (z.x to z.y + z.h),
        DragAction.W to (z.x to z.y + z.h / 2f)
    )
    return handles.firstOrNull { (_, pt) ->
        abs(nx - pt.first) <= tolX && abs(ny - pt.second) <= tolY
    }?.first
}
