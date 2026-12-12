package com.example.ui.tabs

import android.graphics.Bitmap
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.material.icons.rounded.AddPhotoAlternate
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.SlideItem
import com.example.data.SlideType
import com.example.ui.StudioUiState
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.StudioAmber
import com.example.ui.theme.StudioEmerald
import com.example.ui.theme.StudioRose
import com.example.ui.theme.StudioSky

@Composable
fun SlidesTab(
    uiState: StudioUiState,
    getSlideBitmap: (String) -> Bitmap?,
    onPickPdf: () -> Unit,
    onPickImages: () -> Unit,
    onLoadDemoSlides: () -> Unit,
    onSelectSlide: (Int) -> Unit,
    onMoveSlide: (Int, Int) -> Unit,
    onDeleteSlide: (Int) -> Unit,
    onExportSlideVideo: (Int) -> Unit,
    onExportSlideAudio: (Int) -> Unit
) {
    val exportBusy = uiState.exportProgress != null || uiState.wavExportBusy

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Upload PDF / Images Card
        Surface(
            color = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(16.dp),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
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
                        Text(
                            text = "Upload PDF Deck ya Images",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "Multi-page PDF ya PNG/JPG slides select karo",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    FilledTonalButton(
                        onClick = onLoadDemoSlides,
                        modifier = Modifier.testTag("load_demo_slides_button"),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = MaterialTheme.colorScheme.primaryContainer,
                            contentColor = StudioAmber
                        )
                    ) {
                        Icon(Icons.Rounded.AutoAwesome, contentDescription = "Load demo slides", modifier = Modifier.size(15.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("2 Demo", style = MaterialTheme.typography.labelMedium)
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = onPickPdf,
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("upload_pdf_button"),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = StudioAmber,
                            contentColor = MaterialTheme.colorScheme.onPrimary
                        )
                    ) {
                        Icon(Icons.Rounded.PictureAsPdf, contentDescription = "Upload PDF", modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Upload PDF", style = MaterialTheme.typography.labelLarge)
                    }

                    FilledTonalButton(
                        onClick = onPickImages,
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("add_images_button"),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                            contentColor = MaterialTheme.colorScheme.onSurface
                        )
                    ) {
                        Icon(Icons.Rounded.AddPhotoAlternate, contentDescription = "Add images", modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Add Images", style = MaterialTheme.typography.labelLarge)
                    }
                }

                uiState.pdfImportProgress?.let { (page, total) ->
                    val frac = page.toFloat() / total.coerceAtLeast(1)
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "Converting Page $page / $total...",
                                style = MaterialTheme.typography.labelSmall,
                                color = StudioAmber
                            )
                            Text(
                                text = "${(frac * 100).toInt()}%",
                                style = MaterialTheme.typography.labelSmall,
                                color = StudioAmber
                            )
                        }
                        LinearProgressIndicator(
                            progress = { frac },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(RoundedCornerShape(999.dp)),
                            color = StudioAmber,
                            trackColor = MaterialTheme.colorScheme.background
                        )
                    }
                }
            }
        }

        // Filmstrip Slide List Card with Per-Slide MP4 & Audio Download
        Surface(
            color = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(16.dp),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Slides (${uiState.slides.size})",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "Har slide ka MP4 & Audio save karo",
                        style = MaterialTheme.typography.bodySmall,
                        color = StudioEmerald
                    )
                }

                uiState.slides.forEachIndexed { idx, slide ->
                    SlideFilmstripRow(
                        index = idx,
                        total = uiState.slides.size,
                        slide = slide,
                        isActive = idx == uiState.activeIdx,
                        exportBusy = exportBusy,
                        bitmap = getSlideBitmap(slide.imagePath),
                        onClick = { onSelectSlide(idx) },
                        onMoveUp = { onMoveSlide(idx, -1) },
                        onMoveDown = { onMoveSlide(idx, 1) },
                        onDelete = { onDeleteSlide(idx) },
                        onExportVideo = { onExportSlideVideo(idx) },
                        onExportAudio = { onExportSlideAudio(idx) }
                    )
                }
            }
        }
    }
}

@Composable
private fun SlideFilmstripRow(
    index: Int,
    total: Int,
    slide: SlideItem,
    isActive: Boolean,
    exportBusy: Boolean,
    bitmap: Bitmap?,
    onClick: () -> Unit,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onDelete: () -> Unit,
    onExportVideo: () -> Unit,
    onExportAudio: () -> Unit
) {
    val borderColor = when {
        isActive -> StudioAmber
        slide.locked -> StudioEmerald.copy(alpha = 0.5f)
        else -> MaterialTheme.colorScheme.outlineVariant
    }
    val bgColor = when {
        isActive -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
        slide.locked -> MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.35f)
        else -> MaterialTheme.colorScheme.background
    }

    val badgeColor = when (slide.type) {
        SlideType.Q -> StudioAmber
        SlideType.A -> StudioEmerald
        SlideType.I -> StudioSky
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .testTag("slide_item_$index"),
        color = bgColor,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(if (isActive) 1.5.dp else 1.dp, borderColor)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .width(72.dp)
                        .height(42.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(Color.Black)
                ) {
                    val imgBmp = remember(bitmap) { bitmap?.asImageBitmap() }
                    if (imgBmp != null) {
                        Image(
                            bitmap = imgBmp,
                            contentDescription = slide.name,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.matchParentSize()
                        )
                    }
                }

                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Surface(
                            color = badgeColor.copy(alpha = 0.2f),
                            shape = RoundedCornerShape(4.dp)
                        ) {
                            Text(
                                text = slide.type.code,
                                color = badgeColor,
                                style = MaterialTheme.typography.labelSmall,
                                modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                            )
                        }
                        Text(
                            text = "${index + 1}. ${slide.name}",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Spacer(Modifier.height(3.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "${"%.1f".format(slide.duration)}s",
                            fontFamily = JetBrainsMonoFamily,
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = "${slide.zones.size} zones",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (!slide.voicePath.isNullOrBlank()) {
                            Icon(
                                imageVector = Icons.Rounded.Mic,
                                contentDescription = "Voice recorded",
                                tint = StudioRose,
                                modifier = Modifier.size(14.dp)
                            )
                        }
                        if (slide.locked) {
                            Icon(
                                imageVector = Icons.Rounded.Lock,
                                contentDescription = "Locked",
                                tint = StudioEmerald,
                                modifier = Modifier.size(14.dp)
                            )
                        }
                    }
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = onMoveUp,
                        enabled = index > 0,
                        modifier = Modifier.size(34.dp)
                    ) {
                        Icon(
                            Icons.Rounded.KeyboardArrowUp,
                            contentDescription = "Move slide up",
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    IconButton(
                        onClick = onMoveDown,
                        enabled = index < total - 1,
                        modifier = Modifier.size(34.dp)
                    ) {
                        Icon(
                            Icons.Rounded.KeyboardArrowDown,
                            contentDescription = "Move slide down",
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    IconButton(
                        onClick = onDelete,
                        modifier = Modifier.size(34.dp)
                    ) {
                        Icon(
                            Icons.Rounded.Close,
                            contentDescription = "Delete slide",
                            tint = StudioRose,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }

            // Per-Slide Direct Download Bar (MP4 -> Phone Gallery, Audio -> Music)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                FilledTonalButton(
                    onClick = onExportVideo,
                    enabled = !exportBusy,
                    modifier = Modifier
                        .weight(1f)
                        .height(36.dp)
                        .testTag("download_slide_mp4_$index"),
                    shape = RoundedCornerShape(9.dp),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = MaterialTheme.colorScheme.secondaryContainer,
                        contentColor = StudioEmerald
                    )
                ) {
                    Icon(Icons.Rounded.Movie, contentDescription = "Download Slide ${index + 1} Audio + Video MP4", modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("MP4 (Audio+Video)", style = MaterialTheme.typography.labelSmall)
                }

                FilledTonalButton(
                    onClick = onExportAudio,
                    enabled = !exportBusy,
                    modifier = Modifier
                        .weight(1f)
                        .height(36.dp)
                        .testTag("download_slide_wav_$index"),
                    shape = RoundedCornerShape(9.dp),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = StudioAmber
                    )
                ) {
                    Icon(Icons.Rounded.Headphones, contentDescription = "Download Slide ${index + 1} Audio", modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Save Audio (.WAV)", style = MaterialTheme.typography.labelSmall)
                }
            }
        }
    }
}
