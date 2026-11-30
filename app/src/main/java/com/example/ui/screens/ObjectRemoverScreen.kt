package com.example.ui.screens

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.model.BrushMode
import com.example.model.DrawPoint
import com.example.model.ExportFormat
import com.example.model.NormalizedBrushStroke
import com.example.ui.components.LabeledSlider
import com.example.ui.viewmodel.AiTaskState
import com.example.ui.viewmodel.StudioViewModel
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ObjectRemoverScreen(
    viewModel: StudioViewModel,
    onNavigateBack: () -> Unit,
    onAppliedToEditor: () -> Unit
) {
    val state by viewModel.removerState.collectAsStateWithLifecycle()
    var aiTapMode by remember { mutableStateOf(false) }
    var activeBrushPoints by remember { mutableStateOf<List<DrawPoint>>(emptyList()) }
    var stageSize by remember { mutableStateOf(IntSize.Zero) }

    val imagePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
        onResult = { uri -> if (uri != null) viewModel.loadRemoverFromUri(uri) }
    )

    BackHandler { onNavigateBack() }

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                title = {
                    Column {
                        Text("Object Remover", style = MaterialTheme.typography.titleLarge)
                        Text(
                            text = "Manual Brush & Auto Smart Brush",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                actions = {
                    IconButton(
                        onClick = { viewModel.undoRemoverResult() },
                        enabled = state.canUndo,
                        modifier = Modifier.testTag("remover_undo_btn")
                    ) {
                        Icon(
                            Icons.AutoMirrored.Filled.Undo,
                            contentDescription = state.undoLabel?.let { "Undo $it" } ?: "Undo"
                        )
                    }
                    IconButton(
                        onClick = { viewModel.redoRemoverResult() },
                        enabled = state.canRedo,
                        modifier = Modifier.testTag("remover_redo_btn")
                    ) {
                        Icon(
                            Icons.AutoMirrored.Filled.Redo,
                            contentDescription = state.redoLabel?.let { "Redo $it" } ?: "Redo"
                        )
                    }
                    IconButton(
                        onClick = {
                            imagePicker.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            )
                        },
                        modifier = Modifier.testTag("remover_import_btn")
                    ) {
                        Icon(Icons.Filled.AddPhotoAlternate, contentDescription = "Pick Image")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface)
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            val bmp = if (state.showOriginalCompare) state.originalBitmap else state.currentBitmap
            if (bmp == null) {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Icon(
                            Icons.Filled.CleaningServices,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.tertiary,
                            modifier = Modifier.size(48.dp)
                        )
                        Text("Remove Unwanted Objects & Watermarks", style = MaterialTheme.typography.titleLarge)
                        Text(
                            "Paint with the Manual Brush or tap with the Auto Smart Brush to snap cleanly onto objects, logos, or text and erase them.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Button(
                            onClick = {
                                imagePicker.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                )
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(50.dp)
                                .testTag("remover_pick_photo_btn")
                        ) {
                            Icon(Icons.Filled.UploadFile, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text("Select Image from Gallery")
                        }
                        HorizontalDivider()
                        Text("Or practice on a sample image:", style = MaterialTheme.typography.labelLarge)
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            OutlinedButton(
                                onClick = { viewModel.loadRemoverFromDrawable(R.drawable.img_sample_thumb_tech) },
                                modifier = Modifier.weight(1f)
                            ) { Text("Tech Scene") }
                            OutlinedButton(
                                onClick = { viewModel.loadRemoverFromDrawable(R.drawable.img_sample_thumb_gaming) },
                                modifier = Modifier.weight(1f)
                            ) { Text("Gaming Scene") }
                        }
                    }
                }
            } else {
                // Brush Mode Switcher
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = state.brushMode == BrushMode.MANUAL,
                        onClick = {
                            viewModel.setBrushMode(BrushMode.MANUAL)
                            aiTapMode = false
                        },
                        label = { Text("Manual Brush") },
                        leadingIcon = { Icon(Icons.Filled.Brush, contentDescription = null, modifier = Modifier.size(16.dp)) },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("remover_manual_chip")
                    )
                    FilterChip(
                        selected = state.brushMode == BrushMode.AUTO_SMART && !aiTapMode,
                        onClick = {
                            viewModel.setBrushMode(BrushMode.AUTO_SMART)
                            aiTapMode = false
                        },
                        label = { Text("Auto Brush") },
                        leadingIcon = { Icon(Icons.Filled.AutoFixNormal, contentDescription = null, modifier = Modifier.size(16.dp)) },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("remover_auto_chip")
                    )
                    FilterChip(
                        selected = state.brushMode == BrushMode.AUTO_SMART && aiTapMode,
                        onClick = {
                            viewModel.setBrushMode(BrushMode.AUTO_SMART)
                            aiTapMode = true
                        },
                        label = { Text("AI Tap") },
                        leadingIcon = { Icon(Icons.Filled.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp)) },
                        modifier = Modifier
                            .weight(0.9f)
                            .testTag("remover_ai_tap_chip")
                    )
                }

                // Interactive Image & Brush Mask Canvas
                val aspect = bmp.width.toFloat() / bmp.height.coerceAtLeast(1).toFloat()
                val latestRadius by rememberUpdatedState(state.brushRadiusNorm)
                val latestBrushMode by rememberUpdatedState(state.brushMode)
                val latestAiTapMode by rememberUpdatedState(aiTapMode)

                // Precompute overlay bitmap for Auto Masks so rendering is buttery smooth
                val autoMaskOverlayBmp = remember(state.autoMasks, bmp.width, bmp.height) {
                    if (state.autoMasks.isEmpty()) null
                    else {
                        val first = state.autoMasks.first()
                        val mw = first.width
                        val mh = first.height
                        val pixels = IntArray(mw * mh)
                        state.autoMasks.forEach { grid ->
                            for (i in 0 until minOf(pixels.size, grid.mask.size)) {
                                if (grid.mask[i]) {
                                    pixels[i] = android.graphics.Color.argb(145, 255, 50, 150)
                                }
                            }
                        }
                        Bitmap.createBitmap(mw, mh, Bitmap.Config.ARGB_8888).apply {
                            setPixels(pixels, 0, mw, 0, 0, mw, mh)
                        }
                    }
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(aspect.coerceIn(0.6f, 2.2f))
                        .clip(RoundedCornerShape(14.dp))
                        .border(1.5.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(14.dp))
                        .onSizeChanged { stageSize = it }
                        .pointerInput(latestBrushMode, latestAiTapMode) {
                            if (latestBrushMode == BrushMode.MANUAL) {
                                detectDragGestures(
                                    onDragStart = { start ->
                                        if (stageSize.width > 0 && stageSize.height > 0) {
                                            activeBrushPoints = listOf(
                                                DrawPoint(
                                                    (start.x / stageSize.width).coerceIn(0f, 1f),
                                                    (start.y / stageSize.height).coerceIn(0f, 1f)
                                                )
                                            )
                                        }
                                    },
                                    onDrag = { change, _ ->
                                        change.consume()
                                        if (stageSize.width > 0 && stageSize.height > 0) {
                                            activeBrushPoints = activeBrushPoints + DrawPoint(
                                                (change.position.x / stageSize.width).coerceIn(0f, 1f),
                                                (change.position.y / stageSize.height).coerceIn(0f, 1f)
                                            )
                                        }
                                    },
                                    onDragEnd = {
                                        if (activeBrushPoints.isNotEmpty()) {
                                            viewModel.addManualBrushStroke(
                                                NormalizedBrushStroke(activeBrushPoints, latestRadius)
                                            )
                                        }
                                        activeBrushPoints = emptyList()
                                    }
                                )
                            } else {
                                detectTapGestures(
                                    onTap = { pos ->
                                        if (stageSize.width == 0 || stageSize.height == 0) return@detectTapGestures
                                        val nx = (pos.x / stageSize.width).coerceIn(0f, 1f)
                                        val ny = (pos.y / stageSize.height).coerceIn(0f, 1f)
                                        if (latestAiTapMode) {
                                            viewModel.handleAiSmartSelectTap(nx, ny)
                                        } else {
                                            viewModel.handleAutoBrushTap(nx, ny)
                                        }
                                    }
                                )
                            }
                        }
                ) {
                    Image(
                        bitmap = bmp.asImageBitmap(),
                        contentDescription = "Object Remover Canvas",
                        contentScale = ContentScale.FillBounds,
                        modifier = Modifier.fillMaxSize()
                    )

                    if (!state.showOriginalCompare) {
                        autoMaskOverlayBmp?.let { maskBmp ->
                            Image(
                                bitmap = maskBmp.asImageBitmap(),
                                contentDescription = "Auto Brush Mask",
                                contentScale = ContentScale.FillBounds,
                                modifier = Modifier.fillMaxSize()
                            )
                        }

                        val brushColor = Color(0x99FF2E93)
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            val minDim = minOf(size.width, size.height)
                            val allStrokes = if (activeBrushPoints.isNotEmpty()) {
                                state.manualStrokes + NormalizedBrushStroke(activeBrushPoints, state.brushRadiusNorm)
                            } else {
                                state.manualStrokes
                            }
                            allStrokes.forEach { stroke ->
                                if (stroke.points.isEmpty()) return@forEach
                                val strokePx = (stroke.radiusNorm * 2f * minDim).coerceAtLeast(8f)
                                if (stroke.points.size == 1) {
                                    val p = stroke.points.first()
                                    drawCircle(
                                        color = brushColor,
                                        radius = strokePx / 2f,
                                        center = Offset(p.xNorm * size.width, p.yNorm * size.height)
                                    )
                                } else {
                                    val path = Path().apply {
                                        moveTo(stroke.points.first().xNorm * size.width, stroke.points.first().yNorm * size.height)
                                        for (i in 1 until stroke.points.size) {
                                            lineTo(stroke.points[i].xNorm * size.width, stroke.points[i].yNorm * size.height)
                                        }
                                    }
                                    drawPath(
                                        path = path,
                                        color = brushColor,
                                        style = Stroke(width = strokePx, cap = StrokeCap.Round, join = StrokeJoin.Round)
                                    )
                                }
                            }
                        }
                    }
                }

                // Brush Controls
                if (state.brushMode == BrushMode.MANUAL) {
                    LabeledSlider(
                        label = "Manual Brush Size",
                        value = state.brushRadiusNorm * 1000f,
                        valueRange = 14f..110f,
                        onValueChange = { viewModel.setBrushRadius(it / 1000f) },
                        valueFormatter = { "${it.roundToInt()}px" }
                    )
                } else {
                    LabeledSlider(
                        label = if (aiTapMode) "Tap any object on image for AI Smart Select" else "Auto Brush Edge Sensitivity",
                        value = state.autoTolerance * 100f,
                        valueRange = 8f..45f,
                        onValueChange = { viewModel.setAutoTolerance(it / 100f) },
                        valueFormatter = { "${it.roundToInt()}%" }
                    )
                }

                // Mask Actions Row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = { viewModel.undoRemoverMaskStroke() },
                        enabled = state.manualStrokes.isNotEmpty() || state.autoMasks.isNotEmpty(),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Undo Stroke")
                    }
                    OutlinedButton(
                        onClick = { viewModel.clearRemoverMask() },
                        enabled = state.manualStrokes.isNotEmpty() || state.autoMasks.isNotEmpty(),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Clear Mask")
                    }
                    FilterChip(
                        selected = state.showOriginalCompare,
                        onClick = { viewModel.setCompareOriginal(!state.showOriginalCompare) },
                        label = { Text("Compare") },
                        leadingIcon = { Icon(Icons.Filled.Compare, contentDescription = null, modifier = Modifier.size(16.dp)) }
                    )
                }

                if (state.undoCount > 0 || state.redoCount > 0) {
                    val hintText = buildString {
                        state.undoLabel?.let { append("Undo: $it") }
                        if (state.undoLabel != null && state.redoLabel != null) append("  •  ")
                        state.redoLabel?.let { append("Redo: $it") }
                    }
                    Text(
                        text = hintText,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 4.dp)
                    )
                }

                // AI Status Banner
                when (val ai = state.aiState) {
                    is AiTaskState.Loading -> {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.primaryContainer,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.5.dp)
                                Text(ai.message, style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                    }
                    is AiTaskState.Error -> {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.errorContainer,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = ai.message,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.padding(12.dp)
                            )
                        }
                    }
                    is AiTaskState.Success -> {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = ai.message,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(12.dp)
                            )
                        }
                    }
                    AiTaskState.Idle -> {}
                }

                // Dual Erase Buttons: Quick Offline Erase vs AI Magic Remove
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    FilledTonalButton(
                        onClick = { viewModel.applyObjectRemoval(useAiMagic = false) },
                        enabled = state.aiState !is AiTaskState.Loading,
                        modifier = Modifier
                            .weight(1f)
                            .height(50.dp)
                            .testTag("remover_quick_erase_btn")
                    ) {
                        Icon(Icons.Filled.AutoFixOff, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Quick Erase")
                    }

                    Button(
                        onClick = { viewModel.applyObjectRemoval(useAiMagic = true) },
                        enabled = state.aiState !is AiTaskState.Loading,
                        modifier = Modifier
                            .weight(1.25f)
                            .height(50.dp)
                            .testTag("remover_ai_magic_btn")
                    ) {
                        Icon(Icons.Filled.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("AI Magic Remove")
                    }
                }

                // Save HD or Send Back to Editor
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = { viewModel.exportRemoverBitmap(ExportFormat.PNG, 100) },
                        enabled = state.aiState !is AiTaskState.Loading,
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("remover_save_hd_btn")
                    ) {
                        Icon(Icons.Filled.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Save HD PNG")
                    }

                    Button(
                        onClick = { viewModel.applyRemoverResultToEditor(onAppliedToEditor) },
                        enabled = state.aiState !is AiTaskState.Loading,
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.secondary),
                        modifier = Modifier
                            .weight(1.2f)
                            .height(48.dp)
                            .testTag("remover_apply_editor_btn")
                    ) {
                        Icon(Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(if (state.sourceLayerId != null) "Apply to Layer" else "Open in Editor")
                    }
                }
            }
        }
    }
}
