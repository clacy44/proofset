package io.github.clacy44.creative.studio.render

import io.github.clacy44.creative.pipeline.document.CtaLayer
import io.github.clacy44.creative.pipeline.document.GroupLayer
import io.github.clacy44.creative.pipeline.document.ShapeLayer
import io.github.clacy44.creative.pipeline.document.style.HAlign
import io.github.clacy44.creative.pipeline.document.style.ShapeKind
import io.github.clacy44.creative.pipeline.template.layout.Built
import io.github.clacy44.creative.studio.document.newDocument
import io.github.clacy44.creative.studio.document.normalize
import io.github.clacy44.creative.studio.document.store.DocKey
import io.github.clacy44.creative.studio.realApp
import java.awt.Color
import java.awt.image.BufferedImage
import java.nio.file.Path
import javax.imageio.ImageIO
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.io.TempDir

class RunHelpersTest {
    @TempDir
    lateinit var dir: Path

    @Test
    fun `the byte LRU evicts the least recently used and never keeps what cannot fit`() {
        val lru = ByteLru<ByteArray>(100) { it.size.toLong() }
        lru.put("a", ByteArray(40)); lru.put("b", ByteArray(40))
        lru.get("a")
        lru.put("c", ByteArray(40))
        assertNull(lru.get("b"), "b was the least recently used")
        assertEquals(2, lru.count())
        assertEquals(80, lru.size())
        lru.put("huge", ByteArray(101))
        assertNull(lru.get("huge"))
        lru.put("a", ByteArray(10))
        assertEquals(50, lru.size(), "replacing a value counts the new weight only")
    }

    @Test
    fun `a hugging button keeps the edge its anchor names, and normalizing twice changes nothing more`() = runBlocking {
        val app = realApp(dir)
        val campaign = app.campaigns.require("migasol-golden-mornings")
        val built = app.newDocument(campaign, DocKey("hot-cake-mix", "social-square", "en")) as Built
        val ctx = app.renderContexts.forBrand("migasol").context("en")
        val cta = built.document.layers.filterIsInstance<CtaLayer>().single()
        for (anchor in HAlign.entries) {
            val wide = cta.copy(anchor = anchor, width = cta.width + 100)
            val fixed = normalize(built.document.copy(layers = built.document.layers.map { if (it.id == cta.id) wide else it }), ctx)
                .layers.filterIsInstance<CtaLayer>().single()
            assertTrue(
                abs(fixed.width - cta.width) < 0.01,
                "$anchor: width ${fixed.width} should be the label's ${cta.width}"
            )
            val edge = when (anchor) {
                HAlign.LEFT -> fixed.x to wide.x
                HAlign.RIGHT -> fixed.x + fixed.width to wide.x + wide.width
                HAlign.CENTER -> fixed.x + fixed.width / 2 to wide.x + wide.width / 2
            }
            assertTrue(abs(edge.first - edge.second) < 0.01, "$anchor edge moved: $edge")
        }
        val once = normalize(built.document, ctx)
        assertEquals(once, normalize(once, ctx))
        val fixedSize = cta.copy(hug = false, width = 500.0)
        assertEquals(
            500.0,
            normalize(built.document.copy(layers = listOf(fixedSize)), ctx).layers.single().width,
            "a fixed button is left alone"
        )
    }

    @Test
    fun `a group's box is the union of its members, and a group without members keeps its box`() = runBlocking {
        val app = realApp(dir)
        val ctx = app.renderContexts.forBrand("migasol").context("en")
        val base = (app.newDocument(app.campaigns.require("migasol-golden-mornings"), DocKey("hot-cake-mix", "social-square", "en")) as Built).document
        fun box(id: String, x: Double, y: Double, w: Double, h: Double, group: String?) =
            ShapeLayer(id = id, name = id, x = x, y = y, width = w, height = h, shape = ShapeKind.RECT, groupId = group)
        val group = GroupLayer(id = "g", name = "g", x = 0.0, y = 0.0, width = 1.0, height = 1.0)
        val empty = GroupLayer(id = "e", name = "e", x = 7.0, y = 8.0, width = 9.0, height = 10.0)
        val doc = base.copy(
            layers = listOf(group, box("a", 10.0, 20.0, 30.0, 40.0, "g"), box("b", -5.0, 100.0, 20.0, 20.0, "g"), empty)
        )
        val fixed = normalize(doc, ctx).layers.filterIsInstance<GroupLayer>().associateBy { it.id }
        assertEquals(
            listOf(-5.0, 20.0, 45.0, 100.0),
            fixed.getValue("g").let { listOf(it.x, it.y, it.width, it.height) }
        )
        assertEquals(listOf(7.0, 8.0, 9.0, 10.0), fixed.getValue("e").let { listOf(it.x, it.y, it.width, it.height) })
    }

    @Test
    fun `a JPEG is flattened on white and a PNG keeps its transparency`() {
        val image = BufferedImage(4, 4, BufferedImage.TYPE_INT_ARGB)
        val jpeg = ImageIO.read(encodeJpeg(image).inputStream())
        assertTrue(
            Color(jpeg.getRGB(2, 2)).let { it.red > 240 && it.green > 240 && it.blue > 240 },
            "transparent became white"
        )
        val png = ImageIO.read(encodePng(image).inputStream())
        assertEquals(0, png.getRGB(2, 2) ushr 24)
        assertNotEquals(encodePng(image).size, 0)
        assertEquals(
            "c_p_f_1080x1080_es-MX.png",
            exportFileName("c", DocKey("p", "f", "es-MX"), 1080, 1080, jpeg = false)
        )
        assertEquals("c_p_f_320x50_en.jpg", exportFileName("c", DocKey("p", "f", "en"), 320, 50, jpeg = true))
    }

    @Test
    fun `an export folder is the engine's ratio folder of the hero shape nearest the size, so every size lands in 1x1, 9x16 or 16x9`() {
        assertEquals(
        "1x1",
        ratioFolder(1080, 1080)
    )
        assertEquals("1x1", ratioFolder(300, 300))
        assertEquals("9x16", ratioFolder(1080, 1920))
        assertEquals("16x9", ratioFolder(1920, 1080))
        assertEquals("1x1", ratioFolder(1080, 1350))
        assertEquals("16x9", ratioFolder(728, 90))
        assertEquals("9x16", ratioFolder(160, 600))
        assertEquals("1x1", ratioFolder(300, 250))
        assertEquals("16x9", ratioFolder(1200, 628))
        assertEquals(
            "p/1x1/c_p_f_1080x1080_en.png",
            exportRelativePath(DocKey("p", "f", "en"), 1080, 1080, "c_p_f_1080x1080_en.png")
        )
    }

    @Test
    fun `an If-None-Match header is matched as a list of strong or weak validators, or a star`() {
        assertTrue(matches("\"1-1-1\"", "\"1-1-1\""))
        assertTrue(matches("W/\"1-1-1\"", "\"1-1-1\""))
        assertTrue(matches("\"0-0-0\", \"1-1-1\"", "\"1-1-1\""))
        assertTrue(matches("*", "\"1-1-1\""))
        assertEquals(false, matches("\"2-1-1\"", "\"1-1-1\""))
        assertEquals("1", scaleText(1.0)); assertEquals("0.5", scaleText(0.5)); assertEquals("2", scaleText(2.0)); assertEquals("0.25", scaleText(0.25))
    }
}
