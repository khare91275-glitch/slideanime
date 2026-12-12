package com.example.ui.tabs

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
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.StudioSettings
import com.example.ui.StudioUiState
import com.example.ui.theme.StudioAmber
import com.example.ui.theme.StudioEmerald
import com.example.ui.theme.StudioRose
import com.example.ui.theme.StudioSky
import kotlin.math.roundToInt

@Composable
fun MixerTab(
    uiState: StudioUiState,
    onUpdateSettings: ((StudioSettings) -> StudioSettings) -> Unit,
    onTestSfx: (String) -> Unit,
    onPickBgm: () -> Unit,
    onClearBgm: () -> Unit
) {
    val settings = uiState.settings

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // 1. Procedural SFX Mixer Card
        Surface(
            color = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(16.dp),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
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
                    Icon(Icons.Rounded.GraphicEq, contentDescription = null, tint = StudioSky, modifier = Modifier.size(18.dp))
                    Text(
                        text = "SFX MIXER (SYNTHESIZED STUDIO TONES)",
                        style = MaterialTheme.typography.titleSmall,
                        color = StudioSky
                    )
                }

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        SfxToggleTile(
                            label = "Whoosh",
                            checked = settings.sfxWhoosh,
                            onChecked = { c -> onUpdateSettings { it.copy(sfxWhoosh = c) } },
                            onPreview = { onTestSfx("whoosh") },
                            modifier = Modifier.weight(1f)
                        )
                        SfxToggleTile(
                            label = "Option Pop",
                            checked = settings.sfxPop,
                            onChecked = { c -> onUpdateSettings { it.copy(sfxPop = c) } },
                            onPreview = { onTestSfx("pop") },
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        SfxToggleTile(
                            label = "Clock Tick",
                            checked = settings.sfxTick,
                            onChecked = { c -> onUpdateSettings { it.copy(sfxTick = c) } },
                            onPreview = { onTestSfx("tick") },
                            modifier = Modifier.weight(1f)
                        )
                        SfxToggleTile(
                            label = "Quiz Ding",
                            checked = settings.sfxDing,
                            onChecked = { c -> onUpdateSettings { it.copy(sfxDing = c) } },
                            onPreview = { onTestSfx("ding") },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                SliderWithHeader(
                    title = "SFX Volume",
                    valueLabel = "${(settings.sfxVol * 100).roundToInt()}%",
                    value = settings.sfxVol,
                    valueRange = 0f..1f,
                    accent = StudioEmerald,
                    onValueChange = { v -> onUpdateSettings { it.copy(sfxVol = v) } }
                )
            }
        }

        // 2. Background Music (BGM) with Auto-Ducking Card
        Surface(
            color = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(16.dp),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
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
                    Icon(Icons.Rounded.MusicNote, contentDescription = null, tint = StudioAmber, modifier = Modifier.size(18.dp))
                    Text(
                        text = "BACKGROUND MUSIC (AUTO-DUCKING)",
                        style = MaterialTheme.typography.titleSmall,
                        color = StudioAmber
                    )
                }

                Surface(
                    color = MaterialTheme.colorScheme.background,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            Icons.Rounded.AudioFile,
                            contentDescription = null,
                            tint = if (settings.bgmName != null) StudioAmber else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp)
                        )
                        Text(
                            text = settings.bgmName ?: "No BGM selected (Optional)",
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (settings.bgmName != null) StudioAmber else MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        FilledTonalButton(
                            onClick = onPickBgm,
                            modifier = Modifier
                                .height(40.dp)
                                .testTag("upload_bgm_button"),
                            contentPadding = PaddingValues(horizontal = 12.dp),
                            colors = ButtonDefaults.filledTonalButtonColors(
                                containerColor = MaterialTheme.colorScheme.primaryContainer,
                                contentColor = StudioAmber
                            )
                        ) {
                            Text("Upload", style = MaterialTheme.typography.labelMedium)
                        }
                        if (settings.bgmPath != null) {
                            IconButton(
                                onClick = onClearBgm,
                                modifier = Modifier.size(40.dp)
                            ) {
                                Icon(Icons.Rounded.Close, contentDescription = "Clear BGM", tint = StudioRose)
                            }
                        }
                    }
                }

                SliderWithHeader(
                    title = "BGM Volume",
                    valueLabel = "${(settings.bgmVol * 100).roundToInt()}%",
                    value = settings.bgmVol,
                    valueRange = 0.04f..0.30f,
                    accent = StudioAmber,
                    onValueChange = { v -> onUpdateSettings { it.copy(bgmVol = v) } }
                )

                Text(
                    text = "Voice chalne par BGM automatically 45% par smoothly duck ho jata hai (Preview & Export dono mein).",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun SfxToggleTile(
    label: String,
    checked: Boolean,
    onChecked: (Boolean) -> Unit,
    onPreview: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        color = MaterialTheme.colorScheme.background,
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 2.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Checkbox(
                checked = checked,
                onCheckedChange = onChecked,
                colors = CheckboxDefaults.colors(checkedColor = StudioEmerald)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.weight(1f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            IconButton(
                onClick = onPreview,
                modifier = Modifier.size(36.dp)
            ) {
                Icon(
                    Icons.Rounded.PlayArrow,
                    contentDescription = "Preview $label",
                    tint = StudioSky,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}
