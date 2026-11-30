package com.example

import com.example.data.TemplatePresets
import com.example.engine.AddAutoMaskCommand
import com.example.engine.AddBrushMaskCommand
import com.example.engine.AddDrawingStrokeCommand
import com.example.engine.AddLayerCommand
import com.example.engine.AddManualElementBoxCommand
import com.example.engine.ApplyObjectRemovalCommand
import com.example.engine.CanvasViewportMath
import com.example.engine.ClearMasksCommand
import com.example.engine.CommandHistoryManager
import com.example.engine.DecomposeElementCommand
import com.example.engine.DecomposerHistoryState
import com.example.engine.DeleteLayerCommand
import com.example.engine.DuplicateLayerCommand
import com.example.engine.EditorCommandFactory
import com.example.engine.EditorHistoryState
import com.example.engine.MaskGrid
import com.example.engine.ModifyLayerCommand
import com.example.engine.ProjectAutoSaveTracker
import com.example.engine.RemoverHistoryState
import com.example.engine.ReorderLayerCommand
import com.example.engine.ShapeMaskMath
import com.example.engine.ViewportTransform
import com.example.model.AspectRatioPreset
import com.example.model.CanvasProject
import com.example.model.DetectedElement
import com.example.model.DetectedElementType
import com.example.model.DrawPoint
import com.example.model.DrawStroke
import com.example.model.DrawingLayer
import com.example.model.ImageCropShape
import com.example.model.ImageLayer
import com.example.model.NormalizedBrushStroke
import com.example.model.PhotoShapeMode
import com.example.model.ShapeLayer
import com.example.model.ShapeType
import com.example.model.TemplateCategory
import com.example.model.TextLayer
import com.example.model.effectiveMaskShape
import com.example.ui.theme.FontCatalog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ExampleUnitTest {
    @Test
    fun `starter templates configure expected aspect ratios and layers`() {
        val yt = TemplatePresets.createStarterProject("yt_viral")
        assertEquals(AspectRatioPreset.YOUTUBE_THUMB, yt.aspectRatio)
        assertTrue(yt.layers.isNotEmpty())

        val sq = TemplatePresets.createStarterProject("insta_quote")
        assertEquals(AspectRatioPreset.SQUARE, sq.aspectRatio)
        assertTrue(sq.layers.isNotEmpty())
    }

    @Test
    fun `all category demo templates build non-empty layered projects`() {
        assertTrue(TemplatePresets.demoCatalog.size >= 16)
        val categories = TemplatePresets.demoCatalog.map { it.category }.toSet()
        assertTrue(categories.contains(TemplateCategory.NEWS))
        assertTrue(categories.contains(TemplateCategory.GAMING))
        assertTrue(categories.contains(TemplateCategory.SPORTS))
        assertTrue(categories.contains(TemplateCategory.ENTERTAINMENT))
        assertTrue(categories.contains(TemplateCategory.LOGO))

        TemplatePresets.demoCatalog.forEach { meta ->
            val project = TemplatePresets.createStarterProject(meta.id)
            assertTrue("Demo ${meta.id} should have layers", project.layers.size >= 3)
        }
    }

    @Test
    fun `font catalog validates ttf and otf headers and provides built-in fonts`() {
        assertTrue(FontCatalog.builtInFonts.size >= 14)
        assertEquals("anton", FontCatalog.findById("anton").id)
        assertEquals("anton", FontCatalog.findById("non_existent_font").id)

        val validTtf = byteArrayOf(0x00, 0x01, 0x00, 0x00, 0, 10, 0, 0, 0, 0, 0, 0)
        val validOtf = "OTTO\u0000\u000c\u0000\u0000\u0000\u0000\u0000\u0000".toByteArray(Charsets.US_ASCII)
        val invalidPng = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 0, 0, 0, 0)

        assertTrue(FontCatalog.isValidFontHeaderBytes(validTtf))
        assertTrue(FontCatalog.isValidFontHeaderBytes(validOtf))
        assertFalse(FontCatalog.isValidFontHeaderBytes(invalidPng))
        assertFalse(FontCatalog.isValidFontHeaderBytes(byteArrayOf(1, 2, 3)))
    }

    @Test
    fun `command pattern tracks layer add modify reorder duplicate and delete with exact undo redo`() {
        val history = CommandHistoryManager<EditorHistoryState>(maxCapacity = 20)
        val text1 = TextLayer(id = "t1", name = "Headline", text = "OLD")
        val shape1 = ShapeLayer(id = "s1", name = "Badge", shapeType = ShapeType.STAR)
        var state = EditorHistoryState(
            project = CanvasProject(id = "p1", layers = listOf(text1)),
            selectedLayerId = text1.id
        )

        // 1. Add shape layer
        state = history.executeAndRecord(AddLayerCommand(shape1, label = "Add Badge"), state)
        assertEquals(listOf("t1", "s1"), state.project.layers.map { it.id })
        assertEquals("s1", state.selectedLayerId)
        assertEquals("Add Badge", history.undoLabel)

        // 2. Modify text layer
        val modifiedText = text1.copy(text = "NEW VIRAL TITLE", xNorm = 0.25f)
        state = history.executeAndRecord(
            ModifyLayerCommand(text1.id, text1, modifiedText, label = "Edit Text"),
            state
        )
        assertEquals("NEW VIRAL TITLE", (state.project.layers.first() as TextLayer).text)

        // 3. Reorder layers (move t1 from index 0 to index 1)
        state = history.executeAndRecord(
            ReorderLayerCommand(layerId = "t1", fromIndex = 0, toIndex = 1, label = "Bring to Front"),
            state
        )
        assertEquals(listOf("s1", "t1"), state.project.layers.map { it.id })

        // 4. Duplicate s1
        val dupShape = shape1.copy(id = "s1_copy", name = "Badge Copy")
        state = history.executeAndRecord(DuplicateLayerCommand("s1", dupShape), state)
        assertEquals(listOf("s1", "t1", "s1_copy"), state.project.layers.map { it.id })
        assertEquals("s1_copy", state.selectedLayerId)

        // 5. Delete middle layer t1, then undo must restore it at index 1
        state = history.executeAndRecord(DeleteLayerCommand("t1", label = "Delete Headline"), state)
        assertEquals(listOf("s1", "s1_copy"), state.project.layers.map { it.id })

        val undoDelete = history.undo(state)!!
        state = undoDelete.state
        assertEquals("Delete Headline", undoDelete.label)
        assertEquals(listOf("s1", "t1", "s1_copy"), state.project.layers.map { it.id })
        assertEquals("s1_copy", state.selectedLayerId)
        assertTrue(history.canRedo)

        // 6. Redo delete, then undo all the way back to initial state
        state = history.redo(state)!!.state
        assertEquals(listOf("s1", "s1_copy"), state.project.layers.map { it.id })

        while (history.canUndo) {
            state = history.undo(state)!!.state
        }
        assertEquals(listOf("t1"), state.project.layers.map { it.id })
        assertEquals("OLD", (state.project.layers.first() as TextLayer).text)
        assertEquals(5, history.redoCount)

        // 7. Executing a new command clears redo stack
        val stroke = DrawStroke(listOf(DrawPoint(0.1f, 0.2f), DrawPoint(0.5f, 0.6f)), 0xFF00E5FF, 0.02f)
        state = history.executeAndRecord(
            AddDrawingStrokeCommand(stroke, DrawingLayer(id = "d1", name = "Sketch")),
            state
        )
        assertFalse(history.canRedo)
        assertEquals(2, state.project.layers.size)

        // Undo drawing removes created DrawingLayer cleanly
        state = history.undo(state)!!.state
        assertEquals(listOf("t1"), state.project.layers.map { it.id })
    }

    @Test
    fun `command pattern infers layer transform diff and enforces max capacity`() {
        val history = CommandHistoryManager<EditorHistoryState>(maxCapacity = 3)
        val layer = TextLayer(id = "t1", name = "Title", xNorm = 0.5f, yNorm = 0.5f)
        val initial = EditorHistoryState(CanvasProject(id = "p1", layers = listOf(layer)), layer.id)

        val moved = initial.copy(
            project = initial.project.copy(layers = listOf(layer.copy(xNorm = 0.72f, yNorm = 0.30f)))
        )
        val diffCmd = EditorCommandFactory.fromProjectDiff(initial, moved)!!
        assertEquals("Transform Title", diffCmd.label)

        // Push 4 commands into capacity-3 manager -> oldest evicted
        var s = initial
        repeat(4) { i ->
            val before = s
            val after = s.copy(
                project = s.project.copy(layers = listOf(layer.copy(xNorm = 0.1f * (i + 1))))
            )
            history.recordAlreadyExecuted(EditorCommandFactory.fromProjectDiff(before, after)!!)
            s = after
        }
        assertEquals(3, history.undoCount)
    }

    @Test
    fun `object removal commands undo and redo brush masks clear and erasure cleanly`() {
        val history = CommandHistoryManager<RemoverHistoryState<String>>(maxCapacity = 10)
        var state = RemoverHistoryState(currentBitmap = "photo_original")

        val stroke1 = NormalizedBrushStroke(listOf(DrawPoint(0.2f, 0.2f)), 0.04f)
        val mask1 = MaskGrid(4, 4, BooleanArray(16) { it == 5 })

        state = history.executeAndRecord(AddBrushMaskCommand(stroke1), state)
        state = history.executeAndRecord(AddAutoMaskCommand(mask1, label = "AI Smart Select (Logo)"), state)
        assertEquals(1, state.manualStrokes.size)
        assertEquals(1, state.autoMasks.size)

        // Clear mask and undo clear mask
        state = history.executeAndRecord(ClearMasksCommand(), state)
        assertTrue(state.manualStrokes.isEmpty() && state.autoMasks.isEmpty())
        state = history.undo(state)!!.state
        assertEquals(1, state.manualStrokes.size)
        assertEquals(1, state.autoMasks.size)

        // Apply AI Magic Remove -> clears pending masks and updates bitmap
        state = history.executeAndRecord(
            ApplyObjectRemovalCommand(
                previousBitmap = "photo_original",
                resultBitmap = "photo_ai_cleaned",
                label = "AI Magic Remove"
            ),
            state
        )
        assertEquals("photo_ai_cleaned", state.currentBitmap)
        assertTrue(state.manualStrokes.isEmpty() && state.autoMasks.isEmpty())
        assertEquals("AI Magic Remove", history.undoLabel)

        // Undo erasure -> restores BOTH original bitmap AND pending masks
        state = history.undo(state)!!.state
        assertEquals("photo_original", state.currentBitmap)
        assertEquals(1, state.manualStrokes.size)
        assertEquals(1, state.autoMasks.size)

        // Redo erasure -> re-applies cleaned bitmap without needing re-compute
        state = history.redo(state)!!.state
        assertEquals("photo_ai_cleaned", state.currentBitmap)
        assertTrue(state.manualStrokes.isEmpty())
    }

    @Test
    fun `decomposer commands undo and redo element separation and deletion`() {
        val history = CommandHistoryManager<DecomposerHistoryState<String>>(maxCapacity = 10)
        val el1 = DetectedElement(
            id = "el_text",
            type = DetectedElementType.TEXT,
            label = "BIG NEWS",
            extractedText = "BIG NEWS",
            ymin = 100,
            xmin = 100,
            ymax = 300,
            xmax = 600
        )
        val customBox = DetectedElement(
            id = "el_box",
            type = DetectedElementType.OBJECT,
            label = "Custom Region",
            ymin = 400,
            xmin = 400,
            ymax = 650,
            xmax = 700
        )
        var state = DecomposerHistoryState(
            workingBitmap = "thumb_v0",
            elements = listOf(el1),
            selectedElementId = el1.id
        )

        // Add manual box
        state = history.executeAndRecord(AddManualElementBoxCommand(customBox), state)
        assertEquals(2, state.elements.size)
        assertEquals("el_box", state.selectedElementId)

        // Separate text element
        val sepLayer = TextLayer(id = "sep_t1", name = "BIG NEWS", text = "BIG NEWS")
        state = history.executeAndRecord(
            DecomposeElementCommand(
                previousBitmap = "thumb_v0",
                nextBitmap = "thumb_v1_clean",
                elementId = el1.id,
                markSeparated = true,
                markDeleted = false,
                addedLayer = sepLayer,
                label = "Separate BIG NEWS"
            ),
            state
        )
        assertEquals("thumb_v1_clean", state.workingBitmap)
        assertTrue(state.elements.first { it.id == el1.id }.isSeparated)
        assertEquals(1, state.separatedLayers.size)

        // Delete custom box
        state = history.executeAndRecord(
            DecomposeElementCommand(
                previousBitmap = "thumb_v1_clean",
                nextBitmap = "thumb_v2_deleted",
                elementId = customBox.id,
                markSeparated = false,
                markDeleted = true,
                addedLayer = null,
                label = "Delete Custom Region"
            ),
            state
        )
        assertTrue(state.elements.first { it.id == customBox.id }.isDeleted)
        assertNull(state.selectedElementId)

        // Undo delete & undo separate -> restores bitmap, flags, and separatedLayers
        state = history.undo(state)!!.state
        assertEquals("thumb_v1_clean", state.workingBitmap)
        assertFalse(state.elements.first { it.id == customBox.id }.isDeleted)

        state = history.undo(state)!!.state
        assertEquals("thumb_v0", state.workingBitmap)
        assertFalse(state.elements.first { it.id == el1.id }.isSeparated)
        assertTrue(state.separatedLayers.isEmpty())

        // Redo separate restores cleanly
        state = history.redo(state)!!.state
        assertEquals("thumb_v1_clean", state.workingBitmap)
        assertTrue(state.elements.first { it.id == el1.id }.isSeparated)
        assertEquals(1, state.separatedLayers.size)
    }

    @Test
    fun `canvas viewport math preserves pinch focal point and clamps pan bounds`() {
        val vw = 1000f
        val vh = 800f
        val sw = 960f
        val sh = 540f

        val initial = ViewportTransform(zoom = 1f, panX = 0f, panY = 0f)
        val focalX = 720f
        val focalY = 300f

        val beforeNorm = CanvasViewportMath.viewportToNormalizedCanvas(
            pointerX = focalX,
            pointerY = focalY,
            transform = initial,
            viewportWidth = vw,
            viewportHeight = vh,
            stageWidth = sw,
            stageHeight = sh
        )

        // Pinch zoom 2x around focal point with zero pan delta
        val zoomed = CanvasViewportMath.applyPinchAndPan(
            current = initial,
            zoomFactor = 2.0f,
            panDeltaX = 0f,
            panDeltaY = 0f,
            centroidX = focalX,
            centroidY = focalY,
            viewportWidth = vw,
            viewportHeight = vh,
            stageWidth = sw,
            stageHeight = sh
        )
        assertEquals(2.0f, zoomed.zoom, 0.001f)

        val afterNorm = CanvasViewportMath.viewportToNormalizedCanvas(
            pointerX = focalX,
            pointerY = focalY,
            transform = zoomed,
            viewportWidth = vw,
            viewportHeight = vh,
            stageWidth = sw,
            stageHeight = sh
        )
        assertEquals(beforeNorm.x, afterNorm.x, 0.001f)
        assertEquals(beforeNorm.y, afterNorm.y, 0.001f)

        // Round-trip normalized -> viewport -> normalized
        val vpBack = CanvasViewportMath.normalizedCanvasToViewport(
            normX = 0.25f,
            normY = 0.75f,
            transform = zoomed,
            viewportWidth = vw,
            viewportHeight = vh,
            stageWidth = sw,
            stageHeight = sh
        )
        val normBack = CanvasViewportMath.viewportToNormalizedCanvas(
            pointerX = vpBack.x,
            pointerY = vpBack.y,
            transform = zoomed,
            viewportWidth = vw,
            viewportHeight = vh,
            stageWidth = sw,
            stageHeight = sh
        )
        assertEquals(0.25f, normBack.x, 0.001f)
        assertEquals(0.75f, normBack.y, 0.001f)

        // Two-finger pan when zoomed in clamps at maxPan and resets to 0 when zoomed out to 1x
        val pannedExtreme = CanvasViewportMath.applyPinchAndPan(
            current = zoomed,
            zoomFactor = 1.0f,
            panDeltaX = 5000f,
            panDeltaY = -5000f,
            centroidX = vw / 2f,
            centroidY = vh / 2f,
            viewportWidth = vw,
            viewportHeight = vh,
            stageWidth = sw,
            stageHeight = sh
        )
        assertEquals(sw * 2.0f * 0.5f, pannedExtreme.panX, 0.01f)
        assertEquals(-sh * 2.0f * 0.5f, pannedExtreme.panY, 0.01f)

        val resetTo1x = CanvasViewportMath.clampPan(
            zoom = 0.8f,
            panX = 200f,
            panY = -150f,
            stageWidth = sw,
            stageHeight = sh
        )
        assertEquals(1.0f, resetTo1x.zoom, 0.001f)
        assertEquals(0f, resetTo1x.panX, 0.001f)
        assertEquals(0f, resetTo1x.panY, 0.001f)
    }

    @Test
    fun `project auto save tracker manages dirty state across edits and concurrent saves`() {
        val tracker = ProjectAutoSaveTracker()
        val initial = CanvasProject(id = "proj_1", title = "Starter")

        // Blank/template starter stays clean until edited
        tracker.onProjectInitialized(initial, alreadyPersisted = false, markDirtyImmediately = false)
        assertFalse(tracker.shouldAutoSave(initial))

        // Editing marks dirty
        val edited1 = initial.copy(title = "Edited Title")
        assertTrue(tracker.onProjectChanged(edited1))
        assertTrue(tracker.shouldAutoSave(edited1))

        // If user makes edited2 while edited1 was saving, dirty remains true after markSaved(edited1, edited2)
        val edited2 = edited1.copy(aspectRatio = AspectRatioPreset.SQUARE)
        tracker.markSaved(savedProject = edited1, latestProject = edited2)
        assertTrue(tracker.shouldAutoSave(edited2))

        // Once edited2 finishes saving with no newer edits, dirty clears
        tracker.markSaved(savedProject = edited2, latestProject = edited2)
        assertFalse(tracker.shouldAutoSave(edited2))

        // Imported/decomposed projects mark dirty immediately for auto-save
        val imported = CanvasProject(id = "proj_2", title = "Imported")
        tracker.onProjectInitialized(imported, alreadyPersisted = false, markDirtyImmediately = true)
        assertTrue(tracker.shouldAutoSave(imported))

        // Deleting active project clears dirty flag so it isn't re-persisted
        tracker.onProjectDeleted("proj_2", imported)
        assertFalse(tracker.shouldAutoSave(imported))
    }

    @Test
    fun `photo to shape math handles square center crop bolding silhouette classification and undo labels`() {
        // 1. Center crop for 1:1 shape vs original photo aspect
        val rectSquare = ShapeMaskMath.computeCenterCropRect(srcWidth = 1920, srcHeight = 1080, squareCrop = true)
        assertEquals(420, rectSquare.left)
        assertEquals(0, rectSquare.top)
        assertEquals(1500, rectSquare.right)
        assertEquals(1080, rectSquare.bottom)
        assertEquals(1080, rectSquare.width)
        assertEquals(1080, rectSquare.height)

        val rectFull = ShapeMaskMath.computeCenterCropRect(srcWidth = 1920, srcHeight = 1080, squareCrop = false)
        assertEquals(1920, rectFull.width)
        assertEquals(1080, rectFull.height)

        // 2. Rendered dimensions preserve processed 1:1 square aspect so circles/stars never stretch
        val (rw, rh) = ShapeMaskMath.computeRenderedDimensions(
            processedWidth = 1080,
            processedHeight = 1080,
            widthNorm = 0.5f,
            minCanvasDim = 1000f
        )
        assertEquals(500f, rw, 0.01f)
        assertEquals(500f, rh, 0.01f)

        // 3. Shape mask selection & bold preset toggling
        val baseImg = ImageLayer(id = "img1", name = "Uploaded Photo", imagePath = "/tmp/photo.jpg")
        assertNull(baseImg.effectiveMaskShape())
        assertFalse(ShapeMaskMath.isLayerBold(baseImg))

        val starImg = ShapeMaskMath.withSelectedMaskShape(baseImg, ShapeType.STAR)
        assertEquals(ShapeType.STAR, starImg.effectiveMaskShape())
        assertTrue(starImg.shapeSquareAspect)

        val boldStar = ShapeMaskMath.applyBoldPreset(
            starImg.copy(photoShapeMode = PhotoShapeMode.SILHOUETTE_SHAPE),
            enabled = true
        )
        assertTrue(ShapeMaskMath.isLayerBold(boldStar))
        assertTrue(boldStar.strokeWidth >= 12f)
        assertTrue(boldStar.shapeBoldness >= 5f)
        assertTrue(boldStar.shadowEnabled)

        val unbolded = ShapeMaskMath.applyBoldPreset(boldStar, enabled = false)
        assertFalse(ShapeMaskMath.isLayerBold(unbolded))

        // 4. Legacy cropShape fallback works seamlessly
        val legacyCircle = baseImg.copy(cropShape = ImageCropShape.CIRCLE)
        assertEquals(ShapeType.CIRCLE, legacyCircle.effectiveMaskShape())

        // 5. Silhouette & Bold Outline pixel classification
        assertTrue(
            ShapeMaskMath.classifyShapePixel(
                lum = 0.15f,
                alpha = 255,
                borderLum = 0.92f,
                edgeMag = 0f,
                mode = PhotoShapeMode.SILHOUETTE_SHAPE,
                threshold = 0.5f,
                invert = false,
                hasAlphaCutout = false
            )
        )
        assertFalse(
            ShapeMaskMath.classifyShapePixel(
                lum = 0.90f,
                alpha = 255,
                borderLum = 0.92f,
                edgeMag = 0f,
                mode = PhotoShapeMode.SILHOUETTE_SHAPE,
                threshold = 0.5f,
                invert = false,
                hasAlphaCutout = false
            )
        )
        assertTrue(
            ShapeMaskMath.classifyShapePixel(
                lum = 0.5f,
                alpha = 255,
                borderLum = 0.9f,
                edgeMag = 0.65f,
                mode = PhotoShapeMode.OUTLINE_STAMP,
                threshold = 0.5f,
                invert = false,
                hasAlphaCutout = false
            )
        )

        // 6. Undo/Redo label inference for photo-to-shape conversion
        assertEquals("Photo to Shape", EditorCommandFactory.inferLayerEditLabel(baseImg, starImg))
    }
}
