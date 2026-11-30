package com.example.ui.components

import android.graphics.Bitmap
import android.graphics.RectF
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asComposePath
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.engine.BitmapProcessor
import com.example.engine.CanvasRenderer
import com.example.engine.ShapeMaskMath
import com.example.model.ImageLayer
import com.example.model.PhotoShapeMode
import com.example.model.ShapeType
import com.example.model.effectiveMaskShape
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

private enum class ShapePreviewBackdrop(val label: String) {
    CHECKER("Checker"),
    DARK("Dark"),
    LIGHT("Light")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PhotoToShapeSheet(
    initialLayer: ImageLayer,
    renderer: CanvasRenderer,
    onDismiss: () -> Unit,
    onUploadAnotherPhoto: () -> Unit,
    onApply: (ImageLayer) -> Unit
) {
    var draftLayer by remember(initialLayer.id, initialLayer.imagePath) {
        mutableStateOf(
            if (initialLayer.effectiveMaskShape() == null &&
                initialLayer.photoShapeMode == PhotoShapeMode.PHOTO_IN_SHAPE
            ) {
                // Default to Circle shape preview immediately when opening converter on unshaped photo
                ShapeMaskMath.withSelectedMaskShape(initialLayer, ShapeType.CIRCLE)
            } else {
                initialLayer
            }
        )
    }
    // Keep imagePath synced if user swaps photo from picker while sheet is open
    LaunchedEffect(initialLayer.imagePath) {
        if (draftLayer.imagePath != initialLayer.imagePath) {
            draftLayer = draftLayer.copy(imagePath = initialLayer.imagePath)
        }
    }

    var previewBackdrop by remember { mutableStateOf(ShapePreviewBackdrop.CHECKER) }
    var previewBitmap by remember { mutableStateOf<Bitmap?>(null) }

    LaunchedEffect(draftLayer) {
        val rendered = withContext(Dispatchers.Default) {
            renderer.renderImageShapePreview(
                layer = draftLayer,
                width = 560,
                height = 400
            )
        }
        val prev = previewBitmap
        previewBitmap = rendered
        if (prev != null && prev !== rendered && !prev.isRecycled) {
            prev.recycle()
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            val bmp = previewBitmap
            previewBitmap = null
            if (bmp != null && !bmp.isRecycled) bmp.recycle()
        }
    }

    val effectiveShape = draftLayer.effectiveMaskShape()
    val isBoldActive = ShapeMaskMath.isLayerBold(draftLayer)
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp)
                .padding(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Header + Upload / Change Photo
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Photo to Shape & Preview",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Convert photo to shape, resize, make bold & preview live",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                FilledTonalButton(
                    onClick = onUploadAnotherPhoto,
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("shape_sheet_upload_photo_btn")
                ) {
                    Icon(Icons.Filled.AddPhotoAlternate, contentDescription = "Change Photo", modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Photo")
                }
            }

            // Live Shape Preview Stage
            Surface(
                shape = RoundedCornerShape(18.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.55f)),
                color = when (previewBackdrop) {
                    ShapePreviewBackdrop.CHECKER -> Color(0xFF1A1E2B)
                    ShapePreviewBackdrop.DARK -> Color(0xFF0A0D14)
                    ShapePreviewBackdrop.LIGHT -> Color(0xFFF3F5FA)
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(196.dp)
                    .testTag("shape_preview_stage")
            ) {
                Box(modifier = Modifier.fillMaxSize()) {
                    if (previewBackdrop == ShapePreviewBackdrop.CHECKER) {
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            val cell = 22f
                            var row = 0
                            var y = 0f
                            while (y < size.height) {
                                var col = row % 2
                                var x = 0f
                                while (x < size.width) {
                                    if (col % 2 == 0) {
                                        drawRect(
                                            color = Color(0xFF252A3B),
                                            topLeft = Offset(x, y),
                                            size = Size(cell, cell)
                                        )
                                    }
                                    x += cell
                                    col++
                                }
                                y += cell
                                row++
                            }
                        }
                    }

                    previewBitmap?.let { bmp ->
                        Image(
                            bitmap = bmp.asImageBitmap(),
                            contentDescription = "Live Shape Preview",
                            contentScale = ContentScale.Fit,
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(8.dp)
                        )
                    }

                    // Top-left live status badge
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.88f),
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(10.dp)
                    ) {
                        val shapeLabel = effectiveShape?.label ?: "Original"
                        val sizePct = (draftLayer.scale * 100f).roundToInt()
                        val boldTag = if (isBoldActive) " • BOLD" else ""
                        Text(
                            text = "$shapeLabel • $sizePct%$boldTag",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }

                    // Top-right preview backdrop switcher
                    Row(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(8.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        ShapePreviewBackdrop.entries.forEach { bg ->
                            val selected = previewBackdrop == bg
                            Surface(
                                onClick = { previewBackdrop = bg },
                                shape = RoundedCornerShape(50),
                                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface.copy(alpha = 0.84f),
                                modifier = Modifier.height(30.dp)
                            ) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier.padding(horizontal = 8.dp)
                                ) {
                                    Text(
                                        text = bg.label,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Scrollable Controls Body
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .heightIn(max = 320.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // 1. Conversion Mode Selector
                Text("Convert Mode", style = MaterialTheme.typography.labelLarge)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    PhotoShapeMode.entries.forEach { mode ->
                        val selected = draftLayer.photoShapeMode == mode
                        FilterChip(
                            selected = selected,
                            onClick = {
                                draftLayer = when (mode) {
                                    PhotoShapeMode.PHOTO_IN_SHAPE -> draftLayer.copy(
                                        photoShapeMode = mode,
                                        shapeTintEnabled = false
                                    )
                                    PhotoShapeMode.SILHOUETTE_SHAPE -> draftLayer.copy(
                                        photoShapeMode = mode,
                                        shapeBoldness = maxOf(draftLayer.shapeBoldness, 2f),
                                        shapeTintEnabled = true
                                    )
                                    PhotoShapeMode.OUTLINE_STAMP -> draftLayer.copy(
                                        photoShapeMode = mode,
                                        shapeBoldness = maxOf(draftLayer.shapeBoldness, 4f),
                                        shapeTintEnabled = true
                                    )
                                }
                            },
                            label = {
                                Text(
                                    text = mode.label,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("photo_shape_mode_${mode.name.lowercase()}")
                        )
                    }
                }

                // 2. Shape Picker with Vector Previews
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Choose Shape", style = MaterialTheme.typography.labelLarge)
                    FilterChip(
                        selected = draftLayer.shapeSquareAspect,
                        onClick = { draftLayer = draftLayer.copy(shapeSquareAspect = !draftLayer.shapeSquareAspect) },
                        label = { Text("1:1 Square Fit") }
                    )
                }
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.testTag("shape_preview_picker")
                ) {
                    item {
                        ShapeVectorOptionTile(
                            label = "Original",
                            shapeType = null,
                            selected = effectiveShape == null,
                            onClick = {
                                draftLayer = ShapeMaskMath.withSelectedMaskShape(draftLayer, null)
                            }
                        )
                    }
                    items(ShapeType.entries) { shape ->
                        ShapeVectorOptionTile(
                            label = shape.label,
                            shapeType = shape,
                            selected = effectiveShape == shape,
                            onClick = {
                                draftLayer = ShapeMaskMath.withSelectedMaskShape(draftLayer, shape)
                            }
                        )
                    }
                }

                if (effectiveShape == ShapeType.ROUNDED_RECT || effectiveShape == ShapeType.SPEECH_BUBBLE) {
                    LabeledSlider(
                        label = "Corner Roundness",
                        value = draftLayer.shapeCornerRadius,
                        valueRange = 0f..64f,
                        onValueChange = { r -> draftLayer = draftLayer.copy(shapeCornerRadius = r) },
                        valueFormatter = { "${it.roundToInt()}dp" }
                    )
                }

                HorizontalDivider()

                // 3. Resize (Smaller / Larger) Controls
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Resize (Smaller / Larger)", style = MaterialTheme.typography.labelLarge)
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        FilledTonalIconButton(
                            onClick = {
                                draftLayer = draftLayer.copy(scale = (draftLayer.scale - 0.15f).coerceAtLeast(0.25f))
                            },
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("shape_size_smaller_btn")
                        ) {
                            Icon(Icons.Filled.Remove, contentDescription = "Make Smaller")
                        }
                        Text(
                            text = "${(draftLayer.scale * 100f).roundToInt()}%",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                        FilledTonalIconButton(
                            onClick = {
                                draftLayer = draftLayer.copy(scale = (draftLayer.scale + 0.15f).coerceAtMost(3.0f))
                            },
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("shape_size_larger_btn")
                        ) {
                            Icon(Icons.Filled.Add, contentDescription = "Make Larger")
                        }
                    }
                }
                LabeledSlider(
                    label = "Scale",
                    value = draftLayer.scale,
                    valueRange = 0.25f..3.0f,
                    onValueChange = { s -> draftLayer = draftLayer.copy(scale = s) },
                    valueFormatter = { "${(it * 100f).roundToInt()}%" }
                )
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    val presets = listOf(
                        "Small 60%" to 0.6f,
                        "Normal 100%" to 1.0f,
                        "Large 150%" to 1.5f,
                        "XL 210%" to 2.1f
                    )
                    items(presets) { (label, targetScale) ->
                        FilterChip(
                            selected = kotlin.math.abs(draftLayer.scale - targetScale) < 0.06f,
                            onClick = { draftLayer = draftLayer.copy(scale = targetScale) },
                            label = { Text(label) }
                        )
                    }
                }

                HorizontalDivider()

                // 4. Bold & Border Outline Controls
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Bold & Border Style", style = MaterialTheme.typography.labelLarge)
                    FilterChip(
                        selected = isBoldActive,
                        onClick = {
                            draftLayer = ShapeMaskMath.applyBoldPreset(draftLayer, !isBoldActive)
                        },
                        leadingIcon = {
                            Icon(Icons.Filled.FormatBold, contentDescription = null, modifier = Modifier.size(18.dp))
                        },
                        label = { Text(if (isBoldActive) "Bold ON" else "Make Bold") },
                        modifier = Modifier.testTag("shape_bold_toggle_chip")
                    )
                }

                LabeledSlider(
                    label = "Bold Border Width",
                    value = draftLayer.strokeWidth,
                    valueRange = 0f..28f,
                    onValueChange = { sw -> draftLayer = draftLayer.copy(strokeWidth = sw) },
                    valueFormatter = { "${it.roundToInt()}px" }
                )

                if (draftLayer.strokeWidth > 0.5f) {
                    Text("Border Color", style = MaterialTheme.typography.labelMedium)
                    ColorSwatchRow(
                        selectedColorArgb = draftLayer.strokeColorArgb,
                        onSelectColor = { c -> draftLayer = draftLayer.copy(strokeColorArgb = c) }
                    )
                }

                if (draftLayer.photoShapeMode != PhotoShapeMode.PHOTO_IN_SHAPE) {
                    LabeledSlider(
                        label = "Shape Boldness (Thickness)",
                        value = draftLayer.shapeBoldness,
                        valueRange = 0f..14f,
                        onValueChange = { b -> draftLayer = draftLayer.copy(shapeBoldness = b) },
                        valueFormatter = { "${it.roundToInt()}" }
                    )
                    LabeledSlider(
                        label = "Cutout Sensitivity",
                        value = draftLayer.shapeThreshold,
                        valueRange = 0.15f..0.85f,
                        onValueChange = { t -> draftLayer = draftLayer.copy(shapeThreshold = t) },
                        valueFormatter = { "${(it * 100f).roundToInt()}%" }
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = draftLayer.shapeInvert,
                            onClick = { draftLayer = draftLayer.copy(shapeInvert = !draftLayer.shapeInvert) },
                            label = { Text("Invert Light/Dark") }
                        )
                        FilterChip(
                            selected = draftLayer.shapeTintEnabled,
                            onClick = { draftLayer = draftLayer.copy(shapeTintEnabled = !draftLayer.shapeTintEnabled) },
                            label = { Text("Solid Fill Color") }
                        )
                    }
                    if (draftLayer.shapeTintEnabled) {
                        Text("Shape Fill Color", style = MaterialTheme.typography.labelMedium)
                        ColorSwatchRow(
                            selectedColorArgb = draftLayer.shapeFillColorArgb,
                            onSelectColor = { c -> draftLayer = draftLayer.copy(shapeFillColorArgb = c) }
                        )
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = draftLayer.shadowEnabled,
                        onClick = { draftLayer = draftLayer.copy(shadowEnabled = !draftLayer.shadowEnabled) },
                        label = { Text("Drop Shadow") }
                    )
                    FilterChip(
                        selected = draftLayer.rimGlowEnabled,
                        onClick = { draftLayer = draftLayer.copy(rimGlowEnabled = !draftLayer.rimGlowEnabled) },
                        label = { Text("Rim Glow") }
                    )
                }
            }

            // Bottom Actions
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = onDismiss,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                ) {
                    Text("Cancel")
                }
                Button(
                    onClick = { onApply(draftLayer) },
                    modifier = Modifier
                        .weight(1.5f)
                        .height(48.dp)
                        .testTag("apply_photo_shape_btn")
                ) {
                    Icon(Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Apply Shape")
                }
            }
        }
    }
}

@Composable
private fun ShapeVectorOptionTile(
    label: String,
    shapeType: ShapeType?,
    selected: Boolean,
    onClick: () -> Unit
) {
    val accent = MaterialTheme.colorScheme.primary
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        color = if (selected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)
        else MaterialTheme.colorScheme.surfaceVariant,
        border = BorderStroke(
            width = if (selected) 2.dp else 1.dp,
            color = if (selected) accent else MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)
        ),
        modifier = Modifier
            .width(72.dp)
            .height(68.dp)
            .testTag("shape_option_${shapeType?.name?.lowercase() ?: "original"}")
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 4.dp, vertical = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Canvas(modifier = Modifier.size(30.dp)) {
                val pad = 3f
                val rect = RectF(pad, pad, size.width - pad, size.height - pad)
                if (shapeType == null) {
                    drawRect(
                        color = if (selected) accent else muted,
                        topLeft = Offset(pad, pad),
                        size = Size(size.width - pad * 2, size.height - pad * 2),
                        style = Stroke(width = 3f)
                    )
                } else {
                    val path = BitmapProcessor.buildShapePath(shapeType, rect, cornerRadius = 6f).asComposePath()
                    drawPath(
                        path = path,
                        color = (if (selected) accent else muted).copy(alpha = 0.28f)
                    )
                    drawPath(
                        path = path,
                        color = if (selected) accent else muted,
                        style = Stroke(width = 2.6f)
                    )
                }
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
