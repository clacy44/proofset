package io.github.clacy44.creative.pipeline.document

import io.github.clacy44.creative.pipeline.document.style.BadgeShape
import io.github.clacy44.creative.pipeline.document.style.ColorRef
import io.github.clacy44.creative.pipeline.document.style.Crop
import io.github.clacy44.creative.pipeline.document.style.Fill
import io.github.clacy44.creative.pipeline.document.style.FontRef
import io.github.clacy44.creative.pipeline.document.style.GradientStop
import io.github.clacy44.creative.pipeline.document.style.Mask
import io.github.clacy44.creative.pipeline.document.style.Shadow
import io.github.clacy44.creative.pipeline.document.style.ShapeKind
import io.github.clacy44.creative.pipeline.document.style.TextFit
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

private val sample: String = DocumentJsonTest::class.java.getResource("/documents/b5-migasol-social-square-es-mx.json")!!.readText()

private fun text(
    id: String = "t",
    w: Double = 100.0,
    h: Double = 40.0,
    text: String = "Hello",
    color: ColorRef = "#112233"
) =
    Layer.Text(
        id = id,
        name = id,
        x = 0.0,
        y = 0.0,
        width = w,
        height = h,
        text = text,
        font = FontRef("Inter"),
        fontSize = 20.0,
        color = color
    )

private fun shape(
    id: String = "s",
    kind: ShapeKind = ShapeKind.RECT,
    fill: Fill? = Fill.Solid("brand:primary"),
    points: List<Point> = emptyList()
) = Layer.Shape(id = id, name = id, x = 0.0, y = 0.0, width = 50.0, height = 50.0, shape = kind, points = points, fill = fill)

private fun doc(vararg layers: Layer, artboard: Artboard = Artboard(1080, 1080, null, Insets(10.0, 10.0, 10.0, 10.0))) =
    CreativeDocument(artboard = artboard, layers = layers.toList())

class DocumentJsonTest {
    private fun problems(d: CreativeDocument) = validateDocument(d)

    private fun assertRejected(d: CreativeDocument, fragment: String) {
        val found = problems(d)
        assertTrue(found.any { fragment in it }, "expected a problem containing \"$fragment\", got $found")
    }

    @Test
    fun `the B5 document decodes, re-encodes and decodes equal`() {
        val first = decodeDocument(sample)
        val second = decodeDocument(encodeDocument(first))
        assertEquals(first, second)
        assertEquals(11, first.layers.size)
        assertEquals(setOf("crop"), first.layers.first { it.id == "hero" }.overrides)
    }

    @Test
    fun `the B5 document is valid`() = assertEquals(emptyList(), problems(decodeDocument(sample)))

    @Test
    fun `every layer type keeps its type name and the encoded document carries every field`() {
        val tree = documentJson.parseToJsonElement(encodeDocument(decodeDocument(sample))).jsonObject
        val types = tree["layers"]!!.jsonArray.map { it.jsonObject["type"]!!.jsonPrimitive.content }
        assertEquals(listOf("shape", "shape", "shape", "image", "logo", "text", "text", "text", "cta", "text", "badge"), types)
        val hero = tree["layers"]!!.jsonArray.first { it.jsonObject["id"]!!.jsonPrimitive.content == "hero" }.jsonObject
        assertEquals("1.0", hero["opacity"]!!.jsonPrimitive.content)
        assertEquals("cover", hero["fit"]!!.jsonPrimitive.content)
        assertEquals("hero", hero["link"]!!.jsonPrimitive.content)
    }

    @Test
    fun `a null field is omitted and an absent field takes its default`() {
        val encoded = encodeDocument(doc(text()))
        val layer = documentJson.parseToJsonElement(encoded).jsonObject["layers"]!!.jsonArray[0].jsonObject
        assertFalse("slot" in layer)
        assertFalse("origin" in documentJson.parseToJsonElement(encoded).jsonObject)
        assertEquals(1.15, layer["lineHeight"]!!.jsonPrimitive.content.toDouble())
    }

    @Test
    fun `the origin keeps what was left out and what was squeezed, and a stored origin without squeezed reads as none`() {
        val origin = Origin(
            "arch", "skyscraper", "p", "es-MX", listOf(DroppedSlot("eyebrow", "not enough room")),
            squeezed = listOf(SqueezedSlot("cta", 9.7, 10.2), SqueezedSlot("headline", 13.0, 14.0))
        )
        val squeezedDoc = doc(text()).copy(origin = origin)
        assertEquals(squeezedDoc, decodeDocument(encodeDocument(squeezedDoc)))
        val root = documentJson.parseToJsonElement(encodeDocument(squeezedDoc)).jsonObject
        val written = root.getValue("origin").jsonObject
        assertEquals(
            listOf("slot", "size", "minimum"),
            written.getValue("squeezed").jsonArray[0].jsonObject.keys.toList()
        )
        assertEquals(
            listOf("eyebrow"),
            written.getValue("dropped").jsonArray.map { it.jsonObject.getValue("slot").jsonPrimitive.content }
        )
        // A document stored before the field existed has no "squeezed" in its origin and reads as one with none.
        val stored = JsonObject(root + ("origin" to JsonObject(written - "squeezed")))
        assertEquals(emptyList(), decodeDocument(stored.toString()).origin!!.squeezed)
        assertEquals(origin.copy(squeezed = emptyList()), decodeDocument(stored.toString()).origin)
    }

    @Test
    fun `a dropped slot keeps its kind, and one stored before kinds existed reads without one`() {
        val origin = Origin(
            "arch",
            "skyscraper",
            "p",
            "es-MX",
            listOf(
                DroppedSlot("eyebrow", "not enough room", DropKind.NO_ROOM),
                DroppedSlot("legal", "no hero image yet")
            )
        )
        val withKinds = doc(text()).copy(origin = origin)
        assertEquals(withKinds, decodeDocument(encodeDocument(withKinds)))
        val root = documentJson.parseToJsonElement(encodeDocument(withKinds)).jsonObject
        val dropped = root.getValue("origin").jsonObject.getValue("dropped").jsonArray.map { it.jsonObject }
        assertEquals("noRoom", dropped[0].getValue("kind").jsonPrimitive.content)
        assertFalse("kind" in dropped[1], "a null kind is not written")
        // A document stored before the field existed has no kind in its dropped slots and decodes with none.
        val stored = JsonObject(root + ("origin" to JsonObject(root.getValue("origin").jsonObject + ("dropped" to JsonArray(dropped.map { JsonObject(it - "kind") })))))
        assertEquals(listOf(null, null), decodeDocument(stored.toString()).origin!!.dropped.map { it.kind })
    }

    @Test
    fun `the origin keeps the legal-line mark, and a stored origin without it reads as not required`() {
        val origin = Origin("arch", "skyscraper", "p", "es-MX", legalRequired = true)
        val marked = doc(text()).copy(origin = origin)
        assertEquals(marked, decodeDocument(encodeDocument(marked)))
        val root = documentJson.parseToJsonElement(encodeDocument(marked)).jsonObject
        val written = root.getValue("origin").jsonObject
        assertEquals(true, written.getValue("legalRequired").jsonPrimitive.boolean)
        val stored = JsonObject(root + ("origin" to JsonObject(written - "legalRequired")))
        assertEquals(false, decodeDocument(stored.toString()).origin!!.legalRequired)
    }

    @Test
    fun `the origin's polish sentence is never written when null, and one that is set survives a round trip`() {
        val origin = Origin("arch", "skyscraper", "p", "es-MX")
        val told = doc(text()).copy(origin = origin.copy(polishNote = "The legal line is set lower, so that it stands further under the button."))
        val plain = documentJson.parseToJsonElement(encodeDocument(doc(text()).copy(origin = origin))).jsonObject.getValue("origin").jsonObject
        val written = encodeDocument(told)

        assertFalse("polishNote" in plain)
        assertTrue("polishNote" in documentJson.parseToJsonElement(written).jsonObject.getValue("origin").jsonObject)
        assertEquals(told, decodeDocument(written))
    }

    @Test
    fun `a rebuild takes the squeezed list from the fresh document, as it takes dropped`() {
        val fresh = doc(text()).copy(
            origin = Origin("arch", "skyscraper", "p", "es-MX", squeezed = listOf(SqueezedSlot("cta", 9.7, 10.2)))
        )
        val current = doc(text()).copy(origin = Origin("arch", "skyscraper", "p", "es-MX"))
        assertEquals(fresh.origin, mergeRebuild(fresh, current).origin)
        assertEquals(emptyList(), mergeRebuild(current, fresh).origin!!.squeezed)
    }

    @Test
    fun `an image layer without a shadow is written with no shadow field, and one with a shadow keeps it through a round trip`() {
        fun picture(shadow: Shadow? = null) = Layer.Image(
            id = "product",
            name = "Product",
            x = 0.0,
            y = 0.0,
            width = 10.0,
            height = 10.0,
            asset = "a",
            shadow = shadow
        )
        fun written(layer: Layer.Image) = documentJson
            .parseToJsonElement(encodeDocument(doc(layer)))
            .jsonObject["layers"]!!
            .jsonArray[0]
            .jsonObject

        assertFalse("shadow" in written(picture()), "a null shadow is not written")
        val sampleLayers = documentJson
            .parseToJsonElement(encodeDocument(decodeDocument(sample)))
            .jsonObject["layers"]!!
            .jsonArray
            .map { it.jsonObject }
        assertTrue(
            sampleLayers.filter { it["type"]!!.jsonPrimitive.content == "image" }.none { "shadow" in it },
            "a stored document keeps its image layers as they were"
        )

        val shadow = Shadow("#000000", 0.0, 13.0, 32.0, 0.28)
        val layer = picture(shadow)
        assertEquals(setOf("color", "dx", "dy", "blur", "opacity"), written(layer).getValue("shadow").jsonObject.keys)
        assertEquals(layer, decodeDocument(encodeDocument(doc(layer))).layers.single())
        assertEquals(emptyList(), problems(doc(layer)))
    }

    @Test
    fun `an image layer's shadow is checked as a text layer's is`() {
        fun picture(shadow: Shadow) = Layer.Image(
            id = "product",
            name = "Product",
            x = 0.0,
            y = 0.0,
            width = 10.0,
            height = 10.0,
            asset = "a",
            shadow = shadow
        )
        assertRejected(doc(picture(Shadow("#000000", 0.0, 4.0, -1.0))), "shadow blur")
        assertRejected(doc(picture(Shadow("#000000", 0.0, 4.0, 8.0, 1.5))), "shadow opacity")
        assertRejected(doc(picture(Shadow("ink", 0.0, 4.0, 8.0))), "shadow")
    }

    @Test
    fun `the arch shape and mask are written as arch`() {
        val arch = decodeDocument(encodeDocument(doc(shape(kind = ShapeKind.ARCH), Layer.Image(
            id = "hero",
            name = "Hero",
            x = 0.0,
            y = 0.0,
            width = 10.0,
            height = 10.0,
            asset = "a",
            mask = Mask(ShapeKind.ARCH)
        ))))
        assertEquals(ShapeKind.ARCH, (arch.layers[0] as Layer.Shape).shape)
        assertEquals(ShapeKind.ARCH, (arch.layers[1] as Layer.Image).mask!!.shape)
        assertTrue("\"arch\"" in encodeDocument(arch))
    }

    @Test
    fun `a typo in a field name is an error`() {
        val bad = sample.replace("\"fontSize\": 81.0", "\"fontsize\": 81.0")
        assertFailsWith<SerializationException> { decodeDocument(bad) }
    }

    @Test
    fun `an unknown layer type is an error`() {
        assertFailsWith<SerializationException> { decodeDocument(sample.replace("\"type\": \"badge\"", "\"type\": \"sticker\"")) }
    }

    @Test
    fun `a newer schema is refused`() {
        val ex = assertFailsWith<SerializationException> { decodeDocument(sample.replaceFirst("\"schema\": 1", "\"schema\": 2")) }
        assertTrue("schema 2" in ex.message!!)
    }

    @Test
    fun `a document with a group round trips`() {
        val g = Layer.Group(id = "g", name = "Group", x = 0.0, y = 0.0, width = 100.0, height = 40.0)
        val member = text("m").copy(groupId = "g")
        val d = doc(g, member)
        assertEquals(d, decodeDocument(encodeDocument(d)))
        assertEquals(emptyList(), problems(d))
    }

    // ---- validation: one fixture per rule ----

    @Test
    fun `artboard size outside 16 to 4096 is rejected`() {
        assertRejected(doc(text(), artboard = Artboard(15, 1080, null, Insets(0.0, 0.0, 0.0, 0.0))), "artboard width")
        assertRejected(
            doc(text(), artboard = Artboard(1080, 4097, null, Insets(0.0, 0.0, 0.0, 0.0))),
            "artboard height"
        )
    }

    @Test
    fun `a negative safe area is rejected`() =
        assertRejected(doc(text(), artboard = Artboard(100, 100, null, Insets(-1.0, 0.0, 0.0, 0.0))), "safeArea")

    @Test
    fun `duplicate and malformed layer ids are rejected`() {
        assertRejected(doc(text("a"), text("a")), "used by more than one layer")
        assertRejected(doc(text("has space")), "must be 1 to 64 letters")
        assertRejected(doc(text("x".repeat(65))), "must be 1 to 64 letters")
        assertRejected(doc(text("")), "must be 1 to 64 letters")
    }

    @Test
    fun `a groupId that names no group is rejected`() {
        assertRejected(doc(text("a").copy(groupId = "nope")), "not a group in this document")
        assertRejected(doc(text("a"), text("b").copy(groupId = "a")), "not a group in this document")
    }

    @Test
    fun `group members must follow the group without a gap`() {
        val g = Layer.Group(id = "g", name = "G", x = 0.0, y = 0.0, width = 10.0, height = 10.0)
        assertRejected(doc(text("m").copy(groupId = "g"), g), "not next to the other members")
        assertRejected(
            doc(g, text("m1").copy(groupId = "g"), text("other"), text("m2").copy(groupId = "g")),
            "not next to the other members"
        )
        assertEquals(
            emptyList(),
            problems(doc(g, text("m1").copy(groupId = "g"), text("m2").copy(groupId = "g"), text("other")))
        )
    }

    @Test
    fun `groups do not nest`() {
        val outer = Layer.Group(id = "o", name = "O", x = 0.0, y = 0.0, width = 10.0, height = 10.0)
        assertRejected(doc(outer, outer.copy(id = "i", groupId = "o")), "must not be inside another group")
    }

    @Test
    fun `non-positive sizes are rejected`() {
        assertRejected(doc(text(w = 0.0)), "width must be more than 0")
        assertRejected(doc(text(h = -2.0)), "height must be more than 0")
        assertRejected(doc(text(w = Double.NaN)), "width must be more than 0")
    }

    @Test
    fun `opacity and rotation ranges are enforced`() {
        assertRejected(doc(text().copy(opacity = 1.5)), "opacity must be")
        assertRejected(doc(text().copy(opacity = -0.1)), "opacity must be")
        assertRejected(doc(text().copy(rotation = -180.0)), "rotation must be above -180")
        assertRejected(doc(text().copy(rotation = 181.0)), "rotation must be above -180")
        assertEquals(emptyList(), problems(doc(text().copy(rotation = 180.0))))
    }

    @Test
    fun `color strings must be hex or a known brand token`() {
        assertRejected(doc(text(color = "red")), "color \"red\"")
        assertRejected(doc(text(color = "#12345")), "color")
        assertRejected(doc(text(color = "brand:purple")), "color")
        assertRejected(
            doc(text(), artboard = Artboard(100, 100, "#GGGGGG", Insets(0.0, 0.0, 0.0, 0.0))),
            "artboard background"
        )
        assertEquals(emptyList(), problems(doc(text(color = "#112233AA"), text("b", color = "brand:onAccent"))))
    }

    @Test
    fun `text and badge lengths are enforced`() {
        assertRejected(doc(text(text = "")), "text must be 1 to 500")
        assertRejected(doc(text(text = "x".repeat(501))), "text must be 1 to 500")
        val badge = Layer.Badge(
            id = "b",
            name = "b",
            x = 0.0,
            y = 0.0,
            width = 10.0,
            height = 10.0,
            shape = BadgeShape.CIRCLE,
            lines = listOf("ok"),
            font = FontRef("Inter"),
            fontSize = 10.0,
            textColor = "#000000",
            fill = Fill.Solid("#FFFFFF")
        )
        assertRejected(doc(badge.copy(lines = emptyList())), "1 to 3 lines")
        assertRejected(doc(badge.copy(lines = listOf("a", "b", "c", "d"))), "1 to 3 lines")
        assertRejected(doc(badge.copy(lines = listOf("x".repeat(25)))), "badge line 1 must be 1 to 24")
        val cta = Layer.Cta(
            id = "c",
            name = "c",
            x = 0.0,
            y = 0.0,
            width = 10.0,
            height = 10.0,
            text = "Go",
            font = FontRef("Inter"),
            fontSize = 10.0,
            textColor = "#000000",
            paddingX = 1.0,
            paddingY = 1.0
        )
        assertRejected(doc(cta.copy(text = "x".repeat(41))), "text must be 1 to 40")
        assertRejected(doc(cta.copy(text = "two\nlines")), "one line")
    }

    @Test
    fun `polygon point counts and range are enforced`() {
        val three = listOf(Point(0.0, 0.0), Point(1.0, 0.0), Point(0.5, 1.0))
        assertEquals(emptyList(), problems(doc(shape(kind = ShapeKind.POLYGON, points = three))))
        assertRejected(doc(shape(kind = ShapeKind.POLYGON, points = three.take(2))), "needs 3 to $MAX_POLYGON_POINTS points")
        assertRejected(
            doc(shape(kind = ShapeKind.POLYGON, points = List(MAX_POLYGON_POINTS + 1) { Point(0.5, 0.5) })),
            "needs 3 to $MAX_POLYGON_POINTS points"
        )
        assertEquals(256, MAX_POLYGON_POINTS)
        assertEquals(emptyList(), problems(doc(shape(kind = ShapeKind.POLYGON, points = List(256) { Point(0.5, 0.5) }))), "256 points")
        assertRejected(doc(shape(kind = ShapeKind.POLYGON, points = List(257) { Point(0.5, 0.5) })), "needs 3 to 256 points")
        assertRejected(doc(shape(kind = ShapeKind.POLYGON, points = three + Point(2.0, 0.0))), "must be 0 to 1")
    }

    @Test
    fun `crop, fit and letter spacing ranges are enforced`() {
        val image = Layer.Image(id = "i", name = "i", x = 0.0, y = 0.0, width = 10.0, height = 10.0, asset = "a")
        assertRejected(doc(image.copy(crop = Crop(zoom = 0.5))), "crop zoom")
        assertRejected(doc(image.copy(crop = Crop(zoom = 9.0))), "crop zoom")
        assertRejected(doc(image.copy(crop = Crop(focusX = 1.2))), "crop focusX")
        assertRejected(doc(text().copy(fit = TextFit(20.0, 10.0, 2))), "fit.maxSize")
        assertRejected(doc(text().copy(fit = TextFit(10.0, 20.0, 0))), "fit.maxLines")
        assertRejected(doc(text().copy(letterSpacing = 0.6)), "letterSpacing")
    }

    @Test
    fun `a gradient needs two to eight ascending stops`() {
        val stop = { o: Double -> GradientStop(o, "#000000") }
        assertRejected(doc(shape(fill = Fill.Linear(90.0, listOf(stop(0.0))))), "2 to 8 stops")
        assertRejected(doc(shape(fill = Fill.Linear(90.0, List(9) { stop(it / 10.0) }))), "2 to 8 stops")
        assertRejected(doc(shape(fill = Fill.Linear(90.0, listOf(stop(0.8), stop(0.2))))), "must ascend")
        assertRejected(doc(shape(fill = Fill.Linear(90.0, listOf(stop(0.0), stop(1.5))))), "offset")
        assertEquals(emptyList(), problems(doc(shape(fill = Fill.Linear(90.0, listOf(stop(0.0), stop(1.0)))))))
    }

    @Test
    fun `every problem is listed, not only the first`() {
        assertTrue(problems(doc(text("a", w = 0.0, color = "bad"), text("a"))).size >= 3)
    }
}
