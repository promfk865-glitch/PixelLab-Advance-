package com.example

import com.example.data.TemplatePresets
import com.example.model.AspectRatioPreset
import com.example.model.TemplateCategory
import org.junit.Assert.assertEquals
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
    fun `all 10 category demo templates build non-empty layered projects`() {
        assertTrue(TemplatePresets.demoCatalog.size >= 10)
        val categories = TemplatePresets.demoCatalog.map { it.category }.toSet()
        assertTrue(categories.contains(TemplateCategory.NEWS))
        assertTrue(categories.contains(TemplateCategory.GAMING))
        assertTrue(categories.contains(TemplateCategory.SPORTS))
        assertTrue(categories.contains(TemplateCategory.ENTERTAINMENT))

        TemplatePresets.demoCatalog.forEach { meta ->
            val project = TemplatePresets.createStarterProject(meta.id)
            assertTrue("Demo ${meta.id} should have layers", project.layers.size >= 3)
        }
    }
}
