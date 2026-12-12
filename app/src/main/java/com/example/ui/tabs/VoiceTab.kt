package com.example.ui.tabs

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.PlaybackMode
import com.example.data.StudioSettings
import com.example.ui.StudioUiState
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.StudioAmber
import com.example.ui.theme.StudioEmerald
import com.example.ui.theme.StudioRose
import com.example.ui.theme.StudioSky
import kotlin.math.roundToInt

@Composable
fun VoiceTab(
    uiState: StudioUiState,
    onUpdateNotes: (String) -> Unit,
    onSetVoiceSpeed: (Float) -> Unit,
    onUpdateSettings: ((StudioSettings) -> StudioSettings) -> Unit,
    onListenVoice: () -> Unit,
    onRetakeVoice: () -> Unit,
    onDeleteVoice: () -> Unit,
    onSaveSlideAudio: () -> Unit,
    onSaveSlideVideo: () -> Unit,
    onRunAiCoach: () -> Unit
) {
    val activeSlide = uiState.activeSlide
    val settings = uiState.settings
    val speed = activeSlide?.voiceSpeed ?: 1.06f
    val hasVoice = !activeSlide?.voicePath.isNullOrBlank()

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // 1. Speaker Script / Notes Box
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
                Text(
                    text = "SPEAKER SCRIPT / NOTES (HIDDEN ON EXPORT)",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = activeSlide?.notes ?: "",
                    onValueChange = onUpdateNotes,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("speaker_notes_input"),
                    placeholder = {
                        Text(
                            "Yahan apni bolne wali line likh sakte ho — export par nahi dikhega...",
                            style = MaterialTheme.typography.bodySmall
                        )
                    },
                    minLines = 2,
                    maxLines = 4,
                    shape = RoundedCornerShape(12.dp),
                    textStyle = MaterialTheme.typography.bodyMedium
                )
            }
        }

        // 2. Voice Options, Live Mic Level & Pitch-Safe Speed Card
        Surface(
            color = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(16.dp),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (uiState.playbackMode == PlaybackMode.REC_VOICE) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = "MIC LIVE",
                            style = MaterialTheme.typography.labelSmall,
                            color = StudioRose
                        )
                        LinearProgressIndicator(
                            progress = { uiState.micLevel.coerceIn(0f, 1f) },
                            modifier = Modifier
                                .weight(1f)
                                .height(8.dp)
                                .clip(RoundedCornerShape(999.dp)),
                            color = if (uiState.micLevel > 0.85f) StudioRose else StudioEmerald,
                            trackColor = MaterialTheme.colorScheme.background
                        )
                        Text(
                            text = "${"%.1f".format(uiState.recElapsedSec)}s",
                            fontFamily = JetBrainsMonoFamily,
                            style = MaterialTheme.typography.labelSmall,
                            color = StudioRose
                        )
                    }
                }

                ToggleRow(
                    title = "3-2-1 Countdown Before Recording",
                    checked = settings.countdownEnabled,
                    tint = StudioAmber,
                    onCheckedChange = { c -> onUpdateSettings { it.copy(countdownEnabled = c) } }
                )
                ToggleRow(
                    title = "Voice-Driven Auto-Timing",
                    checked = settings.autoSyncTiming,
                    tint = StudioEmerald,
                    onCheckedChange = { c -> onUpdateSettings { it.copy(autoSyncTiming = c) } }
                )
                ToggleRow(
                    title = "85Hz HPF + Studio Punch Polish",
                    checked = settings.voicePolish,
                    tint = StudioSky,
                    onCheckedChange = { c -> onUpdateSettings { it.copy(voicePolish = c) } }
                )

                // Pitch-Safe Speed Controls
                Surface(
                    color = MaterialTheme.colorScheme.background,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Pitch-Safe Speed (Smooth WSOLA)", style = MaterialTheme.typography.titleSmall)
                            Text(
                                text = "${"%.2f".format(speed)}x",
                                fontFamily = JetBrainsMonoFamily,
                                style = MaterialTheme.typography.titleSmall,
                                color = StudioAmber
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            listOf(1.00f, 1.06f, 1.10f, 1.12f).forEach { chipSpeed ->
                                val selected = kotlin.math.abs(speed - chipSpeed) < 0.006f
                                FilterChip(
                                    selected = selected,
                                    onClick = { onSetVoiceSpeed(chipSpeed) },
                                    label = {
                                        Text(
                                            text = "${"%.2f".format(chipSpeed)}x",
                                            fontFamily = JetBrainsMonoFamily,
                                            style = MaterialTheme.typography.labelSmall
                                        )
                                    },
                                    modifier = Modifier.weight(1f),
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = StudioAmber,
                                        selectedLabelColor = MaterialTheme.colorScheme.onPrimary
                                    )
                                )
                            }
                        }
                        Slider(
                            value = speed,
                            onValueChange = { v -> onSetVoiceSpeed((v * 100f).roundToInt() / 100f) },
                            valueRange = 1.00f..1.15f,
                            colors = SliderDefaults.colors(
                                thumbColor = StudioAmber,
                                activeTrackColor = StudioAmber
                            )
                        )
                    }
                }
            }
        }

        // 3. Saved Voice Strip
        if (hasVoice && activeSlide != null && uiState.playbackMode != PlaybackMode.REC_VOICE) {
            val eff = activeSlide.voiceDuration / speed
            Surface(
                color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f),
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, StudioEmerald.copy(alpha = 0.45f))
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(Icons.Rounded.Mic, contentDescription = null, tint = StudioEmerald, modifier = Modifier.size(16.dp))
                        Text(
                            text = "Saved (${"%.1f".format(activeSlide.voiceDuration)}s -> ${"%.1f".format(eff)}s @ ${"%.2f".format(speed)}x)",
                            style = MaterialTheme.typography.titleSmall,
                            color = StudioEmerald
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        FilledTonalButton(
                            onClick = onListenVoice,
                            modifier = Modifier
                                .weight(1.1f)
                                .height(44.dp)
                                .testTag("listen_voice_button"),
                            contentPadding = PaddingValues(horizontal = 6.dp)
                        ) {
                            Icon(Icons.Rounded.VolumeUp, contentDescription = "Listen pitch safe", modifier = Modifier.size(15.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Listen", style = MaterialTheme.typography.labelSmall)
                        }
                        FilledTonalButton(
                            onClick = onSaveSlideAudio,
                            enabled = !uiState.wavExportBusy,
                            modifier = Modifier
                                .weight(1.1f)
                                .height(44.dp)
                                .testTag("voice_tab_save_wav_button"),
                            contentPadding = PaddingValues(horizontal = 6.dp),
                            colors = ButtonDefaults.filledTonalButtonColors(
                                containerColor = MaterialTheme.colorScheme.secondaryContainer,
                                contentColor = StudioEmerald
                            )
                        ) {
                            Icon(Icons.Rounded.Download, contentDescription = "Save slide audio", modifier = Modifier.size(15.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Save WAV", style = MaterialTheme.typography.labelSmall)
                        }
                        FilledTonalButton(
                            onClick = onRetakeVoice,
                            modifier = Modifier
                                .weight(1f)
                                .height(44.dp),
                            contentPadding = PaddingValues(horizontal = 6.dp),
                            colors = ButtonDefaults.filledTonalButtonColors(
                                containerColor = MaterialTheme.colorScheme.primaryContainer,
                                contentColor = StudioAmber
                            )
                        ) {
                            Icon(Icons.Rounded.Refresh, contentDescription = "Retake voice", modifier = Modifier.size(15.dp))
                            Spacer(Modifier.width(3.dp))
                            Text("Retake", style = MaterialTheme.typography.labelSmall)
                        }
                        FilledTonalButton(
                            onClick = onDeleteVoice,
                            modifier = Modifier
                                .weight(0.65f)
                                .height(44.dp),
                            contentPadding = PaddingValues(horizontal = 4.dp),
                            colors = ButtonDefaults.filledTonalButtonColors(
                                containerColor = MaterialTheme.colorScheme.errorContainer,
                                contentColor = StudioRose
                            )
                        ) {
                            Icon(Icons.Rounded.Delete, contentDescription = "Delete voice", modifier = Modifier.size(16.dp))
                        }
                    }

                    Button(
                        onClick = onSaveSlideVideo,
                        enabled = uiState.exportProgress == null && !uiState.wavExportBusy,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(44.dp)
                            .testTag("voice_tab_save_mp4_button"),
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = StudioEmerald,
                            contentColor = MaterialTheme.colorScheme.onSecondary
                        )
                    ) {
                        Icon(Icons.Rounded.Movie, contentDescription = "Save this slide Audio + Video MP4 to Gallery", modifier = Modifier.size(17.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Save Slide MP4 (Audio + Animated Video -> Gallery)", style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
        }

        // 4. 6-Point Voice Gatekeeper & AI Pronunciation Coach Card
        if (hasVoice && activeSlide != null) {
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
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(Icons.Rounded.Shield, contentDescription = null, tint = StudioEmerald, modifier = Modifier.size(18.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "6-Point Voice Gatekeeper & AI Coach",
                                style = MaterialTheme.typography.titleSmall
                            )
                            Text(
                                text = "4 instant acoustic checks + Gemini pronunciation & tone coach",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    // 4 Instant Acoustic Checks (2x2 Grid)
                    if (activeSlide.acousticChecks.isNotEmpty()) {
                        activeSlide.acousticChecks.chunked(2).forEach { row ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                row.forEach { check ->
                                    Surface(
                                        modifier = Modifier.weight(1f),
                                        color = if (check.pass) MaterialTheme.colorScheme.background else MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.45f),
                                        shape = RoundedCornerShape(10.dp),
                                        border = BorderStroke(
                                            1.dp,
                                            if (check.pass) StudioEmerald.copy(alpha = 0.4f) else StudioRose.copy(alpha = 0.5f)
                                        )
                                    ) {
                                        Column(modifier = Modifier.padding(10.dp)) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Text(check.name, style = MaterialTheme.typography.labelMedium)
                                                Icon(
                                                    imageVector = if (check.pass) Icons.Rounded.CheckCircle else Icons.Rounded.Warning,
                                                    contentDescription = if (check.pass) "Pass" else "Warning",
                                                    tint = if (check.pass) StudioEmerald else StudioRose,
                                                    modifier = Modifier.size(15.dp)
                                                )
                                            }
                                            Spacer(Modifier.height(2.dp))
                                            Text(
                                                text = check.valueText,
                                                fontFamily = JetBrainsMonoFamily,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = if (check.pass) StudioEmerald else StudioRose
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // AI Pronunciation & Tone Coach Trigger
                    Button(
                        onClick = onRunAiCoach,
                        enabled = !uiState.aiCoachBusy,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("ai_pronunciation_coach_button"),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = StudioAmber,
                            contentColor = MaterialTheme.colorScheme.onPrimary
                        )
                    ) {
                        if (uiState.aiCoachBusy) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.onPrimary
                            )
                            Spacer(Modifier.width(8.dp))
                            Text("AI Listening & Analyzing...", style = MaterialTheme.typography.labelLarge)
                        } else {
                            Icon(Icons.Rounded.Psychology, contentDescription = "AI Coach", modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("AI Pronunciation & Tone Check", style = MaterialTheme.typography.labelLarge)
                        }
                    }

                    // AI Coach Result Box
                    activeSlide.aiCheck?.let { a ->
                        val isPass = a.verdict.equals("PASS", ignoreCase = true)
                        Surface(
                            color = if (isPass) MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.5f)
                            else MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, if (isPass) StudioEmerald else StudioAmber)
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = if (isPass) "PASS — LOCK KARO" else "RETAKE SUGGESTED",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = if (isPass) StudioEmerald else StudioAmber
                                    )
                                    Text(
                                        text = "AI Score: ${a.score}/100",
                                        fontFamily = JetBrainsMonoFamily,
                                        style = MaterialTheme.typography.titleSmall,
                                        color = StudioAmber
                                    )
                                }
                                Text("Pronunciation: ${a.pronunciation}", style = MaterialTheme.typography.bodySmall)
                                Text("Tone: ${a.tone}", style = MaterialTheme.typography.bodySmall)
                                if (a.missedWords.isNotEmpty()) {
                                    Text(
                                        text = "Missed/Unclear: ${a.missedWords.joinToString(", ")}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = StudioRose
                                    )
                                }
                                Text(
                                    text = "Sudhaar Guide: ${a.sudhaarGuide}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = StudioAmber
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
