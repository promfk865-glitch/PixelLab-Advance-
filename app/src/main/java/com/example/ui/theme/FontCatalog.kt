package com.example.ui.theme

import android.content.Context
import android.graphics.Typeface
import android.net.Uri
import android.provider.OpenableColumns
import androidx.annotation.FontRes
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.core.content.res.ResourcesCompat
import com.example.R
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.io.FileOutputStream

data class StudioFont(
    val id: String,
    val displayName: String,
    val category: String,
    @FontRes val resId: Int = 0,
    val customFilePath: String? = null
) {
    val isCustom: Boolean get() = customFilePath != null

    val fileFormatLabel: String
        get() = customFilePath?.substringAfterLast('.', "ttf")?.uppercase() ?: "TTF"

    val composeFontFamily: FontFamily by lazy {
        if (customFilePath != null) {
            val file = File(customFilePath)
            if (file.exists()) {
                runCatching { FontFamily(Font(file, FontWeight.Normal)) }.getOrDefault(FontFamily.Default)
            } else {
                FontFamily.Default
            }
        } else {
            FontFamily(Font(resId, FontWeight.Normal))
        }
    }
}

object FontCatalog {
    val builtInFonts: List<StudioFont> = listOf(
        StudioFont("anton", "Anton", "Impact / Thumb", R.font.anton),
        StudioFont("bebas_neue", "Bebas Neue", "Headline", R.font.bebas_neue),
        StudioFont("bangers", "Bangers", "Comic / Gaming", R.font.bangers),
        StudioFont("hind_siliguri", "Hind Siliguri", "Bangla / Clean", R.font.hind_siliguri),
        StudioFont("noto_bengali", "Noto Bengali", "Bangla / Bold", R.font.noto_sans_bengali),
        StudioFont("montserrat", "Montserrat", "Modern Bold", R.font.montserrat),
        StudioFont("oswald", "Oswald", "Condensed", R.font.oswald),
        StudioFont("poppins", "Poppins", "Geometric", R.font.poppins),
        StudioFont("space_grotesk", "Space Grotesk", "Tech Display", R.font.space_grotesk),
        StudioFont("plus_jakarta", "Jakarta Sans", "Clean UI", R.font.plus_jakarta_sans),
        StudioFont("playfair", "Playfair", "Editorial Serif", R.font.playfair_display),
        StudioFont("pacifico", "Pacifico", "Brush Script", R.font.pacifico),
        StudioFont("lobster", "Lobster", "Retro Script", R.font.lobster),
        StudioFont("jetbrains_mono", "JetBrains Mono", "Monospace", R.font.jetbrains_mono)
    )

    private val _customFonts = MutableStateFlow<List<StudioFont>>(emptyList())
    val customFonts: StateFlow<List<StudioFont>> = _customFonts.asStateFlow()

    private val _recentFontIds = MutableStateFlow<List<String>>(emptyList())
    val recentFontIds: StateFlow<List<String>> = _recentFontIds.asStateFlow()

    val fonts: List<StudioFont>
        get() = _customFonts.value + builtInFonts

    private val typefaceCache = mutableMapOf<String, Typeface>()
    private var loadedCustomDir = false

    fun ensureCustomFontsLoaded(context: Context) {
        if (loadedCustomDir) return
        loadedCustomDir = true
        refreshCustomFonts(context)
    }

    fun markFontUsed(fontId: String) {
        val current = _recentFontIds.value.filterNot { it == fontId }
        _recentFontIds.value = (listOf(fontId) + current).take(8)
    }

    fun isValidFontHeaderBytes(bytes: ByteArray): Boolean {
        if (bytes.size < 12) return false
        val b0 = bytes[0].toInt() and 0xFF
        val b1 = bytes[1].toInt() and 0xFF
        val b2 = bytes[2].toInt() and 0xFF
        val b3 = bytes[3].toInt() and 0xFF

        // TrueType SFNT: 0x00010000
        if (b0 == 0x00 && b1 == 0x01 && b2 == 0x00 && b3 == 0x00) return true
        val tag = String(byteArrayOf(bytes[0], bytes[1], bytes[2], bytes[3]), Charsets.US_ASCII)
        // OpenType CFF ('OTTO'), Apple TrueType ('true'), PostScript ('typ1'), TrueType Collection ('ttcf')
        return tag == "OTTO" || tag == "true" || tag == "typ1" || tag == "ttcf"
    }

    fun refreshCustomFonts(context: Context) {
        val dir = File(context.filesDir, "custom_fonts").apply { mkdirs() }
        val loaded = dir.listFiles()
            ?.filter { it.isFile && (it.extension.equals("ttf", true) || it.extension.equals("otf", true)) }
            ?.sortedByDescending { it.lastModified() }
            ?.map { file ->
                val cleanName = file.nameWithoutExtension
                    .removePrefix("custom_")
                    .replace('_', ' ')
                    .ifBlank { "Custom Font" }
                StudioFont(
                    id = "custom_${file.name}",
                    displayName = cleanName,
                    category = "Custom",
                    customFilePath = file.absolutePath
                )
            } ?: emptyList()
        _customFonts.value = loaded
    }

    fun importCustomFontFromUri(context: Context, uri: Uri): StudioFont? {
        return try {
            val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: return null
            if (bytes.size < 128 || !isValidFontHeaderBytes(bytes)) return null

            val rawName = queryFileName(context, uri) ?: "CustomFont_${System.currentTimeMillis()}.ttf"
            val tag = if (bytes.size >= 4) String(bytes.sliceArray(0..3), Charsets.US_ASCII) else ""
            val rawExt = rawName.substringAfterLast('.', "").lowercase()
            val safeExt = when {
                rawExt == "otf" || tag == "OTTO" -> "otf"
                else -> "ttf"
            }
            val baseName = rawName.substringBeforeLast('.')
                .replace(Regex("[^A-Za-z0-9_ -]"), "")
                .trim()
                .ifBlank { "Custom_${System.currentTimeMillis() % 10000}" }
            val dir = File(context.filesDir, "custom_fonts").apply { mkdirs() }
            val destFile = File(dir, "${baseName.replace(' ', '_')}.$safeExt")

            FileOutputStream(destFile).use { output ->
                output.write(bytes)
            }

            // Verify Android Typeface loader accepts the file
            val tf = runCatching { Typeface.createFromFile(destFile) }.getOrNull()
            if (tf == null) {
                destFile.delete()
                return null
            }

            typefaceCache.clear()
            refreshCustomFonts(context)
            val imported = _customFonts.value.firstOrNull { it.customFilePath == destFile.absolutePath }
            imported?.let { markFontUsed(it.id) }
            imported
        } catch (_: Exception) {
            null
        }
    }

    fun importCustomFontFile(context: Context, sourceFile: File): StudioFont? {
        return try {
            if (!sourceFile.exists() || sourceFile.length() < 128L) return null
            val header = sourceFile.inputStream().use { input ->
                val buf = ByteArray(12)
                val read = input.read(buf)
                if (read < 12) return null
                buf
            }
            if (!isValidFontHeaderBytes(header)) return null

            val dir = File(context.filesDir, "custom_fonts").apply { mkdirs() }
            val dest = File(dir, sourceFile.name)
            sourceFile.copyTo(dest, overwrite = true)
            typefaceCache.clear()
            refreshCustomFonts(context)
            _customFonts.value.firstOrNull { it.customFilePath == dest.absolutePath }
        } catch (_: Exception) {
            null
        }
    }

    fun renameCustomFont(context: Context, fontId: String, newName: String): StudioFont? {
        val font = _customFonts.value.firstOrNull { it.id == fontId } ?: return null
        val path = font.customFilePath ?: return null
        val srcFile = File(path)
        if (!srcFile.exists()) return null

        val sanitized = newName.replace(Regex("[^A-Za-z0-9_ -]"), "").trim()
        if (sanitized.isBlank()) return null

        val ext = srcFile.extension.ifBlank { "ttf" }
        val targetFile = File(srcFile.parentFile, "${sanitized.replace(' ', '_')}.$ext")
        if (targetFile.absolutePath == srcFile.absolutePath) return font
        if (targetFile.exists()) return null

        if (!srcFile.renameTo(targetFile)) return null
        typefaceCache.remove(fontId)
        refreshCustomFonts(context)
        return _customFonts.value.firstOrNull { it.customFilePath == targetFile.absolutePath }
    }

    fun deleteCustomFont(context: Context, fontId: String): Boolean {
        val font = _customFonts.value.firstOrNull { it.id == fontId } ?: return false
        val path = font.customFilePath ?: return false
        val file = File(path)
        val deleted = !file.exists() || file.delete()
        if (deleted) {
            typefaceCache.remove(fontId)
            _recentFontIds.value = _recentFontIds.value.filterNot { it == fontId }
            refreshCustomFonts(context)
        }
        return deleted
    }

    private fun queryFileName(context: Context, uri: Uri): String? {
        context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
            val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (idx != -1 && cursor.moveToFirst()) {
                return cursor.getString(idx)
            }
        }
        return uri.lastPathSegment
    }

    fun findById(id: String): StudioFont =
        fonts.firstOrNull { it.id == id } ?: builtInFonts.first()

    fun getTypeface(context: Context, fontId: String): Typeface {
        ensureCustomFontsLoaded(context)
        typefaceCache[fontId]?.let { return it }
        val font = findById(fontId)
        val loaded = try {
            if (font.customFilePath != null) {
                Typeface.createFromFile(File(font.customFilePath))
            } else {
                ResourcesCompat.getFont(context, font.resId) ?: Typeface.DEFAULT_BOLD
            }
        } catch (_: Exception) {
            Typeface.DEFAULT_BOLD
        }
        typefaceCache[fontId] = loaded
        return loaded
    }
}
