package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.TemplatePresets
import com.example.model.*
import kotlin.math.roundToInt

@Composable
fun ModeSwitchPill(
    mode: EditorMode,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isAdv = mode == EditorMode.ADVANCED
    val bgColor by animateColorAsState(
        targetValue = if (isAdv) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.primaryContainer,
        label = "mode_bg"
    )
    val contentColor by animateColorAsState(
        targetValue = if (isAdv) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.primary,
        label = "mode_fg"
    )
    Surface(
        onClick = onToggle,
        shape = RoundedCornerShape(50),
        color = bgColor,
        modifier = modifier
            .height(34.dp)
            .testTag("mode_switch_pill")
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
            modifier = Modifier.padding(horizontal = 10.dp)
        ) {
            Icon(
                imageVector = if (isAdv) Icons.Filled.Tune else Icons.Filled.AutoAwesome,
                contentDescription = "Switch Editor Mode",
                tint = contentColor,
                modifier = Modifier.size(15.dp)
            )
            Text(
                text = if (isAdv) "PRO" else "EASY",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                color = contentColor
            )
        }
    }
}

@Composable
fun ColorSwatchRow(
    selectedColorArgb: Long,
    onSelectColor: (Long) -> Unit,
    modifier: Modifier = Modifier
) {
    var showCustomPicker by remember { mutableStateOf(false) }

    LazyRow(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        contentPadding = PaddingValues(horizontal = 4.dp)
    ) {
        item {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surfaceVariant)
                    .border(1.5.dp, MaterialTheme.colorScheme.primary, CircleShape)
                    .clickable { showCustomPicker = true }
                    .testTag("custom_color_picker_btn"),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    Icons.Filled.Palette,
                    contentDescription = "Custom Color Picker",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
        items(TemplatePresets.colorSwatches) { swatch ->
            val selected = swatch == selectedColorArgb
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(Color(swatch))
                    .border(
                        width = if (selected) 3.dp else 1.dp,
                        color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                        shape = CircleShape
                    )
                    .clickable { onSelectColor(swatch) }
            )
        }
    }

    if (showCustomPicker) {
        CustomColorPickerDialog(
            initialColorArgb = if (selectedColorArgb != -1L) selectedColorArgb else 0xFF00E5FF,
            onDismiss = { showCustomPicker = false },
            onSelect = { chosen ->
                onSelectColor(chosen)
                showCustomPicker = false
            }
        )
    }
}

@Composable
fun CustomColorPickerDialog(
    initialColorArgb: Long,
    onDismiss: () -> Unit,
    onSelect: (Long) -> Unit
) {
    val hsvInit = remember(initialColorArgb) {
        FloatArray(3).also { android.graphics.Color.colorToHSV(initialColorArgb.toInt(), it) }
    }
    var hue by remember { mutableFloatStateOf(hsvInit[0]) }
    var sat by remember { mutableFloatStateOf(hsvInit[1].coerceAtLeast(0.1f)) }
    var value by remember { mutableFloatStateOf(hsvInit[2].coerceAtLeast(0.2f)) }

    val previewColorInt = remember(hue, sat, value) {
        android.graphics.Color.HSVToColor(255, floatArrayOf(hue, sat, value))
    }
    val hexString = remember(previewColorInt) {
        String.format("#%06X", 0xFFFFFF and previewColorInt)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Custom Color Picker") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(52.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color(previewColorInt))
                            .border(1.5.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(12.dp))
                    )
                    Column {
                        Text("Selected Color", style = MaterialTheme.typography.labelMedium)
                        Text(
                            text = hexString,
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }

                LabeledSlider(
                    label = "Hue",
                    value = hue,
                    valueRange = 0f..360f,
                    onValueChange = { hue = it },
                    valueFormatter = { "${it.roundToInt()}°" }
                )
                LabeledSlider(
                    label = "Saturation",
                    value = sat * 100f,
                    valueRange = 0f..100f,
                    onValueChange = { sat = it / 100f },
                    valueFormatter = { "${it.roundToInt()}%" }
                )
                LabeledSlider(
                    label = "Brightness",
                    value = value * 100f,
                    valueRange = 0f..100f,
                    onValueChange = { value = it / 100f },
                    valueFormatter = { "${it.roundToInt()}%" }
                )
            }
        },
        confirmButton = {
            Button(onClick = { onSelect(Color(previewColorInt).toArgb().toLong() and 0xFFFFFFFFL) }) {
                Text("Apply Color")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
fun LabeledSlider(
    label: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit,
    onValueChangeFinished: () -> Unit = {},
    valueFormatter: (Float) -> String = { it.roundToInt().toString() },
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = valueFormatter(value),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary
            )
        }
        Slider(
            value = value.coerceIn(valueRange.start, valueRange.endInclusive),
            onValueChange = onValueChange,
            onValueChangeFinished = onValueChangeFinished,
            valueRange = valueRange,
            modifier = Modifier.fillMaxWidth()
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LayersBottomSheet(
    layers: List<EditorLayer>,
    selectedLayerId: String?,
    onDismiss: () -> Unit,
    onSelectLayer: (String) -> Unit,
    onToggleVisibility: (String) -> Unit,
    onToggleLock: (String) -> Unit,
    onMoveUp: (String) -> Unit,
    onMoveDown: (String) -> Unit,
    onDuplicate: (String) -> Unit,
    onDelete: (String) -> Unit,
    onRename: (String, String) -> Unit
) {
    var renamingLayer by remember { mutableStateOf<EditorLayer?>(null) }
    var renameText by remember { mutableStateOf("") }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(bottom = 24.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        Icons.Filled.Layers,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = "Layers (${layers.size})",
                        style = MaterialTheme.typography.titleLarge
                    )
                }
                TextButton(onClick = onDismiss) {
                    Text("Done")
                }
            }
            Spacer(modifier = Modifier.height(8.dp))

            if (layers.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 32.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "No layers yet. Add text, shapes, stickers, or photos!",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                val reversed = remember(layers) { layers.reversed() }
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 380.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    itemsIndexed(reversed, key = { _, l -> l.id }) { revIndex, layer ->
                        val isSelected = layer.id == selectedLayerId
                        val isTop = revIndex == 0
                        val isBottom = revIndex == reversed.lastIndex
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = if (isSelected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                            else MaterialTheme.colorScheme.surfaceVariant,
                            border = if (isSelected) androidx.compose.foundation.BorderStroke(
                                1.5.dp,
                                MaterialTheme.colorScheme.primary
                            ) else null,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onSelectLayer(layer.id) }
                                .testTag("layer_row_${layer.id}")
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = when (layer) {
                                        is TextLayer -> Icons.Filled.TextFields
                                        is ShapeLayer -> Icons.Filled.Category
                                        is StickerLayer -> Icons.Filled.AutoAwesome
                                        is ImageLayer -> Icons.Filled.Image
                                        is DrawingLayer -> Icons.Filled.Brush
                                    },
                                    contentDescription = null,
                                    tint = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Column(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clickable {
                                            renamingLayer = layer
                                            renameText = layer.name
                                        }
                                ) {
                                    Text(
                                        text = layer.name,
                                        style = MaterialTheme.typography.titleMedium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = when (layer) {
                                            is TextLayer -> "Text • ${layer.fontSizeSp.roundToInt()}sp"
                                            is ShapeLayer -> "Shape • ${layer.shapeType.label}"
                                            is StickerLayer -> "Sticker • ${layer.labelText}"
                                            is ImageLayer -> "Image Layer"
                                            is DrawingLayer -> "Brush • ${layer.strokes.size} strokes"
                                        },
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }

                                IconButton(
                                    onClick = { onMoveUp(layer.id) },
                                    enabled = !isTop,
                                    modifier = Modifier.size(36.dp)
                                ) {
                                    Icon(Icons.Filled.KeyboardArrowUp, contentDescription = "Move Layer Up")
                                }
                                IconButton(
                                    onClick = { onMoveDown(layer.id) },
                                    enabled = !isBottom,
                                    modifier = Modifier.size(36.dp)
                                ) {
                                    Icon(Icons.Filled.KeyboardArrowDown, contentDescription = "Move Layer Down")
                                }
                                IconButton(
                                    onClick = { onToggleVisibility(layer.id) },
                                    modifier = Modifier.size(36.dp)
                                ) {
                                    Icon(
                                        imageVector = if (layer.isVisible) Icons.Filled.Visibility else Icons.Outlined.VisibilityOff,
                                        contentDescription = "Toggle Visibility",
                                        tint = if (layer.isVisible) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                IconButton(
                                    onClick = { onToggleLock(layer.id) },
                                    modifier = Modifier.size(36.dp)
                                ) {
                                    Icon(
                                        imageVector = if (layer.isLocked) Icons.Filled.Lock else Icons.Outlined.LockOpen,
                                        contentDescription = "Toggle Lock",
                                        tint = if (layer.isLocked) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                IconButton(
                                    onClick = { onDuplicate(layer.id) },
                                    modifier = Modifier.size(36.dp)
                                ) {
                                    Icon(Icons.Outlined.ContentCopy, contentDescription = "Duplicate Layer")
                                }
                                IconButton(
                                    onClick = { onDelete(layer.id) },
                                    modifier = Modifier.size(36.dp)
                                ) {
                                    Icon(
                                        Icons.Outlined.Delete,
                                        contentDescription = "Delete Layer",
                                        tint = MaterialTheme.colorScheme.error
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    renamingLayer?.let { target ->
        AlertDialog(
            onDismissRequest = { renamingLayer = null },
            title = { Text("Rename Layer") },
            text = {
                OutlinedTextField(
                    value = renameText,
                    onValueChange = { renameText = it },
                    singleLine = true,
                    label = { Text("Layer name") }
                )
            },
            confirmButton = {
                Button(onClick = {
                    if (renameText.isNotBlank()) onRename(target.id, renameText.trim())
                    renamingLayer = null
                }) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { renamingLayer = null }) { Text("Cancel") }
            }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExportBottomSheet(
    aspectRatio: AspectRatioPreset,
    isExporting: Boolean,
    onDismiss: () -> Unit,
    onExport: (ExportFormat, ExportResolution, Int, Boolean, Boolean) -> Unit,
    onSavePlp: () -> Unit,
    onSharePlp: () -> Unit
) {
    var selectedFormat by remember { mutableStateOf(ExportFormat.PNG) }
    var selectedResolution by remember { mutableStateOf(ExportResolution.FHD_1080) }
    var quality by remember { mutableFloatStateOf(98f) }
    var transparentBg by remember { mutableStateOf(false) }

    val targetW = if (aspectRatio.ratioW >= aspectRatio.ratioH) selectedResolution.maxDimension
    else (selectedResolution.maxDimension * (aspectRatio.ratioW / aspectRatio.ratioH)).roundToInt()
    val targetH = if (aspectRatio.ratioW >= aspectRatio.ratioH) (selectedResolution.maxDimension * (aspectRatio.ratioH / aspectRatio.ratioW)).roundToInt()
    else selectedResolution.maxDimension

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text("Export High Quality", style = MaterialTheme.typography.titleLarge)
                    Text(
                        text = "Output: ${targetW} × ${targetH} px (${aspectRatio.label})",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                Icon(Icons.Filled.HighQuality, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            }

            Text("Image Format", style = MaterialTheme.typography.labelLarge)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ExportFormat.entries.forEach { fmt ->
                    FilterChip(
                        selected = selectedFormat == fmt,
                        onClick = { selectedFormat = fmt },
                        label = { Text(fmt.extension.uppercase()) },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("export_format_${fmt.extension}")
                    )
                }
            }

            Text("Resolution Preset", style = MaterialTheme.typography.labelLarge)
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(ExportResolution.entries) { res ->
                    FilterChip(
                        selected = selectedResolution == res,
                        onClick = { selectedResolution = res },
                        label = { Text(res.label) },
                        modifier = Modifier.testTag("export_res_${res.name}")
                    )
                }
            }

            if (selectedFormat != ExportFormat.PNG) {
                LabeledSlider(
                    label = "Compression Quality",
                    value = quality,
                    valueRange = 80f..100f,
                    onValueChange = { quality = it },
                    valueFormatter = { "${it.roundToInt()}%" }
                )
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text("Transparent Background (Alpha)", style = MaterialTheme.typography.labelLarge)
                        Text(
                            "Export layers only as sticker/overlay PNG",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(checked = transparentBg, onCheckedChange = { transparentBg = it })
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                OutlinedButton(
                    onClick = {
                        onExport(selectedFormat, selectedResolution, quality.roundToInt(), transparentBg, true)
                    },
                    enabled = !isExporting,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("export_share_button")
                ) {
                    Icon(Icons.Filled.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Share")
                }

                Button(
                    onClick = {
                        onExport(selectedFormat, selectedResolution, quality.roundToInt(), transparentBg, false)
                    },
                    enabled = !isExporting,
                    modifier = Modifier
                        .weight(1.4f)
                        .height(48.dp)
                        .testTag("export_save_button")
                ) {
                    if (isExporting) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimary
                        )
                        Spacer(Modifier.width(8.dp))
                        Text("Rendering...")
                    } else {
                        Icon(Icons.Filled.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Save HD Image")
                    }
                }
            }

            HorizontalDivider()
            Text("PixelLab Project File (.PLP)", style = MaterialTheme.typography.labelLarge)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                FilledTonalButton(
                    onClick = onSavePlp,
                    enabled = !isExporting,
                    modifier = Modifier
                        .weight(1f)
                        .height(44.dp)
                        .testTag("export_save_plp_btn")
                ) {
                    Icon(Icons.Filled.Archive, contentDescription = null, modifier = Modifier.size(17.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Save .PLP")
                }
                OutlinedButton(
                    onClick = onSharePlp,
                    enabled = !isExporting,
                    modifier = Modifier
                        .weight(1f)
                        .height(44.dp)
                        .testTag("export_share_plp_btn")
                ) {
                    Icon(Icons.Filled.Share, contentDescription = null, modifier = Modifier.size(17.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Share .PLP")
                }
            }
        }
    }
}
