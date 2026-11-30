package com.example.engine

import com.example.model.CanvasProject
import kotlin.math.abs

/**
 * Pure-Kotlin 2D point helper for testable viewport & canvas coordinate transformations.
 */
data class ViewportPoint(val x: Float, val y: Float)

data class ViewportTransform(
    val zoom: Float = 1f,
    val panX: Float = 0f,
    val panY: Float = 0f
)

/**
 * Computes pinch-to-zoom, two-finger pan clamping, and bidirectional coordinate conversion
 * between the fixed outer viewport container and the zoomed/panned canvas stage.
 */
object CanvasViewportMath {
    const val MIN_ZOOM = 1f
    const val MAX_ZOOM = 6f

    /**
     * Applies incremental pinch zoom and two-finger pan around [centroid] (in viewport px),
     * keeping the canvas point under [centroid] anchored while clamping pan within reachable bounds.
     */
    fun applyPinchAndPan(
        current: ViewportTransform,
        zoomFactor: Float,
        panDeltaX: Float,
        panDeltaY: Float,
        centroidX: Float,
        centroidY: Float,
        viewportWidth: Float,
        viewportHeight: Float,
        stageWidth: Float,
        stageHeight: Float
    ): ViewportTransform {
        if (viewportWidth <= 0f || viewportHeight <= 0f || stageWidth <= 0f || stageHeight <= 0f) {
            return current
        }
        val oldZoom = current.zoom.coerceIn(MIN_ZOOM, MAX_ZOOM)
        val newZoom = (oldZoom * zoomFactor).coerceIn(MIN_ZOOM, MAX_ZOOM)
        val effectiveZoom = newZoom / oldZoom

        val vCenterX = viewportWidth / 2f
        val vCenterY = viewportHeight / 2f
        val relCentroidX = centroidX - vCenterX
        val relCentroidY = centroidY - vCenterY

        val rawPanX = relCentroidX - (relCentroidX - current.panX) * effectiveZoom + panDeltaX
        val rawPanY = relCentroidY - (relCentroidY - current.panY) * effectiveZoom + panDeltaY

        return clampPan(
            zoom = newZoom,
            panX = rawPanX,
            panY = rawPanY,
            stageWidth = stageWidth,
            stageHeight = stageHeight
        )
    }

    fun clampPan(
        zoom: Float,
        panX: Float,
        panY: Float,
        stageWidth: Float,
        stageHeight: Float
    ): ViewportTransform {
        val clampedZoom = zoom.coerceIn(MIN_ZOOM, MAX_ZOOM)
        if (clampedZoom <= 1.01f) {
            return ViewportTransform(zoom = MIN_ZOOM, panX = 0f, panY = 0f)
        }
        // Allow panning up to half the scaled stage dimension so every edge/corner can be centered.
        val maxPanX = stageWidth * clampedZoom * 0.5f
        val maxPanY = stageHeight * clampedZoom * 0.5f
        return ViewportTransform(
            zoom = clampedZoom,
            panX = panX.coerceIn(-maxPanX, maxPanX),
            panY = panY.coerceIn(-maxPanY, maxPanY)
        )
    }

    /**
     * Converts a pointer position in viewport pixels into normalized [0..1] canvas coordinates
     * (may fall slightly outside 0..1 if tapped in the viewport margin around the stage).
     */
    fun viewportToNormalizedCanvas(
        pointerX: Float,
        pointerY: Float,
        transform: ViewportTransform,
        viewportWidth: Float,
        viewportHeight: Float,
        stageWidth: Float,
        stageHeight: Float
    ): ViewportPoint {
        if (stageWidth <= 0f || stageHeight <= 0f || transform.zoom <= 0f) {
            return ViewportPoint(0.5f, 0.5f)
        }
        val vCenterX = viewportWidth / 2f
        val vCenterY = viewportHeight / 2f
        val canvasLocalX = (pointerX - vCenterX - transform.panX) / transform.zoom + stageWidth / 2f
        val canvasLocalY = (pointerY - vCenterY - transform.panY) / transform.zoom + stageHeight / 2f
        return ViewportPoint(
            x = canvasLocalX / stageWidth,
            y = canvasLocalY / stageHeight
        )
    }

    /**
     * Converts normalized [0..1] canvas coordinates into viewport pixel coordinates.
     */
    fun normalizedCanvasToViewport(
        normX: Float,
        normY: Float,
        transform: ViewportTransform,
        viewportWidth: Float,
        viewportHeight: Float,
        stageWidth: Float,
        stageHeight: Float
    ): ViewportPoint {
        val vCenterX = viewportWidth / 2f
        val vCenterY = viewportHeight / 2f
        val canvasLocalX = normX * stageWidth
        val canvasLocalY = normY * stageHeight
        val vx = vCenterX + transform.panX + (canvasLocalX - stageWidth / 2f) * transform.zoom
        val vy = vCenterY + transform.panY + (canvasLocalY - stageHeight / 2f) * transform.zoom
        return ViewportPoint(vx, vy)
    }
}

/**
 * Pure-Kotlin dirty-state tracker coordinating periodic and background Room auto-saves
 * without dropping edits made while an async save is in flight.
 */
class ProjectAutoSaveTracker {
    private var lastSavedProject: CanvasProject? = null
    private var dirty: Boolean = false

    val isDirty: Boolean get() = dirty

    fun onProjectInitialized(
        project: CanvasProject,
        alreadyPersisted: Boolean,
        markDirtyImmediately: Boolean = false
    ) {
        if (alreadyPersisted) {
            lastSavedProject = project
            dirty = false
        } else if (markDirtyImmediately) {
            lastSavedProject = null
            dirty = true
        } else {
            lastSavedProject = project
            dirty = false
        }
    }

    fun onProjectChanged(current: CanvasProject): Boolean {
        if (lastSavedProject == null || current != lastSavedProject) {
            dirty = true
        }
        return dirty
    }

    fun shouldAutoSave(current: CanvasProject): Boolean {
        return dirty && (lastSavedProject == null || current != lastSavedProject)
    }

    fun markSaved(savedProject: CanvasProject, latestProject: CanvasProject = savedProject) {
        lastSavedProject = savedProject
        dirty = latestProject != savedProject
    }

    fun onProjectDeleted(deletedProjectId: String, currentProject: CanvasProject) {
        if (currentProject.id == deletedProjectId) {
            lastSavedProject = currentProject
            dirty = false
        }
    }

    fun hasContentChangedFromBaseline(baseline: CanvasProject, current: CanvasProject): Boolean {
        return baseline.title != current.title ||
            baseline.aspectRatio != current.aspectRatio ||
            baseline.background != current.background ||
            baseline.layers != current.layers ||
            abs(baseline.updatedAt - current.updatedAt) > 0L && baseline != current
    }
}
