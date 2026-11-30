package com.example.engine

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import androidx.core.content.FileProvider
import com.example.data.local.ProjectRepository
import com.example.data.local.ProjectSerializer
import com.example.model.*
import com.example.ui.theme.FontCatalog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

object PlpArchiveManager {

    suspend fun exportToPlpUri(
        context: Context,
        project: CanvasProject,
        renderer: CanvasRenderer,
        targetUri: Uri
    ): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            val outStream = context.contentResolver.openOutputStream(targetUri)
                ?: return@withContext Result.failure(IllegalStateException("Could not open target file."))
            outStream.use { stream ->
                writePlpZip(context, project, renderer, ZipOutputStream(stream))
            }
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun createSharePlpIntent(
        context: Context,
        project: CanvasProject,
        renderer: CanvasRenderer
    ): Intent = withContext(Dispatchers.IO) {
        val cacheDir = File(context.cacheDir, "exports").apply { mkdirs() }
        val safeName = project.title.replace(Regex("[^A-Za-z0-9_-]"), "_").ifBlank { "PixelCraft_Design" }
        val file = File(cacheDir, "${safeName}.plp")
        FileOutputStream(file).use { fos ->
            writePlpZip(context, project, renderer, ZipOutputStream(fos))
        }
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        Intent(Intent.ACTION_SEND).apply {
            type = "application/octet-stream"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, "${project.title}.plp")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }

    private fun writePlpZip(
        context: Context,
        project: CanvasProject,
        renderer: CanvasRenderer,
        zip: ZipOutputStream
    ) {
        zip.use { zos ->
            val assetMappings = mutableMapOf<String, String>()
            val projectsDir = File(context.filesDir, "projects").apply { mkdirs() }

            // Collect & rewrite image paths to portable zip relative paths
            val portableBg = when (val bg = project.background) {
                is CanvasBackground.Image -> {
                    val f = File(bg.imagePath)
                    if (f.exists()) {
                        val entryName = "images/${f.name}"
                        assetMappings[f.absolutePath] = entryName
                        bg.copy(imagePath = entryName)
                    } else bg
                }
                else -> bg
            }

            val customFontFiles = mutableMapOf<String, File>()
            val portableLayers = project.layers.map { layer ->
                when (layer) {
                    is ImageLayer -> {
                        val f = File(layer.imagePath)
                        if (f.exists()) {
                            val entryName = "images/${f.name}"
                            assetMappings[f.absolutePath] = entryName
                            layer.copy(imagePath = entryName)
                        } else layer
                    }
                    is TextLayer -> {
                        val font = FontCatalog.findById(layer.fontId)
                        font.customFilePath?.let { path ->
                            val ff = File(path)
                            if (ff.exists()) customFontFiles[ff.name] = ff
                        }
                        layer
                    }
                    else -> layer
                }
            }

            val portableProject = project.copy(background = portableBg, layers = portableLayers)

            // 1. Native PixelCraft project.json
            zos.putNextEntry(ZipEntry("project.json"))
            zos.write(ProjectSerializer.toJson(portableProject).toByteArray(Charsets.UTF_8))
            zos.closeEntry()

            // 2. PixelLab-compatible metadata data.json
            zos.putNextEntry(ZipEntry("data.json"))
            zos.write(buildCompatibleDataJson(portableProject).toByteArray(Charsets.UTF_8))
            zos.closeEntry()

            // 3. Preview PNG
            val previewW = 720
            val previewH = (previewW * (project.aspectRatio.ratioH / project.aspectRatio.ratioW))
                .toInt().coerceAtLeast(240)
            val previewBmp = renderer.renderProject(project, previewW, previewH, drawCheckerboardIfTransparent = false)
            zos.putNextEntry(ZipEntry("preview.png"))
            previewBmp.compress(Bitmap.CompressFormat.PNG, 95, zos)
            zos.closeEntry()
            previewBmp.recycle()

            // 4. Embedded image assets
            val writtenEntries = mutableSetOf<String>()
            assetMappings.forEach { (absPath, entryName) ->
                val f = File(absPath)
                if (f.exists() && writtenEntries.add(entryName)) {
                    zos.putNextEntry(ZipEntry(entryName))
                    FileInputStream(f).use { it.copyTo(zos) }
                    zos.closeEntry()
                }
            }

            // 5. Embedded custom fonts
            customFontFiles.forEach { (fileName, fontFile) ->
                val entryName = "fonts/$fileName"
                if (writtenEntries.add(entryName)) {
                    zos.putNextEntry(ZipEntry(entryName))
                    FileInputStream(fontFile).use { it.copyTo(zos) }
                    zos.closeEntry()
                }
            }
        }
    }

    private fun buildCompatibleDataJson(project: CanvasProject): String {
        val root = JSONObject()
        root.put("format", "pixellab_compatible")
        root.put("title", project.title)
        root.put("width", project.aspectRatio.defaultExportWidth)
        root.put("height", project.aspectRatio.defaultExportHeight)

        val texts = JSONArray()
        val images = JSONArray()
        val shapes = JSONArray()
        project.layers.forEach { layer ->
            when (layer) {
                is TextLayer -> {
                    texts.put(JSONObject().apply {
                        put("text", layer.text)
                        put("x", layer.xNorm.toDouble())
                        put("y", layer.yNorm.toDouble())
                        put("size", layer.fontSizeSp.toDouble())
                        put("color", layer.colorArgb)
                        put("font", layer.fontId)
                        put("strokeWidth", layer.strokeWidth.toDouble())
                        put("strokeColor", layer.strokeColorArgb)
                        put("rotation", layer.rotationDeg.toDouble())
                        put("scale", layer.scale.toDouble())
                    })
                }
                is ImageLayer -> {
                    images.put(JSONObject().apply {
                        put("path", layer.imagePath)
                        put("x", layer.xNorm.toDouble())
                        put("y", layer.yNorm.toDouble())
                        put("width", layer.widthNorm.toDouble())
                        put("rotation", layer.rotationDeg.toDouble())
                    })
                }
                is ShapeLayer -> {
                    shapes.put(JSONObject().apply {
                        put("type", layer.shapeType.name)
                        put("x", layer.xNorm.toDouble())
                        put("y", layer.yNorm.toDouble())
                        put("color", layer.fillColorArgb)
                    })
                }
                else -> {}
            }
        }
        root.put("texts", texts)
        root.put("images", images)
        root.put("shapes", shapes)
        return root.toString(2)
    }

    suspend fun importFromPlpUri(
        context: Context,
        uri: Uri,
        projectRepo: ProjectRepository
    ): Result<CanvasProject> = withContext(Dispatchers.IO) {
        val tempDir = File(context.cacheDir, "plp_import_${UUID.randomUUID()}").apply { mkdirs() }
        try {
            val extractedFiles = mutableMapOf<String, File>()
            val projectsDir = File(context.filesDir, "projects").apply { mkdirs() }

            context.contentResolver.openInputStream(uri)?.use { input ->
                ZipInputStream(input).use { zis ->
                    var entry = zis.nextEntry
                    while (entry != null) {
                        if (!entry.isDirectory) {
                            val cleanEntry = entry.name.replace('\\', '/').trimStart('/')
                            // Prevent zip slip
                            val safeName = cleanEntry.substringAfterLast('/')
                            if (safeName.isNotBlank() && !cleanEntry.contains("..")) {
                                val outFile = File(tempDir, cleanEntry).apply { parentFile?.mkdirs() }
                                FileOutputStream(outFile).use { fos -> zis.copyTo(fos) }
                                extractedFiles[cleanEntry] = outFile
                                extractedFiles[safeName] = outFile
                            }
                        }
                        zis.closeEntry()
                        entry = zis.nextEntry
                    }
                }
            } ?: return@withContext Result.failure(IllegalStateException("Could not open .plp file."))

            if (extractedFiles.isEmpty()) {
                return@withContext Result.failure(IllegalStateException("Selected file is not a valid .plp archive."))
            }

            // 1. Import any bundled .ttf/.otf fonts automatically
            val importedFontMap = mutableMapOf<String, String>()
            extractedFiles.values.distinct().forEach { f ->
                if (f.extension.equals("ttf", true) || f.extension.equals("otf", true)) {
                    FontCatalog.importCustomFontFile(context, f)?.let { studioFont ->
                        importedFontMap[f.name] = studioFont.id
                        importedFontMap[f.nameWithoutExtension] = studioFont.id
                    }
                }
            }

            // 2. Copy extracted image assets to persistent projects dir
            val persistentImageMap = mutableMapOf<String, String>()
            extractedFiles.forEach { (key, file) ->
                if (file.extension.lowercase() in setOf("png", "jpg", "jpeg", "webp")) {
                    val dest = File(projectsDir, "plp_${UUID.randomUUID()}_${file.name}")
                    if (!persistentImageMap.containsValue(dest.absolutePath)) {
                        file.copyTo(dest, overwrite = true)
                    }
                    persistentImageMap[key] = dest.absolutePath
                    persistentImageMap[file.name] = dest.absolutePath
                }
            }

            // 3. Try native PixelCraft project.json first
            val nativeJsonFile = extractedFiles["project.json"]
            if (nativeJsonFile != null) {
                val raw = nativeJsonFile.readText(Charsets.UTF_8)
                val parsed = ProjectSerializer.fromJson(raw)
                if (parsed != null) {
                    val resolvedBg = when (val bg = parsed.background) {
                        is CanvasBackground.Image -> {
                            val resolved = persistentImageMap[bg.imagePath]
                                ?: persistentImageMap[bg.imagePath.substringAfterLast('/')]
                            if (resolved != null) bg.copy(imagePath = resolved) else bg
                        }
                        else -> bg
                    }
                    val resolvedLayers = parsed.layers.map { layer ->
                        when (layer) {
                            is ImageLayer -> {
                                val resolved = persistentImageMap[layer.imagePath]
                                    ?: persistentImageMap[layer.imagePath.substringAfterLast('/')]
                                if (resolved != null) layer.copy(imagePath = resolved) else layer
                            }
                            else -> layer
                        }
                    }
                    return@withContext Result.success(
                        parsed.copy(
                            id = UUID.randomUUID().toString(),
                            background = resolvedBg,
                            layers = resolvedLayers
                        )
                    )
                }
            }

            // 4. Fallback: Parse generic PixelLab-style JSON (data.json / preset.json / any *.json)
            val jsonCandidate = extractedFiles["data.json"]
                ?: extractedFiles["preset.json"]
                ?: extractedFiles.values.firstOrNull { it.extension.equals("json", true) }

            if (jsonCandidate != null) {
                val parsed = parseGenericPixelLabJson(
                    jsonText = jsonCandidate.readText(Charsets.UTF_8),
                    persistentImages = persistentImageMap,
                    importedFonts = importedFontMap
                )
                if (parsed != null) {
                    return@withContext Result.success(parsed)
                }
            }

            // 5. Fallback: If archive had images (like preview.png or layered assets) without recognized JSON
            val fallbackImages = persistentImageMap.values.distinct()
            if (fallbackImages.isNotEmpty()) {
                val layers = fallbackImages.filterNot { it.endsWith("preview.png", true) }
                    .ifEmpty { fallbackImages }
                    .mapIndexed { idx, path ->
                        ImageLayer(
                            name = "PLP Asset ${idx + 1}",
                            imagePath = path,
                            widthNorm = 0.72f,
                            heightNorm = 0.72f
                        )
                    }
                return@withContext Result.success(
                    CanvasProject(
                        title = "Imported PLP",
                        aspectRatio = AspectRatioPreset.YOUTUBE_THUMB,
                        background = CanvasBackground.Solid(0xFF101322),
                        layers = layers
                    )
                )
            }

            Result.failure(IllegalStateException("No readable layers or images found inside .plp archive."))
        } catch (e: Exception) {
            Result.failure(e)
        } finally {
            tempDir.deleteRecursively()
        }
    }

    private fun parseGenericPixelLabJson(
        jsonText: String,
        persistentImages: Map<String, String>,
        importedFonts: Map<String, String>
    ): CanvasProject? {
        return try {
            val root = JSONObject(jsonText)
            val w = root.optDouble("width", 1280.0).toFloat().coerceAtLeast(100f)
            val h = root.optDouble("height", 720.0).toFloat().coerceAtLeast(100f)
            val ratio = when {
                w / h > 1.5f -> AspectRatioPreset.YOUTUBE_THUMB
                h / w > 1.3f -> AspectRatioPreset.STORY_REEL
                else -> AspectRatioPreset.SQUARE
            }
            val title = root.optString("title", root.optString("name", "Imported PLP"))

            var bg: CanvasBackground = CanvasBackground.Gradient(0xFF101322, 0xFF1E2942, 135f)
            val bgPath = root.optString("bgImage", root.optString("backgroundImage", ""))
            if (bgPath.isNotBlank()) {
                val resolved = persistentImages[bgPath] ?: persistentImages[bgPath.substringAfterLast('/')]
                if (resolved != null) bg = CanvasBackground.Image(resolved)
            } else if (root.has("bgColor")) {
                bg = CanvasBackground.Solid(root.optLong("bgColor", 0xFF101322))
            }

            val layers = mutableListOf<EditorLayer>()

            // Parse shapes array
            root.optJSONArray("shapes")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val obj = arr.getJSONObject(i)
                    val rawX = obj.optDouble("x", 0.5).toFloat()
                    val rawY = obj.optDouble("y", 0.5).toFloat()
                    val nx = if (rawX > 1.5f) (rawX / w).coerceIn(0.05f, 0.95f) else rawX.coerceIn(0.05f, 0.95f)
                    val ny = if (rawY > 1.5f) (rawY / h).coerceIn(0.05f, 0.95f) else rawY.coerceIn(0.05f, 0.95f)
                    val typeStr = obj.optString("type", "ROUNDED_RECT")
                    val shapeType = runCatching { ShapeType.valueOf(typeStr) }.getOrDefault(ShapeType.ROUNDED_RECT)
                    layers.add(
                        ShapeLayer(
                            name = "PLP Shape ${i + 1}",
                            shapeType = shapeType,
                            xNorm = nx,
                            yNorm = ny,
                            fillColorArgb = obj.optLong("color", 0xFF00E5FF)
                        )
                    )
                }
            }

            // Parse images/stickers array
            val imgArray = root.optJSONArray("images") ?: root.optJSONArray("stickers")
            imgArray?.let { arr ->
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val p = obj.optString("path", obj.optString("src", obj.optString("file", "")))
                    val resolved = persistentImages[p] ?: persistentImages[p.substringAfterLast('/')]
                    if (resolved != null) {
                        val rawX = obj.optDouble("x", 0.5).toFloat()
                        val rawY = obj.optDouble("y", 0.5).toFloat()
                        val nx = if (rawX > 1.5f) (rawX / w).coerceIn(0.05f, 0.95f) else rawX.coerceIn(0.05f, 0.95f)
                        val ny = if (rawY > 1.5f) (rawY / h).coerceIn(0.05f, 0.95f) else rawY.coerceIn(0.05f, 0.95f)
                        layers.add(
                            ImageLayer(
                                name = "PLP Image ${i + 1}",
                                imagePath = resolved,
                                xNorm = nx,
                                yNorm = ny,
                                widthNorm = obj.optDouble("width", 0.5).toFloat().coerceIn(0.15f, 0.95f),
                                rotationDeg = obj.optDouble("rotation", 0.0).toFloat()
                            )
                        )
                    }
                }
            }

            // Parse texts array
            val textArray = root.optJSONArray("texts") ?: root.optJSONArray("textLayers")
            textArray?.let { arr ->
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val txt = obj.optString("text", "Text")
                    val rawX = obj.optDouble("x", 0.5).toFloat()
                    val rawY = obj.optDouble("y", 0.5).toFloat()
                    val nx = if (rawX > 1.5f) (rawX / w).coerceIn(0.05f, 0.95f) else rawX.coerceIn(0.05f, 0.95f)
                    val ny = if (rawY > 1.5f) (rawY / h).coerceIn(0.05f, 0.95f) else rawY.coerceIn(0.05f, 0.95f)
                    val fontKey = obj.optString("font", "anton")
                    val resolvedFont = importedFonts[fontKey]
                        ?: importedFonts[fontKey.substringAfterLast('/')]
                        ?: FontCatalog.findById(fontKey).id
                    layers.add(
                        TextLayer(
                            name = txt.take(18),
                            text = txt,
                            xNorm = nx,
                            yNorm = ny,
                            fontId = resolvedFont,
                            fontSizeSp = obj.optDouble("size", 42.0).toFloat().coerceIn(16f, 110f),
                            colorArgb = obj.optLong("color", 0xFFFFFFFF),
                            strokeWidth = obj.optDouble("strokeWidth", 6.0).toFloat(),
                            strokeColorArgb = obj.optLong("strokeColor", 0xFF000000),
                            rotationDeg = obj.optDouble("rotation", 0.0).toFloat(),
                            scale = obj.optDouble("scale", 1.0).toFloat().coerceIn(0.3f, 3.5f)
                        )
                    )
                }
            }

            if (layers.isEmpty() && persistentImages.isEmpty()) return null
            CanvasProject(
                title = title,
                aspectRatio = ratio,
                background = bg,
                layers = layers
            )
        } catch (_: Exception) {
            null
        }
    }
}
