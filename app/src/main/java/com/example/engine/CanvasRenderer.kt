package com.example.engine

import android.content.Context
import android.graphics.*
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import com.example.model.*
import com.example.ui.theme.FontCatalog
import kotlin.math.*

class CanvasRenderer(private val context: Context) {

    private val rawBitmapCache = mutableMapOf<String, Bitmap>()

    fun renderProject(
        project: CanvasProject,
        width: Int,
        height: Int,
        drawCheckerboardIfTransparent: Boolean = false
    ): Bitmap {
        val out = Bitmap.createBitmap(width.coerceAtLeast(1), height.coerceAtLeast(1), Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)

        // 1. Background
        drawBackground(canvas, project.background, width, height, drawCheckerboardIfTransparent)

        // 2. Visible layers in z-order
        val scaleRef = minOf(width, height) / 720f
        project.layers.forEach { layer ->
            if (!layer.isVisible) return@forEach
            canvas.save()
            val cx = layer.xNorm * width
            val cy = layer.yNorm * height
            canvas.translate(cx, cy)
            canvas.rotate(layer.rotationDeg)
            val sx = layer.scale * (if (layer.flipH) -1f else 1f)
            val sy = layer.scale * (if (layer.flipV) -1f else 1f)
            canvas.scale(sx, sy)

            when (layer) {
                is TextLayer -> drawTextLayer(canvas, layer, scaleRef)
                is ShapeLayer -> drawShapeLayer(canvas, layer, width, height, scaleRef)
                is StickerLayer -> drawStickerLayer(canvas, layer, width, height, scaleRef)
                is ImageLayer -> drawImageLayer(canvas, layer, width, height, scaleRef)
                is DrawingLayer -> drawDrawingLayer(canvas, layer, width, height)
            }
            canvas.restore()
        }

        return out
    }

    private fun drawBackground(
        canvas: Canvas,
        bg: CanvasBackground,
        width: Int,
        height: Int,
        drawCheckerboard: Boolean
    ) {
        when (bg) {
            is CanvasBackground.Solid -> {
                canvas.drawColor(bg.colorArgb.toInt())
            }
            is CanvasBackground.Gradient -> {
                val rad = Math.toRadians(bg.angleDeg.toDouble())
                val dx = cos(rad).toFloat() * width * 0.5f
                val dy = sin(rad).toFloat() * height * 0.5f
                val cx = width * 0.5f
                val cy = height * 0.5f
                val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    shader = LinearGradient(
                        cx - dx, cy - dy, cx + dx, cy + dy,
                        bg.startColorArgb.toInt(),
                        bg.endColorArgb.toInt(),
                        Shader.TileMode.CLAMP
                    )
                }
                canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), paint)
            }
            is CanvasBackground.Transparent -> {
                if (drawCheckerboard) {
                    val cell = (minOf(width, height) / 24f).coerceIn(12f, 40f)
                    val light = Paint().apply { color = Color.rgb(44, 48, 64) }
                    val dark = Paint().apply { color = Color.rgb(30, 33, 45) }
                    canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), dark)
                    var row = 0
                    var y = 0f
                    while (y < height) {
                        var col = row % 2
                        var x = 0f
                        while (x < width) {
                            if (col % 2 == 0) {
                                canvas.drawRect(x, y, x + cell, y + cell, light)
                            }
                            x += cell
                            col++
                        }
                        y += cell
                        row++
                    }
                }
            }
            is CanvasBackground.Image -> {
                val bmp = loadBitmap(bg.imagePath)
                if (bmp != null) {
                    val srcAspect = bmp.width.toFloat() / bmp.height.coerceAtLeast(1)
                    val dstAspect = width.toFloat() / height.coerceAtLeast(1)
                    val dstRect = if (srcAspect > dstAspect) {
                        val scaledW = height * srcAspect
                        val left = (width - scaledW) / 2f
                        RectF(left, 0f, left + scaledW, height.toFloat())
                    } else {
                        val scaledH = width / srcAspect
                        val top = (height - scaledH) / 2f
                        RectF(0f, top, width.toFloat(), top + scaledH)
                    }
                    canvas.drawBitmap(bmp, null, dstRect, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
                    if (bg.dimAlpha > 0.01f) {
                        canvas.drawColor(Color.argb((bg.dimAlpha * 230).toInt().coerceIn(0, 255), 0, 0, 0))
                    }
                } else {
                    canvas.drawColor(Color.rgb(20, 23, 34))
                }
            }
        }
    }

    private fun drawTextLayer(canvas: Canvas, layer: TextLayer, scaleRef: Float) {
        val rawText = if (layer.isAllCaps) layer.text.uppercase() else layer.text
        if (rawText.isEmpty()) return

        canvas.save()
        // Optional slant/skew for viral slanted headline bars
        if (abs(layer.skewX) > 0.005f) {
            canvas.skew(layer.skewX, 0f)
        }
        // Optional 3D perspective tilt via android.graphics.Camera
        if (abs(layer.perspectiveX) > 0.5f || abs(layer.perspectiveY) > 0.5f) {
            val cam = Camera()
            val matrix = Matrix()
            cam.save()
            cam.rotateX(layer.perspectiveX)
            cam.rotateY(layer.perspectiveY)
            cam.getMatrix(matrix)
            cam.restore()
            canvas.concat(matrix)
        }

        val typeface = FontCatalog.getTypeface(context, layer.fontId)
        val style = when {
            layer.isBold && layer.isItalic -> Typeface.BOLD_ITALIC
            layer.isBold -> Typeface.BOLD
            layer.isItalic -> Typeface.ITALIC
            else -> Typeface.NORMAL
        }
        val styledTypeface = Typeface.create(typeface, style)
        val textSizePx = layer.fontSizeSp * 2.1f * scaleRef
        val alphaInt = (layer.opacity * 255).toInt().coerceIn(0, 255)

        val textPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            this.typeface = styledTypeface
            this.textSize = textSizePx
            this.letterSpacing = layer.letterSpacing
            this.isUnderlineText = layer.isUnderline
            this.alpha = alphaInt
        }

        // Curved Arc Text mode
        if (abs(layer.curveAngle) > 4f && !rawText.contains("\n")) {
            drawCurvedText(canvas, rawText, layer, textPaint, scaleRef, alphaInt)
            canvas.restore()
            return
        }

        val lines = rawText.split("\n")
        val maxLineW = lines.maxOfOrNull { textPaint.measureText(it) }?.coerceAtLeast(24f) ?: 100f
        val layoutWidth = (maxLineW + 16f * scaleRef).toInt().coerceAtLeast(40)
        val align = when (layer.alignment) {
            TextAlignOption.LEFT -> Layout.Alignment.ALIGN_NORMAL
            TextAlignOption.CENTER -> Layout.Alignment.ALIGN_CENTER
            TextAlignOption.RIGHT -> Layout.Alignment.ALIGN_OPPOSITE
        }

        val staticLayout = StaticLayout.Builder
            .obtain(rawText, 0, rawText.length, textPaint, layoutWidth)
            .setAlignment(align)
            .setLineSpacing(0f, layer.lineSpacingMultiplier)
            .setIncludePad(false)
            .build()

        val totalH = staticLayout.height.toFloat()
        val halfW = layoutWidth / 2f
        val halfH = totalH / 2f

        // Text Background Pill
        if (layer.bgEnabled) {
            val pad = layer.bgPadding * scaleRef
            val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = layer.bgColorArgb.toInt()
                alpha = ((Color.alpha(layer.bgColorArgb.toInt()) / 255f) * alphaInt).toInt()
            }
            val bgRect = RectF(-halfW - pad, -halfH - pad * 0.6f, halfW + pad, halfH + pad * 0.6f)
            val rad = layer.bgCornerRadius * scaleRef
            canvas.drawRoundRect(bgRect, rad, rad, bgPaint)
        }

        canvas.translate(-halfW, -halfH)

        // 1. 3D Extruded Depth Layers (PixelLab-style 3D text)
        if (layer.depth3d > 0) {
            textPaint.clearShadowLayer()
            textPaint.shader = null
            textPaint.style = Paint.Style.FILL_AND_STROKE
            textPaint.strokeWidth = (layer.strokeWidth * 0.5f * scaleRef).coerceAtLeast(1f)
            textPaint.color = layer.depth3dColorArgb.toInt()
            textPaint.alpha = alphaInt
            val steps = layer.depth3d.coerceIn(1, 16)
            for (step in steps downTo 1) {
                canvas.save()
                canvas.translate(step * 1.9f * scaleRef, step * 2.2f * scaleRef)
                staticLayout.draw(canvas)
                canvas.restore()
            }
        }

        // 2. Outer Neon Glow Pass
        if (layer.glowEnabled) {
            textPaint.style = Paint.Style.FILL
            textPaint.shader = null
            textPaint.color = layer.glowColorArgb.toInt()
            textPaint.alpha = alphaInt
            textPaint.setShadowLayer(
                (layer.glowRadius * scaleRef).coerceAtLeast(2f),
                0f,
                0f,
                layer.glowColorArgb.toInt()
            )
            staticLayout.draw(canvas)
            textPaint.clearShadowLayer()
        }

        // 3. Drop Shadow
        if (layer.shadowEnabled) {
            textPaint.setShadowLayer(
                (layer.shadowBlur * scaleRef).coerceAtLeast(0.5f),
                layer.shadowDx * scaleRef,
                layer.shadowDy * scaleRef,
                layer.shadowColorArgb.toInt()
            )
        } else {
            textPaint.clearShadowLayer()
        }

        // 4. Stroke Outline Pass
        if (layer.strokeWidth > 0.5f) {
            textPaint.style = Paint.Style.STROKE
            textPaint.strokeWidth = layer.strokeWidth * scaleRef
            textPaint.strokeJoin = Paint.Join.ROUND
            textPaint.strokeCap = Paint.Cap.ROUND
            textPaint.shader = null
            textPaint.color = layer.strokeColorArgb.toInt()
            textPaint.alpha = alphaInt
            staticLayout.draw(canvas)
        }

        // 5. Fill Pass (Solid or Directional Gradient)
        textPaint.clearShadowLayer()
        textPaint.style = Paint.Style.FILL
        if (layer.useGradient) {
            val rad = Math.toRadians(layer.gradientAngle.toDouble())
            val cx = layoutWidth * 0.5f
            val cy = totalH * 0.5f
            val dx = cos(rad).toFloat() * cx
            val dy = sin(rad).toFloat() * cy
            textPaint.shader = LinearGradient(
                cx - dx, cy - dy, cx + dx, cy + dy,
                layer.gradientStartArgb.toInt(),
                layer.gradientEndArgb.toInt(),
                Shader.TileMode.CLAMP
            )
        } else {
            textPaint.shader = null
            textPaint.color = layer.colorArgb.toInt()
        }
        textPaint.alpha = alphaInt
        staticLayout.draw(canvas)

        // 6. Emboss Highlight Pass
        if (layer.embossEnabled) {
            canvas.save()
            canvas.translate(-1.5f * scaleRef, -1.5f * scaleRef)
            textPaint.shader = null
            textPaint.color = Color.argb((alphaInt * 0.35f).toInt(), 255, 255, 255)
            staticLayout.draw(canvas)
            canvas.restore()
        }

        canvas.restore()
    }

    private fun drawCurvedText(
        canvas: Canvas,
        text: String,
        layer: TextLayer,
        textPaint: TextPaint,
        scaleRef: Float,
        alphaInt: Int
    ) {
        val textWidth = textPaint.measureText(text).coerceAtLeast(60f)
        val sweepDeg = layer.curveAngle.coerceIn(-300f, 300f)
        val sweepRad = Math.toRadians(abs(sweepDeg).toDouble()).toFloat().coerceAtLeast(0.15f)
        val radius = (textWidth / sweepRad).coerceIn(80f, 4000f)

        val arcPath = Path()
        val isPositive = sweepDeg > 0f
        val rect = if (isPositive) {
            RectF(-radius, 0f, radius, radius * 2f)
        } else {
            RectF(-radius, -radius * 2f, radius, 0f)
        }
        val startAngle = if (isPositive) -90f - sweepDeg / 2f else 90f - sweepDeg / 2f
        arcPath.addArc(rect, startAngle, sweepDeg)

        val offsetY = if (isPositive) -radius * 0.25f else radius * 0.25f
        canvas.save()
        canvas.translate(0f, offsetY)

        textPaint.textAlign = Paint.Align.CENTER
        if (layer.strokeWidth > 0.5f) {
            textPaint.style = Paint.Style.STROKE
            textPaint.strokeWidth = layer.strokeWidth * scaleRef
            textPaint.strokeJoin = Paint.Join.ROUND
            textPaint.color = layer.strokeColorArgb.toInt()
            textPaint.alpha = alphaInt
            canvas.drawTextOnPath(text, arcPath, 0f, 0f, textPaint)
        }
        textPaint.style = Paint.Style.FILL
        if (layer.useGradient) {
            textPaint.shader = LinearGradient(
                -textWidth / 2f, 0f, textWidth / 2f, 0f,
                layer.gradientStartArgb.toInt(),
                layer.gradientEndArgb.toInt(),
                Shader.TileMode.CLAMP
            )
        } else {
            textPaint.shader = null
            textPaint.color = layer.colorArgb.toInt()
        }
        textPaint.alpha = alphaInt
        canvas.drawTextOnPath(text, arcPath, 0f, 0f, textPaint)
        canvas.restore()
    }

    private fun drawShapeLayer(
        canvas: Canvas,
        layer: ShapeLayer,
        canvasW: Int,
        canvasH: Int,
        scaleRef: Float
    ) {
        val minDim = minOf(canvasW, canvasH).toFloat()
        val w = layer.widthNorm * minDim
        val h = layer.heightNorm * minDim
        val halfW = w / 2f
        val halfH = h / 2f
        val rect = RectF(-halfW, -halfH, halfW, halfH)
        val alphaInt = (layer.opacity * 255).toInt().coerceIn(0, 255)

        val path = buildShapePath(layer.shapeType, rect, layer.cornerRadius * scaleRef)
        val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            if (layer.useGradient) {
                shader = LinearGradient(
                    -halfW, -halfH, halfW, halfH,
                    layer.fillColorArgb.toInt(),
                    layer.gradientEndArgb.toInt(),
                    Shader.TileMode.CLAMP
                )
            } else {
                color = layer.fillColorArgb.toInt()
            }
            if (layer.shadowEnabled) {
                setShadowLayer(14f * scaleRef, 0f, 6f * scaleRef, Color.argb(160, 0, 0, 0))
            }
            alpha = alphaInt
        }
        canvas.drawPath(path, fillPaint)

        if (layer.strokeWidth > 0.5f) {
            val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                color = layer.strokeColorArgb.toInt()
                strokeWidth = layer.strokeWidth * scaleRef
                strokeJoin = Paint.Join.ROUND
                alpha = alphaInt
            }
            canvas.drawPath(path, strokePaint)
        }
    }

    private fun buildShapePath(type: ShapeType, rect: RectF, cornerRadius: Float): Path =
        BitmapProcessor.buildShapePath(type, rect, cornerRadius)

    private fun drawStickerLayer(
        canvas: Canvas,
        layer: StickerLayer,
        canvasW: Int,
        canvasH: Int,
        scaleRef: Float
    ) {
        val size = layer.sizeNorm * minOf(canvasW, canvasH)
        val alphaInt = (layer.opacity * 255).toInt().coerceIn(0, 255)
        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = layer.primaryColorArgb.toInt()
            alpha = alphaInt
        }
        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = layer.accentColorArgb.toInt()
            typeface = Typeface.create(FontCatalog.getTypeface(context, "anton"), Typeface.BOLD)
            textAlign = Paint.Align.CENTER
            alpha = alphaInt
        }

        when (layer.stickerType) {
            StickerType.BADGE_LIVE, StickerType.BADGE_NEW, StickerType.BADGE_HOT, StickerType.BADGE_SUB -> {
                val w = size * 1.35f
                val h = size * 0.56f
                val rect = RectF(-w / 2f, -h / 2f, w / 2f, h / 2f)
                bgPaint.setShadowLayer(10f * scaleRef, 0f, 4f * scaleRef, Color.argb(140, 0, 0, 0))
                canvas.drawRoundRect(rect, h * 0.28f, h * 0.28f, bgPaint)

                val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.STROKE
                    color = layer.accentColorArgb.toInt()
                    strokeWidth = 3f * scaleRef
                    alpha = alphaInt
                }
                canvas.drawRoundRect(rect, h * 0.28f, h * 0.28f, borderPaint)

                textPaint.textSize = h * 0.56f
                val fm = textPaint.fontMetrics
                val textY = -(fm.ascent + fm.descent) / 2f
                canvas.drawText(layer.labelText, 0f, textY, textPaint)
            }
            StickerType.ICON_PLAY -> {
                val w = size
                val h = size * 0.7f
                val rect = RectF(-w / 2f, -h / 2f, w / 2f, h / 2f)
                canvas.drawRoundRect(rect, h * 0.28f, h * 0.28f, bgPaint)
                val tri = Path().apply {
                    moveTo(-w * 0.14f, -h * 0.26f)
                    lineTo(w * 0.22f, 0f)
                    lineTo(-w * 0.14f, h * 0.26f)
                    close()
                }
                val triPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = layer.accentColorArgb.toInt()
                    alpha = alphaInt
                }
                canvas.drawPath(tri, triPaint)
            }
            StickerType.ICON_VERIFIED -> {
                canvas.drawCircle(0f, 0f, size * 0.45f, bgPaint)
                textPaint.textSize = size * 0.54f
                val fm = textPaint.fontMetrics
                canvas.drawText("✓", 0f, -(fm.ascent + fm.descent) / 2f, textPaint)
            }
            StickerType.ICON_STAR -> {
                val path = buildShapePath(ShapeType.STAR, RectF(-size / 2f, -size / 2f, size / 2f, size / 2f), 0f)
                canvas.drawPath(path, bgPaint)
            }
            StickerType.ICON_ARROW_RED -> {
                val path = buildShapePath(ShapeType.ARROW, RectF(-size * 0.6f, -size * 0.35f, size * 0.6f, size * 0.35f), 0f)
                canvas.drawPath(path, bgPaint)
                val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.STROKE
                    color = layer.accentColorArgb.toInt()
                    strokeWidth = 4f * scaleRef
                    alpha = alphaInt
                }
                canvas.drawPath(path, stroke)
            }
            else -> {
                textPaint.textSize = size * 0.72f
                val fm = textPaint.fontMetrics
                canvas.drawText(layer.labelText, 0f, -(fm.ascent + fm.descent) / 2f, textPaint)
            }
        }
    }

    fun renderImageShapePreview(
        layer: ImageLayer,
        width: Int,
        height: Int
    ): Bitmap {
        val out = Bitmap.createBitmap(width.coerceAtLeast(1), height.coerceAtLeast(1), Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val scaleRef = minOf(width, height) / 720f
        canvas.save()
        canvas.translate(width / 2f, height / 2f)
        val previewScale = layer.scale.coerceIn(0.25f, 3.0f)
        val sx = previewScale * (if (layer.flipH) -1f else 1f)
        val sy = previewScale * (if (layer.flipV) -1f else 1f)
        canvas.scale(sx, sy)
        drawImageLayer(
            canvas = canvas,
            layer = layer.copy(widthNorm = 0.56f),
            canvasW = width,
            canvasH = height,
            scaleRef = scaleRef,
            maxEffectDim = 540
        )
        canvas.restore()
        return out
    }

    private fun drawImageLayer(
        canvas: Canvas,
        layer: ImageLayer,
        canvasW: Int,
        canvasH: Int,
        scaleRef: Float,
        maxEffectDim: Int = 1280
    ) {
        val raw = loadBitmap(layer.imagePath) ?: return
        val processed = BitmapProcessor.applyImageLayerEffects(raw, layer, maxOutputDim = maxEffectDim)
        val minDim = minOf(canvasW, canvasH).toFloat()
        val (targetW, targetH) = ShapeMaskMath.computeRenderedDimensions(
            processedWidth = processed.width,
            processedHeight = processed.height,
            widthNorm = layer.widthNorm,
            minCanvasDim = minDim
        )
        val rect = RectF(-targetW / 2f, -targetH / 2f, targetW / 2f, targetH / 2f)
        val effectiveShape = layer.effectiveMaskShape()

        val alphaInt = (layer.opacity * 255).toInt().coerceIn(0, 255)
        if (layer.rimGlowEnabled) {
            val alphaMask = processed.extractAlpha()
            val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
                color = layer.rimGlowColorArgb.toInt()
                alpha = alphaInt
                maskFilter = BlurMaskFilter((14f * scaleRef).coerceAtLeast(3f), BlurMaskFilter.Blur.OUTER)
            }
            canvas.drawBitmap(alphaMask, null, rect, glowPaint)
            val outlinePaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
                color = layer.rimGlowColorArgb.toInt()
                alpha = (alphaInt * 0.85f).toInt()
            }
            val offset = (3.5f * scaleRef).coerceAtLeast(1.5f)
            canvas.drawBitmap(alphaMask, null, RectF(rect.left - offset, rect.top, rect.right - offset, rect.bottom), outlinePaint)
            canvas.drawBitmap(alphaMask, null, RectF(rect.left + offset, rect.top, rect.right + offset, rect.bottom), outlinePaint)
            canvas.drawBitmap(alphaMask, null, RectF(rect.left, rect.top - offset, rect.right, rect.bottom - offset), outlinePaint)
            canvas.drawBitmap(alphaMask, null, RectF(rect.left, rect.top + offset, rect.right, rect.bottom + offset), outlinePaint)
            alphaMask.recycle()
        }

        // Bold alpha contour outline when in Silhouette/Outline mode without a vector bounding shape
        if (layer.strokeWidth > 0.5f && effectiveShape == null && layer.photoShapeMode != PhotoShapeMode.PHOTO_IN_SHAPE) {
            val alphaMask = processed.extractAlpha()
            val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
                color = layer.strokeColorArgb.toInt()
                alpha = alphaInt
            }
            val offset = (layer.strokeWidth * 0.45f * scaleRef).coerceAtLeast(1.5f)
            for (angleIdx in 0 until 8) {
                val rad = Math.toRadians(angleIdx * 45.0)
                val ox = (cos(rad) * offset).toFloat()
                val oy = (sin(rad) * offset).toFloat()
                canvas.drawBitmap(
                    alphaMask,
                    null,
                    RectF(rect.left + ox, rect.top + oy, rect.right + ox, rect.bottom + oy),
                    strokePaint
                )
            }
            alphaMask.recycle()
        }

        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
            alpha = alphaInt
            if (layer.shadowEnabled) {
                setShadowLayer(layer.shadowBlur * scaleRef, 0f, 6f * scaleRef, Color.argb(170, 0, 0, 0))
            }
        }
        canvas.drawBitmap(processed, null, rect, paint)

        if (layer.strokeWidth > 0.5f && (effectiveShape != null || layer.photoShapeMode == PhotoShapeMode.PHOTO_IN_SHAPE)) {
            val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                color = layer.strokeColorArgb.toInt()
                strokeWidth = layer.strokeWidth * scaleRef
                strokeJoin = Paint.Join.ROUND
                strokeCap = Paint.Cap.ROUND
                alpha = paint.alpha
            }
            if (effectiveShape != null) {
                val cornerPx = (layer.shapeCornerRadius / 200f) * minOf(targetW, targetH)
                val borderPath = BitmapProcessor.buildShapePath(effectiveShape, rect, cornerPx)
                canvas.drawPath(borderPath, borderPaint)
            } else {
                canvas.drawRect(rect, borderPaint)
            }
        }
        processed.recycle()
    }

    private fun drawDrawingLayer(canvas: Canvas, layer: DrawingLayer, canvasW: Int, canvasH: Int) {
        val minDim = minOf(canvasW, canvasH).toFloat()
        val alphaInt = (layer.opacity * 255).toInt().coerceIn(0, 255)
        canvas.save()
        canvas.translate(-canvasW / 2f, -canvasH / 2f)
        layer.strokes.forEach { stroke ->
            if (stroke.points.isEmpty()) return@forEach
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = stroke.colorArgb.toInt()
                style = Paint.Style.STROKE
                strokeWidth = (stroke.widthNorm * minDim).coerceAtLeast(2f)
                strokeCap = Paint.Cap.ROUND
                strokeJoin = Paint.Join.ROUND
                alpha = alphaInt
                if (stroke.isGlow) {
                    maskFilter = BlurMaskFilter(strokeWidth * 0.85f, BlurMaskFilter.Blur.SOLID)
                }
            }
            val path = Path()
            path.moveTo(stroke.points.first().xNorm * canvasW, stroke.points.first().yNorm * canvasH)
            for (i in 1 until stroke.points.size) {
                val prev = stroke.points[i - 1]
                val curr = stroke.points[i]
                val midX = (prev.xNorm + curr.xNorm) * 0.5f * canvasW
                val midY = (prev.yNorm + curr.yNorm) * 0.5f * canvasH
                path.quadTo(prev.xNorm * canvasW, prev.yNorm * canvasH, midX, midY)
            }
            canvas.drawPath(path, paint)
        }
        canvas.restore()
    }

    private fun loadBitmap(path: String): Bitmap? {
        rawBitmapCache[path]?.let {
            if (!it.isRecycled) return it
        }
        val bmp = BitmapFactory.decodeFile(path) ?: return null
        if (rawBitmapCache.size > 20) rawBitmapCache.clear()
        rawBitmapCache[path] = bmp
        return bmp
    }

    fun invalidateCache(path: String? = null) {
        if (path == null) rawBitmapCache.clear() else rawBitmapCache.remove(path)
    }
}
