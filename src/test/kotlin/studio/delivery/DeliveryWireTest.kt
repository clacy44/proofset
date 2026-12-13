package io.github.clacy44.creative.studio.delivery

import io.github.clacy44.creative.pipeline.check.Status
import io.github.clacy44.creative.studio.export.model.ExportFormat
import io.github.clacy44.creative.studio.export.model.ExportItem
import io.github.clacy44.creative.studio.export.model.ExportRecord
import io.github.clacy44.creative.studio.export.model.ExportSkipped
import io.github.clacy44.creative.studio.studioJson
import java.util.Base64
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * The bodies of the delivery against the two samples of the Make demo kit (its samples folder: creative.sample.json and
 * finished.sample.json), which sit unchanged in src/test/resources/delivery. The scenario of the kit learned exactly
 * these structures, so the body the app posts must be the sample's own compact form, byte for byte.
 */
class DeliveryWireTest {
    private fun sample(name: String): String =
        (javaClass.getResourceAsStream("/delivery/$name") ?: error("no sample $name")).use { String(it.readAllBytes(), Charsets.UTF_8) }

    /** The sample as its compact form: the same members, in the same order, with no white space between tokens. */
    private fun compact(text: String): String = studioJson.parseToJsonElement(text).toString()

    private val creativeSample: JsonObject = studioJson.parseToJsonElement(sample("creative.sample.json")).jsonObject

    private val picture: ByteArray = Base64.getDecoder().decode(creativeSample.getValue("imageBase64").jsonPrimitive.content)

    private val sampleFile = "files/jasmine-green/spring-tea_jasmine-green_feed-square_1080x1080_en.jpg"

    private val sampleItem = ExportItem(
        key = "jasmine-green/feed-square/en",
        file = sampleFile,
        revision = 7,
        worst = Status.WARNING,
        approved = true,
        bytes = 7036
    )

    private val sampleRecord = ExportRecord(
        id = "exp_0123456789ab",
        campaignId = "spring-tea",
        createdAt = "2026-12-11T10:00:00Z",
        format = ExportFormat.JPEG,
        items = listOf(sampleItem),
        zip = "spring-tea-exp_0123456789ab.zip"
    )

    private val creativeFields = listOf(
        "event", "campaignId", "exportId", "key", "file", "approved", "worst", "revision", "bytes", "mime", "product", "size", "language",
        "review", "imageBase64"
    )

    private val finishedFields = listOf("event", "campaignId", "exportId", "format", "sent", "held", "skipped")

    @Test
    fun `the fixture is the sample's own picture, so the comparison below is about the body and not about another file`() {
        assertEquals(7036, picture.size)
        assertEquals(sampleItem.bytes, picture.size.toLong())
        assertEquals("exp_0123456789ab", creativeSample.getValue("exportId").jsonPrimitive.content)
    }

    @Test
    fun `the body of a creative equals the compact form of the kit's creative sample, byte for byte`() {
        val body = creativeExported(sampleRecord, sampleItem, picture).toJson()

        assertEquals(compact(sample("creative.sample.json")), body)
        assertEquals(creativeFields, studioJson.parseToJsonElement(body).jsonObject.keys.toList(), "the 15 fields, in the sample's order")
    }

    @Test
    fun `the body of the summary equals the compact form of the kit's summary sample, byte for byte`() {
        val body = exportFinished(sampleRecord, sent = 1, held = 0).toJson()

        assertEquals(compact(sample("finished.sample.json")), body)
        assertEquals("""{"event":"export.finished","campaignId":"spring-tea","exportId":"exp_0123456789ab","format":"jpeg","sent":1,"held":0,"skipped":[]}""", body)
        assertEquals(finishedFields, studioJson.parseToJsonElement(body).jsonObject.keys.toList(), "the 7 fields, in the sample's order")
    }

    @Test
    fun `the comparison fails for a body with one field renamed, one value changed or one field added`() {
        val expected = compact(sample("creative.sample.json"))
        val body = creativeExported(sampleRecord, sampleItem, picture).toJson()
        assertEquals(expected, body)

        assertNotEquals(expected, body.replace("\"worst\"", "\"worse\""))
        assertNotEquals(expected, body.replace("\"revision\":7", "\"revision\":8"))
        assertNotEquals(expected, body.replace("\"review\"", "\"extra\":\"x\",\"review\""))
        assertNotEquals(compact(sample("finished.sample.json")), exportFinished(sampleRecord, sent = 2, held = 0).toJson())
    }

    @Test
    fun `the body is built from the export's record, takes the file name after the last slash, and says png for a PNG export`() {
        val png = sampleRecord.copy(format = ExportFormat.PNG)
        val body = studioJson.parseToJsonElement(creativeExported(png, sampleItem.copy(file = "plain.png"), byteArrayOf(1, 2, 3)).toJson()).jsonObject

        assertEquals("plain.png", body.getValue("file").jsonPrimitive.content)
        assertEquals("image/png", body.getValue("mime").jsonPrimitive.content)
        assertEquals("AQID", body.getValue("imageBase64").jsonPrimitive.content)
        assertEquals("image/jpeg", studioJson.parseToJsonElement(creativeExported(sampleRecord, sampleItem, picture).toJson()).jsonObject.getValue("mime").jsonPrimitive.content)
        assertEquals(
            "spring-tea_jasmine-green_feed-square_1080x1080_en.jpg",
            studioJson.parseToJsonElement(creativeExported(sampleRecord, sampleItem, picture).toJson()).jsonObject.getValue("file").jsonPrimitive.content.substringAfterLast('/')
        )
    }

    @Test
    fun `a key that does not split in three leaves product, size and language empty, and a key that does fills them`() {
        for (key in listOf("one", "a/b", "a/b/c/d", "")) {
            val body = studioJson.parseToJsonElement(creativeExported(sampleRecord, sampleItem.copy(key = key), picture).toJson()).jsonObject

            assertEquals(key, body.getValue("key").jsonPrimitive.content)
            assertEquals(listOf("", "", ""), listOf("product", "size", "language").map { body.getValue(it).jsonPrimitive.content }, key)
        }

        val split = studioJson.parseToJsonElement(creativeExported(sampleRecord, sampleItem, picture).toJson()).jsonObject
        assertEquals(listOf("jasmine-green", "feed-square", "en"), listOf("product", "size", "language").map { split.getValue(it).jsonPrimitive.content })
    }

    @Test
    fun `each status has its own review label and its own name on the wire`() {
        val expected = mapOf(
            Status.PASS to ("pass" to "Passed"),
            Status.INFO to ("info" to "Passed, with notes"),
            Status.WARNING to ("warning" to "Passed, with warnings"),
            Status.NOT_CHECKED to ("notChecked" to "To look at"),
            Status.BLOCKING to ("blocking" to "Blocked")
        )
        assertEquals(Status.entries.toSet(), expected.keys, "every status is covered")

        for ((status, names) in expected) {
            val body = studioJson.parseToJsonElement(creativeExported(sampleRecord, sampleItem.copy(worst = status), picture).toJson()).jsonObject

            assertEquals(names.first, body.getValue("worst").jsonPrimitive.content)
            assertEquals(names.second, body.getValue("review").jsonPrimitive.content)
        }
    }

    @Test
    fun `the summary carries the record's own skipped list, with the key and the reason and nothing else`() {
        val record = sampleRecord.copy(
            format = ExportFormat.PNG,
            skipped = listOf(ExportSkipped("jasmine-green/story/en", "It was deleted before it could be exported."), ExportSkipped("a/b/c", "Not drawn."))
        )

        assertEquals(
            """{"event":"export.finished","campaignId":"spring-tea","exportId":"exp_0123456789ab","format":"png","sent":3,"held":2,"skipped":[{"key":"jasmine-green/story/en","reason":"It was deleted before it could be exported."},{"key":"a/b/c","reason":"Not drawn."}]}""",
            exportFinished(record, sent = 3, held = 2).toJson()
        )
    }

    @Test
    fun `the text form of a body names the export and never holds the picture`() {
        val text = creativeExported(sampleRecord, sampleItem, picture).toString()

        assertTrue("exp_0123456789ab" in text)
        assertTrue(creativeSample.getValue("imageBase64").jsonPrimitive.content.take(40) !in text)
    }
}
