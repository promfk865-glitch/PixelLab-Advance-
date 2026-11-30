package com.example.ui.screens

import android.content.Intent
import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.TemplatePresets
import com.example.model.*
import com.example.ui.components.*
import com.example.ui.viewmodel.StudioViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditorScreen(
    viewModel: StudioViewModel,
    onNavigateBack: () -> Unit,
    onOpenDecomposerForLayer: (ImageLayer) -> Unit,
    onOpenRemoverForLayer: (ImageLayer) -> Unit
) {
    val context = LocalContext.current
    val project by viewModel.project.collectAsStateWithLifecycle()
    val selectedLayerId by viewModel.selectedLayerId.collectAsStateWithLifecycle()
    val canUndo by viewModel.canUndo.collectAsStateWithLifecycle()
    val canRedo by viewModel.canRedo.collectAsStateWithLifecycle()
    val editorMode by viewModel.editorMode.collectAsStateWithLifecycle()
    val showGrid by viewModel.showGrid.collectAsStateWithLifecycle()
    val snapCenter by viewModel.snapCenter.collectAsStateWithLifecycle()
    val isDrawingMode by viewModel.isDrawingMode.collectAsStateWithLifecycle()
    val isExporting by viewModel.isExporting.collectAsStateWithLifecycle()
    val statusMessage by viewModel.statusMessage.collectAsStateWithLifecycle()
    val customFonts by viewModel.customFonts.collectAsStateWithLifecycle()

    var activeTab by remember { mutableStateOf(EditorDockTab.TEXT) }
    var showLayersSheet by remember { mutableStateOf(false) }
    var showExportSheet by remember { mutableStateOf(false) }
    var editingTextLayer by remember { mutableStateOf<TextLayer?>(null) }
    var textEditDraft by remember { mutableStateOf("") }
    var showRenameDialog by remember { mutableStateOf(false) }
    var projectTitleDraft by remember { mutableStateOf(project.title) }

    var drawColorArgb by remember { mutableStateOf(0xFF00E5FFL) }
    var drawGlow by remember { mutableStateOf(true) }
    var liveStrokePoints by remember { mutableStateOf<List<DrawPoint>>(emptyList()) }

    val selectedLayer = remember(project.layers, selectedLayerId) {
        project.layers.firstOrNull { it.id == selectedLayerId }
    }

    val snackbarHostState = remember { SnackbarHostState() }
    LaunchedEffect(statusMessage) {
        statusMessage?.let { msg ->
            snackbarHostState.showSnackbar(msg)
            viewModel.clearStatusMessage()
        }
    }

    BackHandler {
        if (isDrawingMode) {
            viewModel.setDrawingMode(false)
        } else {
            onNavigateBack()
        }
    }

    val imageLayerPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
        onResult = { uri -> if (uri != null) viewModel.addImageLayerFromUri(uri) }
    )
    val bgImagePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
        onResult = { uri -> if (uri != null) viewModel.setBackgroundImageFromUri(uri) }
    )
    val fontPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
        onResult = { uri -> if (uri != null) viewModel.importCustomFont(uri) }
    )
    val plpSaveLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/octet-stream"),
        onResult = { uri ->
            if (uri != null) {
                viewModel.exportPlpToUri(uri)
                showExportSheet = false
            }
        }
    )

    // Render WYSIWYG preview bitmap whenever project changes
    var previewBitmap by remember { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(project) {
        val rendered = withContext(Dispatchers.Default) {
            val aspect = project.aspectRatio
            val previewW = if (aspect.ratioW >= aspect.ratioH) 960 else (960 * (aspect.ratioW / aspect.ratioH)).roundToInt()
            val previewH = if (aspect.ratioW >= aspect.ratioH) (960 * (aspect.ratioH / aspect.ratioW)).roundToInt() else 960
            viewModel.renderer.renderProject(
                project = project,
                width = previewW.coerceAtLeast(100),
                height = previewH.coerceAtLeast(100),
                drawCheckerboardIfTransparent = true
            )
        }
        val old = previewBitmap
        previewBitmap = rendered
        if (old != null && old !== rendered && !old.isRecycled) old.recycle()
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(
                        onClick = onNavigateBack,
                        modifier = Modifier.testTag("editor_back_btn")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                title = {
                    Column(
                        modifier = Modifier.pointerInput(project.title) {
                            detectTapGestures(onTap = {
                                projectTitleDraft = project.title
                                showRenameDialog = true
                            })
                        }
                    ) {
                        Text(
                            text = project.title,
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = project.aspectRatio.label,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                actions = {
                    IconButton(
                        onClick = { viewModel.undo() },
                        enabled = canUndo,
                        modifier = Modifier.testTag("undo_btn")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.Undo, contentDescription = "Undo")
                    }
                    IconButton(
                        onClick = { viewModel.redo() },
                        enabled = canRedo,
                        modifier = Modifier.testTag("redo_btn")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.Redo, contentDescription = "Redo")
                    }
                    ModeSwitchPill(
                        mode = editorMode,
                        onToggle = { viewModel.toggleEditorMode() }
                    )
                    IconButton(
                        onClick = { showLayersSheet = true },
                        modifier = Modifier.testTag("layers_btn")
                    ) {
                        BadgedBox(
                            badge = {
                                if (project.layers.isNotEmpty()) {
                                    Badge { Text("${project.layers.size}") }
                                }
                            }
                        ) {
                            Icon(Icons.Filled.Layers, contentDescription = "Layers")
                        }
                    }
                    IconButton(
                        onClick = { viewModel.saveCurrentProject() },
                        modifier = Modifier.testTag("save_project_btn")
                    ) {
                        Icon(Icons.Filled.Save, contentDescription = "Save Project")
                    }
                    IconButton(
                        onClick = { showExportSheet = true },
                        modifier = Modifier.testTag("export_btn")
                    ) {
                        Icon(
                            Icons.Filled.Download,
                            contentDescription = "Export HD",
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface
                )
            )
        },
        bottomBar = {
            Surface(
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 4.dp,
                modifier = Modifier.navigationBarsPadding()
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
                    EditorBottomInspector(
                        tab = activeTab,
                        mode = editorMode,
                        project = project,
                        selectedLayer = selectedLayer,
                        customFonts = customFonts,
                        isDrawingMode = isDrawingMode,
                        drawColorArgb = drawColorArgb,
                        drawGlow = drawGlow,
                        showGrid = showGrid,
                        snapCenter = snapCenter,
                        onToggleDrawingMode = { viewModel.setDrawingMode(it) },
                        onDrawColorChange = { drawColorArgb = it },
                        onDrawGlowChange = { drawGlow = it },
                        onAddText = { txt, preset -> viewModel.addTextLayer(txt, preset) },
                        onOpenTextEditDialog = { tl ->
                            editingTextLayer = tl
                            textEditDraft = tl.text
                        },
                        onImportCustomFont = {
                            fontPicker.launch(arrayOf("*/*"))
                        },
                        onAddShape = { st -> viewModel.addShapeLayer(st) },
                        onAddSticker = { stk -> viewModel.addStickerLayer(stk) },
                        onPickImageLayer = {
                            imageLayerPicker.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            )
                        },
                        onApplyTextPreset = { tl, preset ->
                            viewModel.updateLayer(tl.id) {
                                tl.copy(
                                    fontId = preset.fontId,
                                    colorArgb = preset.colorArgb,
                                    useGradient = preset.useGradient,
                                    gradientStartArgb = preset.gradientStartArgb,
                                    gradientEndArgb = preset.gradientEndArgb,
                                    strokeColorArgb = preset.strokeColorArgb,
                                    strokeWidth = preset.strokeWidth,
                                    shadowEnabled = preset.shadowEnabled,
                                    shadowColorArgb = preset.shadowColorArgb,
                                    glowEnabled = preset.glowEnabled,
                                    glowColorArgb = preset.glowColorArgb,
                                    depth3d = preset.depth3d,
                                    depth3dColorArgb = preset.depth3dColorArgb,
                                    embossEnabled = preset.embossEnabled,
                                    bgEnabled = preset.bgEnabled,
                                    bgColorArgb = preset.bgColorArgb,
                                    isAllCaps = preset.isAllCaps
                                )
                            }
                        },
                        onUpdateLayerTransient = { updated ->
                            viewModel.updateLayer(updated.id, recordUndo = false) { updated }
                        },
                        onUpdateLayerCommitted = { updated ->
                            viewModel.updateLayer(updated.id, recordUndo = true) { updated }
                        },
                        onCommitSnapshot = { prev -> viewModel.commitHistorySnapshot(prev) },
                        onSetAspectRatio = { ratio -> viewModel.setAspectRatio(ratio) },
                        onSetBackground = { bg -> viewModel.setBackground(bg) },
                        onPickBackgroundImage = {
                            bgImagePicker.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            )
                        },
                        onToggleGrid = { viewModel.toggleGrid() },
                        onToggleSnap = { viewModel.toggleSnapCenter() },
                        onOpenDecomposerForLayer = onOpenDecomposerForLayer,
                        onOpenRemoverForLayer = onOpenRemoverForLayer,
                        onApplyStarterTemplate = { key -> viewModel.startNewProject(key) }
                    )

                    NavigationBar(
                        containerColor = MaterialTheme.colorScheme.surfaceVariant,
                        tonalElevation = 0.dp,
                        windowInsets = WindowInsets(0, 0, 0, 0)
                    ) {
                        EditorDockTab.entries.forEach { tab ->
                            val icon = when (tab) {
                                EditorDockTab.PRESETS -> Icons.Filled.AutoAwesome
                                EditorDockTab.TEXT -> Icons.Filled.TextFields
                                EditorDockTab.ELEMENTS -> Icons.Filled.Category
                                EditorDockTab.FX_AI -> Icons.Filled.AutoFixHigh
                                EditorDockTab.CANVAS -> Icons.Filled.AspectRatio
                            }
                            NavigationBarItem(
                                selected = activeTab == tab,
                                onClick = {
                                    activeTab = tab
                                    if (tab != EditorDockTab.ELEMENTS && isDrawingMode) {
                                        viewModel.setDrawingMode(false)
                                    }
                                },
                                icon = { Icon(icon, contentDescription = tab.label) },
                                label = { Text(tab.label, maxLines = 1) },
                                modifier = Modifier.testTag("dock_tab_${tab.name.lowercase()}")
                            )
                        }
                    }
                }
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .background(MaterialTheme.colorScheme.background),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            // Selected Layer Floating Action Bar
            if (selectedLayer != null && !isDrawingMode) {
                Surface(
                    shape = RoundedCornerShape(50),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    tonalElevation = 4.dp,
                    modifier = Modifier
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                        .height(40.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = selectedLayer.name,
                            style = MaterialTheme.typography.labelLarge,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.widthIn(max = 96.dp)
                        )
                        if (selectedLayer is TextLayer) {
                            IconButton(
                                onClick = {
                                    editingTextLayer = selectedLayer
                                    textEditDraft = selectedLayer.text
                                },
                                modifier = Modifier.size(34.dp)
                            ) {
                                Icon(Icons.Filled.Edit, contentDescription = "Edit Text", modifier = Modifier.size(18.dp))
                            }
                        }
                        if (selectedLayer is ImageLayer) {
                            IconButton(
                                onClick = { onOpenDecomposerForLayer(selectedLayer) },
                                modifier = Modifier.size(34.dp)
                            ) {
                                Icon(
                                    Icons.Filled.AutoAwesomeMosaic,
                                    contentDescription = "Separate Elements",
                                    tint = MaterialTheme.colorScheme.secondary,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            IconButton(
                                onClick = { onOpenRemoverForLayer(selectedLayer) },
                                modifier = Modifier.size(34.dp)
                            ) {
                                Icon(
                                    Icons.Filled.CleaningServices,
                                    contentDescription = "Brush Remove",
                                    tint = MaterialTheme.colorScheme.tertiary,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                        IconButton(
                            onClick = {
                                viewModel.updateLayer(selectedLayer.id) { l ->
                                    viewModel.copyTransformProps(l, scale = (l.scale - 0.12f).coerceAtLeast(0.25f))
                                }
                            },
                            modifier = Modifier.size(32.dp)
                        ) {
                            Icon(Icons.Filled.ZoomOut, contentDescription = "Shrink", modifier = Modifier.size(17.dp))
                        }
                        IconButton(
                            onClick = {
                                viewModel.updateLayer(selectedLayer.id) { l ->
                                    viewModel.copyTransformProps(l, scale = (l.scale + 0.12f).coerceAtMost(4f))
                                }
                            },
                            modifier = Modifier.size(32.dp)
                        ) {
                            Icon(Icons.Filled.ZoomIn, contentDescription = "Enlarge", modifier = Modifier.size(17.dp))
                        }
                        IconButton(
                            onClick = { viewModel.duplicateLayer(selectedLayer.id) },
                            modifier = Modifier.size(32.dp)
                        ) {
                            Icon(Icons.Filled.ContentCopy, contentDescription = "Duplicate", modifier = Modifier.size(17.dp))
                        }
                        IconButton(
                            onClick = { viewModel.deleteLayer(selectedLayer.id) },
                            modifier = Modifier.size(32.dp)
                        ) {
                            Icon(
                                Icons.Filled.DeleteOutline,
                                contentDescription = "Delete Layer",
                                tint = MaterialTheme.colorScheme.error,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }

            // Interactive Canvas Stage
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(14.dp),
                contentAlignment = Alignment.Center
            ) {
                var stageSize by remember { mutableStateOf(IntSize.Zero) }
                val latestProject by rememberUpdatedState(project)
                val latestSelectedId by rememberUpdatedState(selectedLayerId)
                var gestureSnapshot by remember { mutableStateOf<CanvasProject?>(null) }
                var activeSnapX by remember { mutableStateOf(false) }
                var activeSnapY by remember { mutableStateOf(false) }

                Box(
                    modifier = Modifier
                        .aspectRatio(project.aspectRatio.ratioW / project.aspectRatio.ratioH)
                        .fillMaxSize()
                        .clip(RoundedCornerShape(12.dp))
                        .border(1.5.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(12.dp))
                        .onSizeChanged { stageSize = it }
                        .pointerInput(isDrawingMode, drawColorArgb, drawGlow) {
                            if (isDrawingMode) {
                                detectDragGestures(
                                    onDragStart = { offset ->
                                        if (stageSize.width > 0 && stageSize.height > 0) {
                                            liveStrokePoints = listOf(
                                                DrawPoint(
                                                    (offset.x / stageSize.width).coerceIn(0f, 1f),
                                                    (offset.y / stageSize.height).coerceIn(0f, 1f)
                                                )
                                            )
                                        }
                                    },
                                    onDrag = { change, _ ->
                                        change.consume()
                                        if (stageSize.width > 0 && stageSize.height > 0) {
                                            val pt = DrawPoint(
                                                (change.position.x / stageSize.width).coerceIn(0f, 1f),
                                                (change.position.y / stageSize.height).coerceIn(0f, 1f)
                                            )
                                            liveStrokePoints = liveStrokePoints + pt
                                        }
                                    },
                                    onDragEnd = {
                                        if (liveStrokePoints.size >= 2) {
                                            viewModel.addDrawingStroke(
                                                DrawStroke(
                                                    points = liveStrokePoints,
                                                    colorArgb = drawColorArgb,
                                                    widthNorm = 0.014f,
                                                    isGlow = drawGlow
                                                )
                                            )
                                        }
                                        liveStrokePoints = emptyList()
                                    }
                                )
                            }
                        }
                        .pointerInput(isDrawingMode, snapCenter) {
                            if (!isDrawingMode) {
                                detectTapGestures(
                                    onTap = { pos ->
                                        if (stageSize.width == 0 || stageSize.height == 0) return@detectTapGestures
                                        val nx = pos.x / stageSize.width
                                        val ny = pos.y / stageSize.height
                                        // Hit test from top layer to bottom
                                        val hit = latestProject.layers.lastOrNull { layer ->
                                            layer.isVisible && hypot((nx - layer.xNorm).toDouble(), (ny - layer.yNorm).toDouble()) < 0.22
                                        }
                                        viewModel.selectLayer(hit?.id)
                                    },
                                    onDoubleTap = { pos ->
                                        if (stageSize.width == 0 || stageSize.height == 0) return@detectTapGestures
                                        val nx = pos.x / stageSize.width
                                        val ny = pos.y / stageSize.height
                                        val hit = latestProject.layers.lastOrNull { layer ->
                                            layer.isVisible && hypot((nx - layer.xNorm).toDouble(), (ny - layer.yNorm).toDouble()) < 0.24
                                        }
                                        if (hit is TextLayer) {
                                            viewModel.selectLayer(hit.id)
                                            editingTextLayer = hit
                                            textEditDraft = hit.text
                                        }
                                    }
                                )
                            }
                        }
                        .pointerInput(isDrawingMode, snapCenter) {
                            if (!isDrawingMode) {
                                detectTransformGestures(
                                    onGesture = { _, pan, zoom, rotation ->
                                        val id = latestSelectedId ?: return@detectTransformGestures
                                        val target = latestProject.layers.firstOrNull { it.id == id } ?: return@detectTransformGestures
                                        if (target.isLocked || stageSize.width == 0 || stageSize.height == 0) return@detectTransformGestures
                                        if (gestureSnapshot == null) gestureSnapshot = latestProject

                                        var nx = (target.xNorm + pan.x / stageSize.width).coerceIn(0.04f, 0.96f)
                                        var ny = (target.yNorm + pan.y / stageSize.height).coerceIn(0.04f, 0.96f)
                                        if (snapCenter && abs(nx - 0.5f) < 0.018f) {
                                            nx = 0.5f
                                            activeSnapX = true
                                        } else {
                                            activeSnapX = false
                                        }
                                        if (snapCenter && abs(ny - 0.5f) < 0.018f) {
                                            ny = 0.5f
                                            activeSnapY = true
                                        } else {
                                            activeSnapY = false
                                        }

                                        viewModel.updateLayerTransformTransient(
                                            layerId = id,
                                            xNorm = nx,
                                            yNorm = ny,
                                            scale = target.scale * zoom,
                                            rotationDeg = target.rotationDeg + rotation
                                        )
                                    }
                                )
                            }
                        }
                ) {
                    previewBitmap?.let { bmp ->
                        Image(
                            bitmap = bmp.asImageBitmap(),
                            contentDescription = "Canvas Preview",
                            contentScale = ContentScale.FillBounds,
                            modifier = Modifier.fillMaxSize()
                        )
                    }

                    // Grid, Snap Lines, Selection Bounding Box, & Live Drawing Overlay
                    val primaryColor = MaterialTheme.colorScheme.primary
                    val secondaryColor = MaterialTheme.colorScheme.secondary
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        if (showGrid) {
                            val gridColor = Color.White.copy(alpha = 0.22f)
                            for (i in 1..2) {
                                drawLine(gridColor, Offset(size.width * i / 3f, 0f), Offset(size.width * i / 3f, size.height), 1.5f)
                                drawLine(gridColor, Offset(0f, size.height * i / 3f), Offset(size.width, size.height * i / 3f), 1.5f)
                            }
                        }
                        if (activeSnapX) {
                            drawLine(secondaryColor, Offset(size.width / 2f, 0f), Offset(size.width / 2f, size.height), 2.5f)
                        }
                        if (activeSnapY) {
                            drawLine(secondaryColor, Offset(0f, size.height / 2f), Offset(size.width, size.height / 2f), 2.5f)
                        }

                        // Selection outline indicator around active layer
                        selectedLayer?.let { layer ->
                            if (layer.isVisible && !isDrawingMode) {
                                val cx = layer.xNorm * size.width
                                val cy = layer.yNorm * size.height
                                val boxW = (size.width * 0.34f * layer.scale).coerceIn(64f, size.width * 0.9f)
                                val boxH = (size.height * 0.24f * layer.scale).coerceIn(48f, size.height * 0.9f)
                                drawRect(
                                    color = primaryColor.copy(alpha = 0.85f),
                                    topLeft = Offset(cx - boxW / 2f, cy - boxH / 2f),
                                    size = Size(boxW, boxH),
                                    style = Stroke(width = 3f)
                                )
                                drawCircle(primaryColor, radius = 9f, center = Offset(cx + boxW / 2f, cy + boxH / 2f))
                                drawCircle(Color.White, radius = 5f, center = Offset(cx + boxW / 2f, cy + boxH / 2f))
                            }
                        }

                        // Live brush path while dragging in Draw Mode
                        if (liveStrokePoints.size >= 2) {
                            val path = Path().apply {
                                moveTo(liveStrokePoints.first().xNorm * size.width, liveStrokePoints.first().yNorm * size.height)
                                for (i in 1 until liveStrokePoints.size) {
                                    lineTo(liveStrokePoints[i].xNorm * size.width, liveStrokePoints[i].yNorm * size.height)
                                }
                            }
                            drawPath(
                                path = path,
                                color = Color(drawColorArgb),
                                style = Stroke(width = 12f)
                            )
                        }
                    }

                    // Commit gesture snapshot when pointer lifts
                    LaunchedEffect(selectedLayer?.xNorm, selectedLayer?.yNorm, selectedLayer?.scale, selectedLayer?.rotationDeg) {
                        if (gestureSnapshot != null) {
                            kotlinx.coroutines.delay(350)
                            gestureSnapshot?.let { viewModel.commitHistorySnapshot(it) }
                            gestureSnapshot = null
                            activeSnapX = false
                            activeSnapY = false
                        }
                    }
                }
            }

            if (isDrawingMode) {
                Surface(
                    shape = RoundedCornerShape(50),
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    modifier = Modifier.padding(bottom = 6.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                    ) {
                        Text(
                            text = "Drawing Mode Active — Drag on canvas to paint",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.secondary
                        )
                        Spacer(Modifier.width(8.dp))
                        TextButton(
                            onClick = { viewModel.setDrawingMode(false) },
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                            modifier = Modifier.height(26.dp)
                        ) {
                            Text("Done")
                        }
                    }
                }
            }
        }
    }

    if (showLayersSheet) {
        LayersBottomSheet(
            layers = project.layers,
            selectedLayerId = selectedLayerId,
            onDismiss = { showLayersSheet = false },
            onSelectLayer = { viewModel.selectLayer(it) },
            onToggleVisibility = { id ->
                viewModel.updateLayer(id) { l -> viewModel.copyTransformProps(l, isVisible = !l.isVisible) }
            },
            onToggleLock = { id ->
                viewModel.updateLayer(id) { l -> viewModel.copyTransformProps(l, isLocked = !l.isLocked) }
            },
            onMoveUp = { id -> viewModel.moveLayerOrder(id, +1) },
            onMoveDown = { id -> viewModel.moveLayerOrder(id, -1) },
            onDuplicate = { id -> viewModel.duplicateLayer(id) },
            onDelete = { id -> viewModel.deleteLayer(id) },
            onRename = { id, newName ->
                viewModel.updateLayer(id) { l -> viewModel.copyTransformProps(l, name = newName) }
            }
        )
    }

    if (showExportSheet) {
        ExportBottomSheet(
            aspectRatio = project.aspectRatio,
            isExporting = isExporting,
            onDismiss = { showExportSheet = false },
            onExport = { fmt, res, quality, transparent, share ->
                viewModel.exportProject(fmt, res, quality, transparent, share) { shareIntent ->
                    context.startActivity(Intent.createChooser(shareIntent, "Share Design"))
                }
                if (!share) showExportSheet = false
            },
            onSavePlp = {
                val safe = project.title.replace(Regex("[^A-Za-z0-9_-]"), "_").ifBlank { "PixelCraft_Design" }
                plpSaveLauncher.launch("${safe}.plp")
            },
            onSharePlp = {
                viewModel.sharePlpArchive { intent ->
                    context.startActivity(Intent.createChooser(intent, "Share .PLP Project"))
                }
                showExportSheet = false
            }
        )
    }

    editingTextLayer?.let { target ->
        AlertDialog(
            onDismissRequest = { editingTextLayer = null },
            title = { Text("Edit Text") },
            text = {
                OutlinedTextField(
                    value = textEditDraft,
                    onValueChange = { textEditDraft = it },
                    label = { Text("Your text") },
                    minLines = 2,
                    maxLines = 5,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("edit_text_dialog_input")
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (textEditDraft.isNotBlank()) {
                            viewModel.updateLayer(target.id) {
                                target.copy(text = textEditDraft, name = textEditDraft.take(18))
                            }
                        }
                        editingTextLayer = null
                    },
                    modifier = Modifier.testTag("edit_text_confirm_btn")
                ) { Text("Apply") }
            },
            dismissButton = {
                TextButton(onClick = { editingTextLayer = null }) { Text("Cancel") }
            }
        )
    }

    if (showRenameDialog) {
        AlertDialog(
            onDismissRequest = { showRenameDialog = false },
            title = { Text("Rename Project") },
            text = {
                OutlinedTextField(
                    value = projectTitleDraft,
                    onValueChange = { projectTitleDraft = it },
                    singleLine = true,
                    label = { Text("Project Name") }
                )
            },
            confirmButton = {
                Button(onClick = {
                    viewModel.updateProjectTitle(projectTitleDraft)
                    showRenameDialog = false
                }) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { showRenameDialog = false }) { Text("Cancel") }
            }
        )
    }
}
