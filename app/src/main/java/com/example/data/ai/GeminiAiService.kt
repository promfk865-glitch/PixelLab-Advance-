package com.example.data.ai

import android.graphics.Bitmap
import android.util.Log
import com.example.model.DetectedElement
import com.example.model.DetectedElementType
import com.google.firebase.Firebase
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.ImagePart
import com.google.firebase.ai.type.ResponseModality
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.withTimeout
import org.json.JSONObject
import java.util.UUID

private const val TAG = "GeminiAiService"

class GeminiAiService {

    private val elementSchema = Schema.obj(
        properties = mapOf(
            "elements" to Schema.array(
                items = Schema.obj(
                    properties = mapOf(
                        "type" to Schema.enumeration(
                            values = listOf("TEXT", "LOGO", "PERSON", "OBJECT", "BADGE"),
                            description = "Category of the visual element"
                        ),
                        "label" to Schema.string(
                            description = "Short descriptive name for the element"
                        ),
                        "extractedText" to Schema.string(
                            description = "Exact text if type is TEXT or BADGE, else empty string"
                        ),
                        "colorHex" to Schema.string(
                            description = "Dominant hex color such as #FFFFFF or #FF3B30"
                        ),
                        "ymin" to Schema.integer(description = "Top edge 0..1000"),
                        "xmin" to Schema.integer(description = "Left edge 0..1000"),
                        "ymax" to Schema.integer(description = "Bottom edge 0..1000"),
                        "xmax" to Schema.integer(description = "Right edge 0..1000")
                    )
                ),
                description = "All distinct foreground elements, text blocks, logos, people, badges, and icons detected in the thumbnail"
            )
        )
    )

    private val analysisModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.8-flash",
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = elementSchema
            }
        )
    }

    private val imageEditModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-nano-banana-2.1",
            generationConfig = generationConfig {
                responseModalities = listOf(ResponseModality.IMAGE)
            }
        )
    }

    suspend fun detectThumbnailElements(bitmap: Bitmap): List<DetectedElement> {
        val scaled = scaleForAi(bitmap, 1024)
        return try {
            val response = withTimeout(60_000L) {
                analysisModel.generateContent(
                    content {
                        image(scaled)
                        text(
                            "Analyze this thumbnail or graphic design image. Identify every distinct selectable foreground element: " +
                                "each separate TEXT block/headline, LOGO or brand icon, PERSON/subject cutout, BADGE/sticker/arrow, " +
                                "and prominent OBJECT. Return tight bounding boxes in 0..1000 normalized image coordinates (ymin, xmin, ymax, xmax). " +
                                "For TEXT elements, transcribe the exact visible words in extractedText and primary text color in colorHex."
                        )
                    }
                )
            }
            val raw = response.text ?: throw IllegalStateException("AI returned an empty response.")
            val json = JSONObject(raw)
            val arr = json.getJSONArray("elements")
            val result = mutableListOf<DetectedElement>()
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                val typeStr = obj.optString("type", "OBJECT")
                val type = runCatching { DetectedElementType.valueOf(typeStr) }
                    .getOrDefault(DetectedElementType.OBJECT)
                val ymin = obj.optInt("ymin", 0).coerceIn(0, 990)
                val xmin = obj.optInt("xmin", 0).coerceIn(0, 990)
                val ymax = obj.optInt("ymax", 1000).coerceIn(ymin + 10, 1000)
                val xmax = obj.optInt("xmax", 1000).coerceIn(xmin + 10, 1000)
                result.add(
                    DetectedElement(
                        id = UUID.randomUUID().toString(),
                        type = type,
                        label = obj.optString("label", type.label),
                        extractedText = obj.optString("extractedText", ""),
                        colorHex = obj.optString("colorHex", "#FFFFFF"),
                        ymin = ymin,
                        xmin = xmin,
                        ymax = ymax,
                        xmax = xmax
                    )
                )
            }
            result
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "detectThumbnailElements timed out", e)
            throw IllegalStateException("AI analysis timed out after 60 seconds. Please try again.")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "detectThumbnailElements failed", e)
            throw IllegalStateException(e.localizedMessage ?: "AI element detection failed.", e)
        } finally {
            if (scaled !== bitmap) scaled.recycle()
        }
    }

    suspend fun detectObjectAtPoint(bitmap: Bitmap, xNorm: Float, yNorm: Float): DetectedElement? {
        val scaled = scaleForAi(bitmap, 1024)
        val x1000 = (xNorm * 1000).toInt().coerceIn(0, 1000)
        val y1000 = (yNorm * 1000).toInt().coerceIn(0, 1000)
        return try {
            val response = withTimeout(60_000L) {
                analysisModel.generateContent(
                    content {
                        image(scaled)
                        text(
                            "The user tapped at normalized coordinates (x=$x1000, y=$y1000) on a 0..1000 grid. " +
                                "Identify the single object, text, logo, or person located at or closest to that tap point. " +
                                "Return a 1-element list containing its tight bounding box."
                        )
                    }
                )
            }
            val raw = response.text ?: return null
            val arr = JSONObject(raw).getJSONArray("elements")
            if (arr.length() == 0) return null
            val obj = arr.getJSONObject(0)
            val type = runCatching { DetectedElementType.valueOf(obj.optString("type", "OBJECT")) }
                .getOrDefault(DetectedElementType.OBJECT)
            val ymin = obj.optInt("ymin", 0).coerceIn(0, 990)
            val xmin = obj.optInt("xmin", 0).coerceIn(0, 990)
            val ymax = obj.optInt("ymax", 1000).coerceIn(ymin + 10, 1000)
            val xmax = obj.optInt("xmax", 1000).coerceIn(xmin + 10, 1000)
            DetectedElement(
                type = type,
                label = obj.optString("label", "Selected Object"),
                extractedText = obj.optString("extractedText", ""),
                colorHex = obj.optString("colorHex", "#FFFFFF"),
                ymin = ymin,
                xmin = xmin,
                ymax = ymax,
                xmax = xmax
            )
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "detectObjectAtPoint timed out", e)
            throw IllegalStateException("Auto-detect timed out after 60 seconds.")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "detectObjectAtPoint failed", e)
            throw IllegalStateException(e.localizedMessage ?: "AI auto-select failed.", e)
        } finally {
            if (scaled !== bitmap) scaled.recycle()
        }
    }

    /**
     * Sends the original image plus a masked preview (where areas to remove are painted bright magenta #FF00FF)
     * to Gemini Nano Banana 2.1 for clean, photorealistic object/text removal and background reconstruction.
     */
    suspend fun aiRemoveMaskedObject(
        originalBitmap: Bitmap,
        maskedOverlayBitmap: Bitmap,
        elementHint: String? = null
    ): Bitmap {
        val scaledOrig = scaleForAi(originalBitmap, 1280)
        val scaledMaskOverlay = scaleForAi(maskedOverlayBitmap, 1280)
        return try {
            val hintClause = if (!elementHint.isNullOrBlank()) {
                " The target to remove is: $elementHint."
            } else {
                ""
            }
            val response = withTimeout(60_000L) {
                imageEditModel.generateContent(
                    content {
                        image(scaledOrig)
                        image(scaledMaskOverlay)
                        text(
                            "Image 1 is the original image. Image 2 shows bright magenta (#FF00FF) brush marks indicating " +
                                "the exact region to erase.$hintClause Remove everything covered by the magenta region and " +
                                "seamlessly reconstruct the natural background texture, colors, and lighting behind it. " +
                                "Keep every other part of Image 1 completely unchanged and crisp."
                        )
                    }
                )
            }
            val imagePart = response.candidates.firstOrNull()
                ?.content?.parts?.filterIsInstance<ImagePart>()
                ?.firstOrNull()
            imagePart?.image ?: throw IllegalStateException("AI model did not return an edited image.")
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "aiRemoveMaskedObject timed out", e)
            throw IllegalStateException("AI object removal timed out after 60 seconds.")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "aiRemoveMaskedObject failed", e)
            throw IllegalStateException(e.localizedMessage ?: "AI object removal failed.", e)
        } finally {
            if (scaledOrig !== originalBitmap) scaledOrig.recycle()
            if (scaledMaskOverlay !== maskedOverlayBitmap) scaledMaskOverlay.recycle()
        }
    }

    /**
     * Isolates the primary foreground person, product, or logo on a flat chroma-green (#00FF00)
     * background using Gemini Nano Banana 2.1, then keys it to true transparent alpha PNG.
     */
    suspend fun aiIsolateSubject(originalBitmap: Bitmap): Bitmap {
        val scaled = scaleForAi(originalBitmap, 1280)
        return try {
            val response = withTimeout(60_000L) {
                imageEditModel.generateContent(
                    content {
                        image(scaled)
                        text(
                            "Isolate the main foreground person, subject, or logo from this image with crisp edges. " +
                                "Replace the entire background with a completely flat, uniform bright chroma-key green (#00FF00) " +
                                "with no shadows, gradients, or textures on the green background. Keep the foreground subject completely unchanged."
                        )
                    }
                )
            }
            val imagePart = response.candidates.firstOrNull()
                ?.content?.parts?.filterIsInstance<ImagePart>()
                ?.firstOrNull()
            val chromaBmp = imagePart?.image
                ?: throw IllegalStateException("AI model did not return a cutout image.")
            val cutout = com.example.engine.BitmapProcessor.chromaKeyGreenToTransparent(chromaBmp)
            chromaBmp.recycle()
            cutout
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "aiIsolateSubject timed out", e)
            throw IllegalStateException("AI background removal timed out after 60 seconds.")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "aiIsolateSubject failed", e)
            throw IllegalStateException(e.localizedMessage ?: "AI background removal failed.", e)
        } finally {
            if (scaled !== originalBitmap) scaled.recycle()
        }
    }

    private fun scaleForAi(src: Bitmap, maxDim: Int): Bitmap {
        val w = src.width
        val h = src.height
        if (w <= maxDim && h <= maxDim) return src
        val ratio = maxDim.toFloat() / maxOf(w, h).toFloat()
        return Bitmap.createScaledBitmap(
            src,
            (w * ratio).toInt().coerceAtLeast(1),
            (h * ratio).toInt().coerceAtLeast(1),
            true
        )
    }
}
