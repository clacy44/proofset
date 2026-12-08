package io.github.clacy44.creative.studio.api

import io.github.clacy44.creative.pipeline.generate.LayoutCallFacts
import io.github.clacy44.creative.pipeline.translate.CopyField
import io.github.clacy44.creative.pipeline.translate.FieldFailed
import io.github.clacy44.creative.pipeline.translate.FieldOutcome
import io.github.clacy44.creative.pipeline.translate.FieldWritten
import io.github.clacy44.creative.pipeline.translate.TranslationDeclined
import io.github.clacy44.creative.pipeline.translate.TranslationFailed
import io.github.clacy44.creative.pipeline.translate.TranslationRateLimited
import io.github.clacy44.creative.pipeline.translate.TranslationRequest
import io.github.clacy44.creative.pipeline.translate.TranslationResult
import io.github.clacy44.creative.pipeline.translate.TranslationTimedOut
import io.github.clacy44.creative.pipeline.translate.TranslationUnusable
import io.github.clacy44.creative.pipeline.translate.TranslationWritten
import io.github.clacy44.creative.pipeline.translate.Translator
import io.github.clacy44.creative.studio.DEFAULT_PORT
import io.github.clacy44.creative.studio.GOLDEN
import io.github.clacy44.creative.studio.StudioApp
import io.github.clacy44.creative.studio.StudioConfig
import io.github.clacy44.creative.studio.StudioTestApplication
import io.github.clacy44.creative.studio.assertError
import io.github.clacy44.creative.studio.examplesFolder
import io.github.clacy44.creative.studio.obj
import io.github.clacy44.creative.studio.postJson
import io.github.clacy44.creative.studio.run.FAKE_KEY
import io.github.clacy44.creative.studio.run.providers
import io.github.clacy44.creative.studio.str
import io.github.clacy44.creative.studio.store.seedIfNeeded
import io.github.clacy44.creative.studio.stubTokens
import io.github.clacy44.creative.studio.studioModule
import io.github.clacy44.creative.studio.testApplication
import io.github.clacy44.creative.studio.testCatalog
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpStatusCode
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.io.TempDir

/** The route that writes a campaign's words in another language, over a fake translator: no network is touched. */
@Tag("slow")
class TranslateRoutesTest {
    @TempDir
    lateinit var dir: Path

    /** A translator that answers [result] and keeps what it was asked and by which model. */
    private class FakeTranslator(
        override val model: String,
        val result: () -> TranslationResult,
        val asked: MutableList<TranslationRequest>
    ) : Translator {
        override val id = "gemini"
                override suspend fun translate(request: TranslationRequest): TranslationResult = result().also { asked += request }
    }

    private val asked = mutableListOf<TranslationRequest>()
    private val models = mutableListOf<String>()
    private var answer: () -> TranslationResult = { written() }

    private fun written(
        vararg fields: Pair<CopyField, FieldOutcome>,
        facts: LayoutCallFacts = LayoutCallFacts(inputTokens = 420, outputTokens = 80, totalTokens = 500)
    ) =
        TranslationWritten(linkedMapOf(*fields), 3200.milliseconds, facts)

    private fun app(
        settings: Map<String, String> = mapOf("GEMINI_API_KEY" to FAKE_KEY),
        withFactory: Boolean = true
    ): StudioApp = StudioApp(
        StudioConfig(dir.resolve("workspace"), DEFAULT_PORT, null, examplesFolder),
        settings,
        catalog = testCatalog,
        tokensFor = ::stubTokens,
        translatorFactory = if (withFactory) { _, model -> models += model; FakeTranslator(model, { answer() }, asked) } else null
    ).also { runBlocking { seedIfNeeded(it) } }

    private fun body(
        locale: String = "es-MX",
        headline: String = "Make mornings golden",
        cta: String = "Find a store",
        badge: String = """["New", " In stores now "]""",
        extra: String = "",
        brand: String = "migasol",
        names: String = """["MigaSol Classic Pancake Mix", "Maple-Style Syrup"]"""
    ) = """{"brandId":"$brand","targetLocale":"$locale","region":" Mexico ","audience":"Adults who like a quick breakfast","productNames":$names,
        "source":{"headline":"$headline","eyebrow":"","cta":"$cta","badge":$badge}$extra}"""

    private val aWritten = written(
        CopyField.HEADLINE to FieldWritten(listOf("Dale un toque dorado a tus mañanas")),
        CopyField.CTA to FieldFailed("It had 19 characters, and the limit is 18."),
        CopyField.BADGE to FieldWritten(listOf("Nuevo", "Ya en tiendas"))
    )

    // The answer of a written call.

    @Test
    fun `the fields, each failure with its reason, the measured time and the counts the provider sent come back, and nothing else`() = testApplication {
        val app = app()
        answer = { aWritten }
        application { studioModule(app) }
        val response = client.postJson("/api/translations", body())
        assertEquals(HttpStatusCode.OK, response.status, response.bodyAsText())
        val json = response.bodyAsText().obj()
        assertEquals(setOf("locale", "provider", "model", "elapsedMs", "fields", "usage"), json.keys)
        assertEquals("es-MX", json.str("locale"))
        assertEquals("gemini", json.str("provider"))
        assertEquals(3200L, json.getValue("elapsedMs").jsonPrimitive.content.toLong())
        val fields = json.getValue("fields").jsonObject
        assertEquals(listOf("headline", "cta", "badge"), fields.keys.toList())
        assertEquals(
            listOf("Dale un toque dorado a tus mañanas"),
            fields.getValue("headline").jsonObject.getValue("lines").jsonArray.map { it.jsonPrimitive.content }
        )
        assertEquals("It had 19 characters, and the limit is 18.", fields.getValue("cta").jsonObject.str("problem"))
        assertEquals(
            listOf("Nuevo", "Ya en tiendas"),
            fields.getValue("badge").jsonObject.getValue("lines").jsonArray.map { it.jsonPrimitive.content }
        )
        val usage = json.getValue("usage").jsonObject
        assertEquals(
            setOf("inputTokens", "outputTokens", "totalTokens"),
            usage.keys,
            "a count the provider did not send is not there"
        )
        assertEquals(420L, usage.getValue("inputTokens").jsonPrimitive.content.toLong())
    }

    @Test
    fun `a reply with no usage answers none`() = testApplication {
        val app = app()
        answer = { written(CopyField.HEADLINE to FieldWritten(listOf("Hola")), facts = LayoutCallFacts()) }
        application { studioModule(app) }
        val json = client.postJson("/api/translations", body()).bodyAsText().obj()
        assertTrue("usage" !in json.keys)
    }

    @Test
    fun `the translator is asked for the words, the market, the audience, the kit's tone, its names and the words it prohibits in the language`() = testApplication {
        val app = app(mapOf("GEMINI_API_KEY" to FAKE_KEY, "GEMINI_LAYOUT_MODEL" to "gemini-x-1"))
        val kit = app.brands.readBrand("migasol")!!
        app.brands.write(
            "migasol",
            kit.copy(
                prohibitedWords = listOf("free"),
                prohibitedWordsByLocale = mapOf("es-MX" to listOf("gratis"), "fr-FR" to listOf("gratuit"))
            ),
            app.brands.readMeta("migasol")!!.copy(voice = "Warm and plain", tone = "Never pushy")
        )
        answer = { aWritten }
        application { studioModule(app) }
        assertEquals(HttpStatusCode.OK, client.postJson("/api/translations", body()).status)
        assertEquals(listOf("gemini-x-1"), models, "the model of the layout writer's setting")
        val request = asked.single()
        assertEquals(
            mapOf(
                CopyField.HEADLINE to listOf("Make mornings golden"),
                CopyField.CTA to listOf("Find a store"),
                CopyField.BADGE to listOf("New", "In stores now")
            ),
            request.source
        )
        assertEquals(
            listOf(CopyField.HEADLINE, CopyField.CTA, CopyField.BADGE),
            request.source.keys.toList(),
            "a field with no words is not asked for"
        )
        assertEquals("en", request.sourceLocale)
        assertEquals("es-MX", request.targetLocale)
        assertEquals("Mexico", request.region)
        assertEquals("Adults who like a quick breakfast", request.audience)
        assertEquals("Warm and plain. Never pushy", request.tone)
        assertEquals(listOf(kit.name, "MigaSol Classic Pancake Mix", "Maple-Style Syrup"), request.namesToKeep)
        assertEquals(listOf("free", "gratis"), request.wordsToAvoid)
    }

    // The keyless answer and every refusal.

    @Test
    fun `with no key the answer is the providers' own note, as the layout maker words it, and nothing is asked`() = testApplication {
        val app = app(settings = emptyMap())
        application { studioModule(app) }
        val error = assertError(
            client.postJson("/api/translations", body()),
            HttpStatusCode.Conflict,
            "provider_unavailable"
        )
        assertEquals("Not available: set GEMINI_API_KEY in the .env file and restart the studio.", error.str("message"))
        assertEquals(error.str("message"), providers(app).first { it.id == "gemini" }.note)
        assertTrue(asked.isEmpty() && models.isEmpty())
    }

    @Test
    fun `a key that cannot be sent, or a model name that cannot be sent, is the same refusal as for layouts`() = testApplication {
        val spaced = app(mapOf("GEMINI_API_KEY" to "key with space"))
        application { studioModule(spaced) }
        val note = assertError(
            client.postJson("/api/translations", body()),
            HttpStatusCode.Conflict,
            "provider_unavailable"
        ).str("message")
        assertTrue("contains a character a key cannot have" in note, note)
        assertTrue(asked.isEmpty())
    }

    @Test
    fun `a studio built with no translator answers that it is not set up, and never reaches a provider`() = testApplication {
        val app = app(withFactory = false)
        application { studioModule(app) }
        assertEquals(
            "This studio was not set up to write translations.",
            assertError(client.postJson("/api/translations", body()), HttpStatusCode.Conflict, "provider_unavailable").str("message")
        )
    }

    private suspend fun StudioTestApplication.refusal(
        result: TranslationResult,
        status: HttpStatusCode,
        code: String,
        settings: Map<String, String> = mapOf("GEMINI_API_KEY" to FAKE_KEY)
    ): String {
        val app = app(settings)
        answer = { result }
        application { studioModule(app) }
        return assertError(client.postJson("/api/translations", body()), status, code).str("message")
    }

    @Test
    fun `a model that will not write says so in its own words, with what to do`() = testApplication {
        val message = refusal(TranslationDeclined("The legal line makes a medical claim.", 900.milliseconds), HttpStatusCode.UnprocessableEntity, "translation_declined")
        assertEquals("Gemini would not write these words: The legal line makes a medical claim. Change the words, or write them yourself.", message)
    }

    @Test
    fun `a refusal with no sentence still says it, and one that holds the key has the key taken out`() {
        testApplication {
            assertEquals(
                "Gemini would not write these words. Change the words, or write them yourself.",
                refusal(
                    TranslationDeclined(null, 1.seconds),
                    HttpStatusCode.UnprocessableEntity,
                    "translation_declined"
                )
            )
        }
        testApplication {
            val message = refusal(
                TranslationDeclined("My key is " + FAKE_KEY + " ok", 1.seconds),
                HttpStatusCode.UnprocessableEntity,
                "translation_declined"
            )
            assertTrue(FAKE_KEY !in message, message)
            assertTrue("[key removed]" in message, message)
        }
    }

    @Test
    fun `a 429 is its own sentence with its status`() = testApplication {
        val message = refusal(TranslationRateLimited(1.seconds), HttpStatusCode.TooManyRequests, "rate_limited")
        assertEquals("Gemini is limiting this account right now (HTTP 429). Wait a minute, then try again.", message)
    }

    @Test
    fun `a timeout names how long was waited`() = testApplication {
        val message = refusal(
            TranslationTimedOut(60.seconds, 60.seconds),
            HttpStatusCode.GatewayTimeout,
            "provider_timeout"
        )
        assertEquals("Gemini did not answer in 60 s. Nothing was written; try again.", message)
    }

    @Test
    fun `a failed call gives the provider's status line and an answer that cannot be used says why`() {
        testApplication {
            assertEquals(
                "Gemini returned HTTP 503. Nothing was written; try again.",
                refusal(
                    TranslationFailed("Gemini returned HTTP 503", 1.seconds),
                    HttpStatusCode.BadGateway,
                    "provider_failed"
                )
            )
        }
        testApplication {
            assertEquals(
                "Gemini's answer could not be used: the answer was cut off before its end. Nothing was written; try again.",
                refusal(
                    TranslationUnusable("The answer was cut off before its end.", 1.seconds),
                    HttpStatusCode.BadGateway,
                    "provider_failed"
                )
            )
        }
    }

    @Test
    fun `a field whose words hold the key is left out like a field that failed a check`() = testApplication {
        val app = app()
        answer = { written(CopyField.HEADLINE to FieldWritten(listOf("Hola " + FAKE_KEY)), CopyField.CTA to FieldWritten(listOf("Ir"))) }
        application { studioModule(app) }
        val fields = client.postJson("/api/translations", body()).bodyAsText().obj().getValue("fields").jsonObject
        assertEquals(
            "It held something that looks like a secret key.",
            fields.getValue("headline").jsonObject.str("problem")
        )
        assertTrue(FAKE_KEY !in fields.toString())
        assertEquals(
            listOf("Ir"),
            fields.getValue("cta").jsonObject.getValue("lines").jsonArray.map { it.jsonPrimitive.content }
        )
    }

    // What is refused before anything is asked.

    private suspend fun StudioTestApplication.refused(
        request: String,
        status: HttpStatusCode = HttpStatusCode.BadRequest,
        code: String = "bad_request"
    ): JsonObject {
        val app = app()
        application { studioModule(app) }
        return assertError(client.postJson("/api/translations", request), status, code).also { assertTrue(asked.isEmpty(), "nothing was asked") }
    }

    @Test
    fun `a request that is not one is refused before anything is asked`() {
        testApplication { assertEquals("English is the base language of a campaign, so there is nothing to write it from.", refused(body(locale = "en-GB")).str("message")) }
        testApplication { assertEquals("There are no words in English to write from. Write the headline first.", refused(body(headline = " ", cta = "", badge = "[]")).str("message")) }
        testApplication { refused(body(locale = "es MX")) }
        testApplication { refused(body(brand = "No Such")) }
        testApplication { refused(body(brand = "nobody"), HttpStatusCode.NotFound, "not_found") }
        testApplication { refused(body(extra = ""","wordsToAvoid":[]""")) }
        testApplication { refused("""{"brandId":"migasol"}""") }
    }

    @Test
    fun `words that are too long, or that hold a key, are refused and never sent`() {
        testApplication { assertEquals("Each text may have at most 500 characters; the longest has 501.", refused(body(headline = "x".repeat(501))).str("message")) }
        testApplication { assertEquals("A badge may have at most 3 lines; this one has 4.", refused(body(badge = """["a", "b", "c", "d"]""")).str("message")) }
        testApplication {
            val names = "[" + (1..21).joinToString(",") { "\"n$it\"" } + "]"
            assertEquals(
                "A translation request may name at most 20 products; this one names 21.",
                refused(body(names = names)).str("message")
            )
        }
        testApplication {
            val message = refused(body(headline = "Mornings $FAKE_KEY")).str("message")
            assertEquals(
                "The words hold something that looks like a secret key, so nothing was sent to the provider.",
                message
            )
            assertTrue(FAKE_KEY !in message)
        }
    }
}
