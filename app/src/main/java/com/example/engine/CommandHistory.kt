package com.example.engine

import com.example.model.CanvasBackground
import com.example.model.CanvasProject
import com.example.model.DetectedElement
import com.example.model.DrawStroke
import com.example.model.DrawingLayer
import com.example.model.EditorLayer
import com.example.model.ImageLayer
import com.example.model.NormalizedBrushStroke
import com.example.model.ShapeLayer
import com.example.model.StickerLayer
import com.example.model.TextLayer

/**
 * Core Command Pattern contract for reversible state mutations.
 */
interface UndoableCommand<S> {
    val label: String
    fun execute(state: S): S
    fun undo(state: S): S
}

data class CommandStepResult<S>(
    val state: S,
    val label: String
)

data class HistoryStatus(
    val canUndo: Boolean = false,
    val canRedo: Boolean = false,
    val undoLabel: String? = null,
    val redoLabel: String? = null,
    val undoCount: Int = 0,
    val redoCount: Int = 0
)

/**
 * Bounded, deterministic Command Pattern history stack supporting execute, undo, redo,
 * and recording of pre-applied continuous gestures.
 */
class CommandHistoryManager<S>(
    private val maxCapacity: Int = 40
) {
    private val undoStack = ArrayDeque<UndoableCommand<S>>()
    private val redoStack = ArrayDeque<UndoableCommand<S>>()

    val canUndo: Boolean get() = undoStack.isNotEmpty()
    val canRedo: Boolean get() = redoStack.isNotEmpty()
    val undoLabel: String? get() = undoStack.lastOrNull()?.label
    val redoLabel: String? get() = redoStack.lastOrNull()?.label
    val undoCount: Int get() = undoStack.size
    val redoCount: Int get() = redoStack.size

    fun status(): HistoryStatus = HistoryStatus(
        canUndo = canUndo,
        canRedo = canRedo,
        undoLabel = undoLabel,
        redoLabel = redoLabel,
        undoCount = undoCount,
        redoCount = redoCount
    )

    fun peekLastUndoCommand(): UndoableCommand<S>? = undoStack.lastOrNull()

    fun undoLabels(): List<String> = undoStack.map { it.label }

    fun redoLabels(): List<String> = redoStack.map { it.label }

    fun executeAndRecord(command: UndoableCommand<S>, currentState: S): S {
        val nextState = command.execute(currentState)
        pushToUndo(command)
        redoStack.clear()
        return nextState
    }

    fun recordAlreadyExecuted(command: UndoableCommand<S>) {
        pushToUndo(command)
        redoStack.clear()
    }

    fun undo(currentState: S): CommandStepResult<S>? {
        val command = undoStack.removeLastOrNull() ?: return null
        val prevState = command.undo(currentState)
        pushToRedo(command)
        return CommandStepResult(prevState, command.label)
    }

    fun redo(currentState: S): CommandStepResult<S>? {
        val command = redoStack.removeLastOrNull() ?: return null
        val nextState = command.execute(currentState)
        pushToUndo(command)
        return CommandStepResult(nextState, command.label)
    }

    fun clear() {
        undoStack.clear()
        redoStack.clear()
    }

    private fun pushToUndo(command: UndoableCommand<S>) {
        undoStack.addLast(command)
        while (undoStack.size > maxCapacity) {
            undoStack.removeFirst()
        }
    }

    private fun pushToRedo(command: UndoableCommand<S>) {
        redoStack.addLast(command)
        while (redoStack.size > maxCapacity) {
            redoStack.removeFirst()
        }
    }
}

// =============================================================================
// LAYER & CANVAS EDITOR COMMANDS
// =============================================================================

data class EditorHistoryState(
    val project: CanvasProject,
    val selectedLayerId: String?
)

class AddLayerCommand(
    private val layer: EditorLayer,
    private val insertIndex: Int? = null,
    override val label: String = "Add ${layer.name}"
) : UndoableCommand<EditorHistoryState> {

    private var previousSelectedId: String? = null
    private var capturedSelection = false

    override fun execute(state: EditorHistoryState): EditorHistoryState {
        if (!capturedSelection) {
            previousSelectedId = state.selectedLayerId
            capturedSelection = true
        }
        val layers = state.project.layers.toMutableList()
        val idx = insertIndex?.coerceIn(0, layers.size) ?: layers.size
        if (layers.none { it.id == layer.id }) {
            layers.add(idx, layer)
        }
        return state.copy(
            project = state.project.copy(layers = layers),
            selectedLayerId = layer.id
        )
    }

    override fun undo(state: EditorHistoryState): EditorHistoryState {
        val remaining = state.project.layers.filterNot { it.id == layer.id }
        val restoredSelection = previousSelectedId?.takeIf { prevId ->
            remaining.any { it.id == prevId }
        } ?: remaining.lastOrNull()?.id
        return state.copy(
            project = state.project.copy(layers = remaining),
            selectedLayerId = restoredSelection
        )
    }
}

class DeleteLayerCommand(
    private val layerId: String,
    override val label: String = "Delete Layer"
) : UndoableCommand<EditorHistoryState> {

    private var removedLayer: EditorLayer? = null
    private var removedIndex: Int = -1
    private var previousSelectedId: String? = null

    override fun execute(state: EditorHistoryState): EditorHistoryState {
        val idx = state.project.layers.indexOfFirst { it.id == layerId }
        if (idx == -1) return state
        if (removedLayer == null) {
            removedLayer = state.project.layers[idx]
            removedIndex = idx
            previousSelectedId = state.selectedLayerId
        }
        val remaining = state.project.layers.filterNot { it.id == layerId }
        val nextSelected = if (state.selectedLayerId == layerId) {
            remaining.lastOrNull()?.id
        } else {
            state.selectedLayerId
        }
        return state.copy(
            project = state.project.copy(layers = remaining),
            selectedLayerId = nextSelected
        )
    }

    override fun undo(state: EditorHistoryState): EditorHistoryState {
        val layerToRestore = removedLayer ?: return state
        val layers = state.project.layers.toMutableList()
        if (layers.none { it.id == layerToRestore.id }) {
            layers.add(removedIndex.coerceIn(0, layers.size), layerToRestore)
        }
        val restoredSelection = previousSelectedId?.takeIf { id ->
            layers.any { it.id == id }
        } ?: layerToRestore.id
        return state.copy(
            project = state.project.copy(layers = layers),
            selectedLayerId = restoredSelection
        )
    }
}

class DuplicateLayerCommand(
    private val sourceLayerId: String,
    private val duplicatedLayer: EditorLayer,
    override val label: String = "Duplicate ${duplicatedLayer.name.removeSuffix(" Copy")}"
) : UndoableCommand<EditorHistoryState> {

    override fun execute(state: EditorHistoryState): EditorHistoryState {
        val layers = if (state.project.layers.none { it.id == duplicatedLayer.id }) {
            state.project.layers + duplicatedLayer
        } else {
            state.project.layers
        }
        return state.copy(
            project = state.project.copy(layers = layers),
            selectedLayerId = duplicatedLayer.id
        )
    }

    override fun undo(state: EditorHistoryState): EditorHistoryState {
        val remaining = state.project.layers.filterNot { it.id == duplicatedLayer.id }
        val restoredSelection = if (remaining.any { it.id == sourceLayerId }) {
            sourceLayerId
        } else {
            remaining.lastOrNull()?.id
        }
        return state.copy(
            project = state.project.copy(layers = remaining),
            selectedLayerId = restoredSelection
        )
    }
}

class ModifyLayerCommand(
    private val layerId: String,
    private val beforeLayer: EditorLayer,
    private val afterLayer: EditorLayer,
    override val label: String = "Modify ${afterLayer.name}"
) : UndoableCommand<EditorHistoryState> {

    override fun execute(state: EditorHistoryState): EditorHistoryState {
        val updated = state.project.layers.map { if (it.id == layerId) afterLayer else it }
        return state.copy(
            project = state.project.copy(layers = updated),
            selectedLayerId = layerId
        )
    }

    override fun undo(state: EditorHistoryState): EditorHistoryState {
        val updated = state.project.layers.map { if (it.id == layerId) beforeLayer else it }
        return state.copy(
            project = state.project.copy(layers = updated),
            selectedLayerId = layerId
        )
    }
}

class ReorderLayerCommand(
    private val layerId: String,
    private val fromIndex: Int,
    private val toIndex: Int,
    override val label: String = "Reorder Layer"
) : UndoableCommand<EditorHistoryState> {

    override fun execute(state: EditorHistoryState): EditorHistoryState = move(state, fromIndex, toIndex)

    override fun undo(state: EditorHistoryState): EditorHistoryState = move(state, toIndex, fromIndex)

    private fun move(state: EditorHistoryState, src: Int, dst: Int): EditorHistoryState {
        val layers = state.project.layers.toMutableList()
        if (layers.isEmpty()) return state
        val actualSrc = layers.indexOfFirst { it.id == layerId }.takeIf { it != -1 }
            ?: src.coerceIn(0, layers.lastIndex)
        val clampedDst = dst.coerceIn(0, layers.lastIndex)
        if (actualSrc == clampedDst) return state
        val item = layers.removeAt(actualSrc)
        layers.add(clampedDst, item)
        return state.copy(
            project = state.project.copy(layers = layers),
            selectedLayerId = layerId
        )
    }
}

class AddDrawingStrokeCommand(
    private val stroke: DrawStroke,
    private val newLayerTemplate: DrawingLayer,
    override val label: String = "Draw Stroke"
) : UndoableCommand<EditorHistoryState> {

    private var appendedToExistingLayerId: String? = null
    private var createdLayerId: String? = null
    private var previousSelectedId: String? = null
    private var initialized = false

    override fun execute(state: EditorHistoryState): EditorHistoryState {
        if (!initialized) {
            previousSelectedId = state.selectedLayerId
            val last = state.project.layers.lastOrNull()
            if (last is DrawingLayer && !last.isLocked) {
                appendedToExistingLayerId = last.id
            } else {
                createdLayerId = newLayerTemplate.id
            }
            initialized = true
        }

        val targetId = appendedToExistingLayerId
        if (targetId != null) {
            val updated = state.project.layers.map { layer ->
                if (layer.id == targetId && layer is DrawingLayer) {
                    layer.copy(strokes = layer.strokes + stroke)
                } else {
                    layer
                }
            }
            return state.copy(
                project = state.project.copy(layers = updated),
                selectedLayerId = targetId
            )
        } else {
            val layerToAdd = newLayerTemplate.copy(strokes = listOf(stroke))
            val updated = if (state.project.layers.none { it.id == layerToAdd.id }) {
                state.project.layers + layerToAdd
            } else {
                state.project.layers
            }
            return state.copy(
                project = state.project.copy(layers = updated),
                selectedLayerId = layerToAdd.id
            )
        }
    }

    override fun undo(state: EditorHistoryState): EditorHistoryState {
        val targetId = appendedToExistingLayerId
        return if (targetId != null) {
            val updated = state.project.layers.map { layer ->
                if (layer.id == targetId && layer is DrawingLayer && layer.strokes.isNotEmpty()) {
                    layer.copy(strokes = layer.strokes.dropLast(1))
                } else {
                    layer
                }
            }
            state.copy(
                project = state.project.copy(layers = updated),
                selectedLayerId = previousSelectedId ?: targetId
            )
        } else {
            val remaining = state.project.layers.filterNot { it.id == createdLayerId }
            val restoredSelection = previousSelectedId?.takeIf { id ->
                remaining.any { it.id == id }
            } ?: remaining.lastOrNull()?.id
            state.copy(
                project = state.project.copy(layers = remaining),
                selectedLayerId = restoredSelection
            )
        }
    }
}

class ProjectSnapshotCommand(
    private val before: EditorHistoryState,
    private val after: EditorHistoryState,
    override val label: String
) : UndoableCommand<EditorHistoryState> {

    override fun execute(state: EditorHistoryState): EditorHistoryState = after

    override fun undo(state: EditorHistoryState): EditorHistoryState = before
}

object EditorCommandFactory {
    fun fromProjectDiff(
        before: EditorHistoryState,
        after: EditorHistoryState,
        fallbackLabel: String = "Edit Canvas"
    ): UndoableCommand<EditorHistoryState>? {
        if (before.project == after.project) return null

        val oldLayers = before.project.layers
        val newLayers = after.project.layers

        if (oldLayers.size == newLayers.size && before.project.background == after.project.background &&
            before.project.aspectRatio == after.project.aspectRatio && before.project.title == after.project.title
        ) {
            val changedIndices = oldLayers.indices.filter { oldLayers[it] != newLayers[it] }
            if (changedIndices.size == 1) {
                val idx = changedIndices.first()
                val oldL = oldLayers[idx]
                val newL = newLayers[idx]
                if (oldL.id == newL.id) {
                    val label = inferLayerEditLabel(oldL, newL)
                    return ModifyLayerCommand(
                        layerId = oldL.id,
                        beforeLayer = oldL,
                        afterLayer = newL,
                        label = label
                    )
                }
            }
        }

        val label = when {
            before.project.background != after.project.background -> "Change Background"
            before.project.aspectRatio != after.project.aspectRatio -> "Change Aspect Ratio"
            before.project.title != after.project.title -> "Rename Project"
            else -> fallbackLabel
        }
        return ProjectSnapshotCommand(before = before, after = after, label = label)
    }

    fun inferLayerEditLabel(before: EditorLayer, after: EditorLayer): String {
        val transformOnly = before.xNorm != after.xNorm ||
            before.yNorm != after.yNorm ||
            before.scale != after.scale ||
            before.rotationDeg != after.rotationDeg
        val otherEqual = when {
            before is TextLayer && after is TextLayer ->
                before.copy(xNorm = after.xNorm, yNorm = after.yNorm, scale = after.scale, rotationDeg = after.rotationDeg) == after
            before is ShapeLayer && after is ShapeLayer ->
                before.copy(xNorm = after.xNorm, yNorm = after.yNorm, scale = after.scale, rotationDeg = after.rotationDeg) == after
            before is StickerLayer && after is StickerLayer ->
                before.copy(xNorm = after.xNorm, yNorm = after.yNorm, scale = after.scale, rotationDeg = after.rotationDeg) == after
            before is ImageLayer && after is ImageLayer ->
                before.copy(xNorm = after.xNorm, yNorm = after.yNorm, scale = after.scale, rotationDeg = after.rotationDeg) == after
            before is DrawingLayer && after is DrawingLayer ->
                before.copy(xNorm = after.xNorm, yNorm = after.yNorm, scale = after.scale, rotationDeg = after.rotationDeg) == after
            else -> false
        }
        return when {
            transformOnly && otherEqual -> "Transform ${after.name}"
            before.isVisible != after.isVisible -> if (after.isVisible) "Show ${after.name}" else "Hide ${after.name}"
            before.isLocked != after.isLocked -> if (after.isLocked) "Lock ${after.name}" else "Unlock ${after.name}"
            before.opacity != after.opacity -> "Opacity ${after.name}"
            before is TextLayer && after is TextLayer && before.text != after.text -> "Edit Text"
            before is TextLayer && after is TextLayer && before.fontId != after.fontId -> "Change Font"
            before is ImageLayer && after is ImageLayer && (before.maskShapeType != after.maskShapeType || before.photoShapeMode != after.photoShapeMode || before.cropShape != after.cropShape) -> "Photo to Shape"
            else -> "Edit ${after.name}"
        }
    }
}

// =============================================================================
// OBJECT REMOVER & DECOMPOSER COMMANDS
// =============================================================================

data class RemoverHistoryState<B>(
    val currentBitmap: B? = null,
    val manualStrokes: List<NormalizedBrushStroke> = emptyList(),
    val autoMasks: List<MaskGrid> = emptyList()
)

class AddBrushMaskCommand<B>(
    private val stroke: NormalizedBrushStroke,
    override val label: String = "Manual Brush Stroke"
) : UndoableCommand<RemoverHistoryState<B>> {

    override fun execute(state: RemoverHistoryState<B>): RemoverHistoryState<B> =
        state.copy(manualStrokes = state.manualStrokes + stroke)

    override fun undo(state: RemoverHistoryState<B>): RemoverHistoryState<B> =
        if (state.manualStrokes.isEmpty()) state
        else state.copy(manualStrokes = state.manualStrokes.dropLast(1))
}

class AddAutoMaskCommand<B>(
    private val mask: MaskGrid,
    override val label: String = "Auto Smart Brush"
) : UndoableCommand<RemoverHistoryState<B>> {

    override fun execute(state: RemoverHistoryState<B>): RemoverHistoryState<B> =
        state.copy(autoMasks = state.autoMasks + mask)

    override fun undo(state: RemoverHistoryState<B>): RemoverHistoryState<B> =
        if (state.autoMasks.isEmpty()) state
        else state.copy(autoMasks = state.autoMasks.dropLast(1))
}

class ClearMasksCommand<B>(
    override val label: String = "Clear Mask"
) : UndoableCommand<RemoverHistoryState<B>> {

    private var savedStrokes: List<NormalizedBrushStroke> = emptyList()
    private var savedAutoMasks: List<MaskGrid> = emptyList()
    private var captured = false

    override fun execute(state: RemoverHistoryState<B>): RemoverHistoryState<B> {
        if (!captured) {
            savedStrokes = state.manualStrokes
            savedAutoMasks = state.autoMasks
            captured = true
        }
        return state.copy(manualStrokes = emptyList(), autoMasks = emptyList())
    }

    override fun undo(state: RemoverHistoryState<B>): RemoverHistoryState<B> =
        state.copy(manualStrokes = savedStrokes, autoMasks = savedAutoMasks)
}

class RemoveLastAutoMaskCommand<B>(
    override val label: String = "Remove Selection"
) : UndoableCommand<RemoverHistoryState<B>> {

    private var removedMask: MaskGrid? = null

    override fun execute(state: RemoverHistoryState<B>): RemoverHistoryState<B> {
        if (state.autoMasks.isEmpty()) return state
        if (removedMask == null) removedMask = state.autoMasks.last()
        return state.copy(autoMasks = state.autoMasks.dropLast(1))
    }

    override fun undo(state: RemoverHistoryState<B>): RemoverHistoryState<B> {
        val m = removedMask ?: return state
        return state.copy(autoMasks = state.autoMasks + m)
    }
}

class RemoveLastBrushMaskCommand<B>(
    override val label: String = "Remove Brush Stroke"
) : UndoableCommand<RemoverHistoryState<B>> {

    private var removedStroke: NormalizedBrushStroke? = null

    override fun execute(state: RemoverHistoryState<B>): RemoverHistoryState<B> {
        if (state.manualStrokes.isEmpty()) return state
        if (removedStroke == null) removedStroke = state.manualStrokes.last()
        return state.copy(manualStrokes = state.manualStrokes.dropLast(1))
    }

    override fun undo(state: RemoverHistoryState<B>): RemoverHistoryState<B> {
        val s = removedStroke ?: return state
        return state.copy(manualStrokes = state.manualStrokes + s)
    }
}

class ApplyObjectRemovalCommand<B>(
    private val previousBitmap: B,
    private val resultBitmap: B,
    override val label: String
) : UndoableCommand<RemoverHistoryState<B>> {

    private var savedStrokes: List<NormalizedBrushStroke> = emptyList()
    private var savedAutoMasks: List<MaskGrid> = emptyList()
    private var captured = false

    override fun execute(state: RemoverHistoryState<B>): RemoverHistoryState<B> {
        if (!captured) {
            savedStrokes = state.manualStrokes
            savedAutoMasks = state.autoMasks
            captured = true
        }
        return state.copy(
            currentBitmap = resultBitmap,
            manualStrokes = emptyList(),
            autoMasks = emptyList()
        )
    }

    override fun undo(state: RemoverHistoryState<B>): RemoverHistoryState<B> =
        state.copy(
            currentBitmap = previousBitmap,
            manualStrokes = savedStrokes,
            autoMasks = savedAutoMasks
        )
}

data class DecomposerHistoryState<B>(
    val workingBitmap: B? = null,
    val elements: List<DetectedElement> = emptyList(),
    val selectedElementId: String? = null,
    val separatedLayers: List<EditorLayer> = emptyList()
)

class DecomposeElementCommand<B>(
    private val previousBitmap: B,
    private val nextBitmap: B,
    private val elementId: String,
    private val markSeparated: Boolean,
    private val markDeleted: Boolean,
    private val addedLayer: EditorLayer? = null,
    override val label: String
) : UndoableCommand<DecomposerHistoryState<B>> {

    private var previousElement: DetectedElement? = null
    private var previousSelectedId: String? = null
    private var captured = false

    override fun execute(state: DecomposerHistoryState<B>): DecomposerHistoryState<B> {
        if (!captured) {
            previousElement = state.elements.firstOrNull { it.id == elementId }
            previousSelectedId = state.selectedElementId
            captured = true
        }
        val updatedElements = state.elements.map { el ->
            if (el.id == elementId) {
                el.copy(
                    isSeparated = if (markSeparated) true else el.isSeparated,
                    isDeleted = if (markDeleted) true else el.isDeleted
                )
            } else {
                el
            }
        }
        val updatedLayers = if (addedLayer != null && state.separatedLayers.none { it.id == addedLayer.id }) {
            state.separatedLayers + addedLayer
        } else {
            state.separatedLayers
        }
        return state.copy(
            workingBitmap = nextBitmap,
            elements = updatedElements,
            selectedElementId = if (markDeleted) null else state.selectedElementId,
            separatedLayers = updatedLayers
        )
    }

    override fun undo(state: DecomposerHistoryState<B>): DecomposerHistoryState<B> {
        val restoredElements = previousElement?.let { prev ->
            state.elements.map { if (it.id == elementId) prev else it }
        } ?: state.elements
        val restoredLayers = if (addedLayer != null) {
            state.separatedLayers.filterNot { it.id == addedLayer.id }
        } else {
            state.separatedLayers
        }
        return state.copy(
            workingBitmap = previousBitmap,
            elements = restoredElements,
            selectedElementId = previousSelectedId,
            separatedLayers = restoredLayers
        )
    }
}

class AddManualElementBoxCommand<B>(
    private val element: DetectedElement,
    override val label: String = "Add Selection Box"
) : UndoableCommand<DecomposerHistoryState<B>> {

    private var previousSelectedId: String? = null
    private var captured = false

    override fun execute(state: DecomposerHistoryState<B>): DecomposerHistoryState<B> {
        if (!captured) {
            previousSelectedId = state.selectedElementId
            captured = true
        }
        return state.copy(
            elements = state.elements + element,
            selectedElementId = element.id
        )
    }

    override fun undo(state: DecomposerHistoryState<B>): DecomposerHistoryState<B> {
        val remaining = state.elements.filterNot { it.id == element.id }
        val restoredSelection = previousSelectedId?.takeIf { id -> remaining.any { it.id == id } }
        return state.copy(
            elements = remaining,
            selectedElementId = restoredSelection
        )
    }
}
