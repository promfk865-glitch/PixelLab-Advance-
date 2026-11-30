package com.example.engine

import android.graphics.*
import com.example.model.DetectedElement
import com.example.model.DrawPoint
import com.example.model.ImageCropShape
import com.example.model.ImageLayer
import com.example.model.NormalizedBrushStroke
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

    fun applyImageLayerEffects(source: Bitmap, layer: ImageLayer): Bitmap {
        val w = source.width
        val h = source.height
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)

        // Crop shape mask
        val shapePaint = Paint(Paint.ANTI_ALIAS_FLAG)
        val rect = RectF(0f, 0f, w.toFloat(), h.toFloat())
        when (layer.cropShape) {
            ImageCropShape.NONE -> {}
            ImageCropShape.CIRCLE -> {
                val radius = minOf(w, h) / 2f
                canvas.drawCircle(w / 2f, h / 2f, radius, shapePaint)
                shapePaint.xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_IN)
            }
            ImageCropShape.ROUNDED -> {
                val r = minOf(w, h) * 0.14f
                canvas.drawRoundRect(rect, r, r, shapePaint)
                shapePaint.xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_IN)
            }
            ImageCropShape.DIAMOND -> {
                val path = Path().apply {
                    moveTo(w / 2f, 0f)
                    lineTo(w.toFloat(), h / 2f)
                    lineTo(w / 2f, h.toFloat())
                    lineTo(0f, h / 2f)
                    close()
                }
                canvas.drawPath(path, shapePaint)
                shapePaint.xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_IN)
            }
        }

        // ColorMatrix for brightness, contrast, saturation, hue
        val cm = ColorMatrix()
        // Saturation
        val satMatrix = ColorMatrix().apply { setSaturation(layer.saturation) }
        cm.postConcat(satMatrix)

        // Contrast & Brightness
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

        // Hue rotation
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

        val drawPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
            colorFilter = ColorMatrixColorFilter(cm)
            if (layer.cropShape != ImageCropShape.NONE) {
                xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_IN)
            }
        }
        canvas.drawBitmap(source, 0f, 0f, drawPaint)

        // Optional color tint overlay
        if (layer.tintAlpha > 0.01f) {
            val tintPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = layer.tintColorArgb.toInt()
                alpha = (layer.tintAlpha * 200).toInt().coerceIn(0, 255)
                xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_ATOP)
            }
            canvas.drawRect(rect, tintPaint)
        }

        // Optional vignette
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
            canvas.drawRect(rect, vigPaint)
        }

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
