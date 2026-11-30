package com.example.data.local

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import com.example.model.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.util.UUID

class ProjectRepository(
    private val context: Context,
    private val projectDao: ProjectDao
) {
    private val projectsDir: File by lazy {
        File(context.filesDir, "projects").apply { mkdirs() }
    }

    val savedProjects: Flow<List<ProjectSummary>> = projectDao.observeAllProjects().map { list ->
        list.map { entity ->
            ProjectSummary(
                id = entity.id,
                title = entity.title,
                aspectRatioId = entity.aspectRatioId,
                previewPath = entity.previewPath,
                updatedAt = entity.updatedAt
            )
        }
    }

    suspend fun saveBitmapAsset(bitmap: Bitmap, prefix: String = "asset"): String = withContext(Dispatchers.IO) {
        val file = File(projectsDir, "${prefix}_${UUID.randomUUID()}.png")
        FileOutputStream(file).use { out ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
        }
        file.absolutePath
    }

    suspend fun copyUriToAsset(uri: Uri, prefix: String = "import"): String? = withContext(Dispatchers.IO) {
        try {
            val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: return@withContext null
            val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
            val maxDim = 2048
            var sample = 1
            while (opts.outWidth / sample > maxDim || opts.outHeight / sample > maxDim) {
                sample *= 2
            }
            val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sample }
            val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, decodeOpts) ?: return@withContext null
            val path = saveBitmapAsset(bmp, prefix)
            bmp.recycle()
            path
        } catch (_: Exception) {
            null
        }
    }

    suspend fun copyDrawableToAsset(resId: Int, prefix: String = "sample"): String? = withContext(Dispatchers.IO) {
        try {
            val bmp = BitmapFactory.decodeResource(context.resources, resId) ?: return@withContext null
            val path = saveBitmapAsset(bmp, prefix)
            bmp.recycle()
            path
        } catch (_: Exception) {
            null
        }
    }

    suspend fun saveProject(project: CanvasProject, previewBitmap: Bitmap?) = withContext(Dispatchers.IO) {
        val previewPath = previewBitmap?.let { savePreview(project.id, it) }
            ?: projectDao.getProjectById(project.id)?.previewPath
        val json = ProjectSerializer.toJson(project)
        projectDao.upsertProject(
            ProjectEntity(
                id = project.id,
                title = project.title,
                aspectRatioId = project.aspectRatio.id,
                previewPath = previewPath,
                projectJson = json,
                updatedAt = System.currentTimeMillis()
            )
        )
    }

    private fun savePreview(projectId: String, bitmap: Bitmap): String {
        val file = File(projectsDir, "preview_${projectId}.jpg")
        FileOutputStream(file).use { out ->
            bitmap.compress(Bitmap.CompressFormat.JPEG, 88, out)
        }
        return file.absolutePath
    }

    suspend fun loadProject(projectId: String): CanvasProject? = withContext(Dispatchers.IO) {
        val entity = projectDao.getProjectById(projectId) ?: return@withContext null
        ProjectSerializer.fromJson(entity.projectJson)
    }

    suspend fun deleteProject(projectId: String) = withContext(Dispatchers.IO) {
        projectDao.deleteProjectById(projectId)
        File(projectsDir, "preview_${projectId}.jpg").delete()
    }
}

data class ProjectSummary(
    val id: String,
    val title: String,
    val aspectRatioId: String,
    val previewPath: String?,
    val updatedAt: Long
)

object ProjectSerializer {
    fun toJson(project: CanvasProject): String {
        val root = JSONObject()
        root.put("id", project.id)
        root.put("title", project.title)
        root.put("aspectRatio", project.aspectRatio.id)
        root.put("updatedAt", project.updatedAt)

        val bgJson = JSONObject()
        when (val bg = project.background) {
            is CanvasBackground.Solid -> {
                bgJson.put("type", "solid")
                bgJson.put("color", bg.colorArgb)
            }
            is CanvasBackground.Gradient -> {
                bgJson.put("type", "gradient")
                bgJson.put("start", bg.startColorArgb)
                bgJson.put("end", bg.endColorArgb)
                bgJson.put("angle", bg.angleDeg.toDouble())
            }
            is CanvasBackground.Transparent -> {
                bgJson.put("type", "transparent")
            }
            is CanvasBackground.Image -> {
                bgJson.put("type", "image")
                bgJson.put("path", bg.imagePath)
                bgJson.put("dim", bg.dimAlpha.toDouble())
                bgJson.put("blur", bg.blurRadius.toDouble())
            }
        }
        root.put("background", bgJson)

        val layersArr = JSONArray()
        project.layers.forEach { layer ->
            val obj = JSONObject()
            obj.put("id", layer.id)
            obj.put("name", layer.name)
            obj.put("xNorm", layer.xNorm.toDouble())
            obj.put("yNorm", layer.yNorm.toDouble())
            obj.put("scale", layer.scale.toDouble())
            obj.put("rotationDeg", layer.rotationDeg.toDouble())
            obj.put("opacity", layer.opacity.toDouble())
            obj.put("isVisible", layer.isVisible)
            obj.put("isLocked", layer.isLocked)
            obj.put("flipH", layer.flipH)
            obj.put("flipV", layer.flipV)

            when (layer) {
                is TextLayer -> {
                    obj.put("layerType", "text")
                    obj.put("text", layer.text)
                    obj.put("fontId", layer.fontId)
                    obj.put("fontSizeSp", layer.fontSizeSp.toDouble())
                    obj.put("colorArgb", layer.colorArgb)
                    obj.put("useGradient", layer.useGradient)
                    obj.put("gradientStartArgb", layer.gradientStartArgb)
                    obj.put("gradientEndArgb", layer.gradientEndArgb)
                    obj.put("gradientAngle", layer.gradientAngle.toDouble())
                    obj.put("alignment", layer.alignment.name)
                    obj.put("isBold", layer.isBold)
                    obj.put("isItalic", layer.isItalic)
                    obj.put("isUnderline", layer.isUnderline)
                    obj.put("isAllCaps", layer.isAllCaps)
                    obj.put("letterSpacing", layer.letterSpacing.toDouble())
                    obj.put("lineSpacingMultiplier", layer.lineSpacingMultiplier.toDouble())
                    obj.put("strokeColorArgb", layer.strokeColorArgb)
                    obj.put("strokeWidth", layer.strokeWidth.toDouble())
                    obj.put("shadowEnabled", layer.shadowEnabled)
                    obj.put("shadowColorArgb", layer.shadowColorArgb)
                    obj.put("shadowBlur", layer.shadowBlur.toDouble())
                    obj.put("shadowDx", layer.shadowDx.toDouble())
                    obj.put("shadowDy", layer.shadowDy.toDouble())
                    obj.put("glowEnabled", layer.glowEnabled)
                    obj.put("glowColorArgb", layer.glowColorArgb)
                    obj.put("glowRadius", layer.glowRadius.toDouble())
                    obj.put("depth3d", layer.depth3d)
                    obj.put("depth3dColorArgb", layer.depth3dColorArgb)
                    obj.put("embossEnabled", layer.embossEnabled)
                    obj.put("bgEnabled", layer.bgEnabled)
                    obj.put("bgColorArgb", layer.bgColorArgb)
                    obj.put("bgPadding", layer.bgPadding.toDouble())
                    obj.put("bgCornerRadius", layer.bgCornerRadius.toDouble())
                    obj.put("perspectiveX", layer.perspectiveX.toDouble())
                    obj.put("perspectiveY", layer.perspectiveY.toDouble())
                    obj.put("curveAngle", layer.curveAngle.toDouble())
                    obj.put("skewX", layer.skewX.toDouble())
                }
                is ShapeLayer -> {
                    obj.put("layerType", "shape")
                    obj.put("shapeType", layer.shapeType.name)
                    obj.put("widthNorm", layer.widthNorm.toDouble())
                    obj.put("heightNorm", layer.heightNorm.toDouble())
                    obj.put("fillColorArgb", layer.fillColorArgb)
                    obj.put("useGradient", layer.useGradient)
                    obj.put("gradientEndArgb", layer.gradientEndArgb)
                    obj.put("strokeColorArgb", layer.strokeColorArgb)
                    obj.put("strokeWidth", layer.strokeWidth.toDouble())
                    obj.put("cornerRadius", layer.cornerRadius.toDouble())
                    obj.put("shadowEnabled", layer.shadowEnabled)
                }
                is StickerLayer -> {
                    obj.put("layerType", "sticker")
                    obj.put("stickerType", layer.stickerType.name)
                    obj.put("labelText", layer.labelText)
                    obj.put("primaryColorArgb", layer.primaryColorArgb)
                    obj.put("accentColorArgb", layer.accentColorArgb)
                    obj.put("sizeNorm", layer.sizeNorm.toDouble())
                }
                is ImageLayer -> {
                    obj.put("layerType", "image")
                    obj.put("imagePath", layer.imagePath)
                    obj.put("widthNorm", layer.widthNorm.toDouble())
                    obj.put("heightNorm", layer.heightNorm.toDouble())
                    obj.put("cropShape", layer.cropShape.name)
                    obj.put("brightness", layer.brightness.toDouble())
                    obj.put("contrast", layer.contrast.toDouble())
                    obj.put("saturation", layer.saturation.toDouble())
                    obj.put("hue", layer.hue.toDouble())
                    obj.put("vignette", layer.vignette.toDouble())
                    obj.put("tintColorArgb", layer.tintColorArgb)
                    obj.put("tintAlpha", layer.tintAlpha.toDouble())
                    obj.put("strokeColorArgb", layer.strokeColorArgb)
                    obj.put("strokeWidth", layer.strokeWidth.toDouble())
                    obj.put("shadowEnabled", layer.shadowEnabled)
                    obj.put("shadowBlur", layer.shadowBlur.toDouble())
                    obj.put("rimGlowEnabled", layer.rimGlowEnabled)
                    obj.put("rimGlowColorArgb", layer.rimGlowColorArgb)
                    layer.maskShapeType?.let { obj.put("maskShapeType", it.name) }
                    obj.put("photoShapeMode", layer.photoShapeMode.name)
                    obj.put("shapeSquareAspect", layer.shapeSquareAspect)
                    obj.put("shapeCornerRadius", layer.shapeCornerRadius.toDouble())
                    obj.put("shapeBoldness", layer.shapeBoldness.toDouble())
                    obj.put("shapeThreshold", layer.shapeThreshold.toDouble())
                    obj.put("shapeInvert", layer.shapeInvert)
                    obj.put("shapeTintEnabled", layer.shapeTintEnabled)
                    obj.put("shapeFillColorArgb", layer.shapeFillColorArgb)
                }
                is DrawingLayer -> {
                    obj.put("layerType", "drawing")
                    val strokesArr = JSONArray()
                    layer.strokes.forEach { stroke ->
                        val sObj = JSONObject()
                        sObj.put("color", stroke.colorArgb)
                        sObj.put("width", stroke.widthNorm.toDouble())
                        sObj.put("glow", stroke.isGlow)
                        val ptsArr = JSONArray()
                        stroke.points.forEach { pt ->
                            val pObj = JSONObject()
                            pObj.put("x", pt.xNorm.toDouble())
                            pObj.put("y", pt.yNorm.toDouble())
                            ptsArr.put(pObj)
                        }
                        sObj.put("points", ptsArr)
                        strokesArr.put(sObj)
                    }
                    obj.put("strokes", strokesArr)
                }
            }
            layersArr.put(obj)
        }
        root.put("layers", layersArr)
        return root.toString()
    }

    fun fromJson(jsonString: String): CanvasProject? {
        return try {
            val root = JSONObject(jsonString)
            val id = root.getString("id")
            val title = root.optString("title", "Untitled")
            val ratioId = root.optString("aspectRatio", AspectRatioPreset.YOUTUBE_THUMB.id)
            val ratio = AspectRatioPreset.entries.firstOrNull { it.id == ratioId } ?: AspectRatioPreset.YOUTUBE_THUMB
            val updatedAt = root.optLong("updatedAt", System.currentTimeMillis())

            val bgObj = root.getJSONObject("background")
            val background = when (bgObj.optString("type")) {
                "solid" -> CanvasBackground.Solid(bgObj.getLong("color"))
                "gradient" -> CanvasBackground.Gradient(
                    bgObj.getLong("start"),
                    bgObj.getLong("end"),
                    bgObj.optDouble("angle", 135.0).toFloat()
                )
                "transparent" -> CanvasBackground.Transparent
                "image" -> CanvasBackground.Image(
                    bgObj.getString("path"),
                    bgObj.optDouble("dim", 0.0).toFloat(),
                    bgObj.optDouble("blur", 0.0).toFloat()
                )
                else -> CanvasBackground.Solid(0xFF141722)
            }

            val layersArr = root.getJSONArray("layers")
            val layers = mutableListOf<EditorLayer>()
            for (i in 0 until layersArr.length()) {
                val obj = layersArr.getJSONObject(i)
                val lId = obj.getString("id")
                val name = obj.optString("name", "Layer")
                val xNorm = obj.optDouble("xNorm", 0.5).toFloat()
                val yNorm = obj.optDouble("yNorm", 0.5).toFloat()
                val scale = obj.optDouble("scale", 1.0).toFloat()
                val rot = obj.optDouble("rotationDeg", 0.0).toFloat()
                val opacity = obj.optDouble("opacity", 1.0).toFloat()
                val isVisible = obj.optBoolean("isVisible", true)
                val isLocked = obj.optBoolean("isLocked", false)
                val flipH = obj.optBoolean("flipH", false)
                val flipV = obj.optBoolean("flipV", false)

                when (obj.getString("layerType")) {
                    "text" -> layers.add(
                        TextLayer(
                            id = lId, name = name, xNorm = xNorm, yNorm = yNorm, scale = scale,
                            rotationDeg = rot, opacity = opacity, isVisible = isVisible,
                            isLocked = isLocked, flipH = flipH, flipV = flipV,
                            text = obj.optString("text", "Text"),
                            fontId = obj.optString("fontId", "anton"),
                            fontSizeSp = obj.optDouble("fontSizeSp", 44.0).toFloat(),
                            colorArgb = obj.optLong("colorArgb", 0xFFFFFFFF),
                            useGradient = obj.optBoolean("useGradient", false),
                            gradientStartArgb = obj.optLong("gradientStartArgb", 0xFF00E5FF),
                            gradientEndArgb = obj.optLong("gradientEndArgb", 0xFFFF4D8D),
                            gradientAngle = obj.optDouble("gradientAngle", 45.0).toFloat(),
                            alignment = TextAlignOption.valueOf(obj.optString("alignment", "CENTER")),
                            isBold = obj.optBoolean("isBold", false),
                            isItalic = obj.optBoolean("isItalic", false),
                            isUnderline = obj.optBoolean("isUnderline", false),
                            isAllCaps = obj.optBoolean("isAllCaps", false),
                            letterSpacing = obj.optDouble("letterSpacing", 0.02).toFloat(),
                            lineSpacingMultiplier = obj.optDouble("lineSpacingMultiplier", 1.15).toFloat(),
                            strokeColorArgb = obj.optLong("strokeColorArgb", 0xFF000000),
                            strokeWidth = obj.optDouble("strokeWidth", 6.0).toFloat(),
                            shadowEnabled = obj.optBoolean("shadowEnabled", true),
                            shadowColorArgb = obj.optLong("shadowColorArgb", 0xCC000000),
                            shadowBlur = obj.optDouble("shadowBlur", 12.0).toFloat(),
                            shadowDx = obj.optDouble("shadowDx", 4.0).toFloat(),
                            shadowDy = obj.optDouble("shadowDy", 6.0).toFloat(),
                            glowEnabled = obj.optBoolean("glowEnabled", false),
                            glowColorArgb = obj.optLong("glowColorArgb", 0xFF00E5FF),
                            glowRadius = obj.optDouble("glowRadius", 18.0).toFloat(),
                            depth3d = obj.optInt("depth3d", 0),
                            depth3dColorArgb = obj.optLong("depth3dColorArgb", 0xFF1A1D2E),
                            embossEnabled = obj.optBoolean("embossEnabled", false),
                            bgEnabled = obj.optBoolean("bgEnabled", false),
                            bgColorArgb = obj.optLong("bgColorArgb", 0xCCFF4D8D),
                            bgPadding = obj.optDouble("bgPadding", 16.0).toFloat(),
                            bgCornerRadius = obj.optDouble("bgCornerRadius", 14.0).toFloat(),
                            perspectiveX = obj.optDouble("perspectiveX", 0.0).toFloat(),
                            perspectiveY = obj.optDouble("perspectiveY", 0.0).toFloat(),
                            curveAngle = obj.optDouble("curveAngle", 0.0).toFloat(),
                            skewX = obj.optDouble("skewX", 0.0).toFloat()
                        )
                    )
                    "shape" -> layers.add(
                        ShapeLayer(
                            id = lId, name = name, xNorm = xNorm, yNorm = yNorm, scale = scale,
                            rotationDeg = rot, opacity = opacity, isVisible = isVisible,
                            isLocked = isLocked, flipH = flipH, flipV = flipV,
                            shapeType = ShapeType.valueOf(obj.optString("shapeType", "ROUNDED_RECT")),
                            widthNorm = obj.optDouble("widthNorm", 0.34).toFloat(),
                            heightNorm = obj.optDouble("heightNorm", 0.24).toFloat(),
                            fillColorArgb = obj.optLong("fillColorArgb", 0xFF00E5FF),
                            useGradient = obj.optBoolean("useGradient", true),
                            gradientEndArgb = obj.optLong("gradientEndArgb", 0xFF7C4DFF),
                            strokeColorArgb = obj.optLong("strokeColorArgb", 0xFFFFFFFF),
                            strokeWidth = obj.optDouble("strokeWidth", 0.0).toFloat(),
                            cornerRadius = obj.optDouble("cornerRadius", 24.0).toFloat(),
                            shadowEnabled = obj.optBoolean("shadowEnabled", false)
                        )
                    )
                    "sticker" -> layers.add(
                        StickerLayer(
                            id = lId, name = name, xNorm = xNorm, yNorm = yNorm, scale = scale,
                            rotationDeg = rot, opacity = opacity, isVisible = isVisible,
                            isLocked = isLocked, flipH = flipH, flipV = flipV,
                            stickerType = StickerType.valueOf(obj.optString("stickerType", "BADGE_LIVE")),
                            labelText = obj.optString("labelText", "LIVE"),
                            primaryColorArgb = obj.optLong("primaryColorArgb", 0xFFFF1744),
                            accentColorArgb = obj.optLong("accentColorArgb", 0xFFFFFFFF),
                            sizeNorm = obj.optDouble("sizeNorm", 0.26).toFloat()
                        )
                    )
                    "image" -> layers.add(
                        ImageLayer(
                            id = lId, name = name, xNorm = xNorm, yNorm = yNorm, scale = scale,
                            rotationDeg = rot, opacity = opacity, isVisible = isVisible,
                            isLocked = isLocked, flipH = flipH, flipV = flipV,
                            imagePath = obj.getString("imagePath"),
                            widthNorm = obj.optDouble("widthNorm", 0.55).toFloat(),
                            heightNorm = obj.optDouble("heightNorm", 0.55).toFloat(),
                            cropShape = ImageCropShape.valueOf(obj.optString("cropShape", "NONE")),
                            brightness = obj.optDouble("brightness", 0.0).toFloat(),
                            contrast = obj.optDouble("contrast", 1.0).toFloat(),
                            saturation = obj.optDouble("saturation", 1.0).toFloat(),
                            hue = obj.optDouble("hue", 0.0).toFloat(),
                            vignette = obj.optDouble("vignette", 0.0).toFloat(),
                            tintColorArgb = obj.optLong("tintColorArgb", 0xFF00E5FF),
                            tintAlpha = obj.optDouble("tintAlpha", 0.0).toFloat(),
                            strokeColorArgb = obj.optLong("strokeColorArgb", 0xFFFFFFFF),
                            strokeWidth = obj.optDouble("strokeWidth", 0.0).toFloat(),
                            shadowEnabled = obj.optBoolean("shadowEnabled", false),
                            shadowBlur = obj.optDouble("shadowBlur", 14.0).toFloat(),
                            rimGlowEnabled = obj.optBoolean("rimGlowEnabled", false),
                            rimGlowColorArgb = obj.optLong("rimGlowColorArgb", 0xFFFFFFFF),
                            maskShapeType = obj.optString("maskShapeType", "").takeIf { it.isNotBlank() }?.let { rawShape ->
                                runCatching { ShapeType.valueOf(rawShape) }.getOrNull()
                            },
                            photoShapeMode = runCatching {
                                PhotoShapeMode.valueOf(obj.optString("photoShapeMode", PhotoShapeMode.PHOTO_IN_SHAPE.name))
                            }.getOrDefault(PhotoShapeMode.PHOTO_IN_SHAPE),
                            shapeSquareAspect = obj.optBoolean("shapeSquareAspect", true),
                            shapeCornerRadius = obj.optDouble("shapeCornerRadius", 24.0).toFloat(),
                            shapeBoldness = obj.optDouble("shapeBoldness", 0.0).toFloat(),
                            shapeThreshold = obj.optDouble("shapeThreshold", 0.52).toFloat(),
                            shapeInvert = obj.optBoolean("shapeInvert", false),
                            shapeTintEnabled = obj.optBoolean("shapeTintEnabled", false),
                            shapeFillColorArgb = obj.optLong("shapeFillColorArgb", 0xFF00E5FF)
                        )
                    )
                    "drawing" -> {
                        val strokesArr = obj.getJSONArray("strokes")
                        val strokes = mutableListOf<DrawStroke>()
                        for (s in 0 until strokesArr.length()) {
                            val sObj = strokesArr.getJSONObject(s)
                            val ptsArr = sObj.getJSONArray("points")
                            val pts = mutableListOf<DrawPoint>()
                            for (p in 0 until ptsArr.length()) {
                                val pObj = ptsArr.getJSONObject(p)
                                pts.add(DrawPoint(pObj.getDouble("x").toFloat(), pObj.getDouble("y").toFloat()))
                            }
                            strokes.add(
                                DrawStroke(
                                    points = pts,
                                    colorArgb = sObj.getLong("color"),
                                    widthNorm = sObj.getDouble("width").toFloat(),
                                    isGlow = sObj.optBoolean("glow", false)
                                )
                            )
                        }
                        layers.add(
                            DrawingLayer(
                                id = lId, name = name, xNorm = xNorm, yNorm = yNorm, scale = scale,
                                rotationDeg = rot, opacity = opacity, isVisible = isVisible,
                                isLocked = isLocked, flipH = flipH, flipV = flipV,
                                strokes = strokes
                            )
                        )
                    }
                }
            }

            CanvasProject(
                id = id,
                title = title,
                aspectRatio = ratio,
                background = background,
                layers = layers,
                updatedAt = updatedAt
            )
        } catch (_: Exception) {
            null
        }
    }
}
