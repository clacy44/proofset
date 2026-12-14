package io.github.clacy44.creative.studio.review

import io.github.clacy44.creative.studio.GOLDEN
import io.github.clacy44.creative.studio.SQUARE_ES
import io.github.clacy44.creative.studio.SQUARE_ES_PATH
import io.github.clacy44.creative.studio.build
import io.github.clacy44.creative.studio.obj
import io.github.clacy44.creative.studio.postJson
import io.github.clacy44.creative.studio.realApp
import io.github.clacy44.creative.studio.str
import io.github.clacy44.creative.studio.studioModule
import io.github.clacy44.creative.studio.testApplication
import io.ktor.client.HttpClient
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpStatusCode
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.io.TempDir

/**
 * How the number of things in a product's cut-out reaches the review of a creative: a cut-out that holds several things is a note
 * to look at on the product picture, and one that holds one thing is not. No provider is called.
 */
@Tag("slow")
class SeveralThingsReviewTest {
    @TempDir
    lateinit var dir: Path

    private suspend fun HttpClient.pieceNotes(): List<JsonObject> {
        val reviewed = postJson("$SQUARE_ES_PATH/review", "").bodyAsText().obj()
        return reviewed.getValue("outcomes").jsonArray.map { it.jsonObject }.filter { it.str("check") == "product_pieces" }
    }

    @Test
    fun `a product cut-out that holds one thing has no note, and one that holds three has a note to look at on the product picture`() =
        testApplication {
            val app = realApp(dir)
            application { studioModule(app) }
            assertEquals(HttpStatusCode.OK, client.build(GOLDEN, listOf(SQUARE_ES)).status)
            assertEquals(emptyList(), client.pieceNotes())

            val productId = assertNotNull(app.campaigns.require(GOLDEN).media.getValue("hot-cake-mix").productAssetId)
            app.assets.modify(productId) { it.copy(cutout = assertNotNull(it.cutout).copy(pieces = 3)) }

            val note = client.pieceNotes().single()
            assertEquals("notChecked", note.str("status"))
            assertEquals("The product picture holds 3 separate things: check that every one of them is the product.", note.str("message"))
            assertEquals("product", note.str("layerId"))
        }
}
