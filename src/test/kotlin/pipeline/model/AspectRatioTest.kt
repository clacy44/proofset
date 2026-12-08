package io.github.clacy44.creative.pipeline.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.serialization.json.Json

class AspectRatioTest {
    @Test
    fun `square is 1080 by 1080 in folder 1x1`() {
        assertEquals(1080, AspectRatio.SQUARE.width)
        assertEquals(1080, AspectRatio.SQUARE.height)
        assertEquals("1x1", AspectRatio.SQUARE.folder)
    }

    @Test
    fun `portrait is 1080 by 1920 in folder 9x16`() {
        assertEquals(1080, AspectRatio.PORTRAIT.width)
        assertEquals(1920, AspectRatio.PORTRAIT.height)
        assertEquals("9x16", AspectRatio.PORTRAIT.folder)
    }

    @Test
    fun `landscape is 1920 by 1080 in folder 16x9`() {
        assertEquals(1920, AspectRatio.LANDSCAPE.width)
        assertEquals(1080, AspectRatio.LANDSCAPE.height)
        assertEquals("16x9", AspectRatio.LANDSCAPE.folder)
    }

    @Test
    fun `the JSON label for portrait decodes to portrait`() {
        assertEquals(AspectRatio.PORTRAIT, Json.decodeFromString<AspectRatio>("\"9:16\""))
    }
}
