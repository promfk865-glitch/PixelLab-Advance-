package com.example.ui.viewmodel

import android.app.Application
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.TemplatePresets
import com.example.data.TextStylePreset
import com.example.data.ai.GeminiAiService
import com.example.data.local.AppDatabase
import com.example.data.local.PreferencesRepository
import com.example.data.local.ProjectRepository
import com.example.data.local.ProjectSummary
import com.example.engine.BitmapProcessor
import com.example.engine.CanvasRenderer
import com.example.engine.MaskGrid
import com.example.engine.MediaExporter
import com.example.model.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID

sealed interface AiTaskState {
    data object Idle : AiTaskState
    data class Loading(val message: String) : AiTaskState
    data class Success(val message: String) : AiTaskState
    data class Error(val message: String) : AiTaskState
}

data class DecomposerUiState(
    val sourceImagePath: String? = null,
    val workingBitmap: Bitmap? = null,
    val undoBitmaps: List<Bitmap> = emptyList(),
    val elements: List<DetectedElement> = emptyList(),
    val selectedElementId: String? = null,
    val separatedLayers: List<EditorLayer> = emptyList(),
    val aiState: AiTaskState = AiTaskState.Idle
)

data class RemoverUiState(
    val sourceLayerId: String? = null, // Non-null if editing an existing ImageLayer from Editor
    val currentBitmap: Bitmap? = null,
    val originalBitmap: Bitmap? = null,
    val undoStack: List<Bitmap> = emptyList(),
    val redoStack: List<Bitmap> = emptyList(),
    val brushMode: BrushMode = BrushMode.MANUAL,
    val brushRadiusNorm: Float = 0.045f,
    val autoTolerance: Float = 0.22f,
    val manualStrokes: List<NormalizedBrushStroke> = emptyList(),
    val autoMasks: List<MaskGrid> = emptyList(),
    val showOriginalCompare: Boolean = false,
    val aiState: AiTaskState = AiTaskState.Idle
)

class StudioViewModel(application: Application) : AndroidViewModel(application) {

    private val prefsRepo = PreferencesRepository(application)
    private val projectRepo = ProjectRepository(
        application,
        AppDatabase.getInstance(application).projectDao()
    )
    private val aiService = GeminiAiService()
    val renderer = CanvasRenderer(application)

    val editorMode: StateFlow<EditorMode> = prefsRepo.editorMode
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), EditorMode.BEGINNER)

    val darkTheme: StateFlow<Boolean> = prefsRepo.darkTheme
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), true)

    val showGrid: StateFlow<Boolean> = prefsRepo.showGrid
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)

    val snapCenter: StateFlow<Boolean> = prefsRepo.snapCenter
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), true)

    val savedProjects: StateFlow<List<ProjectSummary>> = projectRepo.savedProjects
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    // Editor state
    private val _project = MutableStateFlow(TemplatePresets.createStarterProject("blank"))
    val project: StateFlow<CanvasProject> = _project.asStateFlow()

    private val _selectedLayerId = MutableStateFlow<String?>(null)
    val selectedLayerId: StateFlow<String?> = _selectedLayerId.asStateFlow()

    private val _undoStack = MutableStateFlow<List<CanvasProject>>(emptyList())
    private val _redoStack = MutableStateFlow<List<CanvasProject>>(emptyList())
    val canUndo: StateFlow<Boolean> = _undoStack.map { it.isNotEmpty() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)
    val canRedo: StateFlow<Boolean> = _redoStack.map { it.isNotEmpty() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)

    private val _statusMessage = MutableStateFlow<String?>(null)
    val statusMessage: StateFlow<String?> = _statusMessage.asStateFlow()

    private val _isExporting = MutableStateFlow(false)
    val isExporting: StateFlow<Boolean> = _isExporting.asStateFlow()

    // Decomposer state
    private val _decomposerState = MutableStateFlow(DecomposerUiState())
    val decomposerState: StateFlow<DecomposerUiState> = _decomposerState.asStateFlow()

    // Object Remover state
    private val _removerState = MutableStateFlow(RemoverUiState())
    val removerState: StateFlow<RemoverUiState> = _removerState.asStateFlow()

    // Drawing mode inside Editor
    private val _isDrawingMode = MutableStateFlow(false)
    val isDrawingMode: StateFlow<Boolean> = _isDrawingMode.asStateFlow()

    val customFonts = com.example.ui.theme.FontCatalog.customFonts

    init {
        com.example.ui.theme.FontCatalog.ensureCustomFontsLoaded(application)
    }

    // --- Preferences ---
    fun toggleEditorMode() {
        viewModelScope.launch {
            val next = if (editorMode.value == EditorMode.BEGINNER) EditorMode.ADVANCED else EditorMode.BEGINNER
            prefsRepo.setEditorMode(next)
        }
    }

    fun toggleDarkTheme() {
        viewModelScope.launch { prefsRepo.setDarkTheme(!darkTheme.value) }
    }

    fun toggleGrid() {
        viewModelScope.launch { prefsRepo.setShowGrid(!showGrid.value) }
    }

    fun toggleSnapCenter() {
        viewModelScope.launch { prefsRepo.setSnapCenter(!snapCenter.value) }
    }

    fun clearStatusMessage() {
        _statusMessage.value = null
    }

    // --- Custom Font & .PLP Import/Export ---
    fun importCustomFont(uri: Uri) {
        viewModelScope.launch {
            val imported = withContext(Dispatchers.IO) {
                com.example.ui.theme.FontCatalog.importCustomFontFromUri(getApplication(), uri)
            }
            if (imported == null) {
                _statusMessage.value = "Invalid font file. Please choose a .ttf or .otf file."
                return@launch
            }
            val selId = _selectedLayerId.value
            val selLayer = _project.value.layers.firstOrNull { it.id == selId }
            if (selLayer is TextLayer) {
                updateLayer(selLayer.id) { selLayer.copy(fontId = imported.id) }
            }
            _statusMessage.value = "Imported font: ${imported.displayName}"
        }
    }

    fun importPlpProject(uri: Uri, onReady: () -> Unit) {
        viewModelScope.launch {
            val result = com.example.engine.PlpArchiveManager.importFromPlpUri(
                getApplication(),
                uri,
                projectRepo
            )
            result.onSuccess { loaded ->
                renderer.invalidateCache()
                _project.value = loaded
                _selectedLayerId.value = loaded.layers.lastOrNull()?.id
                _undoStack.value = emptyList()
                _redoStack.value = emptyList()
                _isDrawingMode.value = false
                _statusMessage.value = "Imported .plp project (${loaded.layers.size} layers)"
                onReady()
            }.onFailure { err ->
                _statusMessage.value = "PLP import failed: ${err.localizedMessage}"
            }
        }
    }

    fun exportPlpToUri(targetUri: Uri) {
        viewModelScope.launch {
            _isExporting.value = true
            try {
                val res = com.example.engine.PlpArchiveManager.exportToPlpUri(
                    getApplication(),
                    _project.value,
                    renderer,
                    targetUri
                )
                res.onSuccess {
                    _statusMessage.value = "Saved .plp project archive successfully!"
                }.onFailure { err ->
                    _statusMessage.value = "PLP save failed: ${err.localizedMessage}"
                }
            } finally {
                _isExporting.value = false
            }
        }
    }

    fun sharePlpArchive(onShareIntent: (Intent) -> Unit) {
        viewModelScope.launch {
            _isExporting.value = true
            try {
                val intent = com.example.engine.PlpArchiveManager.createSharePlpIntent(
                    getApplication(),
                    _project.value,
                    renderer
                )
                onShareIntent(intent)
            } catch (e: Exception) {
                _statusMessage.value = "PLP share failed: ${e.localizedMessage}"
            } finally {
                _isExporting.value = false
            }
        }
    }

    // --- Project Lifecycle ---
    fun startNewProject(templateKey: String = "blank", onReady: (() -> Unit)? = null) {
        val meta = TemplatePresets.demoCatalog.firstOrNull { it.id == templateKey }
        val sampleRes = meta?.sampleDrawableRes
        if (sampleRes != null) {
            viewModelScope.launch {
                val samplePath = projectRepo.copyDrawableToAsset(sampleRes, "tpl_${templateKey}")
                val fresh = TemplatePresets.createStarterProject(templateKey, samplePath)
                _project.value = fresh
                _selectedLayerId.value = fresh.layers.lastOrNull()?.id
                _undoStack.value = emptyList()
                _redoStack.value = emptyList()
                _isDrawingMode.value = false
                onReady?.invoke()
            }
        } else {
            val fresh = TemplatePresets.createStarterProject(templateKey)
            _project.value = fresh
            _selectedLayerId.value = fresh.layers.lastOrNull()?.id
            _undoStack.value = emptyList()
            _redoStack.value = emptyList()
            _isDrawingMode.value = false
            onReady?.invoke()
        }
    }

    fun startProjectWithImportedPhoto(uri: Uri, onReady: () -> Unit) {
        viewModelScope.launch {
            val path = projectRepo.copyUriToAsset(uri, "photo") ?: run {
                _statusMessage.value = "Could not load selected photo."
                return@launch
            }
            val fresh = CanvasProject(
                id = UUID.randomUUID().toString(),
                title = "Photo Edit",
                aspectRatio = AspectRatioPreset.SQUARE,
                background = CanvasBackground.Solid(0xFF0F111A),
                layers = listOf(
                    ImageLayer(
                        name = "Main Photo",
                        imagePath = path,
                        widthNorm = 0.88f,
                        heightNorm = 0.88f
                    ),
                    TextLayer(
                        name = "Caption",
                        text = "ADD TEXT",
                        fontId = "anton",
                        fontSizeSp = 40f,
                        yNorm = 0.82f
                    )
                )
            )
            _project.value = fresh
            _selectedLayerId.value = fresh.layers.firstOrNull()?.id
            _undoStack.value = emptyList()
            _redoStack.value = emptyList()
            onReady()
        }
    }

    fun openSavedProject(projectId: String, onLoaded: () -> Unit) {
        viewModelScope.launch {
            val loaded = projectRepo.loadProject(projectId) ?: run {
                _statusMessage.value = "Failed to open project."
                return@launch
            }
            _project.value = loaded
            _selectedLayerId.value = loaded.layers.lastOrNull()?.id
            _undoStack.value = emptyList()
            _redoStack.value = emptyList()
            _isDrawingMode.value = false
            onLoaded()
        }
    }

    fun deleteSavedProject(projectId: String) {
        viewModelScope.launch {
            projectRepo.deleteProject(projectId)
        }
    }

    fun saveCurrentProject(silent: Boolean = false) {
        viewModelScope.launch {
            val current = _project.value
            val preview = withContext(Dispatchers.Default) {
                val w = 480
                val h = (w * (current.aspectRatio.ratioH / current.aspectRatio.ratioW)).toInt().coerceAtLeast(180)
                renderer.renderProject(current, w, h, drawCheckerboardIfTransparent = true)
            }
            projectRepo.saveProject(current, preview)
            preview.recycle()
            if (!silent) {
                _statusMessage.value = "Project saved to Studio"
            }
        }
    }

    // --- Undo / Redo Core ---
    private fun pushUndo(snapshot: CanvasProject = _project.value) {
        val updated = (_undoStack.value + snapshot).takeLast(40)
        _undoStack.value = updated
        _redoStack.value = emptyList()
    }

    fun commitHistorySnapshot(previousProject: CanvasProject) {
        if (previousProject != _project.value) {
            pushUndo(previousProject)
        }
    }

    fun undo() {
        val stack = _undoStack.value
        if (stack.isEmpty()) return
        val prev = stack.last()
        _redoStack.value = (_redoStack.value + _project.value).takeLast(40)
        _undoStack.value = stack.dropLast(1)
        _project.value = prev
        if (_selectedLayerId.value != null && prev.layers.none { it.id == _selectedLayerId.value }) {
            _selectedLayerId.value = prev.layers.lastOrNull()?.id
        }
    }

    fun redo() {
        val stack = _redoStack.value
        if (stack.isEmpty()) return
        val next = stack.last()
        _undoStack.value = (_undoStack.value + _project.value).takeLast(40)
        _redoStack.value = stack.dropLast(1)
        _project.value = next
        if (_selectedLayerId.value != null && next.layers.none { it.id == _selectedLayerId.value }) {
            _selectedLayerId.value = next.layers.lastOrNull()?.id
        }
    }

    // --- Editor Mutations ---
    fun selectLayer(layerId: String?) {
        _selectedLayerId.value = layerId
    }

    fun setDrawingMode(enabled: Boolean) {
        _isDrawingMode.value = enabled
    }

    fun updateProjectTitle(title: String) {
        pushUndo()
        _project.value = _project.value.copy(title = title.ifBlank { "Untitled Design" })
    }

    fun setAspectRatio(preset: AspectRatioPreset) {
        pushUndo()
        _project.value = _project.value.copy(aspectRatio = preset)
    }

    fun setBackground(bg: CanvasBackground) {
        pushUndo()
        _project.value = _project.value.copy(background = bg)
    }

    fun setBackgroundImageFromUri(uri: Uri) {
        viewModelScope.launch {
            val path = projectRepo.copyUriToAsset(uri, "bg") ?: return@launch
            pushUndo()
            _project.value = _project.value.copy(background = CanvasBackground.Image(path))
        }
    }

    fun addTextLayer(text: String = "NEW TEXT", preset: TextStylePreset? = null) {
        pushUndo()
        val layer = if (preset != null) {
            TextLayer(
                name = text.take(16),
                text = text,
                fontId = preset.fontId,
                colorArgb = preset.colorArgb,
                useGradient = preset.useGradient,
                gradientStartArgb = preset.gradientStartArgb,
                gradientEndArgb = preset.gradientEndArgb,
                strokeColorArgb = preset.strokeColorArgb,
                strokeWidth = preset.strokeWidth,
                shadowEnabled = preset.shadowEnabled,
                shadowColorArgb = preset.shadowColorArgb,
                bgEnabled = preset.bgEnabled,
                bgColorArgb = preset.bgColorArgb,
                isAllCaps = preset.isAllCaps
            )
        } else {
            TextLayer(name = text.take(16), text = text)
        }
        _project.value = _project.value.copy(layers = _project.value.layers + layer)
        _selectedLayerId.value = layer.id
    }

    fun addShapeLayer(shapeType: ShapeType) {
        pushUndo()
        val layer = ShapeLayer(
            name = shapeType.label,
            shapeType = shapeType
        )
        _project.value = _project.value.copy(layers = _project.value.layers + layer)
        _selectedLayerId.value = layer.id
    }

    fun addStickerLayer(stickerType: StickerType) {
        pushUndo()
        val primary = when (stickerType) {
            StickerType.BADGE_LIVE, StickerType.ICON_PLAY, StickerType.ICON_ARROW_RED -> 0xFFFF1744
            StickerType.BADGE_NEW, StickerType.ICON_VERIFIED -> 0xFF00E5FF
            StickerType.BADGE_HOT, StickerType.ICON_STAR, StickerType.ICON_CROWN -> 0xFFFFB300
            StickerType.BADGE_SUB -> 0xFFD90429
            StickerType.ICON_FIRE -> 0xFFFF6D00
        }
        val layer = StickerLayer(
            name = stickerType.label,
            stickerType = stickerType,
            labelText = stickerType.defaultText,
            primaryColorArgb = primary
        )
        _project.value = _project.value.copy(layers = _project.value.layers + layer)
        _selectedLayerId.value = layer.id
    }

    fun addImageLayerFromUri(uri: Uri) {
        viewModelScope.launch {
            val path = projectRepo.copyUriToAsset(uri, "img") ?: run {
                _statusMessage.value = "Unable to import image."
                return@launch
            }
            pushUndo()
            val layer = ImageLayer(name = "Photo Layer", imagePath = path)
            _project.value = _project.value.copy(layers = _project.value.layers + layer)
            _selectedLayerId.value = layer.id
        }
    }

    fun addDrawingStroke(stroke: DrawStroke) {
        pushUndo()
        val existing = _project.value.layers.lastOrNull()
        val updatedLayers = if (existing is DrawingLayer && !existing.isLocked) {
            _project.value.layers.dropLast(1) + existing.copy(strokes = existing.strokes + stroke)
        } else {
            val drawLayer = DrawingLayer(name = "Sketch", strokes = listOf(stroke))
            _project.value.layers + drawLayer
        }
        _project.value = _project.value.copy(layers = updatedLayers)
        _selectedLayerId.value = updatedLayers.last().id
    }

    fun updateLayer(layerId: String, recordUndo: Boolean = true, transform: (EditorLayer) -> EditorLayer) {
        val current = _project.value
        val target = current.layers.firstOrNull { it.id == layerId } ?: return
        if (recordUndo) pushUndo(current)
        val updated = current.layers.map { if (it.id == layerId) transform(target) else it }
        _project.value = current.copy(layers = updated)
    }

    fun updateLayerTransformTransient(
        layerId: String,
        xNorm: Float? = null,
        yNorm: Float? = null,
        scale: Float? = null,
        rotationDeg: Float? = null
    ) {
        val current = _project.value
        val updated = current.layers.map { layer ->
            if (layer.id != layerId || layer.isLocked) layer
            else {
                val nx = xNorm ?: layer.xNorm
                val ny = yNorm ?: layer.yNorm
                val ns = (scale ?: layer.scale).coerceIn(0.2f, 5.0f)
                val nr = rotationDeg ?: layer.rotationDeg
                when (layer) {
                    is TextLayer -> layer.copy(xNorm = nx, yNorm = ny, scale = ns, rotationDeg = nr)
                    is ShapeLayer -> layer.copy(xNorm = nx, yNorm = ny, scale = ns, rotationDeg = nr)
                    is StickerLayer -> layer.copy(xNorm = nx, yNorm = ny, scale = ns, rotationDeg = nr)
                    is ImageLayer -> layer.copy(xNorm = nx, yNorm = ny, scale = ns, rotationDeg = nr)
                    is DrawingLayer -> layer.copy(xNorm = nx, yNorm = ny, scale = ns, rotationDeg = nr)
                }
            }
        }
        _project.value = current.copy(layers = updated)
    }

    fun copyTransformProps(
        layer: EditorLayer,
        xNorm: Float = layer.xNorm,
        yNorm: Float = layer.yNorm,
        scale: Float = layer.scale,
        rotationDeg: Float = layer.rotationDeg,
        opacity: Float = layer.opacity,
        isVisible: Boolean = layer.isVisible,
        isLocked: Boolean = layer.isLocked,
        flipH: Boolean = layer.flipH,
        flipV: Boolean = layer.flipV,
        name: String = layer.name
    ): EditorLayer = when (layer) {
        is TextLayer -> layer.copy(
            name = name, xNorm = xNorm, yNorm = yNorm, scale = scale, rotationDeg = rotationDeg,
            opacity = opacity, isVisible = isVisible, isLocked = isLocked, flipH = flipH, flipV = flipV
        )
        is ShapeLayer -> layer.copy(
            name = name, xNorm = xNorm, yNorm = yNorm, scale = scale, rotationDeg = rotationDeg,
            opacity = opacity, isVisible = isVisible, isLocked = isLocked, flipH = flipH, flipV = flipV
        )
        is StickerLayer -> layer.copy(
            name = name, xNorm = xNorm, yNorm = yNorm, scale = scale, rotationDeg = rotationDeg,
            opacity = opacity, isVisible = isVisible, isLocked = isLocked, flipH = flipH, flipV = flipV
        )
        is ImageLayer -> layer.copy(
            name = name, xNorm = xNorm, yNorm = yNorm, scale = scale, rotationDeg = rotationDeg,
            opacity = opacity, isVisible = isVisible, isLocked = isLocked, flipH = flipH, flipV = flipV
        )
        is DrawingLayer -> layer.copy(
            name = name, xNorm = xNorm, yNorm = yNorm, scale = scale, rotationDeg = rotationDeg,
            opacity = opacity, isVisible = isVisible, isLocked = isLocked, flipH = flipH, flipV = flipV
        )
    }

    fun duplicateLayer(layerId: String) {
        val current = _project.value
        val src = current.layers.firstOrNull { it.id == layerId } ?: return
        pushUndo(current)
        val newId = UUID.randomUUID().toString()
        val copy = when (src) {
            is TextLayer -> src.copy(id = newId, name = "${src.name} Copy", xNorm = (src.xNorm + 0.05f).coerceAtMost(0.92f), yNorm = (src.yNorm + 0.05f).coerceAtMost(0.92f))
            is ShapeLayer -> src.copy(id = newId, name = "${src.name} Copy", xNorm = (src.xNorm + 0.05f).coerceAtMost(0.92f), yNorm = (src.yNorm + 0.05f).coerceAtMost(0.92f))
            is StickerLayer -> src.copy(id = newId, name = "${src.name} Copy", xNorm = (src.xNorm + 0.05f).coerceAtMost(0.92f), yNorm = (src.yNorm + 0.05f).coerceAtMost(0.92f))
            is ImageLayer -> src.copy(id = newId, name = "${src.name} Copy", xNorm = (src.xNorm + 0.05f).coerceAtMost(0.92f), yNorm = (src.yNorm + 0.05f).coerceAtMost(0.92f))
            is DrawingLayer -> src.copy(id = newId, name = "${src.name} Copy")
        }
        _project.value = current.copy(layers = current.layers + copy)
        _selectedLayerId.value = newId
    }

    fun deleteLayer(layerId: String) {
        val current = _project.value
        pushUndo(current)
        val remaining = current.layers.filterNot { it.id == layerId }
        _project.value = current.copy(layers = remaining)
        if (_selectedLayerId.value == layerId) {
            _selectedLayerId.value = remaining.lastOrNull()?.id
        }
    }

    fun moveLayerOrder(layerId: String, delta: Int) {
        val layers = _project.value.layers.toMutableList()
        val idx = layers.indexOfFirst { it.id == layerId }
        if (idx == -1) return
        val newIdx = (idx + delta).coerceIn(0, layers.lastIndex)
        if (newIdx == idx) return
        pushUndo()
        val item = layers.removeAt(idx)
        layers.add(newIdx, item)
        _project.value = _project.value.copy(layers = layers)
    }

    fun bringToFront(layerId: String) {
        val layers = _project.value.layers.toMutableList()
        val idx = layers.indexOfFirst { it.id == layerId }
        if (idx == -1 || idx == layers.lastIndex) return
        pushUndo()
        val item = layers.removeAt(idx)
        layers.add(item)
        _project.value = _project.value.copy(layers = layers)
    }

    fun sendToBack(layerId: String) {
        val layers = _project.value.layers.toMutableList()
        val idx = layers.indexOfFirst { it.id == layerId }
        if (idx <= 0) return
        pushUndo()
        val item = layers.removeAt(idx)
        layers.add(0, item)
        _project.value = _project.value.copy(layers = layers)
    }

    // --- Export HD ---
    fun exportProject(
        format: ExportFormat,
        resolution: ExportResolution,
        quality: Int,
        transparentBg: Boolean,
        shareAfter: Boolean,
        onShareIntent: (Intent) -> Unit
    ) {
        viewModelScope.launch {
            _isExporting.value = true
            try {
                val baseProject = _project.value
                val renderProject = if (transparentBg && format != ExportFormat.JPEG) {
                    baseProject.copy(background = CanvasBackground.Transparent)
                } else {
                    baseProject
                }
                val aspect = renderProject.aspectRatio
                val targetW: Int
                val targetH: Int
                if (aspect.ratioW >= aspect.ratioH) {
                    targetW = resolution.maxDimension
                    targetH = (targetW * (aspect.ratioH / aspect.ratioW)).toInt().coerceAtLeast(100)
                } else {
                    targetH = resolution.maxDimension
                    targetW = (targetH * (aspect.ratioW / aspect.ratioH)).toInt().coerceAtLeast(100)
                }

                val bitmap = withContext(Dispatchers.Default) {
                    renderer.renderProject(renderProject, targetW, targetH, drawCheckerboardIfTransparent = false)
                }

                if (shareAfter) {
                    val intent = MediaExporter.createShareIntent(getApplication(), bitmap, format, quality)
                    bitmap.recycle()
                    onShareIntent(intent)
                } else {
                    val res = MediaExporter.saveBitmapToGallery(
                        getApplication(),
                        bitmap,
                        renderProject.title.replace(" ", "_"),
                        format,
                        quality
                    )
                    bitmap.recycle()
                    res.onSuccess {
                        _statusMessage.value = "Saved ${targetW}×${targetH} ${format.extension.uppercase()} to Pictures/PixelCraft"
                    }.onFailure { err ->
                        _statusMessage.value = "Export failed: ${err.localizedMessage}"
                    }
                }
            } finally {
                _isExporting.value = false
            }
        }
    }

    // =========================================================================
    // EXTRA FEATURE 1: THUMBNAIL DECOMPOSER (Tap to Separate or Delete Elements)
    // =========================================================================

    fun loadDecomposerFromUri(uri: Uri) {
        viewModelScope.launch {
            val path = projectRepo.copyUriToAsset(uri, "decomp") ?: run {
                _decomposerState.update { it.copy(aiState = AiTaskState.Error("Failed to read thumbnail image.")) }
                return@launch
            }
            loadDecomposerFromPath(path)
        }
    }

    fun loadDecomposerFromDrawable(resId: Int) {
        viewModelScope.launch {
            val path = projectRepo.copyDrawableToAsset(resId, "decomp_sample") ?: return@launch
            loadDecomposerFromPath(path)
        }
    }

    fun loadDecomposerFromEditorLayer(layer: ImageLayer) {
        loadDecomposerFromPath(layer.imagePath)
    }

    private fun loadDecomposerFromPath(path: String) {
        viewModelScope.launch {
            val bmp = withContext(Dispatchers.IO) { BitmapFactory.decodeFile(path) } ?: return@launch
            _decomposerState.value = DecomposerUiState(
                sourceImagePath = path,
                workingBitmap = bmp,
                undoBitmaps = emptyList(),
                elements = emptyList(),
                selectedElementId = null,
                separatedLayers = emptyList(),
                aiState = AiTaskState.Idle
            )
        }
    }

    fun analyzeThumbnailElements() {
        val bmp = _decomposerState.value.workingBitmap ?: return
        viewModelScope.launch {
            _decomposerState.update { it.copy(aiState = AiTaskState.Loading("AI scanning text, logos & subjects...")) }
            try {
                val detected = aiService.detectThumbnailElements(bmp)
                _decomposerState.update {
                    it.copy(
                        elements = detected,
                        selectedElementId = detected.firstOrNull()?.id,
                        aiState = if (detected.isEmpty()) {
                            AiTaskState.Error("No distinct elements detected. You can still draw a custom box or use Brush Eraser.")
                        } else {
                            AiTaskState.Success("Found ${detected.size} selectable elements. Tap any element on the image!")
                        }
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _decomposerState.update {
                    it.copy(aiState = AiTaskState.Error(e.localizedMessage ?: "AI element detection failed."))
                }
            }
        }
    }

    fun selectDecomposerElement(elementId: String?) {
        _decomposerState.update { it.copy(selectedElementId = elementId) }
    }

    fun addManualElementBox(ymin: Int, xmin: Int, ymax: Int, xmax: Int) {
        val el = DetectedElement(
            type = DetectedElementType.OBJECT,
            label = "Custom Region",
            ymin = ymin.coerceIn(0, 960),
            xmin = xmin.coerceIn(0, 960),
            ymax = ymax.coerceIn(ymin + 30, 1000),
            xmax = xmax.coerceIn(xmin + 30, 1000)
        )
        _decomposerState.update {
            it.copy(
                elements = it.elements + el,
                selectedElementId = el.id
            )
        }
    }

    fun separateTappedElement(
        element: DetectedElement,
        convertTextToEditable: Boolean,
        useAiCleanFill: Boolean
    ) {
        val bmp = _decomposerState.value.workingBitmap ?: return
        viewModelScope.launch {
            val loadingText = if (useAiCleanFill) {
                "Separating \"${element.label}\" & AI-cleaning background..."
            } else {
                "Separating \"${element.label}\"..."
            }
            _decomposerState.update { it.copy(aiState = AiTaskState.Loading(loadingText)) }
            try {
                val centerX = ((element.xmin + element.xmax) / 2f) / 1000f
                val centerY = ((element.ymin + element.ymax) / 2f) / 1000f
                val widthNorm = ((element.xmax - element.xmin) / 1000f).coerceIn(0.12f, 0.95f)
                val heightNorm = ((element.ymax - element.ymin) / 1000f).coerceIn(0.08f, 0.95f)

                val newLayer: EditorLayer = if (convertTextToEditable && element.type == DetectedElementType.TEXT && element.extractedText.isNotBlank()) {
                    val parsedColor = runCatching {
                        android.graphics.Color.parseColor(element.colorHex).toLong() and 0xFFFFFFFFL
                    }.getOrDefault(0xFFFFFFFFL)
                    TextLayer(
                        name = element.extractedText.take(18),
                        text = element.extractedText,
                        xNorm = centerX,
                        yNorm = centerY,
                        fontSizeSp = (heightNorm * 220f).coerceIn(22f, 72f),
                        colorArgb = parsedColor,
                        strokeWidth = 6f,
                        shadowEnabled = true
                    )
                } else {
                    val patch = withContext(Dispatchers.Default) {
                        BitmapProcessor.cropElement(bmp, element, softEdgeFeather = true)
                    }
                    val patchPath = projectRepo.saveBitmapAsset(patch, "sep")
                    patch.recycle()
                    ImageLayer(
                        name = element.label.take(20),
                        imagePath = patchPath,
                        xNorm = centerX,
                        yNorm = centerY,
                        widthNorm = widthNorm,
                        heightNorm = heightNorm
                    )
                }

                // Clean-fill the region from the background thumbnail
                val cleanedBg = cleanElementRegionFromBitmap(bmp, element, useAiCleanFill)
                _decomposerState.update { state ->
                    state.copy(
                        workingBitmap = cleanedBg,
                        undoBitmaps = (state.undoBitmaps + bmp).takeLast(12),
                        elements = state.elements.map {
                            if (it.id == element.id) it.copy(isSeparated = true) else it
                        },
                        separatedLayers = state.separatedLayers + newLayer,
                        aiState = AiTaskState.Success("Separated \"${element.label}\" as editable layer!")
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _decomposerState.update {
                    it.copy(aiState = AiTaskState.Error(e.localizedMessage ?: "Separation failed."))
                }
            }
        }
    }

    fun deleteTappedElement(element: DetectedElement, useAiCleanFill: Boolean) {
        val bmp = _decomposerState.value.workingBitmap ?: return
        viewModelScope.launch {
            _decomposerState.update {
                it.copy(
                    aiState = AiTaskState.Loading(
                        if (useAiCleanFill) "AI removing \"${element.label}\"..." else "Removing \"${element.label}\"..."
                    )
                )
            }
            try {
                val cleaned = cleanElementRegionFromBitmap(bmp, element, useAiCleanFill)
                _decomposerState.update { state ->
                    state.copy(
                        workingBitmap = cleaned,
                        undoBitmaps = (state.undoBitmaps + bmp).takeLast(12),
                        elements = state.elements.map {
                            if (it.id == element.id) it.copy(isDeleted = true) else it
                        },
                        selectedElementId = null,
                        aiState = AiTaskState.Success("Deleted \"${element.label}\" from image.")
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _decomposerState.update {
                    it.copy(aiState = AiTaskState.Error(e.localizedMessage ?: "Failed to delete element."))
                }
            }
        }
    }

    private suspend fun cleanElementRegionFromBitmap(
        bmp: Bitmap,
        element: DetectedElement,
        useAi: Boolean
    ): Bitmap {
        val maskGrid = withContext(Dispatchers.Default) {
            BitmapProcessor.buildMaskFromElementBox(bmp.width, bmp.height, element)
        }
        return if (useAi) {
            val overlay = withContext(Dispatchers.Default) {
                BitmapProcessor.renderMagentaOverlayBitmap(bmp, maskGrid)
            }
            try {
                aiService.aiRemoveMaskedObject(bmp, overlay, element.label)
            } finally {
                overlay.recycle()
            }
        } else {
            withContext(Dispatchers.Default) {
                BitmapProcessor.fastLocalInpaint(bmp, maskGrid)
            }
        }
    }

    fun undoDecomposerEdit() {
        val state = _decomposerState.value
        val prev = state.undoBitmaps.lastOrNull() ?: return
        _decomposerState.value = state.copy(
            workingBitmap = prev,
            undoBitmaps = state.undoBitmaps.dropLast(1),
            aiState = AiTaskState.Idle
        )
    }

    fun openDecomposedInEditor(onReady: () -> Unit) {
        val state = _decomposerState.value
        val bgBmp = state.workingBitmap ?: return
        viewModelScope.launch {
            val bgPath = projectRepo.saveBitmapAsset(bgBmp, "decomp_bg")
            val ratio = if (bgBmp.width > bgBmp.height * 1.4f) {
                AspectRatioPreset.YOUTUBE_THUMB
            } else if (bgBmp.height > bgBmp.width * 1.4f) {
                AspectRatioPreset.STORY_REEL
            } else {
                AspectRatioPreset.SQUARE
            }

            // If user hasn't individually separated yet, auto-crop remaining active elements if desired,
            // otherwise use staged separatedLayers
            val finalLayers = if (state.separatedLayers.isNotEmpty()) {
                state.separatedLayers
            } else {
                state.elements.filter { !it.isDeleted }.map { el ->
                    val cx = ((el.xmin + el.xmax) / 2f) / 1000f
                    val cy = ((el.ymin + el.ymax) / 2f) / 1000f
                    val wn = ((el.xmax - el.xmin) / 1000f).coerceIn(0.12f, 0.95f)
                    val hn = ((el.ymax - el.ymin) / 1000f).coerceIn(0.08f, 0.95f)
                    if (el.type == DetectedElementType.TEXT && el.extractedText.isNotBlank()) {
                        val color = runCatching {
                            android.graphics.Color.parseColor(el.colorHex).toLong() and 0xFFFFFFFFL
                        }.getOrDefault(0xFFFFFFFFL)
                        TextLayer(
                            name = el.extractedText.take(18),
                            text = el.extractedText,
                            xNorm = cx,
                            yNorm = cy,
                            fontSizeSp = (hn * 210f).coerceIn(20f, 68f),
                            colorArgb = color,
                            strokeWidth = 6f
                        )
                    } else {
                        val patch = withContext(Dispatchers.Default) {
                            BitmapProcessor.cropElement(bgBmp, el, softEdgeFeather = true)
                        }
                        val patchPath = projectRepo.saveBitmapAsset(patch, "sep")
                        patch.recycle()
                        ImageLayer(
                            name = el.label.take(20),
                            imagePath = patchPath,
                            xNorm = cx,
                            yNorm = cy,
                            widthNorm = wn,
                            heightNorm = hn
                        )
                    }
                }
            }

            val project = CanvasProject(
                id = UUID.randomUUID().toString(),
                title = "Decomposed Thumbnail",
                aspectRatio = ratio,
                background = CanvasBackground.Image(bgPath),
                layers = finalLayers
            )
            _project.value = project
            _selectedLayerId.value = finalLayers.lastOrNull()?.id
            _undoStack.value = emptyList()
            _redoStack.value = emptyList()
            onReady()
        }
    }

    // =========================================================================
    // EXTRA FEATURE 2: OBJECT REMOVER (Manual Brush & Auto Smart Brush)
    // =========================================================================

    fun loadRemoverFromUri(uri: Uri) {
        viewModelScope.launch {
            val path = projectRepo.copyUriToAsset(uri, "rem") ?: return@launch
            val bmp = withContext(Dispatchers.IO) { BitmapFactory.decodeFile(path) } ?: return@launch
            _removerState.value = RemoverUiState(
                sourceLayerId = null,
                currentBitmap = bmp,
                originalBitmap = bmp
            )
        }
    }

    fun loadRemoverFromDrawable(resId: Int) {
        viewModelScope.launch {
            val path = projectRepo.copyDrawableToAsset(resId, "rem_sample") ?: return@launch
            val bmp = withContext(Dispatchers.IO) { BitmapFactory.decodeFile(path) } ?: return@launch
            _removerState.value = RemoverUiState(
                sourceLayerId = null,
                currentBitmap = bmp,
                originalBitmap = bmp
            )
        }
    }

    fun loadRemoverFromEditorLayer(layer: ImageLayer) {
        viewModelScope.launch {
            val bmp = withContext(Dispatchers.IO) { BitmapFactory.decodeFile(layer.imagePath) } ?: return@launch
            _removerState.value = RemoverUiState(
                sourceLayerId = layer.id,
                currentBitmap = bmp,
                originalBitmap = bmp
            )
        }
    }

    fun setBrushMode(mode: BrushMode) {
        _removerState.update { it.copy(brushMode = mode) }
    }

    fun setBrushRadius(radiusNorm: Float) {
        _removerState.update { it.copy(brushRadiusNorm = radiusNorm.coerceIn(0.012f, 0.12f)) }
    }

    fun setAutoTolerance(tolerance: Float) {
        _removerState.update { it.copy(autoTolerance = tolerance.coerceIn(0.06f, 0.48f)) }
    }

    fun addManualBrushStroke(stroke: NormalizedBrushStroke) {
        _removerState.update { it.copy(manualStrokes = it.manualStrokes + stroke) }
    }

    fun handleAutoBrushTap(xNorm: Float, yNorm: Float) {
        val state = _removerState.value
        val bmp = state.currentBitmap ?: return
        viewModelScope.launch {
            val maskGrid = withContext(Dispatchers.Default) {
                BitmapProcessor.computeAutoRegionMask(bmp, xNorm, yNorm, state.autoTolerance)
            }
            _removerState.update {
                it.copy(
                    autoMasks = it.autoMasks + maskGrid,
                    aiState = AiTaskState.Success("Auto-snapped region selected. Tap Erase to remove!")
                )
            }
        }
    }

    fun handleAiSmartSelectTap(xNorm: Float, yNorm: Float) {
        val bmp = _removerState.value.currentBitmap ?: return
        viewModelScope.launch {
            _removerState.update { it.copy(aiState = AiTaskState.Loading("AI detecting object under your tap...")) }
            try {
                val detected = aiService.detectObjectAtPoint(bmp, xNorm, yNorm)
                if (detected == null) {
                    _removerState.update { it.copy(aiState = AiTaskState.Error("No object detected at tap point.")) }
                    return@launch
                }
                val boxMask = withContext(Dispatchers.Default) {
                    BitmapProcessor.buildMaskFromElementBox(bmp.width, bmp.height, detected)
                }
                _removerState.update {
                    it.copy(
                        autoMasks = it.autoMasks + boxMask,
                        aiState = AiTaskState.Success("AI selected \"${detected.label}\". Tap AI Remove or Quick Erase!")
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _removerState.update { it.copy(aiState = AiTaskState.Error(e.localizedMessage ?: "AI select failed.")) }
            }
        }
    }

    fun undoRemoverMaskStroke() {
        _removerState.update { state ->
            if (state.brushMode == BrushMode.MANUAL && state.manualStrokes.isNotEmpty()) {
                state.copy(manualStrokes = state.manualStrokes.dropLast(1))
            } else if (state.autoMasks.isNotEmpty()) {
                state.copy(autoMasks = state.autoMasks.dropLast(1))
            } else if (state.manualStrokes.isNotEmpty()) {
                state.copy(manualStrokes = state.manualStrokes.dropLast(1))
            } else {
                state
            }
        }
    }

    fun clearRemoverMask() {
        _removerState.update {
            it.copy(manualStrokes = emptyList(), autoMasks = emptyList(), aiState = AiTaskState.Idle)
        }
    }

    fun setCompareOriginal(show: Boolean) {
        _removerState.update { it.copy(showOriginalCompare = show) }
    }

    fun applyObjectRemoval(useAiMagic: Boolean) {
        val state = _removerState.value
        val bmp = state.currentBitmap ?: return
        if (state.manualStrokes.isEmpty() && state.autoMasks.isEmpty()) {
            _removerState.update { it.copy(aiState = AiTaskState.Error("Paint or tap an object first to select it.")) }
            return
        }
        viewModelScope.launch {
            _removerState.update {
                it.copy(
                    aiState = AiTaskState.Loading(
                        if (useAiMagic) "AI reconstructing background..." else "Erasing brushed region..."
                    )
                )
            }
            try {
                val maskGrid = withContext(Dispatchers.Default) {
                    BitmapProcessor.buildMaskFromStrokesAndAuto(
                        bmp.width,
                        bmp.height,
                        state.manualStrokes,
                        state.autoMasks
                    )
                }
                val resultBmp = if (useAiMagic) {
                    val overlay = withContext(Dispatchers.Default) {
                        BitmapProcessor.renderMagentaOverlayBitmap(bmp, maskGrid)
                    }
                    try {
                        aiService.aiRemoveMaskedObject(bmp, overlay)
                    } finally {
                        overlay.recycle()
                    }
                } else {
                    withContext(Dispatchers.Default) {
                        BitmapProcessor.fastLocalInpaint(bmp, maskGrid)
                    }
                }

                _removerState.update {
                    it.copy(
                        currentBitmap = resultBmp,
                        undoStack = (it.undoStack + bmp).takeLast(15),
                        redoStack = emptyList(),
                        manualStrokes = emptyList(),
                        autoMasks = emptyList(),
                        aiState = AiTaskState.Success(
                            if (useAiMagic) "AI Magic Removal complete!" else "Quick Erase complete!"
                        )
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _removerState.update {
                    it.copy(aiState = AiTaskState.Error(e.localizedMessage ?: "Object removal failed."))
                }
            }
        }
    }

    fun undoRemoverResult() {
        val state = _removerState.value
        val prev = state.undoStack.lastOrNull() ?: return
        val curr = state.currentBitmap ?: return
        _removerState.value = state.copy(
            currentBitmap = prev,
            undoStack = state.undoStack.dropLast(1),
            redoStack = (state.redoStack + curr).takeLast(15),
            aiState = AiTaskState.Idle
        )
    }

    fun redoRemoverResult() {
        val state = _removerState.value
        val next = state.redoStack.lastOrNull() ?: return
        val curr = state.currentBitmap ?: return
        _removerState.value = state.copy(
            currentBitmap = next,
            undoStack = (state.undoStack + curr).takeLast(15),
            redoStack = state.redoStack.dropLast(1),
            aiState = AiTaskState.Idle
        )
    }

    fun applyRemoverResultToEditor(onDone: () -> Unit) {
        val state = _removerState.value
        val bmp = state.currentBitmap ?: return
        viewModelScope.launch {
            val path = projectRepo.saveBitmapAsset(bmp, "erased")
            renderer.invalidateCache()
            val layerId = state.sourceLayerId
            if (layerId != null && _project.value.layers.any { it.id == layerId }) {
                updateLayer(layerId) { layer ->
                    if (layer is ImageLayer) layer.copy(imagePath = path) else layer
                }
            } else {
                val ratio = if (bmp.width > bmp.height * 1.4f) AspectRatioPreset.YOUTUBE_THUMB
                else if (bmp.height > bmp.width * 1.4f) AspectRatioPreset.STORY_REEL
                else AspectRatioPreset.SQUARE
                val fresh = CanvasProject(
                    title = "Cleaned Photo",
                    aspectRatio = ratio,
                    background = CanvasBackground.Solid(0xFF0B0D14),
                    layers = listOf(
                        ImageLayer(
                            name = "Cleaned Image",
                            imagePath = path,
                            widthNorm = 0.92f,
                            heightNorm = 0.92f
                        )
                    )
                )
                _project.value = fresh
                _selectedLayerId.value = fresh.layers.first().id
                _undoStack.value = emptyList()
                _redoStack.value = emptyList()
            }
            onDone()
        }
    }

    fun exportRemoverBitmap(format: ExportFormat, quality: Int) {
        val bmp = _removerState.value.currentBitmap ?: return
        viewModelScope.launch {
            val res = MediaExporter.saveBitmapToGallery(getApplication(), bmp, "PixelCraft_Clean", format, quality)
            res.onSuccess {
                _removerState.update { it.copy(aiState = AiTaskState.Success("Saved HD image to Pictures/PixelCraft")) }
            }.onFailure { err ->
                _removerState.update { it.copy(aiState = AiTaskState.Error("Save failed: ${err.localizedMessage}")) }
            }
        }
    }
}
