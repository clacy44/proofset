package io.github.clacy44.creative.studio.api

import io.github.clacy44.creative.studio.GOLDEN
import io.github.clacy44.creative.studio.SQUARE_ES_PATH
import io.github.clacy44.creative.studio.assertError
import io.github.clacy44.creative.studio.campaignJson
import io.github.clacy44.creative.studio.postJson
import io.github.clacy44.creative.studio.putJson
import io.github.clacy44.creative.studio.realApp
import io.github.clacy44.creative.studio.studioModule
import io.github.clacy44.creative.studio.testApplication
import io.github.clacy44.creative.studio.upload
import io.github.clacy44.creative.studio.pngBytes
import io.github.clacy44.creative.studio.builtSquare
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpStatusCode
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertTrue
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.io.TempDir

/**
 * F8b: a 400 for a body that does not fit says in a plain sentence what is wrong, naming the field when it is known,
 * never a class name.
 */
class BodyMessageTest {
    @TempDir
    lateinit var dir: Path

    private fun plain(message: String, vararg mentions: String) {
        assertTrue(
            !Regex("io\\.github|serial name|ignoreUnknownKeys|kotlinx|Kotlin|\\bclass\\b").containsMatchIn(message),
            "a class name or a setting in: $message"
        )
        mentions.forEach { assertTrue(message.contains(it), "$message should mention $it") }
    }

    private suspend fun io.ktor.client.statement.HttpResponse.message(): String =
        assertError(this, HttpStatusCode.BadRequest, "bad_request").getValue("message").jsonPrimitive.content

    @Test
    fun `a missing field, an unknown field, a wrong choice and a wrong shape are each said plainly with the field's name`() = testApplication {
        val app = realApp(dir)
        application { studioModule(app) }
        val noName = campaignJson("plain-one").replace("\"name\":\"Test Campaign\",", "")
        plain(client.postJson("/api/campaigns", noName).message(), "\"name\"")
        val unknown = campaignJson("plain-two").replaceFirst("{", "{\"colour\":\"red\",")
        plain(client.postJson("/api/campaigns", unknown).message(), "\"colour\"")
        val noProductId = campaignJson("plain-three").replace("\"id\":\"alpha\",", "")
        plain(client.postJson("/api/campaigns", noProductId).message(), "products[0].id")
        plain(client.postJson("/api/campaigns", "[]").message())
        plain(client.postJson("/api/campaigns", "{\"id\":").message())
        val badKind = client.upload(pngBytes(20, 20), "x.png", "{\"brandId\":\"larkwell\",\"kind\":\"bogus\"}")
        plain(badKind.message(), "bogus")
    }

    @Test
    fun `a document body with a layer of a kind that does not exist is said plainly too`() = testApplication {
        val app = realApp(dir)
        application { studioModule(app) }
        client.builtSquare()
        val message = client
            .putJson(SQUARE_ES_PATH, "{\"baseRevision\":1,\"document\":{\"layers\":[{\"type\":\"zzz\",\"id\":\"a\"}]}}")
            .message()
        plain(message)
        val noLayers = client.putJson(SQUARE_ES_PATH, "{\"baseRevision\":1}").message()
        plain(noLayers, "\"document\"")
    }
}
