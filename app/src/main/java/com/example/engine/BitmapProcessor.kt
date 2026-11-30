package com.example.engine

import android.graphics.*
import com.example.model.DetectedElement
import com.example.model.DrawPoint
import com.example.model.ImageCropShape
import com.example.model.ImageLayer
import com.example.model.NormalizedBrushStroke
import com.example.model.PhotoShapeMode
import com.example.model.ShapeType
import com.example.model.effectiveMaskShape
import kotlin.math.*

object BitmapProcessor {

    fun cropElement(
        source: Bitmap,
        element: DetectedElement,
        softEdgeFeather: Boolean = true
    ): Bitmap {
        val w = source.width
        val h = source.height
        val left = ((element.xmin / 1000f) * w).toInt().coerceIn(0, w - 2)
        val top = ((element.ymin / 1000f) * h).toInt().coerceIn(0, h - 2)
        val right = ((element.xmax / 1000f) * w).toInt().coerceIn(left + 2, w)
        val bottom = ((element.ymax / 1000f) * h).toInt().coerceIn(top + 2, h)

        val cw = (right - left).coerceAtLeast(2)
        val ch = (bottom - top).coerceAtLeast(2)
        val cropped = Bitmap.createBitmap(source, left, top, cw, ch)
        if (!softEdgeFeather) return cropped

        // Create a slightly rounded/feathered cutout copy so separated patches blend smoothly
        val out = Bitmap.createBitmap(cw, ch, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        val radius = minOf(cw, ch) * 0.06f
        val rectF = RectF(0f, 0f, cw.toFloat(), ch.toFloat())
        canvas.drawRoundRect(rectF, radius, radius, paint)
        paint.xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_IN)
        canvas.drawBitmap(cropped, 0f, 0f, paint)
        cropped.recycle()
        return out
    }

    /**
     * Edge-aware region growing mask from a single tap point (Auto Brush).
     * Returns a BooleanArray of size (maskW * maskH) representing selected pixels.
     */
    fun computeAutoRegionMask(
        source: Bitmap,
        seedXNorm: Float,
        seedYNorm: Float,
        tolerance: Float = 0.22f,
        maxSize: Int = 256
    ): MaskGrid {
        val aspect = source.width.toFloat() / source.height.coerceAtLeast(1).toFloat()
        val mw = if (aspect >= 1f) maxSize else (maxSize * aspect).toInt().coerceAtLeast(32)
        val mh = if (aspect >= 1f) (maxSize / aspect).toInt().coerceAtLeast(32) else maxSize
        val small = Bitmap.createScaledBitmap(source, mw, mh, true)
        val pixels = IntArray(mw * mh)
        small.getPixels(pixels, 0, mw, 0, 0, mw, mh)
        small.recycle()

        val sx = (seedXNorm * mw).toInt().coerceIn(0, mw - 1)
        val sy = (seedYNorm * mh).toInt().coerceIn(0, mh - 1)
        val seedColor = pixels[sy * mw + sx]
        val sr = Color.red(seedColor)
        val sg = Color.green(seedColor)
        val sb = Color.blue(seedColor)

        val maxDist = (tolerance * 442f).coerceIn(18f, 220f)
        val maxDistSq = maxDist * maxDist
        val mask = BooleanArray(mw * mh)
        val visited = BooleanArray(mw * mh)

        val queueX = IntArray(mw * mh)
        val queueY = IntArray(mw * mh)
        var head = 0
        var tail = 0

        val startIdx = sy * mw + sx
        visited[startIdx] = true
        mask[startIdx] = true
        queueX[tail] = sx
        queueY[tail] = sy
        tail++

        val maxRadius = (minOf(mw, mh) * 0.42f).toInt().coerceAtLeast(12)
        val dx = intArrayOf(1, -1, 0, 0)
        val dy = intArrayOf(0, 0, 1, -1)

        while (head < tail) {
            val cx = queueX[head]
            val cy = queueY[head]
            head++

            for (dir in 0..3) {
                val nx = cx + dx[dir]
                val ny = cy + dy[dir]
                if (nx !in 0 until mw || ny !in 0 until mh) continue
                val nIdx = ny * mw + nx
                if (visited[nIdx]) continue
                visited[nIdx] = true

                // Bound region growth so uniform backgrounds don't flood the whole image
                val distFromSeedSq = (nx - sx) * (nx - sx) + (ny - sy) * (ny - sy)
                if (distFromSeedSq > maxRadius * maxRadius) continue

                val c = pixels[nIdx]
                val dr = Color.red(c) - sr
                val dg = Color.green(c) - sg
                val db = Color.blue(c) - sb
                val colorDistSq = (dr * dr + dg * dg + db * db).toFloat()

                if (colorDistSq <= maxDistSq) {
                    mask[nIdx] = true
                    queueX[tail] = nx
                    queueY[tail] = ny
                    tail++
                }
            }
        }

        // Dilate slightly by 1px to cover anti-aliased fringes
        val dilated = mask.copyOf()
        for (y in 1 until mh - 1) {
            for (x in 1 until mw - 1) {
                val idx = y * mw + x
                if (mask[idx]) {
                    dilated[idx - 1] = true
                    dilated[idx + 1] = true
                    dilated[idx - mw] = true
                    dilated[idx + mw] = true
                }
            }
        }

        return MaskGrid(mw, mh, dilated)
    }

    fun buildMaskFromStrokesAndAuto(
        width: Int,
        height: Int,
        strokes: List<NormalizedBrushStroke>,
        autoMasks: List<MaskGrid>,
        targetW: Int = 256
    ): MaskGrid {
        val aspect = width.toFloat() / height.coerceAtLeast(1).toFloat()
        val mw = if (aspect >= 1f) targetW else (targetW * aspect).toInt().coerceAtLeast(32)
        val mh = if (aspect >= 1f) (targetW / aspect).toInt().coerceAtLeast(32) else targetW

        val maskBmp = Bitmap.createBitmap(mw, mh, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(maskBmp)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }

        strokes.forEach { stroke ->
            if (stroke.points.isEmpty()) return@forEach
            paint.strokeWidth = (stroke.radiusNorm * 2f * minOf(mw, mh)).coerceAtLeast(3f)
            if (stroke.points.size == 1) {
                val pt = stroke.points.first()
                val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
                canvas.drawCircle(pt.xNorm * mw, pt.yNorm * mh, paint.strokeWidth / 2f, fillPaint)
            } else {
                val path = Path()
                path.moveTo(stroke.points.first().xNorm * mw, stroke.points.first().yNorm * mh)
                for (i in 1 until stroke.points.size) {
                    path.lineTo(stroke.points[i].xNorm * mw, stroke.points[i].yNorm * mh)
                }
                canvas.drawPath(path, paint)
            }
        }

        val pixels = IntArray(mw * mh)
        maskBmp.getPixels(pixels, 0, mw, 0, 0, mw, mh)
        maskBmp.recycle()

        val result = BooleanArray(mw * mh) { idx -> Color.alpha(pixels[idx]) > 64 }

        // Merge autoMasks
        autoMasks.forEach { am ->
            for (y in 0 until mh) {
                val ay = (y.toFloat() / mh * am.height).toInt().coerceIn(0, am.height - 1)
                for (x in 0 until mw) {
                    val ax = (x.toFloat() / mw * am.width).toInt().coerceIn(0, am.width - 1)
                    if (am.mask[ay * am.width + ax]) {
                        result[y * mw + x] = true
                    }
                }
            }
        }

        return MaskGrid(mw, mh, result)
    }

    fun buildMaskFromElementBox(
        width: Int,
        height: Int,
        element: DetectedElement,
        targetW: Int = 256
    ): MaskGrid {
        val aspect = width.toFloat() / height.coerceAtLeast(1).toFloat()
        val mw = if (aspect >= 1f) targetW else (targetW * aspect).toInt().coerceAtLeast(32)
        val mh = if (aspect >= 1f) (targetW / aspect).toInt().coerceAtLeast(32) else targetW
        val mask = BooleanArray(mw * mh)

        val x0 = ((element.xmin / 1000f) * mw).toInt().coerceIn(0, mw - 1)
        val x1 = ((element.xmax / 1000f) * mw).toInt().coerceIn(x0, mw - 1)
        val y0 = ((element.ymin / 1000f) * mh).toInt().coerceIn(0, mh - 1)
        val y1 = ((element.ymax / 1000f) * mh).toInt().coerceIn(y0, mh - 1)

        for (y in y0..y1) {
            for (x in x0..x1) {
                mask[y * mw + x] = true
            }
        }
        return MaskGrid(mw, mh, mask)
    }

    fun renderMagentaOverlayBitmap(source: Bitmap, maskGrid: MaskGrid): Bitmap {
        val out = source.copy(Bitmap.Config.ARGB_8888, true)
        val canvas = Canvas(out)
        val maskBmp = Bitmap.createBitmap(maskGrid.width, maskGrid.height, Bitmap.Config.ARGB_8888)
        val pixels = IntArray(maskGrid.width * maskGrid.height) { i ->
            if (maskGrid.mask[i]) Color.rgb(255, 0, 255) else Color.TRANSPARENT
        }
        maskBmp.setPixels(pixels, 0, maskGrid.width, 0, 0, maskGrid.width, maskGrid.height)
        val rect = Rect(0, 0, out.width, out.height)
        canvas.drawBitmap(maskBmp, null, rect, Paint(Paint.FILTER_BITMAP_FLAG))
        maskBmp.recycle()
        return out
    }

    /**
     * Fast local harmonic / boundary-diffusion inpainting for instant offline object/text removal.
     * Iteratively diffuses known boundary pixel colors inward across the masked region, then
     * blends smoothly at full image resolution.
     */
    fun fastLocalInpaint(source: Bitmap, maskGrid: MaskGrid): Bitmap {
        val mw = maskGrid.width
        val mh = maskGrid.height
        val small = Bitmap.createScaledBitmap(source, mw, mh, true)
        val pixels = IntArray(mw * mh)
        small.getPixels(pixels, 0, mw, 0, 0, mw, mh)
        small.recycle()

        val rArr = FloatArray(mw * mh)
        val gArr = FloatArray(mw * mh)
        val bArr = FloatArray(mw * mh)
        for (i in pixels.indices) {
            val c = pixels[i]
            rArr[i] = Color.red(c).toFloat()
            gArr[i] = Color.green(c).toFloat()
            bArr[i] = Color.blue(c).toFloat()
        }

        // Seed masked pixels by nearest-neighbor horizontal/vertical scan first for rapid convergence
        val filled = BooleanArray(mw * mh) { !maskGrid.mask[it] }
        val rSeed = rArr.copyOf()
        val gSeed = gArr.copyOf()
        val bSeed = bArr.copyOf()

        // Multi-directional boundary propagation (4 passes)
        for (y in 0 until mh) {
            var lastKnown = -1
            for (x in 0 until mw) {
                val idx = y * mw + x
                if (filled[idx]) lastKnown = idx
                else if (lastKnown != -1) {
                    rSeed[idx] = rArr[lastKnown]
                    gSeed[idx] = gArr[lastKnown]
                    bSeed[idx] = bArr[lastKnown]
                }
            }
            lastKnown = -1
            for (x in mw - 1 downTo 0) {
                val idx = y * mw + x
                if (filled[idx]) lastKnown = idx
                else if (lastKnown != -1) {
                    rSeed[idx] = (rSeed[idx] + rArr[lastKnown]) * 0.5f
                    gSeed[idx] = (gSeed[idx] + gArr[lastKnown]) * 0.5f
                    bSeed[idx] = (bSeed[idx] + bArr[lastKnown]) * 0.5f
                }
            }
        }
        for (x in 0 until mw) {
            var lastKnown = -1
            for (y in 0 until mh) {
                val idx = y * mw + x
                if (filled[idx]) lastKnown = idx
                else if (lastKnown != -1) {
                    rSeed[idx] = (rSeed[idx] + rArr[lastKnown]) * 0.5f
                    gSeed[idx] = (gSeed[idx] + gArr[lastKnown]) * 0.5f
                    bSeed[idx] = (bSeed[idx] + bArr[lastKnown]) * 0.5f
                }
            }
            lastKnown = -1
            for (y in mh - 1 downTo 0) {
                val idx = y * mw + x
                if (filled[idx]) lastKnown = idx
                else if (lastKnown != -1) {
                    rSeed[idx] = (rSeed[idx] + rArr[lastKnown]) * 0.5f
                    gSeed[idx] = (gSeed[idx] + gArr[lastKnown]) * 0.5f
                    bSeed[idx] = (bSeed[idx] + bArr[lastKnown]) * 0.5f
                }
            }
        }

        for (i in pixels.indices) {
            if (maskGrid.mask[i]) {
                rArr[i] = rSeed[i]
                gArr[i] = gSeed[i]
                bArr[i] = bSeed[i]
            }
        }

        // Iterative Laplacian smoothing inside mask
        val nextR = rArr.copyOf()
        val nextG = gArr.copyOf()
        val nextB = bArr.copyOf()
        repeat(28) {
            for (y in 1 until mh - 1) {
                for (x in 1 until mw - 1) {
                    val idx = y * mw + x
                    if (!maskGrid.mask[idx]) continue
                    nextR[idx] = (rArr[idx - 1] + rArr[idx + 1] + rArr[idx - mw] + rArr[idx + mw]) * 0.25f
                    nextG[idx] = (gArr[idx - 1] + gArr[idx + 1] + gArr[idx - mw] + gArr[idx + mw]) * 0.25f
                    nextB[idx] = (bArr[idx - 1] + bArr[idx + 1] + bArr[idx - mw] + bArr[idx + mw]) * 0.25f
                }
            }
            System.arraycopy(nextR, 0, rArr, 0, rArr.size)
            System.arraycopy(nextG, 0, gArr, 0, gArr.size)
            System.arraycopy(nextB, 0, bArr, 0, bArr.size)
        }

        // Build feathered patch bitmap (transparent outside mask, filled inside mask)
        val patchPixels = IntArray(mw * mh)
        for (i in pixels.indices) {
            if (maskGrid.mask[i]) {
                patchPixels[i] = Color.argb(
                    255,
                    rArr[i].toInt().coerceIn(0, 255),
                    gArr[i].toInt().coerceIn(0, 255),
                    bArr[i].toInt().coerceIn(0, 255)
                )
            } else {
                patchPixels[i] = Color.TRANSPARENT
            }
        }
        val patchSmall = Bitmap.createBitmap(mw, mh, Bitmap.Config.ARGB_8888)
        patchSmall.setPixels(patchPixels, 0, mw, 0, 0, mw, mh)

        val out = source.copy(Bitmap.Config.ARGB_8888, true)
        val canvas = Canvas(out)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        canvas.drawBitmap(patchSmall, null, Rect(0, 0, out.width, out.height), paint)
        patchSmall.recycle()
        return out
    }

    fun buildShapePath(type: ShapeType, rect: RectF, cornerRadius: Float): Path {
        val path = Path()
        val cx = rect.centerX()
        val cy = rect.centerY()
        val w = rect.width()
        val h = rect.height()
        when (type) {
            ShapeType.RECT -> path.addRect(rect, Path.Direction.CW)
            ShapeType.ROUNDED_RECT -> path.addRoundRect(rect, cornerRadius, cornerRadius, Path.Direction.CW)
            ShapeType.CIRCLE -> path.addOval(rect, Path.Direction.CW)
            ShapeType.TRIANGLE -> {
                path.moveTo(cx, rect.top)
                path.lineTo(rect.right, rect.bottom)
                path.lineTo(rect.left, rect.bottom)
                path.close()
            }
            ShapeType.HEXAGON -> {
                val r = minOf(w, h) / 2f
                for (i in 0 until 6) {
                    val angle = Math.toRadians((60 * i - 30).toDouble())
                    val px = cx + (r * cos(angle)).toFloat()
                    val py = cy + (r * sin(angle)).toFloat()
                    if (i == 0) path.moveTo(px, py) else path.lineTo(px, py)
                }
                path.close()
            }
            ShapeType.STAR -> {
                val outerR = minOf(w, h) / 2f
                val innerR = outerR * 0.44f
                for (i in 0 until 10) {
                    val r = if (i % 2 == 0) outerR else innerR
                    val angle = Math.toRadians((36 * i - 90).toDouble())
                    val px = cx + (r * cos(angle)).toFloat()
                    val py = cy + (r * sin(angle)).toFloat()
                    if (i == 0) path.moveTo(px, py) else path.lineTo(px, py)
                }
                path.close()
            }
            ShapeType.BADGE -> {
                val outerR = minOf(w, h) / 2f
                val innerR = outerR * 0.80f
                val points = 24
                for (i in 0 until points) {
                    val r = if (i % 2 == 0) outerR else innerR
                    val angle = Math.toRadians(((360.0 / points) * i - 90.0))
                    val px = cx + (r * cos(angle)).toFloat()
                    val py = cy + (r * sin(angle)).toFloat()
                    if (i == 0) path.moveTo(px, py) else path.lineTo(px, py)
                }
                path.close()
            }
            ShapeType.ARROW -> {
                path.moveTo(rect.left, cy - h * 0.2f)
                path.lineTo(cx + w * 0.1f, cy - h * 0.2f)
                path.lineTo(cx + w * 0.1f, rect.top)
                path.lineTo(rect.right, cy)
                path.lineTo(cx + w * 0.1f, rect.bottom)
                path.lineTo(cx + w * 0.1f, cy + h * 0.2f)
                path.lineTo(rect.left, cy + h * 0.2f)
                path.close()
            }
            ShapeType.SPEECH_BUBBLE -> {
                val bubbleRect = RectF(rect.left, rect.top, rect.right, rect.bottom - h * 0.22f)
                path.addRoundRect(bubbleRect, cornerRadius, cornerRadius, Path.Direction.CW)
                path.moveTo(cx - w * 0.12f, bubbleRect.bottom)
                path.lineTo(cx - w * 0.22f, rect.bottom)
                path.lineTo(cx + w * 0.06f, bubbleRect.bottom)
                path.close()
            }
            ShapeType.HEART -> {
                path.moveTo(cx, rect.bottom - h * 0.08f)
                path.cubicTo(
                    rect.left - w * 0.08f, cy + h * 0.15f,
                    rect.left, rect.top,
                    cx, rect.top + h * 0.28f
                )
                path.cubicTo(
                    rect.right, rect.top,
                    rect.right + w * 0.08f, cy + h * 0.15f,
                    cx, rect.bottom - h * 0.08f
                )
                path.close()
            }
            ShapeType.SUNBURST -> {
                val outerR = minOf(w, h) / 2f
                val innerR = outerR * 0.28f
                val rays = 32
                for (i in 0 until rays) {
                    val r = if (i % 2 == 0) outerR else innerR
                    val angle = Math.toRadians(((360.0 / rays) * i - 90.0))
                    val px = cx + (r * cos(angle)).toFloat()
                    val py = cy + (r * sin(angle)).toFloat()
                    if (i == 0) path.moveTo(px, py) else path.lineTo(px, py)
                }
                path.close()
            }
            ShapeType.CRESCENT -> {
                path.fillType = Path.FillType.EVEN_ODD
                val r = minOf(w, h) / 2f
                path.addCircle(cx, cy, r, Path.Direction.CW)
                path.addCircle(cx + r * 0.36f, cy - r * 0.14f, r * 0.84f, Path.Direction.CW)
            }
            ShapeType.LEAF_PETAL -> {
                path.moveTo(cx, rect.bottom)
                path.cubicTo(
                    rect.left - w * 0.12f, cy + h * 0.18f,
                    rect.left + w * 0.08f, rect.top + h * 0.18f,
                    cx, rect.top
                )
                path.cubicTo(
                    rect.right - w * 0.08f, rect.top + h * 0.18f,
                    rect.right + w * 0.12f, cy + h * 0.18f,
                    cx, rect.bottom
                )
                path.close()
            }
            ShapeType.RING -> {
                path.fillType = Path.FillType.EVEN_ODD
                val outerR = minOf(w, h) / 2f
                val innerR = outerR * 0.62f
                path.addCircle(cx, cy, outerR, Path.Direction.CW)
                path.addCircle(cx, cy, innerR, Path.Direction.CW)
            }
            ShapeType.HALF_CIRCLE -> {
                path.addArc(rect, 180f, 180f)
                path.close()
            }
            ShapeType.RIBBON_BAR -> {
                val skewOffset = w * 0.14f
                path.moveTo(rect.left + skewOffset, rect.top)
                path.lineTo(rect.right, rect.top)
                path.lineTo(rect.right - skewOffset, rect.bottom)
                path.lineTo(rect.left, rect.bottom)
                path.close()
            }
            ShapeType.DIAMOND -> {
                path.moveTo(cx, rect.top)
                path.lineTo(rect.right, cy)
                path.lineTo(cx, rect.bottom)
                path.lineTo(rect.left, cy)
                path.close()
            }
            ShapeType.SHIELD -> {
                path.moveTo(cx, rect.top)
                path.lineTo(rect.right - w * 0.08f, rect.top + h * 0.16f)
                path.lineTo(rect.right - w * 0.08f, cy + h * 0.08f)
                path.cubicTo(
                    rect.right - w * 0.08f, rect.bottom - h * 0.18f,
                    cx + w * 0.18f, rect.bottom - h * 0.06f,
                    cx, rect.bottom
                )
                path.cubicTo(
                    cx - w * 0.18f, rect.bottom - h * 0.06f,
                    rect.left + w * 0.08f, rect.bottom - h * 0.18f,
                    rect.left + w * 0.08f, cy + h * 0.08f
                )
                path.lineTo(rect.left + w * 0.08f, rect.top + h * 0.16f)
                path.close()
            }
        }
        return path
    }

    fun applyImageLayerEffects(source: Bitmap, layer: ImageLayer, maxOutputDim: Int = 1280): Bitmap {
        val effectiveShape = layer.effectiveMaskShape()
        val cropRect = ShapeMaskMath.computeCenterCropRect(
            srcWidth = source.width,
            srcHeight = source.height,
            squareCrop = effectiveShape != null && layer.shapeSquareAspect
        )

        val maxSide = maxOf(cropRect.width, cropRect.height)
        val downScale = if (maxSide > maxOutputDim) maxOutputDim.toFloat() / maxSide.toFloat() else 1f
        val w = (cropRect.width * downScale).roundToInt().coerceAtLeast(2)
        val h = (cropRect.height * downScale).roundToInt().coerceAtLeast(2)

        // ColorMatrix for brightness, contrast, saturation, hue
        val cm = ColorMatrix()
        val satMatrix = ColorMatrix().apply { setSaturation(layer.saturation) }
        cm.postConcat(satMatrix)

        val c = layer.contrast
        val b = layer.brightness * 255f
        val t = (1f - c) * 128f + b
        val bcMatrix = ColorMatrix(
            floatArrayOf(
                c, 0f, 0f, 0f, t,
                0f, c, 0f, 0f, t,
                0f, 0f, c, 0f, t,
                0f, 0f, 0f, 1f, 0f
            )
        )
        cm.postConcat(bcMatrix)

        if (abs(layer.hue) > 0.5f) {
            val angle = layer.hue * PI.toFloat() / 180f
            val cosVal = cos(angle)
            val sinVal = sin(angle)
            val lumR = 0.213f
            val lumG = 0.715f
            val lumB = 0.072f
            val hueMatrix = ColorMatrix(
                floatArrayOf(
                    lumR + cosVal * (1 - lumR) + sinVal * (-lumR),
                    lumG + cosVal * (-lumG) + sinVal * (-lumG),
                    lumB + cosVal * (-lumB) + sinVal * (1 - lumB),
                    0f, 0f,
                    lumR + cosVal * (-lumR) + sinVal * (0.143f),
                    lumG + cosVal * (1 - lumG) + sinVal * (0.140f),
                    lumB + cosVal * (-lumB) + sinVal * (-0.283f),
                    0f, 0f,
                    lumR + cosVal * (-lumR) + sinVal * (-(1 - lumR)),
                    lumG + cosVal * (-lumG) + sinVal * (lumG),
                    lumB + cosVal * (1 - lumB) + sinVal * (lumB),
                    0f, 0f,
                    0f, 0f, 0f, 1f, 0f
                )
            )
            cm.postConcat(hueMatrix)
        }

        // Step 1: Render color-adjusted, center-cropped base bitmap
        val adjusted = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val adjCanvas = Canvas(adjusted)
        val srcRect = Rect(cropRect.left, cropRect.top, cropRect.right, cropRect.bottom)
        val dstRect = RectF(0f, 0f, w.toFloat(), h.toFloat())
        val drawPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
            colorFilter = ColorMatrixColorFilter(cm)
        }
        adjCanvas.drawBitmap(source, srcRect, dstRect, drawPaint)

        // Step 2: Optional Photo-to-Shape Silhouette or Bold Outline extraction
        val shapedContent = if (layer.photoShapeMode != PhotoShapeMode.PHOTO_IN_SHAPE) {
            val extracted = extractSilhouetteOrOutlineBitmap(adjusted, layer)
            adjusted.recycle()
            extracted
        } else {
            adjusted
        }

        // Step 3: Optional Vector Shape Mask (Circle, Star, Heart, Hexagon, Shield, etc.)
        val out = if (effectiveShape != null) {
            val masked = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val mCanvas = Canvas(masked)
            val cornerPx = (layer.shapeCornerRadius / 200f) * minOf(w, h)
            val path = buildShapePath(effectiveShape, dstRect, cornerPx)
            val maskPaint = Paint(Paint.ANTI_ALIAS_FLAG)
            mCanvas.drawPath(path, maskPaint)
            maskPaint.xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_IN)
            mCanvas.drawBitmap(shapedContent, 0f, 0f, maskPaint)
            shapedContent.recycle()
            masked
        } else {
            shapedContent
        }

        // Step 4: Optional color tint & vignette (SRC_ATOP preserves transparent shape mask)
        val fxCanvas = Canvas(out)
        if (layer.tintAlpha > 0.01f) {
            val tintPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = layer.tintColorArgb.toInt()
                alpha = (layer.tintAlpha * 200).toInt().coerceIn(0, 255)
                xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_ATOP)
            }
            fxCanvas.drawRect(dstRect, tintPaint)
        }

        if (layer.vignette > 0.01f) {
            val maxR = hypot(w / 2f, h / 2f)
            val vigPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = RadialGradient(
                    w / 2f, h / 2f, maxR,
                    intArrayOf(
                        Color.TRANSPARENT,
                        Color.argb((layer.vignette * 210).toInt().coerceIn(0, 255), 0, 0, 0)
                    ),
                    floatArrayOf(0.45f, 1f),
                    Shader.TileMode.CLAMP
                )
                xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_ATOP)
            }
            fxCanvas.drawRect(dstRect, vigPaint)
        }

        return out
    }

    /**
     * Converts any photo into a solid Silhouette or Bold Outline Stamp bitmap with fast
     * 2-pass morphological dilation controlled by [ImageLayer.shapeBoldness].
     */
    private fun extractSilhouetteOrOutlineBitmap(source: Bitmap, layer: ImageLayer): Bitmap {
        val w = source.width
        val h = source.height
        val pixels = IntArray(w * h)
        source.getPixels(pixels, 0, w, 0, 0, w, h)

        val lum = FloatArray(w * h)
        val alpha = IntArray(w * h)
        var transparentCount = 0
        for (i in pixels.indices) {
            val c = pixels[i]
            val a = Color.alpha(c)
            alpha[i] = a
            if (a < 32) transparentCount++
            lum[i] = (0.299f * Color.red(c) + 0.587f * Color.green(c) + 0.114f * Color.blue(c)) / 255f
        }
        val hasAlphaCutout = transparentCount > (pixels.size * 0.05f)

        // Sample border luminance to infer whether photo background is light or dark
        var borderSum = 0f
        var borderCnt = 0
        for (x in 0 until w step maxOf(1, w / 24)) {
            borderSum += lum[x]
            borderSum += lum[(h - 1) * w + x]
            borderCnt += 2
        }
        for (y in 0 until h step maxOf(1, h / 24)) {
            borderSum += lum[y * w]
            borderSum += lum[y * w + (w - 1)]
            borderCnt += 2
        }
        val borderLum = if (borderCnt > 0) borderSum / borderCnt else 0.5f

        val fgMask = BooleanArray(w * h)
        val isOutlineMode = layer.photoShapeMode == PhotoShapeMode.OUTLINE_STAMP
        for (y in 0 until h) {
            val yPrev = (y - 1).coerceAtLeast(0)
            val yNext = (y + 1).coerceAtMost(h - 1)
            for (x in 0 until w) {
                val xPrev = (x - 1).coerceAtLeast(0)
                val xNext = (x + 1).coerceAtMost(w - 1)
                val idx = y * w + x
                val edgeMag = if (isOutlineMode) {
                    val gx = abs(lum[y * w + xNext] - lum[y * w + xPrev])
                    val gy = abs(lum[yNext * w + x] - lum[yPrev * w + x])
                    val ga = abs(alpha[y * w + xNext] - alpha[y * w + xPrev]) / 255f +
                        abs(alpha[yNext * w + x] - alpha[yPrev * w + x]) / 255f
                    (gx + gy + ga * 0.8f).coerceIn(0f, 1.5f)
                } else 0f

                fgMask[idx] = ShapeMaskMath.classifyShapePixel(
                    lum = lum[idx],
                    alpha = alpha[idx],
                    borderLum = borderLum,
                    edgeMag = edgeMag,
                    mode = layer.photoShapeMode,
                    threshold = layer.shapeThreshold,
                    invert = layer.shapeInvert,
                    hasAlphaCutout = hasAlphaCutout
                )
            }
        }

        // Fast separable morphological dilation for shape boldness ("বোল্ড করা")
        val boldRadiusPx = ((layer.shapeBoldness / 14f) * (minOf(w, h) * 0.032f))
            .roundToInt()
            .coerceIn(0, 24)
        val finalMask = if (boldRadiusPx > 0) dilateMaskSeparable(fgMask, w, h, boldRadiusPx) else fgMask

        // Soft 3x3 alpha coverage for crisp anti-aliased shape edges
        val outPixels = IntArray(w * h)
        val tintRgb = layer.shapeFillColorArgb.toInt() and 0x00FFFFFF
        val useSolidFill = layer.shapeTintEnabled

        for (y in 0 until h) {
            for (x in 0 until w) {
                val idx = y * w + x
                if (finalMask[idx]) {
                    outPixels[idx] = if (useSolidFill) {
                        (0xFF shl 24) or tintRgb
                    } else {
                        val orig = pixels[idx]
                        if (Color.alpha(orig) < 128) (0xFF shl 24) or (orig and 0x00FFFFFF) else orig
                    }
                } else if (x in 1 until w - 1 && y in 1 until h - 1) {
                    var neighbors = 0
                    if (finalMask[idx - 1]) neighbors++
                    if (finalMask[idx + 1]) neighbors++
                    if (finalMask[idx - w]) neighbors++
                    if (finalMask[idx + w]) neighbors++
                    if (neighbors > 0) {
                        val edgeAlpha = (neighbors * 48).coerceIn(0, 200)
                        val rgb = if (useSolidFill) tintRgb else (pixels[idx] and 0x00FFFFFF)
                        outPixels[idx] = (edgeAlpha shl 24) or rgb
                    } else {
                        outPixels[idx] = Color.TRANSPARENT
                    }
                } else {
                    outPixels[idx] = Color.TRANSPARENT
                }
            }
        }

        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        out.setPixels(outPixels, 0, w, 0, 0, w, h)
        return out
    }

    private fun dilateMaskSeparable(mask: BooleanArray, w: Int, h: Int, radius: Int): BooleanArray {
        val horiz = BooleanArray(w * h)
        for (y in 0 until h) {
            val rowOff = y * w
            var countdown = 0
            for (x in 0 until w) {
                if (mask[rowOff + x]) countdown = radius + 1
                if (countdown > 0) {
                    horiz[rowOff + x] = true
                    countdown--
                }
            }
            countdown = 0
            for (x in w - 1 downTo 0) {
                if (mask[rowOff + x]) countdown = radius + 1
                if (countdown > 0) {
                    horiz[rowOff + x] = true
                    countdown--
                }
            }
        }
        val out = BooleanArray(w * h)
        for (x in 0 until w) {
            var countdown = 0
            for (y in 0 until h) {
                val idx = y * w + x
                if (horiz[idx]) countdown = radius + 1
                if (countdown > 0) {
                    out[idx] = true
                    countdown--
                }
            }
            countdown = 0
            for (y in h - 1 downTo 0) {
                val idx = y * w + x
                if (horiz[idx]) countdown = radius + 1
                if (countdown > 0) {
                    out[idx] = true
                    countdown--
                }
            }
        }
        return out
    }

    /**
     * Converts a pure chroma-green (#00FF00) background into smooth transparent alpha
     * with green-spill suppression on anti-aliased edges for clean subject cutouts.
     */
    fun chromaKeyGreenToTransparent(source: Bitmap): Bitmap {
        val w = source.width
        val h = source.height
        val pixels = IntArray(w * h)
        source.getPixels(pixels, 0, w, 0, 0, w, h)

        for (i in pixels.indices) {
            val c = pixels[i]
            val r = Color.red(c)
            val g = Color.green(c)
            val b = Color.blue(c)
            val maxRb = maxOf(r, b)
            val greenExcess = g - maxRb

            if (g > 90 && greenExcess > 38) {
                // Fully transparent background pixel
                pixels[i] = Color.TRANSPARENT
            } else if (g > 70 && greenExcess > 14) {
                // Soft anti-aliased edge feather + despill
                val t = ((greenExcess - 14f) / 24f).coerceIn(0f, 1f)
                val alpha = ((1f - t) * 255f).toInt().coerceIn(0, 255)
                val despilledG = minOf(g, maxRb + 6)
                pixels[i] = Color.argb(alpha, r, despilledG, b)
            }
        }

        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        out.setPixels(pixels, 0, w, 0, 0, w, h)
        return out
    }
}

data class MaskGrid(
    val width: Int,
    val height: Int,
    val mask: BooleanArray
) {
    fun hasAnySelection(): Boolean = mask.any { it }

    fun toPointsSample(): List<DrawPoint> {
        val pts = mutableListOf<DrawPoint>()
        val step = maxOf(1, minOf(width, height) / 64)
        for (y in 0 until height step step) {
            for (x in 0 until width step step) {
                if (mask[y * width + x]) {
                    pts.add(DrawPoint(x.toFloat() / width, y.toFloat() / height))
                }
            }
        }
        return pts
    }
}
