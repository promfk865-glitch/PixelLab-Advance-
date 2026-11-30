package com.example.engine

import com.example.model.ImageCropShape
import com.example.model.ImageLayer
import com.example.model.PhotoShapeMode
import com.example.model.ShapeType
import com.example.model.effectiveMaskShape

data class PixelRect(
    val left: Int,
    val top: Int,
    val right: Int,
    val bottom: Int
) {
    val width: Int get() = (right - left).coerceAtLeast(1)
    val height: Int get() = (bottom - top).coerceAtLeast(1)
}

/**
 * Pure-Kotlin geometry, silhouette classification, and preset helpers for Photo-to-Shape conversion.
 */
object ShapeMaskMath {

    fun prefersSquareCrop(shapeType: ShapeType?): Boolean = when (shapeType) {
        ShapeType.CIRCLE,
        ShapeType.STAR,
        ShapeType.HEXAGON,
        ShapeType.BADGE,
        ShapeType.HEART,
        ShapeType.SUNBURST,
        ShapeType.CRESCENT,
        ShapeType.RING,
        ShapeType.DIAMOND,
        ShapeType.SHIELD,
        ShapeType.TRIANGLE,
        ShapeType.LEAF_PETAL -> true
        else -> false
    }

    fun computeCenterCropRect(srcWidth: Int, srcHeight: Int, squareCrop: Boolean): PixelRect {
        val w = srcWidth.coerceAtLeast(1)
        val h = srcHeight.coerceAtLeast(1)
        if (!squareCrop || w == h) {
            return PixelRect(0, 0, w, h)
        }
        val side = minOf(w, h)
        val left = (w - side) / 2
        val top = (h - side) / 2
        return PixelRect(left, top, left + side, top + side)
    }

    fun computeRenderedDimensions(
        processedWidth: Int,
        processedHeight: Int,
        widthNorm: Float,
        minCanvasDim: Float
    ): Pair<Float, Float> {
        val aspect = processedWidth.coerceAtLeast(1).toFloat() / processedHeight.coerceAtLeast(1).toFloat()
        val targetW = (widthNorm * minCanvasDim).coerceAtLeast(1f)
        val targetH = (targetW / aspect).coerceAtLeast(1f)
        return targetW to targetH
    }

    fun isLayerBold(layer: ImageLayer): Boolean {
        return layer.strokeWidth >= 6f ||
            (layer.photoShapeMode != PhotoShapeMode.PHOTO_IN_SHAPE && layer.shapeBoldness >= 3f)
    }

    fun applyBoldPreset(layer: ImageLayer, enabled: Boolean): ImageLayer {
        return if (enabled) {
            layer.copy(
                strokeWidth = maxOf(layer.strokeWidth, 12f),
                shapeBoldness = if (layer.photoShapeMode != PhotoShapeMode.PHOTO_IN_SHAPE) {
                    maxOf(layer.shapeBoldness, 5f)
                } else {
                    layer.shapeBoldness
                },
                shadowEnabled = true
            )
        } else {
            layer.copy(
                strokeWidth = 0f,
                shapeBoldness = 0f
            )
        }
    }

    fun withSelectedMaskShape(layer: ImageLayer, shapeType: ShapeType?): ImageLayer {
        val legacyCrop = when (shapeType) {
            null -> ImageCropShape.NONE
            ShapeType.CIRCLE -> ImageCropShape.CIRCLE
            ShapeType.ROUNDED_RECT -> ImageCropShape.ROUNDED
            ShapeType.DIAMOND -> ImageCropShape.DIAMOND
            else -> ImageCropShape.NONE
        }
        return layer.copy(
            maskShapeType = shapeType,
            cropShape = legacyCrop,
            shapeSquareAspect = prefersSquareCrop(shapeType)
        )
    }

    /**
     * Classifies a pixel as foreground (true) or background (false) for Silhouette / Bold Outline conversion.
     * Inputs are normalized [0f..1f] except [alpha] in [0..255].
     */
    fun classifyShapePixel(
        lum: Float,
        alpha: Int,
        borderLum: Float,
        edgeMag: Float,
        mode: PhotoShapeMode,
        threshold: Float,
        invert: Boolean,
        hasAlphaCutout: Boolean
    ): Boolean {
        if (alpha < 28) return false
        val t = threshold.coerceIn(0.1f, 0.9f)
        return when (mode) {
            PhotoShapeMode.PHOTO_IN_SHAPE -> true
            PhotoShapeMode.SILHOUETTE_SHAPE -> {
                if (hasAlphaCutout) {
                    val fg = alpha >= (t * 255f).toInt().coerceIn(20, 235)
                    if (invert) !fg else fg
                } else {
                    val darkForegroundPreferred = borderLum > 0.55f
                    val rawFg = if (darkForegroundPreferred) {
                        lum < t
                    } else {
                        lum > (1f - t)
                    }
                    if (invert) !rawFg else rawFg
                }
            }
            PhotoShapeMode.OUTLINE_STAMP -> {
                val edgeCutoff = ((1f - t) * 0.55f).coerceIn(0.06f, 0.55f)
                val rawEdge = edgeMag >= edgeCutoff
                if (invert) !rawEdge else rawEdge
            }
        }
    }
}
