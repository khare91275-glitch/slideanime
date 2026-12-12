package com.example.ui.tabs

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.data.AccentTheme
import com.example.data.AnimationStyle
import com.example.data.ColorPalettePreset
import com.example.data.EntranceTransition
import com.example.data.SlideType
import com.example.data.StudioSettings
import com.example.data.parseHexColorSafe
import com.example.ui.StudioUiState
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.StudioAmber
import com.example.ui.theme.StudioEmerald
import com.example.ui.theme.StudioSky
import kotlin.math.roundToInt

private val SWATCH_CHOICES = listOf(
    "#FACC15", "#D97706", "#F97316", "#FB7185", "#DC2626", "#F43F5E",
    "#38BDF8", "#2563EB", "#06B6D4", "#10B981", "#059669", "#22C55E",
    "#818CF8", "#A855F7", "#E879F9", "#FDE047", "#FFFFFF", "#F472B6"
)

@Composable
fun AnimateTab(
    uiState: StudioUiState,
    onAiDetectSingle: () -> Unit,
    onAiDetectAll: () -> Unit,
    onSetSlideType: (SlideType) -> Unit,
    onSetSlideStyle: (AnimationStyle) -> Unit,
    onSetSlideTransition: (EntranceTransition) -> Unit,
    onSetSlideDuration: (Float) -> Unit,
    onSetSlideCountdown: (Int) -> Unit,
    onApplyColorPalette: (ColorPalettePreset) -> Unit,
    onUpdateSettings: ((StudioSettings) -> StudioSettings) -> Unit
) {
    val activeSlide = uiState.activeSlide
    val settings = uiState.settings
    var colorPickerTarget by remember { mutableStateOf<String?>(null) }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // 1. Smart AI Auto-Detect Card (Firebase AI Logic Gemini Vision)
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
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "SMART AI AUTO-DETECT",
                        style = MaterialTheme.typography.titleSmall,
                        color = StudioAmber
                    )
                    Text(
                        text = "Gemini Vision",
                        style = MaterialTheme.typography.labelSmall,
                        color = StudioEmerald
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = onAiDetectSingle,
                        enabled = !uiState.aiDetectBusy,
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("ai_detect_single_button"),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = StudioAmber,
                            contentColor = MaterialTheme.colorScheme.onPrimary
                        )
                    ) {
                        if (uiState.aiDetectBusy) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.onPrimary
                            )
                        } else {
                            Icon(Icons.Rounded.AutoAwesome, contentDescription = "Detect this slide", modifier = Modifier.size(16.dp))
                        }
                        Spacer(Modifier.width(6.dp))
                        Text("This Slide", style = MaterialTheme.typography.labelLarge)
                    }

                    FilledTonalButton(
                        onClick = onAiDetectAll,
                        enabled = !uiState.aiDetectBusy,
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("ai_detect_all_button"),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                            contentColor = StudioAmber
                        )
                    ) {
                        Icon(Icons.Rounded.Bolt, contentDescription = "Detect all slides", modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("ALL Slides", style = MaterialTheme.typography.labelLarge)
                    }
                }

                uiState.aiDetectStatus?.let { msg ->
                    Surface(
                        color = MaterialTheme.colorScheme.background,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                    ) {
                        Text(
                            text = msg,
                            style = MaterialTheme.typography.bodySmall,
                            color = StudioEmerald,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(10.dp)
                        )
                    }
                }
            }
        }

        // 2. Variety Engine & Highlight Colors Card
        Surface(
            color = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(16.dp),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = "VARIETY ENGINE (MONETIZATION SAFE)",
                    style = MaterialTheme.typography.titleSmall,
                    color = StudioEmerald
                )

                // Slide Type Selector
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    SlideType.entries.forEach { st ->
                        val selected = activeSlide?.type == st
                        FilterChip(
                            selected = selected,
                            onClick = { onSetSlideType(st) },
                            label = {
                                Text(
                                    text = st.title,
                                    style = MaterialTheme.typography.labelMedium
                                )
                            },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("slide_type_${st.code}"),
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = StudioAmber,
                                selectedLabelColor = MaterialTheme.colorScheme.onPrimary
                            )
                        )
                    }
                }

                // Subject Accent Theme Dropdown
                StudioDropdownField(
                    label = "Subject Accent Theme",
                    selectedText = settings.accentTheme.displayName,
                    items = AccentTheme.entries.map { it to it.displayName },
                    onSelect = { theme -> onUpdateSettings { it.copy(accentTheme = theme) } }
                )

                // 5 Zero-Line Animation Styles Dropdown
                StudioDropdownField(
                    label = "Zero-Line Animation Style",
                    selectedText = (activeSlide?.style ?: AnimationStyle.COMBO).displayName,
                    items = AnimationStyle.entries.map { it to it.displayName },
                    onSelect = onSetSlideStyle
                )

                // Custom Multi-Color Highlight Controls
                Surface(
                    color = MaterialTheme.colorScheme.background,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, StudioAmber.copy(alpha = 0.35f))
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(Icons.Rounded.Palette, contentDescription = null, tint = StudioAmber, modifier = Modifier.size(15.dp))
                                Text("Highlight Colors", style = MaterialTheme.typography.labelMedium, color = StudioAmber)
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                ColorPalettePreset.entries.forEach { preset ->
                                    OutlinedButton(
                                        onClick = { onApplyColorPalette(preset) },
                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                                        modifier = Modifier.height(30.dp)
                                    ) {
                                        Text(preset.label, style = MaterialTheme.typography.labelSmall)
                                    }
                                }
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            ColorSwatchChip("Question", settings.qColor, Modifier.weight(1f)) { colorPickerTarget = "q" }
                            ColorSwatchChip("Options", settings.optColor, Modifier.weight(1f)) { colorPickerTarget = "opt" }
                            ColorSwatchChip("Answer", settings.ansColor, Modifier.weight(1f)) { colorPickerTarget = "ans" }
                            ColorSwatchChip("Explain", settings.expColor, Modifier.weight(1f)) { colorPickerTarget = "exp" }
                        }

                        ToggleRow(
                            title = "High-Contrast Rim (Light Slides Fix)",
                            checked = settings.highContrastRim,
                            tint = StudioEmerald,
                            onCheckedChange = { c -> onUpdateSettings { it.copy(highContrastRim = c) } }
                        )
                    }
                }

                // 4 Entrance Transitions + Auto-Vary
                StudioDropdownField(
                    label = "Slide Entrance Transition",
                    selectedText = (activeSlide?.transition ?: EntranceTransition.FADEZOOM).displayName,
                    items = EntranceTransition.entries.map { it to it.displayName },
                    onSelect = onSetSlideTransition
                )

                Surface(
                    color = MaterialTheme.colorScheme.background,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, StudioAmber.copy(alpha = 0.35f))
                ) {
                    Box(modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)) {
                        ToggleRow(
                            title = "Auto-Vary Style & Transitions",
                            checked = settings.autoVary,
                            tint = StudioAmber,
                            onCheckedChange = { c -> onUpdateSettings { it.copy(autoVary = c) } }
                        )
                    }
                }

                // Timing & Visual Sliders
                Surface(
                    color = MaterialTheme.colorScheme.background,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        val dur = activeSlide?.duration ?: 12f
                        SliderWithHeader(
                            title = "Slide Duration",
                            valueLabel = "${"%.1f".format(dur)}s",
                            value = dur,
                            valueRange = 4f..60f,
                            accent = StudioAmber,
                            onValueChange = { onSetSlideDuration((it * 2f).roundToInt() / 2f) }
                        )

                        // Countdown Timer 0s / 3s / 5s
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Countdown Timer", style = MaterialTheme.typography.bodyMedium)
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                listOf(0 to "Off", 3 to "3s", 5 to "5s").forEach { (sec, lbl) ->
                                    FilterChip(
                                        selected = (activeSlide?.countdownSec ?: 5) == sec,
                                        onClick = { onSetSlideCountdown(sec) },
                                        label = { Text(lbl, style = MaterialTheme.typography.labelSmall) }
                                    )
                                }
                            }
                        }

                        SliderWithHeader(
                            title = "Edge Feather",
                            valueLabel = "${settings.edgeFeather}px",
                            value = settings.edgeFeather.toFloat(),
                            valueRange = 0f..35f,
                            accent = StudioSky,
                            onValueChange = { v -> onUpdateSettings { it.copy(edgeFeather = v.roundToInt()) } }
                        )

                        SliderWithHeader(
                            title = "Animation Punch / Glow",
                            valueLabel = "${(settings.glowIntensity * 100).roundToInt()}%",
                            value = settings.glowIntensity * 100f,
                            valueRange = 40f..150f,
                            accent = StudioEmerald,
                            onValueChange = { v ->
                                val stepped = ((v / 5f).roundToInt() * 5) / 100f
                                onUpdateSettings { it.copy(glowIntensity = stepped) }
                            }
                        )

                        ToggleRow(
                            title = "Floating Bottom Timer Bar",
                            checked = settings.showBottomTimer,
                            tint = StudioAmber,
                            onCheckedChange = { c -> onUpdateSettings { it.copy(showBottomTimer = c) } }
                        )
                    }
                }
            }
        }
    }

    // Swatch Color Picker Dialog
    colorPickerTarget?.let { target ->
        val title = when (target) {
            "q" -> "Question Highlight Color"
            "opt" -> "Options Highlight Color"
            "ans" -> "Answer Highlight Color"
            else -> "Explanation Highlight Color"
        }
        AlertDialog(
            onDismissRequest = { colorPickerTarget = null },
            title = { Text(title, style = MaterialTheme.typography.titleMedium) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    SWATCH_CHOICES.chunked(6).forEach { row ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceEvenly
                        ) {
                            row.forEach { hex ->
                                val col = Color(parseHexColorSafe(hex, android.graphics.Color.YELLOW))
                                Box(
                                    modifier = Modifier
                                        .size(38.dp)
                                        .clip(CircleShape)
                                        .background(col)
                                        .border(2.dp, Color.White.copy(alpha = 0.6f), CircleShape)
                                        .clickable {
                                            onUpdateSettings { s ->
                                                when (target) {
                                                    "q" -> s.copy(qColor = hex)
                                                    "opt" -> s.copy(optColor = hex)
                                                    "ans" -> s.copy(ansColor = hex)
                                                    else -> s.copy(expColor = hex)
                                                }
                                            }
                                            colorPickerTarget = null
                                        }
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { colorPickerTarget = null }) {
                    Text("Close")
                }
            }
        )
    }
}

@Composable
private fun ColorSwatchChip(
    label: String,
    hex: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val swatchColor = Color(parseHexColorSafe(hex, android.graphics.Color.YELLOW))
    Surface(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick),
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier.padding(vertical = 8.dp, horizontal = 4.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(22.dp)
                    .clip(CircleShape)
                    .background(swatchColor)
                    .border(1.5.dp, Color.White.copy(alpha = 0.6f), CircleShape)
            )
            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurface)
        }
    }
}

@Composable
private fun <T> StudioDropdownField(
    label: String,
    selectedText: String,
    items: List<Pair<T, String>>,
    onSelect: (T) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            text = label.uppercase(),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Box {
            OutlinedButton(
                onClick = { expanded = true },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp),
                shape = RoundedCornerShape(12.dp),
                contentPadding = PaddingValues(horizontal = 12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = selectedText,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text("▾", color = StudioAmber)
                }
            }
            DropdownMenu(
                expanded = expanded,
                onDismissRequest = { expanded = false }
            ) {
                items.forEach { (item, name) ->
                    DropdownMenuItem(
                        text = { Text(name, style = MaterialTheme.typography.bodyMedium) },
                        onClick = {
                            expanded = false
                            onSelect(item)
                        }
                    )
                }
            }
        }
    }
}

@Composable
fun ToggleRow(
    title: String,
    checked: Boolean,
    tint: Color,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f)
        )
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = MaterialTheme.colorScheme.onPrimary,
                checkedTrackColor = tint
            )
        )
    }
}

@Composable
fun SliderWithHeader(
    title: String,
    valueLabel: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    accent: Color,
    onValueChange: (Float) -> Unit
) {
    Column {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(title, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
            Text(valueLabel, fontFamily = JetBrainsMonoFamily, style = MaterialTheme.typography.labelMedium, color = accent)
        }
        Slider(
            value = value.coerceIn(valueRange.start, valueRange.endInclusive),
            onValueChange = onValueChange,
            valueRange = valueRange,
            colors = SliderDefaults.colors(
                thumbColor = accent,
                activeTrackColor = accent
            )
        )
    }
}
