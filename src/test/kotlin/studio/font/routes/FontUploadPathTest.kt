package io.github.clacy44.creative.studio.font.routes

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class FontUploadPathTest {

    @Test
    fun `the upload paths are known by their segments, however they are written`() {
        val spellings = listOf(
            "/api/studio-fonts",
            "/api/studio-fonts/",
            "/api/studio%2Dfonts",
            "/api/%73tudio-fonts",
            "/api/./studio-fonts",
            "/api/other/../studio-fonts",
            "//api//studio-fonts",
            "/api/brands/larkwell/fonts",
            "/api/brands/larkwell/fonts/",
            "/api/brands/lark%77ell/fonts",
            "/api/brands/larkwell/%66onts"
        )

        for (path in spellings)
            assertTrue(isFontUploadPath(path), path)
    }

    @Test
    fun `no other path is an upload path`() {
        val others = listOf(
            "/api/assets",
            "/api/studio-fonts/font_aaaaaaaaaaaa",
            "/api/studio-fonts%2Fx",
            "/api/studio-fonts/%zz",
            "/api/brands/larkwell",
            "/api/brands/larkwell/fonts/font_aaaaaaaaaaaa",
            "/api/brands//fonts",
            "/api/brands/larkwell/fonts/../assets",
            "/studio-fonts"
        )

        for (path in others)
            assertFalse(isFontUploadPath(path), path)
    }
}
