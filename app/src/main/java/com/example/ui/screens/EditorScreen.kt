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
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.TemplatePresets
import com.example.engine.CanvasViewportMath
import com.example.engine.ViewportTransform
import com.example.model.*
import com.example.ui.components.*
import com.example.ui.viewmodel.AutoSaveStatus
import com.example.ui.viewmodel.StudioViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.atan2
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
    val undoActionLabel by viewModel.undoActionLabel.collectAsStateWithLifecycle()
    val redoActionLabel by viewModel.redoActionLabel.collectAsStateWithLifecycle()
    val editorMode by viewModel.editorMode.collectAsStateWithLifecycle()
    val showGrid by viewModel.showGrid.collectAsStateWithLifecycle()
    val snapCenter by viewModel.snapCenter.collectAsStateWithLifecycle()
    val isDrawingMode by viewModel.isDrawingMode.collectAsStateWithLifecycle()
    val isExporting by viewModel.isExporting.collectAsStateWithLifecycle()
    val statusMessage by viewModel.statusMessage.collectAsStateWithLifecycle()
    val autoSaveStatus by viewModel.autoSaveStatus.collectAsStateWithLifecycle()
    val customFonts by viewModel.customFonts.collectAsStateWithLifecycle()
    val recentFontIds by viewModel.recentFontIds.collectAsStateWithLifecycle()
    val pendingShapeStudioLayerId by viewModel.pendingShapeStudioLayerId.collectAsStateWithLifecycle()

    var activeTab by remember { mutableStateOf(EditorDockTab.TEXT) }
    var showLayersSheet by remember { mutableStateOf(false) }
    var showExportSheet by remember { mutableStateOf(false) }
    var showFontManagerSheet by remember { mutableStateOf(false) }
    var shapeStudioLayerId by remember { mutableStateOf<String?>(null) }
    var editingTextLayer by remember { mutableStateOf<TextLayer?>(null) }
    var textEditDraft by remember { mutableStateOf("") }
    var showRenameDialog by remember { mutableStateOf(false) }
    var projectTitleDraft by remember { mutableStateOf(project.title) }

    var drawColorArgb by remember { mutableStateOf(0xFF00E5FFL) }
    var drawGlow by remember { mutableStateOf(true) }
    var liveStrokePoints by remember { mutableStateOf<List<DrawPoint>>(emptyList()) }
    var viewportTransform by remember { mutableStateOf(ViewportTransform()) }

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

    LaunchedEffect(project.id, project.aspectRatio) {
        viewportTransform = ViewportTransform()
    }

    LaunchedEffect(pendingShapeStudioLayerId, project.layers) {
        val pendingId = pendingShapeStudioLayerId ?: return@LaunchedEffect
        if (project.layers.any { it.id == pendingId && it is ImageLayer }) {
            shapeStudioLayerId = pendingId
            viewModel.consumePendingShapeStudioLayerId()
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            viewModel.flushAutoSave()
        }
    }

    BackHandler {
        if (isDrawingMode) {
            viewModel.setDrawingMode(false)
        } else {
            viewModel.flushAutoSave()
            onNavigateBack()
        }
    }

    val imageLayerPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
        onResult = { uri -> if (uri != null) viewModel.addImageLayerFromUri(uri) }
    )
    val photoToShapePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
        onResult = { uri -> if (uri != null) viewModel.addImageLayerFromUri(uri, openShapeStudio = true) }
    )
    val replaceShapePhotoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
        onResult = { uri ->
            val targetId = shapeStudioLayerId
            if (uri != null && targetId != null) {
                viewModel.replaceImageLayerPhotoFromUri(targetId, uri)
            }
        }
    )
    val bgImagePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
        onResult = { uri -> if (uri != null) viewModel.setBackgroundImageFromUri(uri) }
    )
    val fontPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments(),
        onResult = { uris -> if (uris.isNotEmpty()) viewModel.importCustomFonts(uris) }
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

    // Render WYSIWYG preview bitmap whenever project or zoom tier changes
    var previewBitmap by remember { mutableStateOf<Bitmap?>(null) }
    val highResZoom = viewportTransform.zoom > 1.75f
    LaunchedEffect(project, highResZoom) {
        val rendered = withContext(Dispatchers.Default) {
            val aspect = project.aspectRatio
            val maxPreviewDim = if (highResZoom) 1600 else 1080
            val previewW = if (aspect.ratioW >= aspect.ratioH) maxPreviewDim else (maxPreviewDim * (aspect.ratioW / aspect.ratioH)).roundToInt()
            val previewH = if (aspect.ratioW >= aspect.ratioH) (maxPreviewDim * (aspect.ratioH / aspect.ratioW)).roundToInt() else maxPreviewDim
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

    val subtitleText = when (autoSaveStatus) {
        is AutoSaveStatus.Saving -> "${project.aspectRatio.label} • Saving..."
        is AutoSaveStatus.Saved -> "${project.aspectRatio.label} • Auto-saved"
        AutoSaveStatus.Idle -> project.aspectRatio.label
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(
                        onClick = {
                            viewModel.flushAutoSave()
                            onNavigateBack()
                        },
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
                            text = subtitleText,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                },
                actions = {
                    IconButton(
                        onClick = { viewModel.undo() },
                        enabled = canUndo,
                        modifier = Modifier.testTag("undo_btn")
                    ) {
                        Icon(
                            Icons.AutoMirrored.Filled.Undo,
                            contentDescription = undoActionLabel?.let { "Undo $it" } ?: "Undo"
                        )
                    }
                    IconButton(
                        onClick = { viewModel.redo() },
                        enabled = canRedo,
                        modifier = Modifier.testTag("redo_btn")
                    ) {
                        Icon(
                            Icons.AutoMirrored.Filled.Redo,
                            contentDescription = redoActionLabel?.let { "Redo $it" } ?: "Redo"
                        )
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
                        onSelectFont = { font ->
                            viewModel.applyFontToSelectionOrAddText(font.id)
                        },
                        onImportCustomFont = {
                            fontPicker.launch(arrayOf("*/*"))
                        },
                        onOpenFontManager = {
                            showFontManagerSheet = true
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
                        onAiCutoutImageLayer = { layer -> viewModel.aiIsolateSelectedImageBackground(layer.id) },
                        onOpenPhotoToShape = {
                            if (selectedLayer is ImageLayer) {
                                shapeStudioLayerId = selectedLayer.id
                            } else {
                                photoToShapePicker.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                )
                            }
                        },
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
                                onClick = { shapeStudioLayerId = selectedLayer.id },
                                modifier = Modifier
                                    .size(34.dp)
                                    .testTag("fab_photo_shape_btn")
                            ) {
                                Icon(
                                    Icons.Filled.Interests,
                                    contentDescription = "Photo to Shape",
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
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

            // Interactive Canvas Stage with Pinch-to-Zoom & Two-Finger Panning Viewport
            val density = LocalDensity.current
            val handleHitRadiusPx = with(density) { 32.dp.toPx() }
            val doubleTapRadiusPx = with(density) { 48.dp.toPx() }

            var viewportSize by remember { mutableStateOf(IntSize.Zero) }
            var stageSize by remember { mutableStateOf(IntSize.Zero) }
            val latestProject by rememberUpdatedState(project)
            val latestSelectedId by rememberUpdatedState(selectedLayerId)
            val latestViewport by rememberUpdatedState(viewportTransform)
            val latestDrawingMode by rememberUpdatedState(isDrawingMode)
            val latestSnapCenter by rememberUpdatedState(snapCenter)
            val latestDrawColor by rememberUpdatedState(drawColorArgb)
            val latestDrawGlow by rememberUpdatedState(drawGlow)

            var gestureSnapshot by remember { mutableStateOf<CanvasProject?>(null) }
            var activeSnapX by remember { mutableStateOf(false) }
            var activeSnapY by remember { mutableStateOf(false) }
            var lastTapTime by remember { mutableStateOf(0L) }
            var lastTapPos by remember { mutableStateOf(Offset.Zero) }

            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(12.dp)
                    .clipToBounds()
                    .onSizeChanged { viewportSize = it }
                    .pointerInput(Unit) {
                        awaitEachGesture {
                            val firstDown = awaitFirstDown(requireUnconsumed = false)
                            val downPos = firstDown.position
                            val downTime = System.currentTimeMillis()
                            var isMultiTouch = false
                            var hasMovedPastSlop = false
                            var isDraggingHandle = false
                            var isDraggingLayer = false
                            var isDrawing = false
                            var handleStartDist = 1f
                            var handleStartScale = 1f
                            var handleStartAngle = 0f
                            var handleStartRot = 0f

                            if (latestDrawingMode && stageSize.width > 0 && stageSize.height > 0) {
                                val startNorm = CanvasViewportMath.viewportToNormalizedCanvas(
                                    pointerX = downPos.x,
                                    pointerY = downPos.y,
                                    transform = latestViewport,
                                    viewportWidth = viewportSize.width.toFloat(),
                                    viewportHeight = viewportSize.height.toFloat(),
                                    stageWidth = stageSize.width.toFloat(),
                                    stageHeight = stageSize.height.toFloat()
                                )
                                isDrawing = true
                                liveStrokePoints = listOf(
                                    DrawPoint(startNorm.x.coerceIn(0f, 1f), startNorm.y.coerceIn(0f, 1f))
                                )
                            }

                            while (true) {
                                val event = awaitPointerEvent()
                                val pressed = event.changes.filter { it.pressed }
                                if (pressed.isEmpty()) break

                                val vw = viewportSize.width.toFloat()
                                val vh = viewportSize.height.toFloat()
                                val sw = stageSize.width.toFloat()
                                val sh = stageSize.height.toFloat()

                                if (pressed.size >= 2) {
                                    if (!isMultiTouch) {
                                        isMultiTouch = true
                                        if (isDrawing) {
                                            isDrawing = false
                                            liveStrokePoints = emptyList()
                                        }
                                        if (isDraggingLayer || isDraggingHandle) {
                                            gestureSnapshot?.let { viewModel.commitHistorySnapshot(it) }
                                            gestureSnapshot = null
                                            isDraggingLayer = false
                                            isDraggingHandle = false
                                            activeSnapX = false
                                            activeSnapY = false
                                        }
                                    }
                                    val zoomChange = event.calculateZoom()
                                    val panChange = event.calculatePan()
                                    val centroid = event.calculateCentroid(useCurrent = false)
                                    if (centroid != Offset.Unspecified && (zoomChange != 1f || panChange != Offset.Zero)) {
                                        viewportTransform = CanvasViewportMath.applyPinchAndPan(
                                            current = latestViewport,
                                            zoomFactor = zoomChange,
                                            panDeltaX = panChange.x,
                                            panDeltaY = panChange.y,
                                            centroidX = centroid.x,
                                            centroidY = centroid.y,
                                            viewportWidth = vw,
                                            viewportHeight = vh,
                                            stageWidth = sw,
                                            stageHeight = sh
                                        )
                                    }
                                    event.changes.forEach { if (it.positionChanged()) it.consume() }
                                } else if (!isMultiTouch) {
                                    val change = pressed.first()
                                    if (sw <= 0f || sh <= 0f || vw <= 0f || vh <= 0f) continue

                                    if (latestDrawingMode) {
                                        if (change.positionChanged()) {
                                            val pt = CanvasViewportMath.viewportToNormalizedCanvas(
                                                pointerX = change.position.x,
                                                pointerY = change.position.y,
                                                transform = latestViewport,
                                                viewportWidth = vw,
                                                viewportHeight = vh,
                                                stageWidth = sw,
                                                stageHeight = sh
                                            )
                                            liveStrokePoints = liveStrokePoints + DrawPoint(
                                                pt.x.coerceIn(0f, 1f),
                                                pt.y.coerceIn(0f, 1f)
                                            )
                                            change.consume()
                                        }
                                    } else {
                                        val moveDist = (change.position - downPos).getDistance()
                                        if (!hasMovedPastSlop && moveDist > viewConfiguration.touchSlop) {
                                            hasMovedPastSlop = true
                                            val currentSel = latestProject.layers.firstOrNull { it.id == latestSelectedId }
                                            if (currentSel != null && currentSel.isVisible && !currentSel.isLocked) {
                                                val boxW = (sw * 0.34f * currentSel.scale).coerceIn(64f, sw * 0.9f)
                                                val boxH = (sh * 0.24f * currentSel.scale).coerceIn(48f, sh * 0.9f)
                                                val handleVp = CanvasViewportMath.normalizedCanvasToViewport(
                                                    normX = currentSel.xNorm + (boxW / 2f) / sw,
                                                    normY = currentSel.yNorm + (boxH / 2f) / sh,
                                                    transform = latestViewport,
                                                    viewportWidth = vw,
                                                    viewportHeight = vh,
                                                    stageWidth = sw,
                                                    stageHeight = sh
                                                )
                                                val distToHandle = hypot(
                                                    (downPos.x - handleVp.x).toDouble(),
                                                    (downPos.y - handleVp.y).toDouble()
                                                ).toFloat()
                                                if (distToHandle <= handleHitRadiusPx) {
                                                    isDraggingHandle = true
                                                    gestureSnapshot = latestProject
                                                    val centerVp = CanvasViewportMath.normalizedCanvasToViewport(
                                                        normX = currentSel.xNorm,
                                                        normY = currentSel.yNorm,
                                                        transform = latestViewport,
                                                        viewportWidth = vw,
                                                        viewportHeight = vh,
                                                        stageWidth = sw,
                                                        stageHeight = sh
                                                    )
                                                    handleStartDist = hypot(
                                                        (downPos.x - centerVp.x).toDouble(),
                                                        (downPos.y - centerVp.y).toDouble()
                                                    ).toFloat().coerceAtLeast(12f)
                                                    handleStartScale = currentSel.scale
                                                    handleStartAngle = atan2(downPos.y - centerVp.y, downPos.x - centerVp.x)
                                                    handleStartRot = currentSel.rotationDeg
                                                }
                                            }
                                            if (!isDraggingHandle) {
                                                val downNorm = CanvasViewportMath.viewportToNormalizedCanvas(
                                                    pointerX = downPos.x,
                                                    pointerY = downPos.y,
                                                    transform = latestViewport,
                                                    viewportWidth = vw,
                                                    viewportHeight = vh,
                                                    stageWidth = sw,
                                                    stageHeight = sh
                                                )
                                                val hitUnderFinger = latestProject.layers.lastOrNull { layer ->
                                                    layer.isVisible && hypot(
                                                        (downNorm.x - layer.xNorm).toDouble(),
                                                        (downNorm.y - layer.yNorm).toDouble()
                                                    ) < 0.22
                                                }
                                                val targetLayer = currentSel ?: hitUnderFinger?.also {
                                                    viewModel.selectLayer(it.id)
                                                }
                                                if (targetLayer != null && !targetLayer.isLocked) {
                                                    isDraggingLayer = true
                                                    gestureSnapshot = latestProject
                                                }
                                            }
                                        }

                                        if (isDraggingHandle && change.positionChanged()) {
                                            val id = latestSelectedId
                                            val target = latestProject.layers.firstOrNull { it.id == id }
                                            if (target != null && !target.isLocked) {
                                                val centerVp = CanvasViewportMath.normalizedCanvasToViewport(
                                                    normX = target.xNorm,
                                                    normY = target.yNorm,
                                                    transform = latestViewport,
                                                    viewportWidth = vw,
                                                    viewportHeight = vh,
                                                    stageWidth = sw,
                                                    stageHeight = sh
                                                )
                                                val currDist = hypot(
                                                    (change.position.x - centerVp.x).toDouble(),
                                                    (change.position.y - centerVp.y).toDouble()
                                                ).toFloat().coerceAtLeast(12f)
                                                val newScale = (handleStartScale * (currDist / handleStartDist)).coerceIn(0.2f, 5.0f)
                                                val currAngle = atan2(change.position.y - centerVp.y, change.position.x - centerVp.x)
                                                val deltaDeg = Math.toDegrees((currAngle - handleStartAngle).toDouble()).toFloat()
                                                viewModel.updateLayerTransformTransient(
                                                    layerId = target.id,
                                                    scale = newScale,
                                                    rotationDeg = handleStartRot + deltaDeg
                                                )
                                            }
                                            change.consume()
                                        } else if (isDraggingLayer && change.positionChanged()) {
                                            val delta = change.positionChange()
                                            val id = latestSelectedId
                                            val target = latestProject.layers.firstOrNull { it.id == id }
                                            if (target != null && !target.isLocked) {
                                                val zoom = latestViewport.zoom.coerceAtLeast(1f)
                                                var nx = (target.xNorm + delta.x / (sw * zoom)).coerceIn(0.04f, 0.96f)
                                                var ny = (target.yNorm + delta.y / (sh * zoom)).coerceIn(0.04f, 0.96f)
                                                if (latestSnapCenter && abs(nx - 0.5f) < 0.018f) {
                                                    nx = 0.5f
                                                    activeSnapX = true
                                                } else {
                                                    activeSnapX = false
                                                }
                                                if (latestSnapCenter && abs(ny - 0.5f) < 0.018f) {
                                                    ny = 0.5f
                                                    activeSnapY = true
                                                } else {
                                                    activeSnapY = false
                                                }
                                                viewModel.updateLayerTransformTransient(
                                                    layerId = target.id,
                                                    xNorm = nx,
                                                    yNorm = ny
                                                )
                                            }
                                            change.consume()
                                        }
                                    }
                                }
                            }

                            // Pointer up cleanup
                            if (isDrawing) {
                                if (liveStrokePoints.size >= 2) {
                                    viewModel.addDrawingStroke(
                                        DrawStroke(
                                            points = liveStrokePoints,
                                            colorArgb = latestDrawColor,
                                            widthNorm = 0.014f,
                                            isGlow = latestDrawGlow
                                        )
                                    )
                                }
                                liveStrokePoints = emptyList()
                            } else if (isDraggingLayer || isDraggingHandle) {
                                gestureSnapshot?.let { viewModel.commitHistorySnapshot(it) }
                                gestureSnapshot = null
                                activeSnapX = false
                                activeSnapY = false
                            } else if (!isMultiTouch && !hasMovedPastSlop &&
                                stageSize.width > 0 && stageSize.height > 0 &&
                                viewportSize.width > 0 && viewportSize.height > 0
                            ) {
                                val tapNorm = CanvasViewportMath.viewportToNormalizedCanvas(
                                    pointerX = downPos.x,
                                    pointerY = downPos.y,
                                    transform = latestViewport,
                                    viewportWidth = viewportSize.width.toFloat(),
                                    viewportHeight = viewportSize.height.toFloat(),
                                    stageWidth = stageSize.width.toFloat(),
                                    stageHeight = stageSize.height.toFloat()
                                )
                                val hit = latestProject.layers.lastOrNull { layer ->
                                    layer.isVisible && hypot((tapNorm.x - layer.xNorm).toDouble(), (tapNorm.y - layer.yNorm).toDouble()) < 0.22
                                }
                                val isDoubleTap = (downTime - lastTapTime) < 320L &&
                                    (downPos - lastTapPos).getDistance() < doubleTapRadiusPx
                                lastTapTime = downTime
                                lastTapPos = downPos

                                if (isDoubleTap && hit is TextLayer) {
                                    viewModel.selectLayer(hit.id)
                                    editingTextLayer = hit
                                    textEditDraft = hit.text
                                } else if (isDoubleTap && hit == null && latestViewport.zoom > 1.02f) {
                                    viewportTransform = ViewportTransform()
                                } else {
                                    viewModel.selectLayer(hit?.id)
                                }
                            }
                        }
                    },
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .aspectRatio(project.aspectRatio.ratioW / project.aspectRatio.ratioH)
                        .fillMaxSize()
                        .onSizeChanged { stageSize = it }
                        .graphicsLayer {
                            scaleX = viewportTransform.zoom
                            scaleY = viewportTransform.zoom
                            translationX = viewportTransform.panX
                            translationY = viewportTransform.panY
                        }
                        .clip(RoundedCornerShape(12.dp))
                        .border(
                            width = (1.5f / viewportTransform.zoom).dp,
                            color = MaterialTheme.colorScheme.outline,
                            shape = RoundedCornerShape(12.dp)
                        )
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
                    val zoomScale = viewportTransform.zoom.coerceAtLeast(1f)
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        if (showGrid) {
                            val gridColor = Color.White.copy(alpha = 0.22f)
                            for (i in 1..2) {
                                drawLine(gridColor, Offset(size.width * i / 3f, 0f), Offset(size.width * i / 3f, size.height), 1.5f / zoomScale)
                                drawLine(gridColor, Offset(0f, size.height * i / 3f), Offset(size.width, size.height * i / 3f), 1.5f / zoomScale)
                            }
                        }
                        if (activeSnapX) {
                            drawLine(secondaryColor, Offset(size.width / 2f, 0f), Offset(size.width / 2f, size.height), 2.5f / zoomScale)
                        }
                        if (activeSnapY) {
                            drawLine(secondaryColor, Offset(0f, size.height / 2f), Offset(size.width, size.height / 2f), 2.5f / zoomScale)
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
                                    style = Stroke(width = 3f / zoomScale)
                                )
                                drawCircle(primaryColor, radius = 9f / zoomScale, center = Offset(cx + boxW / 2f, cy + boxH / 2f))
                                drawCircle(Color.White, radius = 5f / zoomScale, center = Offset(cx + boxW / 2f, cy + boxH / 2f))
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
                                style = Stroke(width = 12f / zoomScale)
                            )
                        }
                    }
                }

                // Canvas Zoom HUD (Pinch / Two-Finger Pan Controls & Reset)
                val isZoomedOrPanned = viewportTransform.zoom > 1.02f ||
                    abs(viewportTransform.panX) > 1f ||
                    abs(viewportTransform.panY) > 1f
                Surface(
                    shape = RoundedCornerShape(50),
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.88f),
                    tonalElevation = 4.dp,
                    border = androidx.compose.foundation.BorderStroke(
                        1.dp,
                        MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)
                    ),
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(6.dp)
                        .testTag("canvas_zoom_hud")
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = 4.dp)
                    ) {
                        IconButton(
                            onClick = {
                                viewportTransform = CanvasViewportMath.clampPan(
                                    zoom = viewportTransform.zoom - 0.4f,
                                    panX = viewportTransform.panX,
                                    panY = viewportTransform.panY,
                                    stageWidth = stageSize.width.toFloat(),
                                    stageHeight = stageSize.height.toFloat()
                                )
                            },
                            enabled = viewportTransform.zoom > CanvasViewportMath.MIN_ZOOM + 0.01f,
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("canvas_zoom_out_btn")
                        ) {
                            Icon(Icons.Filled.ZoomOut, contentDescription = "Zoom Out Canvas", modifier = Modifier.size(18.dp))
                        }
                        Text(
                            text = "${(viewportTransform.zoom * 100f).roundToInt()}%",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier
                                .clickable(enabled = isZoomedOrPanned) {
                                    viewportTransform = ViewportTransform()
                                }
                                .padding(horizontal = 4.dp)
                        )
                        IconButton(
                            onClick = {
                                viewportTransform = CanvasViewportMath.clampPan(
                                    zoom = viewportTransform.zoom + 0.4f,
                                    panX = viewportTransform.panX,
                                    panY = viewportTransform.panY,
                                    stageWidth = stageSize.width.toFloat(),
                                    stageHeight = stageSize.height.toFloat()
                                )
                            },
                            enabled = viewportTransform.zoom < CanvasViewportMath.MAX_ZOOM - 0.01f,
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("canvas_zoom_in_btn")
                        ) {
                            Icon(Icons.Filled.ZoomIn, contentDescription = "Zoom In Canvas", modifier = Modifier.size(18.dp))
                        }
                        if (isZoomedOrPanned) {
                            IconButton(
                                onClick = { viewportTransform = ViewportTransform() },
                                modifier = Modifier
                                    .size(48.dp)
                                    .testTag("canvas_zoom_reset_btn")
                            ) {
                                Icon(Icons.Filled.CenterFocusStrong, contentDescription = "Reset Canvas Zoom", modifier = Modifier.size(18.dp))
                            }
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

    if (showFontManagerSheet) {
        val currentTextLayer = selectedLayer as? TextLayer
        FontManagerSheet(
            customFonts = customFonts,
            recentFontIds = recentFontIds,
            selectedFontId = currentTextLayer?.fontId,
            sampleText = currentTextLayer?.text ?: "PixelCraft • বাংলা স্টুডিও",
            onDismiss = { showFontManagerSheet = false },
            onSelectFont = { font ->
                viewModel.applyFontToSelectionOrAddText(font.id)
                showFontManagerSheet = false
            },
            onImportFontsClick = {
                fontPicker.launch(arrayOf("*/*"))
            },
            onRenameCustomFont = { font, newName ->
                viewModel.renameCustomFont(font.id, newName)
            },
            onDeleteCustomFont = { font ->
                viewModel.deleteCustomFont(font.id)
            }
        )
    }

    val shapeStudioTarget = remember(shapeStudioLayerId, project.layers) {
        project.layers.firstOrNull { it.id == shapeStudioLayerId } as? ImageLayer
    }
    shapeStudioTarget?.let { targetImgLayer ->
        PhotoToShapeSheet(
            initialLayer = targetImgLayer,
            renderer = viewModel.renderer,
            onDismiss = { shapeStudioLayerId = null },
            onUploadAnotherPhoto = {
                replaceShapePhotoPicker.launch(
                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                )
            },
            onApply = { updatedLayer ->
                viewModel.updateLayer(
                    layerId = updatedLayer.id,
                    recordUndo = true,
                    label = "Photo to Shape"
                ) { updatedLayer }
                shapeStudioLayerId = null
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
