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
import com.example.engine.AddAutoMaskCommand
import com.example.engine.AddBrushMaskCommand
import com.example.engine.AddDrawingStrokeCommand
import com.example.engine.AddLayerCommand
import com.example.engine.AddManualElementBoxCommand
import com.example.engine.ApplyObjectRemovalCommand
import com.example.engine.BitmapProcessor
import com.example.engine.CanvasRenderer
import com.example.engine.ClearMasksCommand
import com.example.engine.CommandHistoryManager
import com.example.engine.DecomposeElementCommand
import com.example.engine.DecomposerHistoryState
import com.example.engine.DeleteLayerCommand
import com.example.engine.DuplicateLayerCommand
import com.example.engine.EditorCommandFactory
import com.example.engine.EditorHistoryState
import com.example.engine.HistoryStatus
import com.example.engine.MaskGrid
import com.example.engine.MediaExporter
import com.example.engine.ModifyLayerCommand
import com.example.engine.ProjectAutoSaveTracker
import com.example.engine.ProjectSnapshotCommand
import com.example.engine.RemoveLastAutoMaskCommand
import com.example.engine.RemoveLastBrushMaskCommand
import com.example.engine.RemoverHistoryState
import com.example.engine.ReorderLayerCommand
import com.example.engine.UndoableCommand
import com.example.model.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.util.UUID

sealed interface AiTaskState {
    data object Idle : AiTaskState
    data class Loading(val message: String) : AiTaskState
    data class Success(val message: String) : AiTaskState
    data class Error(val message: String) : AiTaskState
}

sealed interface AutoSaveStatus {
    data object Idle : AutoSaveStatus
    data object Saving : AutoSaveStatus
    data class Saved(val savedAtMillis: Long, val isBackgroundSave: Boolean = false) : AutoSaveStatus
}

data class DecomposerUiState(
    val sourceImagePath: String? = null,
    val workingBitmap: Bitmap? = null,
    val canUndo: Boolean = false,
    val canRedo: Boolean = false,
    val undoLabel: String? = null,
    val redoLabel: String? = null,
    val elements: List<DetectedElement> = emptyList(),
    val selectedElementId: String? = null,
    val separatedLayers: List<EditorLayer> = emptyList(),
    val aiState: AiTaskState = AiTaskState.Idle
)

data class RemoverUiState(
    val sourceLayerId: String? = null, // Non-null if editing an existing ImageLayer from Editor
    val currentBitmap: Bitmap? = null,
    val originalBitmap: Bitmap? = null,
    val canUndo: Boolean = false,
    val canRedo: Boolean = false,
    val undoLabel: String? = null,
    val redoLabel: String? = null,
    val undoCount: Int = 0,
    val redoCount: Int = 0,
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

    private val editorHistory = CommandHistoryManager<EditorHistoryState>(maxCapacity = 40)
    private val _editorHistoryStatus = MutableStateFlow(HistoryStatus())
    val canUndo: StateFlow<Boolean> = _editorHistoryStatus.map { it.canUndo }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)
    val canRedo: StateFlow<Boolean> = _editorHistoryStatus.map { it.canRedo }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)
    val undoActionLabel: StateFlow<String?> = _editorHistoryStatus.map { it.undoLabel }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)
    val redoActionLabel: StateFlow<String?> = _editorHistoryStatus.map { it.redoLabel }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    private val _statusMessage = MutableStateFlow<String?>(null)
    val statusMessage: StateFlow<String?> = _statusMessage.asStateFlow()

    private val _isExporting = MutableStateFlow(false)
    val isExporting: StateFlow<Boolean> = _isExporting.asStateFlow()

    // Auto-save state & Room persistence coordinator
    private val autoSaveTracker = ProjectAutoSaveTracker()
    private val saveMutex = Mutex()
    private val persistenceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _autoSaveStatus = MutableStateFlow<AutoSaveStatus>(AutoSaveStatus.Idle)
    val autoSaveStatus: StateFlow<AutoSaveStatus> = _autoSaveStatus.asStateFlow()

    // Decomposer state & command history
    private val decomposerHistory = CommandHistoryManager<DecomposerHistoryState<Bitmap>>(maxCapacity = 16)
    private val _decomposerState = MutableStateFlow(DecomposerUiState())
    val decomposerState: StateFlow<DecomposerUiState> = _decomposerState.asStateFlow()

    // Object Remover state & command history
    private val removerHistory = CommandHistoryManager<RemoverHistoryState<Bitmap>>(maxCapacity = 24)
    private val _removerState = MutableStateFlow(RemoverUiState())
    val removerState: StateFlow<RemoverUiState> = _removerState.asStateFlow()

    // Drawing mode inside Editor
    private val _isDrawingMode = MutableStateFlow(false)
    val isDrawingMode: StateFlow<Boolean> = _isDrawingMode.asStateFlow()

    // Triggers opening Photo-to-Shape Studio after uploading a photo
    private val _pendingShapeStudioLayerId = MutableStateFlow<String?>(null)
    val pendingShapeStudioLayerId: StateFlow<String?> = _pendingShapeStudioLayerId.asStateFlow()

    val customFonts = com.example.ui.theme.FontCatalog.customFonts
    val recentFontIds = com.example.ui.theme.FontCatalog.recentFontIds

    init {
        com.example.ui.theme.FontCatalog.ensureCustomFontsLoaded(application)
        autoSaveTracker.onProjectInitialized(_project.value, alreadyPersisted = false, markDirtyImmediately = false)
        startAutoSaveLoops()
    }

    @OptIn(FlowPreview::class)
    private fun startAutoSaveLoops() {
        viewModelScope.launch {
            _project
                .drop(1)
                .onEach { proj -> autoSaveTracker.onProjectChanged(proj) }
                .debounce(3000L)
                .collect {
                    persistIfDirty(isBackgroundSave = false)
                }
        }
        viewModelScope.launch {
            while (true) {
                delay(4500L)
                persistIfDirty(isBackgroundSave = false)
            }
        }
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
    fun importCustomFonts(uris: List<Uri>) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            val importedList = withContext(Dispatchers.IO) {
                uris.mapNotNull { uri ->
                    com.example.ui.theme.FontCatalog.importCustomFontFromUri(getApplication(), uri)
                }
            }
            if (importedList.isEmpty()) {
                _statusMessage.value = "Invalid font file. Please choose valid .ttf or .otf font files."
                return@launch
            }
            val latest = importedList.last()
            applyFontToSelectionOrKeep(latest.id)
            _statusMessage.value = if (importedList.size == 1) {
                "Imported font: ${latest.displayName}"
            } else {
                "Imported ${importedList.size} custom fonts!"
            }
        }
    }

    fun applyFontToSelectionOrAddText(fontId: String) {
        com.example.ui.theme.FontCatalog.markFontUsed(fontId)
        val selId = _selectedLayerId.value
        val selLayer = _project.value.layers.firstOrNull { it.id == selId }
        if (selLayer is TextLayer) {
            updateLayer(selLayer.id, label = "Change Font") { selLayer.copy(fontId = fontId) }
        } else {
            val newLayer = TextLayer(name = "Text", text = "PIXELCRAFT", fontId = fontId)
            executeEditorCommand(AddLayerCommand(newLayer, label = "Add Text"))
        }
    }

    private fun applyFontToSelectionOrKeep(fontId: String) {
        com.example.ui.theme.FontCatalog.markFontUsed(fontId)
        val selId = _selectedLayerId.value
        val selLayer = _project.value.layers.firstOrNull { it.id == selId }
        if (selLayer is TextLayer) {
            updateLayer(selLayer.id) { selLayer.copy(fontId = fontId) }
        }
    }

    fun renameCustomFont(fontId: String, newName: String) {
        viewModelScope.launch {
            val renamed = withContext(Dispatchers.IO) {
                com.example.ui.theme.FontCatalog.renameCustomFont(getApplication(), fontId, newName)
            }
            if (renamed == null) {
                _statusMessage.value = "Could not rename font (name empty or already exists)."
                return@launch
            }
            // Update any text layers in current project referencing the old custom font ID
            val hasRefs = _project.value.layers.any { it is TextLayer && it.fontId == fontId }
            if (hasRefs) {
                _project.value = _project.value.copy(
                    layers = _project.value.layers.map { l ->
                        if (l is TextLayer && l.fontId == fontId) l.copy(fontId = renamed.id) else l
                    }
                )
            }
            _statusMessage.value = "Renamed font to ${renamed.displayName}"
        }
    }

    fun deleteCustomFont(fontId: String) {
        viewModelScope.launch {
            val ok = withContext(Dispatchers.IO) {
                com.example.ui.theme.FontCatalog.deleteCustomFont(getApplication(), fontId)
            }
            if (ok) {
                val hasRefs = _project.value.layers.any { it is TextLayer && it.fontId == fontId }
                if (hasRefs) {
                    _project.value = _project.value.copy(
                        layers = _project.value.layers.map { l ->
                            if (l is TextLayer && l.fontId == fontId) l.copy(fontId = "anton") else l
                        }
                    )
                }
                _statusMessage.value = "Removed custom font."
            }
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
                autoSaveTracker.onProjectInitialized(loaded, alreadyPersisted = false, markDirtyImmediately = true)
                _autoSaveStatus.value = AutoSaveStatus.Idle
                _project.value = loaded
                _selectedLayerId.value = loaded.layers.lastOrNull()?.id
                clearEditorHistory()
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
                autoSaveTracker.onProjectInitialized(fresh, alreadyPersisted = false, markDirtyImmediately = false)
                _autoSaveStatus.value = AutoSaveStatus.Idle
                _project.value = fresh
                _selectedLayerId.value = fresh.layers.lastOrNull()?.id
                clearEditorHistory()
                _isDrawingMode.value = false
                onReady?.invoke()
            }
        } else {
            val fresh = TemplatePresets.createStarterProject(templateKey)
            autoSaveTracker.onProjectInitialized(fresh, alreadyPersisted = false, markDirtyImmediately = false)
            _autoSaveStatus.value = AutoSaveStatus.Idle
            _project.value = fresh
            _selectedLayerId.value = fresh.layers.lastOrNull()?.id
            clearEditorHistory()
            _isDrawingMode.value = false
            onReady?.invoke()
        }
    }

    fun consumePendingShapeStudioLayerId() {
        _pendingShapeStudioLayerId.value = null
    }

    fun startProjectWithImportedPhoto(
        uri: Uri,
        openShapeStudio: Boolean = false,
        onReady: () -> Unit
    ) {
        viewModelScope.launch {
            val path = projectRepo.copyUriToAsset(uri, "photo") ?: run {
                _statusMessage.value = "Could not load selected photo."
                return@launch
            }
            val photoLayer = ImageLayer(
                name = if (openShapeStudio) "Photo Shape" else "Main Photo",
                imagePath = path,
                widthNorm = if (openShapeStudio) 0.68f else 0.88f,
                heightNorm = if (openShapeStudio) 0.68f else 0.88f
            )
            val layers = if (openShapeStudio) {
                listOf(photoLayer)
            } else {
                listOf(
                    photoLayer,
                    TextLayer(
                        name = "Caption",
                        text = "ADD TEXT",
                        fontId = "anton",
                        fontSizeSp = 40f,
                        yNorm = 0.82f
                    )
                )
            }
            val fresh = CanvasProject(
                id = UUID.randomUUID().toString(),
                title = if (openShapeStudio) "Photo Shape" else "Photo Edit",
                aspectRatio = AspectRatioPreset.SQUARE,
                background = CanvasBackground.Solid(0xFF0F111A),
                layers = layers
            )
            autoSaveTracker.onProjectInitialized(fresh, alreadyPersisted = false, markDirtyImmediately = true)
            _autoSaveStatus.value = AutoSaveStatus.Idle
            _project.value = fresh
            _selectedLayerId.value = photoLayer.id
            clearEditorHistory()
            _pendingShapeStudioLayerId.value = if (openShapeStudio) photoLayer.id else null
            onReady()
        }
    }

    fun openSavedProject(projectId: String, onLoaded: () -> Unit) {
        viewModelScope.launch {
            val loaded = projectRepo.loadProject(projectId) ?: run {
                _statusMessage.value = "Failed to open project."
                return@launch
            }
            autoSaveTracker.onProjectInitialized(loaded, alreadyPersisted = true)
            _autoSaveStatus.value = AutoSaveStatus.Saved(loaded.updatedAt)
            _project.value = loaded
            _selectedLayerId.value = loaded.layers.lastOrNull()?.id
            clearEditorHistory()
            _isDrawingMode.value = false
            onLoaded()
        }
    }

    fun deleteSavedProject(projectId: String) {
        autoSaveTracker.onProjectDeleted(projectId, _project.value)
        viewModelScope.launch {
            projectRepo.deleteProject(projectId)
        }
    }

    fun saveCurrentProject(silent: Boolean = false) {
        persistenceScope.launch {
            persistProjectNow(isBackgroundSave = false, showToast = !silent)
        }
    }

    fun flushAutoSave() {
        persistenceScope.launch {
            persistIfDirty(isBackgroundSave = false)
        }
    }

    fun onAppBackgrounded() {
        persistenceScope.launch {
            persistIfDirty(isBackgroundSave = true)
        }
    }

    private suspend fun persistIfDirty(isBackgroundSave: Boolean) {
        val current = _project.value
        if (!autoSaveTracker.shouldAutoSave(current)) return
        persistProjectNow(isBackgroundSave = isBackgroundSave, showToast = false)
    }

    private suspend fun persistProjectNow(isBackgroundSave: Boolean, showToast: Boolean) {
        withContext(NonCancellable) {
            saveMutex.withLock {
                val snapshot = _project.value
                _autoSaveStatus.value = AutoSaveStatus.Saving
                val preview = withContext(Dispatchers.Default) {
                    val w = 480
                    val h = (w * (snapshot.aspectRatio.ratioH / snapshot.aspectRatio.ratioW)).toInt().coerceAtLeast(180)
                    renderer.renderProject(snapshot, w, h, drawCheckerboardIfTransparent = true)
                }
                try {
                    projectRepo.saveProject(snapshot, preview)
                    autoSaveTracker.markSaved(snapshot, _project.value)
                    _autoSaveStatus.value = AutoSaveStatus.Saved(
                        savedAtMillis = System.currentTimeMillis(),
                        isBackgroundSave = isBackgroundSave
                    )
                    if (showToast) {
                        _statusMessage.value = "Project saved to Studio"
                    }
                } finally {
                    preview.recycle()
                }
            }
        }
    }

    override fun onCleared() {
        if (autoSaveTracker.shouldAutoSave(_project.value)) {
            persistenceScope.launch {
                persistIfDirty(isBackgroundSave = true)
            }
        }
        super.onCleared()
    }

    // --- Undo / Redo Core (Command Pattern) ---
    private fun currentEditorHistoryState(): EditorHistoryState = EditorHistoryState(
        project = _project.value,
        selectedLayerId = _selectedLayerId.value
    )

    private fun applyEditorHistoryState(state: EditorHistoryState) {
        _project.value = state.project
        _selectedLayerId.value = state.selectedLayerId
        _editorHistoryStatus.value = editorHistory.status()
    }

    private fun executeEditorCommand(command: UndoableCommand<EditorHistoryState>) {
        val next = editorHistory.executeAndRecord(command, currentEditorHistoryState())
        applyEditorHistoryState(next)
    }

    private fun clearEditorHistory() {
        editorHistory.clear()
        _editorHistoryStatus.value = editorHistory.status()
    }

    fun commitHistorySnapshot(previousProject: CanvasProject) {
        val prevState = EditorHistoryState(
            project = previousProject,
            selectedLayerId = _selectedLayerId.value
        )
        val currState = currentEditorHistoryState()
        val cmd = EditorCommandFactory.fromProjectDiff(prevState, currState) ?: return
        editorHistory.recordAlreadyExecuted(cmd)
        _editorHistoryStatus.value = editorHistory.status()
    }

    fun undo() {
        val result = editorHistory.undo(currentEditorHistoryState()) ?: return
        applyEditorHistoryState(result.state)
    }

    fun redo() {
        val result = editorHistory.redo(currentEditorHistoryState()) ?: return
        applyEditorHistoryState(result.state)
    }

    // --- Editor Mutations ---
    fun selectLayer(layerId: String?) {
        _selectedLayerId.value = layerId
    }

    fun setDrawingMode(enabled: Boolean) {
        _isDrawingMode.value = enabled
    }

    fun updateProjectTitle(title: String) {
        val prev = currentEditorHistoryState()
        val nextTitle = title.ifBlank { "Untitled Design" }
        if (prev.project.title == nextTitle) return
        val next = prev.copy(project = prev.project.copy(title = nextTitle))
        executeEditorCommand(ProjectSnapshotCommand(prev, next, label = "Rename Project"))
    }

    fun setAspectRatio(preset: AspectRatioPreset) {
        val prev = currentEditorHistoryState()
        if (prev.project.aspectRatio == preset) return
        val next = prev.copy(project = prev.project.copy(aspectRatio = preset))
        executeEditorCommand(ProjectSnapshotCommand(prev, next, label = "Change Aspect Ratio"))
    }

    fun setBackground(bg: CanvasBackground) {
        val prev = currentEditorHistoryState()
        if (prev.project.background == bg) return
        val next = prev.copy(project = prev.project.copy(background = bg))
        executeEditorCommand(ProjectSnapshotCommand(prev, next, label = "Change Background"))
    }

    fun setBackgroundImageFromUri(uri: Uri) {
        viewModelScope.launch {
            val path = projectRepo.copyUriToAsset(uri, "bg") ?: return@launch
            val prev = currentEditorHistoryState()
            val next = prev.copy(project = prev.project.copy(background = CanvasBackground.Image(path)))
            executeEditorCommand(ProjectSnapshotCommand(prev, next, label = "Change Background Photo"))
        }
    }

    fun addTextLayer(text: String = "NEW TEXT", preset: TextStylePreset? = null) {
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
        executeEditorCommand(AddLayerCommand(layer, label = "Add Text"))
    }

    fun addShapeLayer(shapeType: ShapeType) {
        val layer = ShapeLayer(
            name = shapeType.label,
            shapeType = shapeType
        )
        executeEditorCommand(AddLayerCommand(layer, label = "Add ${shapeType.label}"))
    }

    fun addStickerLayer(stickerType: StickerType) {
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
        executeEditorCommand(AddLayerCommand(layer, label = "Add ${stickerType.label}"))
    }

    fun addImageLayerFromUri(uri: Uri, openShapeStudio: Boolean = false) {
        viewModelScope.launch {
            val path = projectRepo.copyUriToAsset(uri, "img") ?: run {
                _statusMessage.value = "Unable to import image."
                return@launch
            }
            val layer = ImageLayer(
                name = if (openShapeStudio) "Photo Shape" else "Photo Layer",
                imagePath = path
            )
            executeEditorCommand(AddLayerCommand(layer, label = if (openShapeStudio) "Add Photo Shape" else "Add Image"))
            if (openShapeStudio) {
                _pendingShapeStudioLayerId.value = layer.id
            }
        }
    }

    fun replaceImageLayerPhotoFromUri(layerId: String, uri: Uri) {
        viewModelScope.launch {
            val path = projectRepo.copyUriToAsset(uri, "img") ?: run {
                _statusMessage.value = "Unable to load replacement photo."
                return@launch
            }
            updateLayer(layerId, label = "Change Photo") { layer ->
                if (layer is ImageLayer) layer.copy(imagePath = path) else layer
            }
        }
    }

    fun aiIsolateSelectedImageBackground(layerId: String) {
        val target = _project.value.layers.firstOrNull { it.id == layerId } as? ImageLayer ?: return
        viewModelScope.launch {
            _statusMessage.value = "AI removing background for cutout..."
            try {
                val src = withContext(Dispatchers.IO) { BitmapFactory.decodeFile(target.imagePath) }
                    ?: throw IllegalStateException("Could not load image layer.")
                val cutout = try {
                    aiService.aiIsolateSubject(src)
                } finally {
                    src.recycle()
                }
                val newPath = projectRepo.saveBitmapAsset(cutout, "cutout")
                cutout.recycle()
                renderer.invalidateCache(target.imagePath)
                updateLayer(layerId, label = "AI Subject Cutout") { l ->
                    if (l is ImageLayer) l.copy(imagePath = newPath, rimGlowEnabled = true) else l
                }
                _statusMessage.value = "Subject cutout ready with Rim Glow!"
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _statusMessage.value = "Cutout failed: ${e.localizedMessage}"
            }
        }
    }

    fun addDrawingStroke(stroke: DrawStroke) {
        val drawLayer = DrawingLayer(name = "Sketch", strokes = listOf(stroke))
        executeEditorCommand(AddDrawingStrokeCommand(stroke = stroke, newLayerTemplate = drawLayer))
    }

    fun updateLayer(
        layerId: String,
        recordUndo: Boolean = true,
        label: String? = null,
        transform: (EditorLayer) -> EditorLayer
    ) {
        val current = _project.value
        val target = current.layers.firstOrNull { it.id == layerId } ?: return
        val after = transform(target)
        if (after == target) return
        if (recordUndo) {
            val cmdLabel = label ?: EditorCommandFactory.inferLayerEditLabel(target, after)
            executeEditorCommand(
                ModifyLayerCommand(
                    layerId = layerId,
                    beforeLayer = target,
                    afterLayer = after,
                    label = cmdLabel
                )
            )
        } else {
            val updated = current.layers.map { if (it.id == layerId) after else it }
            _project.value = current.copy(layers = updated)
        }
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
        val newId = UUID.randomUUID().toString()
        val copy = when (src) {
            is TextLayer -> src.copy(id = newId, name = "${src.name} Copy", xNorm = (src.xNorm + 0.05f).coerceAtMost(0.92f), yNorm = (src.yNorm + 0.05f).coerceAtMost(0.92f))
            is ShapeLayer -> src.copy(id = newId, name = "${src.name} Copy", xNorm = (src.xNorm + 0.05f).coerceAtMost(0.92f), yNorm = (src.yNorm + 0.05f).coerceAtMost(0.92f))
            is StickerLayer -> src.copy(id = newId, name = "${src.name} Copy", xNorm = (src.xNorm + 0.05f).coerceAtMost(0.92f), yNorm = (src.yNorm + 0.05f).coerceAtMost(0.92f))
            is ImageLayer -> src.copy(id = newId, name = "${src.name} Copy", xNorm = (src.xNorm + 0.05f).coerceAtMost(0.92f), yNorm = (src.yNorm + 0.05f).coerceAtMost(0.92f))
            is DrawingLayer -> src.copy(id = newId, name = "${src.name} Copy")
        }
        executeEditorCommand(DuplicateLayerCommand(sourceLayerId = layerId, duplicatedLayer = copy))
    }

    fun deleteLayer(layerId: String) {
        val target = _project.value.layers.firstOrNull { it.id == layerId } ?: return
        executeEditorCommand(DeleteLayerCommand(layerId = layerId, label = "Delete ${target.name}"))
    }

    fun moveLayerOrder(layerId: String, delta: Int) {
        val layers = _project.value.layers
        val idx = layers.indexOfFirst { it.id == layerId }
        if (idx == -1) return
        val newIdx = (idx + delta).coerceIn(0, layers.lastIndex)
        if (newIdx == idx) return
        executeEditorCommand(
            ReorderLayerCommand(
                layerId = layerId,
                fromIndex = idx,
                toIndex = newIdx,
                label = if (delta > 0) "Move Layer Up" else "Move Layer Down"
            )
        )
    }

    fun bringToFront(layerId: String) {
        val layers = _project.value.layers
        val idx = layers.indexOfFirst { it.id == layerId }
        if (idx == -1 || idx == layers.lastIndex) return
        executeEditorCommand(
            ReorderLayerCommand(
                layerId = layerId,
                fromIndex = idx,
                toIndex = layers.lastIndex,
                label = "Bring to Front"
            )
        )
    }

    fun sendToBack(layerId: String) {
        val layers = _project.value.layers
        val idx = layers.indexOfFirst { it.id == layerId }
        if (idx <= 0) return
        executeEditorCommand(
            ReorderLayerCommand(
                layerId = layerId,
                fromIndex = idx,
                toIndex = 0,
                label = "Send to Back"
            )
        )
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

    private fun currentDecomposerHistoryState(): DecomposerHistoryState<Bitmap> {
        val s = _decomposerState.value
        return DecomposerHistoryState(
            workingBitmap = s.workingBitmap,
            elements = s.elements,
            selectedElementId = s.selectedElementId,
            separatedLayers = s.separatedLayers
        )
    }

    private fun applyDecomposerHistoryState(
        historyState: DecomposerHistoryState<Bitmap>,
        aiState: AiTaskState = AiTaskState.Idle
    ) {
        val status = decomposerHistory.status()
        _decomposerState.update {
            it.copy(
                workingBitmap = historyState.workingBitmap,
                elements = historyState.elements,
                selectedElementId = historyState.selectedElementId,
                separatedLayers = historyState.separatedLayers,
                canUndo = status.canUndo,
                canRedo = status.canRedo,
                undoLabel = status.undoLabel,
                redoLabel = status.redoLabel,
                aiState = aiState
            )
        }
    }

    private fun loadDecomposerFromPath(path: String) {
        viewModelScope.launch {
            val bmp = withContext(Dispatchers.IO) { BitmapFactory.decodeFile(path) } ?: return@launch
            decomposerHistory.clear()
            _decomposerState.value = DecomposerUiState(
                sourceImagePath = path,
                workingBitmap = bmp,
                canUndo = false,
                canRedo = false,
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
        val next = decomposerHistory.executeAndRecord(
            AddManualElementBoxCommand(el),
            currentDecomposerHistoryState()
        )
        applyDecomposerHistoryState(next, _decomposerState.value.aiState)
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
                val cmd = DecomposeElementCommand(
                    previousBitmap = bmp,
                    nextBitmap = cleanedBg,
                    elementId = element.id,
                    markSeparated = true,
                    markDeleted = false,
                    addedLayer = newLayer,
                    label = "Separate \"${element.label}\""
                )
                val next = decomposerHistory.executeAndRecord(cmd, currentDecomposerHistoryState())
                applyDecomposerHistoryState(
                    next,
                    AiTaskState.Success("Separated \"${element.label}\" as editable layer!")
                )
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
                val cmd = DecomposeElementCommand(
                    previousBitmap = bmp,
                    nextBitmap = cleaned,
                    elementId = element.id,
                    markSeparated = false,
                    markDeleted = true,
                    addedLayer = null,
                    label = "Delete \"${element.label}\""
                )
                val next = decomposerHistory.executeAndRecord(cmd, currentDecomposerHistoryState())
                applyDecomposerHistoryState(
                    next,
                    AiTaskState.Success("Deleted \"${element.label}\" from image.")
                )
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
        val res = decomposerHistory.undo(currentDecomposerHistoryState()) ?: return
        applyDecomposerHistoryState(res.state, AiTaskState.Idle)
    }

    fun redoDecomposerEdit() {
        val res = decomposerHistory.redo(currentDecomposerHistoryState()) ?: return
        applyDecomposerHistoryState(res.state, AiTaskState.Idle)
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
            autoSaveTracker.onProjectInitialized(project, alreadyPersisted = false, markDirtyImmediately = true)
            _autoSaveStatus.value = AutoSaveStatus.Idle
            _project.value = project
            _selectedLayerId.value = finalLayers.lastOrNull()?.id
            clearEditorHistory()
            onReady()
        }
    }

    // =========================================================================
    // EXTRA FEATURE 2: OBJECT REMOVER (Manual Brush & Auto Smart Brush)
    // =========================================================================

    private fun currentRemoverHistoryState(): RemoverHistoryState<Bitmap> {
        val s = _removerState.value
        return RemoverHistoryState(
            currentBitmap = s.currentBitmap,
            manualStrokes = s.manualStrokes,
            autoMasks = s.autoMasks
        )
    }

    private fun applyRemoverHistoryState(
        historyState: RemoverHistoryState<Bitmap>,
        aiState: AiTaskState = _removerState.value.aiState
    ) {
        val status = removerHistory.status()
        _removerState.update {
            it.copy(
                currentBitmap = historyState.currentBitmap,
                manualStrokes = historyState.manualStrokes,
                autoMasks = historyState.autoMasks,
                canUndo = status.canUndo,
                canRedo = status.canRedo,
                undoLabel = status.undoLabel,
                redoLabel = status.redoLabel,
                undoCount = status.undoCount,
                redoCount = status.redoCount,
                aiState = aiState
            )
        }
    }

    private fun executeRemoverCommand(
        command: UndoableCommand<RemoverHistoryState<Bitmap>>,
        aiState: AiTaskState = _removerState.value.aiState
    ) {
        val next = removerHistory.executeAndRecord(command, currentRemoverHistoryState())
        applyRemoverHistoryState(next, aiState)
    }

    fun loadRemoverFromUri(uri: Uri) {
        viewModelScope.launch {
            val path = projectRepo.copyUriToAsset(uri, "rem") ?: return@launch
            val bmp = withContext(Dispatchers.IO) { BitmapFactory.decodeFile(path) } ?: return@launch
            removerHistory.clear()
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
            removerHistory.clear()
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
            removerHistory.clear()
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
        executeRemoverCommand(AddBrushMaskCommand(stroke))
    }

    fun handleAutoBrushTap(xNorm: Float, yNorm: Float) {
        val state = _removerState.value
        val bmp = state.currentBitmap ?: return
        viewModelScope.launch {
            val maskGrid = withContext(Dispatchers.Default) {
                BitmapProcessor.computeAutoRegionMask(bmp, xNorm, yNorm, state.autoTolerance)
            }
            executeRemoverCommand(
                command = AddAutoMaskCommand(maskGrid, label = "Auto Smart Brush"),
                aiState = AiTaskState.Success("Auto-snapped region selected. Tap Erase to remove!")
            )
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
                executeRemoverCommand(
                    command = AddAutoMaskCommand(boxMask, label = "AI Smart Select (${detected.label})"),
                    aiState = AiTaskState.Success("AI selected \"${detected.label}\". Tap AI Remove or Quick Erase!")
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _removerState.update { it.copy(aiState = AiTaskState.Error(e.localizedMessage ?: "AI select failed.")) }
            }
        }
    }

    fun undoRemoverMaskStroke() {
        val state = _removerState.value
        if (state.manualStrokes.isEmpty() && state.autoMasks.isEmpty()) return
        val topCmd = removerHistory.peekLastUndoCommand()
        if (topCmd is AddBrushMaskCommand<*> || topCmd is AddAutoMaskCommand<*>) {
            undoRemoverResult()
            return
        }
        val cmd: UndoableCommand<RemoverHistoryState<Bitmap>> = if (state.brushMode == BrushMode.MANUAL && state.manualStrokes.isNotEmpty()) {
            RemoveLastBrushMaskCommand()
        } else if (state.autoMasks.isNotEmpty()) {
            RemoveLastAutoMaskCommand()
        } else {
            RemoveLastBrushMaskCommand()
        }
        executeRemoverCommand(cmd)
    }

    fun clearRemoverMask() {
        val state = _removerState.value
        if (state.manualStrokes.isEmpty() && state.autoMasks.isEmpty()) return
        executeRemoverCommand(ClearMasksCommand(), aiState = AiTaskState.Idle)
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

                val cmd = ApplyObjectRemovalCommand(
                    previousBitmap = bmp,
                    resultBitmap = resultBmp,
                    label = if (useAiMagic) "AI Magic Remove" else "Quick Erase"
                )
                executeRemoverCommand(
                    command = cmd,
                    aiState = AiTaskState.Success(
                        if (useAiMagic) "AI Magic Removal complete!" else "Quick Erase complete!"
                    )
                )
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
        val res = removerHistory.undo(currentRemoverHistoryState()) ?: return
        applyRemoverHistoryState(res.state, AiTaskState.Idle)
    }

    fun redoRemoverResult() {
        val res = removerHistory.redo(currentRemoverHistoryState()) ?: return
        applyRemoverHistoryState(res.state, AiTaskState.Idle)
    }

    fun applyRemoverResultToEditor(onDone: () -> Unit) {
        val state = _removerState.value
        val bmp = state.currentBitmap ?: return
        viewModelScope.launch {
            val path = projectRepo.saveBitmapAsset(bmp, "erased")
            renderer.invalidateCache()
            val layerId = state.sourceLayerId
            if (layerId != null && _project.value.layers.any { it.id == layerId }) {
                updateLayer(layerId, label = "Object Removal") { layer ->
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
                autoSaveTracker.onProjectInitialized(fresh, alreadyPersisted = false, markDirtyImmediately = true)
                _autoSaveStatus.value = AutoSaveStatus.Idle
                _project.value = fresh
                _selectedLayerId.value = fresh.layers.first().id
                clearEditorHistory()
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
