package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.TemplatePresets
import com.example.engine.ShapeMaskMath
import com.example.model.*
import com.example.ui.theme.FontCatalog
import com.example.ui.theme.StudioFont
import kotlin.math.roundToInt

enum class EditorDockTab(val label: String) {
    PRESETS("Presets"),
    TEXT("Text"),
    ELEMENTS("Elements"),
    FX_AI("FX & AI"),
    CANVAS("Canvas")
}

@Composable
fun EditorBottomInspector(
    tab: EditorDockTab,
    mode: EditorMode,
    project: CanvasProject,
    selectedLayer: EditorLayer?,
    customFonts: List<StudioFont>,
    isDrawingMode: Boolean,
    drawColorArgb: Long,
    drawGlow: Boolean,
    showGrid: Boolean,
    snapCenter: Boolean,
    onToggleDrawingMode: (Boolean) -> Unit,
    onDrawColorChange: (Long) -> Unit,
    onDrawGlowChange: (Boolean) -> Unit,
    onAddText: (String, com.example.data.TextStylePreset?) -> Unit,
    onOpenTextEditDialog: (TextLayer) -> Unit,
    onSelectFont: (StudioFont) -> Unit,
    onImportCustomFont: () -> Unit,
    onOpenFontManager: () -> Unit,
    onAddShape: (ShapeType) -> Unit,
    onAddSticker: (StickerType) -> Unit,
    onPickImageLayer: () -> Unit,
    onApplyTextPreset: (TextLayer, com.example.data.TextStylePreset) -> Unit,
    onUpdateLayerTransient: (EditorLayer) -> Unit,
    onUpdateLayerCommitted: (EditorLayer) -> Unit,
    onCommitSnapshot: (CanvasProject) -> Unit,
    onSetAspectRatio: (AspectRatioPreset) -> Unit,
    onSetBackground: (CanvasBackground) -> Unit,
    onPickBackgroundImage: () -> Unit,
    onToggleGrid: () -> Unit,
    onToggleSnap: () -> Unit,
    onOpenDecomposerForLayer: (ImageLayer) -> Unit,
    onOpenRemoverForLayer: (ImageLayer) -> Unit,
    onAiCutoutImageLayer: (ImageLayer) -> Unit,
    onOpenPhotoToShape: () -> Unit,
    onApplyStarterTemplate: (String) -> Unit
) {
    var snapshotBeforeSlider by remember { mutableStateOf<CanvasProject?>(null) }
    val scrollState = rememberScrollState()
    val allFonts = remember(customFonts) { customFonts + FontCatalog.builtInFonts }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 165.dp, max = 258.dp)
            .verticalScroll(scrollState)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        when (tab) {
            EditorDockTab.PRESETS -> {
                Text("Quick Text Styles", style = MaterialTheme.typography.labelLarge)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(TemplatePresets.textPresets) { preset ->
                        Surface(
                            onClick = {
                                if (selectedLayer is TextLayer) {
                                    onApplyTextPreset(selectedLayer, preset)
                                } else {
                                    onAddText("PIXELCRAFT", preset)
                                }
                            },
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            modifier = Modifier.testTag("preset_${preset.id}")
                        ) {
                            Column(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Text(
                                    text = "Aa",
                                    fontFamily = FontCatalog.findById(preset.fontId).composeFontFamily,
                                    color = Color(preset.colorArgb),
                                    style = MaterialTheme.typography.titleLarge
                                )
                                Text(
                                    text = preset.name,
                                    style = MaterialTheme.typography.labelMedium
                                )
                            }
                        }
                    }
                }
                Text("Category Demo Layouts", style = MaterialTheme.typography.labelLarge)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(TemplatePresets.demoCatalog) { demo ->
                        AssistChip(
                            onClick = { onApplyStarterTemplate(demo.id) },
                            label = { Text(demo.category.bnLabel) }
                        )
                    }
                }
            }

            EditorDockTab.TEXT -> {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = { onAddText("NEW TEXT", null) },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("add_text_btn")
                    ) {
                        Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Add Text")
                    }
                    if (selectedLayer is TextLayer) {
                        OutlinedButton(
                            onClick = { onOpenTextEditDialog(selectedLayer) },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("edit_text_content_btn")
                        ) {
                            Icon(Icons.Filled.Edit, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Edit Text")
                        }
                    }
                }

                // Font Picker + Font Manager + Custom Font Import (.ttf / .otf)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Fonts (${allFonts.size})",
                        style = MaterialTheme.typography.labelLarge
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                        TextButton(
                            onClick = onOpenFontManager,
                            modifier = Modifier.testTag("open_font_manager_btn")
                        ) {
                            Icon(Icons.Filled.ManageSearch, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("All / My Fonts")
                        }
                        TextButton(
                            onClick = onImportCustomFont,
                            modifier = Modifier.testTag("import_custom_font_btn")
                        ) {
                            Icon(Icons.Filled.FontDownload, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("+.TTF/.OTF")
                        }
                    }
                }
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(allFonts, key = { it.id }) { font ->
                        val selected = selectedLayer is TextLayer && selectedLayer.fontId == font.id
                        FilterChip(
                            selected = selected,
                            onClick = { onSelectFont(font) },
                            label = {
                                Text(
                                    text = if (font.isCustom) "★ ${font.displayName}" else font.displayName,
                                    fontFamily = font.composeFontFamily
                                )
                            }
                        )
                    }
                }

                if (selectedLayer is TextLayer) {
                    Text("Text Color Changer", style = MaterialTheme.typography.labelLarge)
                    ColorSwatchRow(
                        selectedColorArgb = selectedLayer.colorArgb,
                        onSelectColor = { color ->
                            onUpdateLayerCommitted(selectedLayer.copy(colorArgb = color, useGradient = false))
                        }
                    )

                    LabeledSlider(
                        label = "Text Size",
                        value = selectedLayer.fontSizeSp,
                        valueRange = 14f..110f,
                        onValueChange = { size ->
                            if (snapshotBeforeSlider == null) snapshotBeforeSlider = project
                            onUpdateLayerTransient(selectedLayer.copy(fontSizeSp = size))
                        },
                        onValueChangeFinished = {
                            snapshotBeforeSlider?.let(onCommitSnapshot)
                            snapshotBeforeSlider = null
                        },
                        valueFormatter = { "${it.roundToInt()}sp" }
                    )

                    // Style & Effect Toggles
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        item {
                            FilterChip(
                                selected = selectedLayer.isBold,
                                onClick = { onUpdateLayerCommitted(selectedLayer.copy(isBold = !selectedLayer.isBold)) },
                                label = { Text("B", fontWeight = FontWeight.Bold) }
                            )
                        }
                        item {
                            FilterChip(
                                selected = selectedLayer.isItalic,
                                onClick = { onUpdateLayerCommitted(selectedLayer.copy(isItalic = !selectedLayer.isItalic)) },
                                label = { Text("I") }
                            )
                        }
                        item {
                            FilterChip(
                                selected = selectedLayer.isAllCaps,
                                onClick = { onUpdateLayerCommitted(selectedLayer.copy(isAllCaps = !selectedLayer.isAllCaps)) },
                                label = { Text("AA") }
                            )
                        }
                        item {
                            FilterChip(
                                selected = selectedLayer.shadowEnabled,
                                onClick = { onUpdateLayerCommitted(selectedLayer.copy(shadowEnabled = !selectedLayer.shadowEnabled)) },
                                label = { Text("Shadow") }
                            )
                        }
                        item {
                            FilterChip(
                                selected = selectedLayer.glowEnabled,
                                onClick = { onUpdateLayerCommitted(selectedLayer.copy(glowEnabled = !selectedLayer.glowEnabled)) },
                                label = { Text("Neon Glow") }
                            )
                        }
                        item {
                            FilterChip(
                                selected = selectedLayer.bgEnabled,
                                onClick = { onUpdateLayerCommitted(selectedLayer.copy(bgEnabled = !selectedLayer.bgEnabled)) },
                                label = { Text("BG Pill") }
                            )
                        }
                    }

                    if (selectedLayer.glowEnabled) {
                        Text("Glow Color", style = MaterialTheme.typography.labelMedium)
                        ColorSwatchRow(
                            selectedColorArgb = selectedLayer.glowColorArgb,
                            onSelectColor = { c -> onUpdateLayerCommitted(selectedLayer.copy(glowColorArgb = c)) }
                        )
                    }
                    if (selectedLayer.bgEnabled) {
                        Text("Background Pill Color", style = MaterialTheme.typography.labelMedium)
                        ColorSwatchRow(
                            selectedColorArgb = selectedLayer.bgColorArgb,
                            onSelectColor = { c -> onUpdateLayerCommitted(selectedLayer.copy(bgColorArgb = c)) }
                        )
                    }

                    // Pro / Advanced Controls
                    if (mode == EditorMode.ADVANCED) {
                        HorizontalDivider()
                        Text(
                            "Advanced Typography, Gradient & 3D Depth",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.secondary
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            FilterChip(
                                selected = selectedLayer.useGradient,
                                onClick = { onUpdateLayerCommitted(selectedLayer.copy(useGradient = !selectedLayer.useGradient)) },
                                label = { Text("Gradient Fill") }
                            )
                            FilterChip(
                                selected = selectedLayer.embossEnabled,
                                onClick = { onUpdateLayerCommitted(selectedLayer.copy(embossEnabled = !selectedLayer.embossEnabled)) },
                                label = { Text("Emboss 3D") }
                            )
                            FilterChip(
                                selected = selectedLayer.isUnderline,
                                onClick = { onUpdateLayerCommitted(selectedLayer.copy(isUnderline = !selectedLayer.isUnderline)) },
                                label = { Text("Underline") }
                            )
                        }

                        if (selectedLayer.useGradient) {
                            Text("Gradient Start Color", style = MaterialTheme.typography.labelMedium)
                            ColorSwatchRow(
                                selectedColorArgb = selectedLayer.gradientStartArgb,
                                onSelectColor = { c -> onUpdateLayerCommitted(selectedLayer.copy(gradientStartArgb = c)) }
                            )
                            Text("Gradient End Color", style = MaterialTheme.typography.labelMedium)
                            ColorSwatchRow(
                                selectedColorArgb = selectedLayer.gradientEndArgb,
                                onSelectColor = { c -> onUpdateLayerCommitted(selectedLayer.copy(gradientEndArgb = c)) }
                            )
                        }

                        LabeledSlider(
                            label = "3D Text Depth",
                            value = selectedLayer.depth3d.toFloat(),
                            valueRange = 0f..14f,
                            onValueChange = { d ->
                                if (snapshotBeforeSlider == null) snapshotBeforeSlider = project
                                onUpdateLayerTransient(selectedLayer.copy(depth3d = d.roundToInt()))
                            },
                            onValueChangeFinished = {
                                snapshotBeforeSlider?.let(onCommitSnapshot)
                                snapshotBeforeSlider = null
                            }
                        )
                        if (selectedLayer.depth3d > 0) {
                            Text("3D Depth Color", style = MaterialTheme.typography.labelMedium)
                            ColorSwatchRow(
                                selectedColorArgb = selectedLayer.depth3dColorArgb,
                                onSelectColor = { c -> onUpdateLayerCommitted(selectedLayer.copy(depth3dColorArgb = c)) }
                            )
                        }

                        LabeledSlider(
                            label = "Stroke Outline Width",
                            value = selectedLayer.strokeWidth,
                            valueRange = 0f..24f,
                            onValueChange = { sw ->
                                if (snapshotBeforeSlider == null) snapshotBeforeSlider = project
                                onUpdateLayerTransient(selectedLayer.copy(strokeWidth = sw))
                            },
                            onValueChangeFinished = {
                                snapshotBeforeSlider?.let(onCommitSnapshot)
                                snapshotBeforeSlider = null
                            }
                        )

                        Text("Stroke Color", style = MaterialTheme.typography.labelMedium)
                        ColorSwatchRow(
                            selectedColorArgb = selectedLayer.strokeColorArgb,
                            onSelectColor = { c -> onUpdateLayerCommitted(selectedLayer.copy(strokeColorArgb = c)) }
                        )

                        LabeledSlider(
                            label = "Curved Text Arc",
                            value = selectedLayer.curveAngle,
                            valueRange = -220f..220f,
                            onValueChange = { ang ->
                                if (snapshotBeforeSlider == null) snapshotBeforeSlider = project
                                onUpdateLayerTransient(selectedLayer.copy(curveAngle = ang))
                            },
                            onValueChangeFinished = {
                                snapshotBeforeSlider?.let(onCommitSnapshot)
                                snapshotBeforeSlider = null
                            },
                            valueFormatter = { "${it.roundToInt()}°" }
                        )

                        LabeledSlider(
                            label = "3D Tilt X",
                            value = selectedLayer.perspectiveX,
                            valueRange = -45f..45f,
                            onValueChange = { px ->
                                if (snapshotBeforeSlider == null) snapshotBeforeSlider = project
                                onUpdateLayerTransient(selectedLayer.copy(perspectiveX = px))
                            },
                            onValueChangeFinished = {
                                snapshotBeforeSlider?.let(onCommitSnapshot)
                                snapshotBeforeSlider = null
                            },
                            valueFormatter = { "${it.roundToInt()}°" }
                        )

                        LabeledSlider(
                            label = "3D Tilt Y",
                            value = selectedLayer.perspectiveY,
                            valueRange = -45f..45f,
                            onValueChange = { py ->
                                if (snapshotBeforeSlider == null) snapshotBeforeSlider = project
                                onUpdateLayerTransient(selectedLayer.copy(perspectiveY = py))
                            },
                            onValueChangeFinished = {
                                snapshotBeforeSlider?.let(onCommitSnapshot)
                                snapshotBeforeSlider = null
                            },
                            valueFormatter = { "${it.roundToInt()}°" }
                        )

                        LabeledSlider(
                            label = "Slant / Skew Text",
                            value = selectedLayer.skewX,
                            valueRange = -0.35f..0.35f,
                            onValueChange = { sk ->
                                if (snapshotBeforeSlider == null) snapshotBeforeSlider = project
                                onUpdateLayerTransient(selectedLayer.copy(skewX = sk))
                            },
                            onValueChangeFinished = {
                                snapshotBeforeSlider?.let(onCommitSnapshot)
                                snapshotBeforeSlider = null
                            },
                            valueFormatter = { String.format("%.2f", it) }
                        )

                        LabeledSlider(
                            label = "Letter Spacing",
                            value = selectedLayer.letterSpacing,
                            valueRange = -0.05f..0.45f,
                            onValueChange = { ls ->
                                if (snapshotBeforeSlider == null) snapshotBeforeSlider = project
                                onUpdateLayerTransient(selectedLayer.copy(letterSpacing = ls))
                            },
                            onValueChangeFinished = {
                                snapshotBeforeSlider?.let(onCommitSnapshot)
                                snapshotBeforeSlider = null
                            },
                            valueFormatter = { String.format("%.2f", it) }
                        )
                    }
                } else {
                    Text(
                        "Tap 'Add Text' or select a text layer on canvas to customize fonts, colors, glow, 3D depth & curved arc.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            EditorDockTab.ELEMENTS -> {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = onPickImageLayer,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("import_image_layer_btn")
                    ) {
                        Icon(Icons.Filled.AddPhotoAlternate, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Import Photo", maxLines = 1)
                    }
                    FilledTonalButton(
                        onClick = onOpenPhotoToShape,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("photo_to_shape_btn")
                    ) {
                        Icon(Icons.Filled.Interests, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Photo → Shape", maxLines = 1)
                    }
                    FilterChip(
                        selected = isDrawingMode,
                        onClick = { onToggleDrawingMode(!isDrawingMode) },
                        label = { Text(if (isDrawingMode) "Draw ON" else "Draw") },
                        leadingIcon = { Icon(Icons.Filled.Brush, contentDescription = null, modifier = Modifier.size(16.dp)) },
                        modifier = Modifier.testTag("toggle_draw_mode_chip")
                    )
                }

                if (isDrawingMode) {
                    Text("Brush Ink Color", style = MaterialTheme.typography.labelLarge)
                    ColorSwatchRow(selectedColorArgb = drawColorArgb, onSelectColor = onDrawColorChange)
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Neon Glow Ink", style = MaterialTheme.typography.labelLarge)
                        Switch(checked = drawGlow, onCheckedChange = onDrawGlowChange)
                    }
                }

                Text("Add Shapes", style = MaterialTheme.typography.labelLarge)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(ShapeType.entries) { shape ->
                        AssistChip(
                            onClick = { onAddShape(shape) },
                            label = { Text(shape.label) }
                        )
                    }
                }

                Text("Add Stickers & Badges", style = MaterialTheme.typography.labelLarge)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(StickerType.entries) { sticker ->
                        AssistChip(
                            onClick = { onAddSticker(sticker) },
                            label = { Text("${sticker.defaultText} ${sticker.label}") }
                        )
                    }
                }

                if (selectedLayer is ShapeLayer) {
                    HorizontalDivider()
                    Text("Selected Shape Color", style = MaterialTheme.typography.labelLarge)
                    ColorSwatchRow(
                        selectedColorArgb = selectedLayer.fillColorArgb,
                        onSelectColor = { c -> onUpdateLayerCommitted(selectedLayer.copy(fillColorArgb = c)) }
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = selectedLayer.useGradient,
                            onClick = { onUpdateLayerCommitted(selectedLayer.copy(useGradient = !selectedLayer.useGradient)) },
                            label = { Text("Gradient") }
                        )
                        FilterChip(
                            selected = selectedLayer.shadowEnabled,
                            onClick = { onUpdateLayerCommitted(selectedLayer.copy(shadowEnabled = !selectedLayer.shadowEnabled)) },
                            label = { Text("Drop Shadow") }
                        )
                    }
                    if (selectedLayer.useGradient) {
                        Text("Gradient End Color", style = MaterialTheme.typography.labelMedium)
                        ColorSwatchRow(
                            selectedColorArgb = selectedLayer.gradientEndArgb,
                            onSelectColor = { c -> onUpdateLayerCommitted(selectedLayer.copy(gradientEndArgb = c)) }
                        )
                    }
                    if (mode == EditorMode.ADVANCED) {
                        LabeledSlider(
                            label = "Shape Stroke",
                            value = selectedLayer.strokeWidth,
                            valueRange = 0f..20f,
                            onValueChange = { sw ->
                                if (snapshotBeforeSlider == null) snapshotBeforeSlider = project
                                onUpdateLayerTransient(selectedLayer.copy(strokeWidth = sw))
                            },
                            onValueChangeFinished = {
                                snapshotBeforeSlider?.let(onCommitSnapshot)
                                snapshotBeforeSlider = null
                            }
                        )
                    }
                }
            }

            EditorDockTab.FX_AI -> {
                if (selectedLayer is ImageLayer) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = { onAiCutoutImageLayer(selectedLayer) },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("fx_ai_cutout_btn")
                        ) {
                            Icon(Icons.Filled.PersonPin, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("AI Cutout BG", maxLines = 1)
                        }
                        FilledTonalButton(
                            onClick = { onOpenDecomposerForLayer(selectedLayer) },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("fx_decompose_layer_btn")
                        ) {
                            Icon(Icons.Filled.AutoAwesomeMosaic, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Separate", maxLines = 1)
                        }
                        FilledTonalButton(
                            onClick = { onOpenRemoverForLayer(selectedLayer) },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("fx_erase_layer_btn")
                        ) {
                            Icon(Icons.Filled.CleaningServices, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Erase", maxLines = 1)
                        }
                    }

                    FilledTonalButton(
                        onClick = onOpenPhotoToShape,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("fx_shape_preview_btn")
                    ) {
                        Icon(Icons.Filled.Interests, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Open Shape Preview & Bold Converter")
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Cutout Rim Glow / Outline", style = MaterialTheme.typography.labelLarge)
                        Switch(
                            checked = selectedLayer.rimGlowEnabled,
                            onCheckedChange = { enabled ->
                                onUpdateLayerCommitted(selectedLayer.copy(rimGlowEnabled = enabled))
                            }
                        )
                    }
                    if (selectedLayer.rimGlowEnabled) {
                        ColorSwatchRow(
                            selectedColorArgb = selectedLayer.rimGlowColorArgb,
                            onSelectColor = { c -> onUpdateLayerCommitted(selectedLayer.copy(rimGlowColorArgb = c)) }
                        )
                    }

                    val activeMaskShape = selectedLayer.effectiveMaskShape()
                    Text("Photo Shape Mask", style = MaterialTheme.typography.labelLarge)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        item {
                            FilterChip(
                                selected = activeMaskShape == null,
                                onClick = {
                                    onUpdateLayerCommitted(ShapeMaskMath.withSelectedMaskShape(selectedLayer, null))
                                },
                                label = { Text("Original") }
                            )
                        }
                        items(ShapeType.entries) { shape ->
                            FilterChip(
                                selected = activeMaskShape == shape,
                                onClick = {
                                    onUpdateLayerCommitted(ShapeMaskMath.withSelectedMaskShape(selectedLayer, shape))
                                },
                                label = { Text(shape.label) }
                            )
                        }
                    }

                    LabeledSlider(
                        label = "Size (Smaller / Larger)",
                        value = selectedLayer.scale,
                        valueRange = 0.25f..3.0f,
                        onValueChange = { s ->
                            if (snapshotBeforeSlider == null) snapshotBeforeSlider = project
                            onUpdateLayerTransient(selectedLayer.copy(scale = s))
                        },
                        onValueChangeFinished = {
                            snapshotBeforeSlider?.let(onCommitSnapshot)
                            snapshotBeforeSlider = null
                        },
                        valueFormatter = { "${(it * 100f).roundToInt()}%" }
                    )

                    val isBoldActive = ShapeMaskMath.isLayerBold(selectedLayer)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Bold Border & Outline", style = MaterialTheme.typography.labelLarge)
                        FilterChip(
                            selected = isBoldActive,
                            onClick = {
                                onUpdateLayerCommitted(ShapeMaskMath.applyBoldPreset(selectedLayer, !isBoldActive))
                            },
                            leadingIcon = { Icon(Icons.Filled.FormatBold, contentDescription = null, modifier = Modifier.size(16.dp)) },
                            label = { Text(if (isBoldActive) "Bold ON" else "Make Bold") }
                        )
                    }
                    LabeledSlider(
                        label = "Border Thickness",
                        value = selectedLayer.strokeWidth,
                        valueRange = 0f..28f,
                        onValueChange = { sw ->
                            if (snapshotBeforeSlider == null) snapshotBeforeSlider = project
                            onUpdateLayerTransient(selectedLayer.copy(strokeWidth = sw))
                        },
                        onValueChangeFinished = {
                            snapshotBeforeSlider?.let(onCommitSnapshot)
                            snapshotBeforeSlider = null
                        },
                        valueFormatter = { "${it.roundToInt()}px" }
                    )
                    if (selectedLayer.strokeWidth > 0.5f) {
                        Text("Border Color", style = MaterialTheme.typography.labelMedium)
                        ColorSwatchRow(
                            selectedColorArgb = selectedLayer.strokeColorArgb,
                            onSelectColor = { c -> onUpdateLayerCommitted(selectedLayer.copy(strokeColorArgb = c)) }
                        )
                    }

                    Text("Image Color Changer & Tint", style = MaterialTheme.typography.labelLarge)
                    ColorSwatchRow(
                        selectedColorArgb = selectedLayer.tintColorArgb,
                        onSelectColor = { c ->
                            val newAlpha = if (selectedLayer.tintAlpha < 0.05f) 0.35f else selectedLayer.tintAlpha
                            onUpdateLayerCommitted(selectedLayer.copy(tintColorArgb = c, tintAlpha = newAlpha))
                        }
                    )
                    LabeledSlider(
                        label = "Color Tint Strength",
                        value = selectedLayer.tintAlpha,
                        valueRange = 0f..0.85f,
                        onValueChange = { ta ->
                            if (snapshotBeforeSlider == null) snapshotBeforeSlider = project
                            onUpdateLayerTransient(selectedLayer.copy(tintAlpha = ta))
                        },
                        onValueChangeFinished = {
                            snapshotBeforeSlider?.let(onCommitSnapshot)
                            snapshotBeforeSlider = null
                        },
                        valueFormatter = { "${(it * 100).roundToInt()}%" }
                    )

                    LabeledSlider(
                        label = "Color Hue Shift",
                        value = selectedLayer.hue,
                        valueRange = -180f..180f,
                        onValueChange = { h ->
                            if (snapshotBeforeSlider == null) snapshotBeforeSlider = project
                            onUpdateLayerTransient(selectedLayer.copy(hue = h))
                        },
                        onValueChangeFinished = {
                            snapshotBeforeSlider?.let(onCommitSnapshot)
                            snapshotBeforeSlider = null
                        },
                        valueFormatter = { "${it.roundToInt()}°" }
                    )

                    LabeledSlider(
                        label = "Brightness",
                        value = selectedLayer.brightness,
                        valueRange = -0.5f..0.5f,
                        onValueChange = { b ->
                            if (snapshotBeforeSlider == null) snapshotBeforeSlider = project
                            onUpdateLayerTransient(selectedLayer.copy(brightness = b))
                        },
                        onValueChangeFinished = {
                            snapshotBeforeSlider?.let(onCommitSnapshot)
                            snapshotBeforeSlider = null
                        },
                        valueFormatter = { "${(it * 100).roundToInt()}%" }
                    )

                    if (mode == EditorMode.ADVANCED) {
                        LabeledSlider(
                            label = "Contrast",
                            value = selectedLayer.contrast,
                            valueRange = 0.4f..1.8f,
                            onValueChange = { c ->
                                if (snapshotBeforeSlider == null) snapshotBeforeSlider = project
                                onUpdateLayerTransient(selectedLayer.copy(contrast = c))
                            },
                            onValueChangeFinished = {
                                snapshotBeforeSlider?.let(onCommitSnapshot)
                                snapshotBeforeSlider = null
                            },
                            valueFormatter = { "${(it * 100).roundToInt()}%" }
                        )
                        LabeledSlider(
                            label = "Saturation",
                            value = selectedLayer.saturation,
                            valueRange = 0f..2f,
                            onValueChange = { s ->
                                if (snapshotBeforeSlider == null) snapshotBeforeSlider = project
                                onUpdateLayerTransient(selectedLayer.copy(saturation = s))
                            },
                            onValueChangeFinished = {
                                snapshotBeforeSlider?.let(onCommitSnapshot)
                                snapshotBeforeSlider = null
                            },
                            valueFormatter = { "${(it * 100).roundToInt()}%" }
                        )
                        LabeledSlider(
                            label = "Vignette",
                            value = selectedLayer.vignette,
                            valueRange = 0f..1f,
                            onValueChange = { v ->
                                if (snapshotBeforeSlider == null) snapshotBeforeSlider = project
                                onUpdateLayerTransient(selectedLayer.copy(vignette = v))
                            },
                            onValueChangeFinished = {
                                snapshotBeforeSlider?.let(onCommitSnapshot)
                                snapshotBeforeSlider = null
                            },
                            valueFormatter = { "${(it * 100).roundToInt()}%" }
                        )
                    }
                } else if (selectedLayer != null) {
                    Text("Layer Transform & Opacity", style = MaterialTheme.typography.labelLarge)
                    LabeledSlider(
                        label = "Opacity",
                        value = selectedLayer.opacity,
                        valueRange = 0.1f..1f,
                        onValueChange = { op ->
                            if (snapshotBeforeSlider == null) snapshotBeforeSlider = project
                            val updated = when (selectedLayer) {
                                is TextLayer -> selectedLayer.copy(opacity = op)
                                is ShapeLayer -> selectedLayer.copy(opacity = op)
                                is StickerLayer -> selectedLayer.copy(opacity = op)
                                is DrawingLayer -> selectedLayer.copy(opacity = op)
                                is ImageLayer -> selectedLayer.copy(opacity = op)
                            }
                            onUpdateLayerTransient(updated)
                        },
                        onValueChangeFinished = {
                            snapshotBeforeSlider?.let(onCommitSnapshot)
                            snapshotBeforeSlider = null
                        },
                        valueFormatter = { "${(it * 100).roundToInt()}%" }
                    )
                    if (mode == EditorMode.ADVANCED) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            AssistChip(
                                onClick = {
                                    val updated = when (selectedLayer) {
                                        is TextLayer -> selectedLayer.copy(flipH = !selectedLayer.flipH)
                                        is ShapeLayer -> selectedLayer.copy(flipH = !selectedLayer.flipH)
                                        is StickerLayer -> selectedLayer.copy(flipH = !selectedLayer.flipH)
                                        is ImageLayer -> selectedLayer.copy(flipH = !selectedLayer.flipH)
                                        is DrawingLayer -> selectedLayer.copy(flipH = !selectedLayer.flipH)
                                    }
                                    onUpdateLayerCommitted(updated)
                                },
                                label = { Text("Flip H") },
                                leadingIcon = { Icon(Icons.Filled.Flip, contentDescription = null, modifier = Modifier.size(16.dp)) }
                            )
                            AssistChip(
                                onClick = {
                                    val updated = when (selectedLayer) {
                                        is TextLayer -> selectedLayer.copy(rotationDeg = 0f, xNorm = 0.5f, yNorm = 0.5f)
                                        is ShapeLayer -> selectedLayer.copy(rotationDeg = 0f, xNorm = 0.5f, yNorm = 0.5f)
                                        is StickerLayer -> selectedLayer.copy(rotationDeg = 0f, xNorm = 0.5f, yNorm = 0.5f)
                                        is ImageLayer -> selectedLayer.copy(rotationDeg = 0f, xNorm = 0.5f, yNorm = 0.5f)
                                        is DrawingLayer -> selectedLayer.copy(rotationDeg = 0f, xNorm = 0.5f, yNorm = 0.5f)
                                    }
                                    onUpdateLayerCommitted(updated)
                                },
                                label = { Text("Center Reset") }
                            )
                        }
                    }
                } else {
                    Text(
                        "Select any layer on canvas (or import a photo) to adjust color filters, hue shift, opacity, AI element separation, or brush object removal.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            EditorDockTab.CANVAS -> {
                Text("Canvas Aspect Ratio", style = MaterialTheme.typography.labelLarge)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(AspectRatioPreset.entries) { ratio ->
                        FilterChip(
                            selected = project.aspectRatio == ratio,
                            onClick = { onSetAspectRatio(ratio) },
                            label = { Text(ratio.label) }
                        )
                    }
                }

                Text("Background", style = MaterialTheme.typography.labelLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AssistChip(
                        onClick = { onSetBackground(CanvasBackground.Transparent) },
                        label = { Text("Transparent") }
                    )
                    AssistChip(
                        onClick = onPickBackgroundImage,
                        label = { Text("From Gallery") },
                        leadingIcon = { Icon(Icons.Filled.Image, contentDescription = null, modifier = Modifier.size(16.dp)) }
                    )
                }

                LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(TemplatePresets.gradientPresets) { grad ->
                        Box(
                            modifier = Modifier
                                .size(width = 64.dp, height = 38.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(
                                    Brush.linearGradient(
                                        listOf(Color(grad.startArgb), Color(grad.endArgb))
                                    )
                                )
                                .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(10.dp))
                                .clickable {
                                    onSetBackground(CanvasBackground.Gradient(grad.startArgb, grad.endArgb, grad.angleDeg))
                                }
                        )
                    }
                }

                ColorSwatchRow(
                    selectedColorArgb = (project.background as? CanvasBackground.Solid)?.colorArgb ?: -1L,
                    onSelectColor = { c -> onSetBackground(CanvasBackground.Solid(c)) }
                )

                if (mode == EditorMode.ADVANCED) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        FilterChip(
                            selected = showGrid,
                            onClick = onToggleGrid,
                            label = { Text("Rule of Thirds Grid") },
                            leadingIcon = { Icon(Icons.Filled.GridOn, contentDescription = null, modifier = Modifier.size(16.dp)) }
                        )
                        FilterChip(
                            selected = snapCenter,
                            onClick = onToggleSnap,
                            label = { Text("Snap Center") }
                        )
                    }
                }
            }
        }
    }
}
