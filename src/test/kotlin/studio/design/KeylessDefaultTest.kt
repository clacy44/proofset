package io.github.clacy44.creative.studio.design

import io.github.clacy44.creative.studio.GOLDEN
import io.github.clacy44.creative.studio.assertError
import io.github.clacy44.creative.studio.design.layout.events
import io.github.clacy44.creative.studio.postJson
import io.github.clacy44.creative.studio.production.awaitJob
import io.github.clacy44.creative.studio.str
import io.github.clacy44.creative.studio.studioModule
import io.github.clacy44.creative.studio.testApplication
import io.ktor.http.HttpStatusCode
import java.nio.file.Path
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.io.TempDir

/** What a keyless studio says and does for the design of a campaign, in the words a person is shown. */
private data class Keyless(
    val refusal: String,
    val outcome: String,
    val reason: String,
    val message: String,
    val templateId: String,
    val designEvents: List<Pair<String, String>>,
    val calls: Int,
    val writers: Int,
    val askedEvents: Int
)

/**
 * A studio with no key ends a job the same way on the default path as on the plain one: it asks for no layout and says
 * why, and a production uses the campaign's standard design and tells the person so, with no call, no cast and no refusal.
 */
@Tag("slow")
class KeylessDefaultTest {
    @TempDir
    lateinit var dir: Path

    private fun keyless(pinned: Boolean): Keyless {
        val scripted = conceptAnswers()
        val built = AtomicInteger()
        lateinit var seen: Keyless
        testApplication {
            val app = designApp(dir, scripted, key = null, folder = "workspace-${pinned}", built = built, pinned = pinned)
            application { studioModule(app) }
            app.asAi(GOLDEN)
            val refused = assertError(client.postJson("/api/campaigns/${GOLDEN}/layouts/generate", "{}"), HttpStatusCode.Conflict, "provider_unavailable")
            val job = app.awaitJob(client.startedProduction(GOLDEN))
            val block = job.designBlock()
            seen = Keyless(
                refusal = refused.str("message"),
                outcome = block.str("outcome"),
                reason = block.str("reason"),
                message = block.str("message"),
                templateId = block.str("templateId"),
                designEvents = job.designEvents().map { it.type to it.message },
                calls = scripted.calls.get(),
                writers = built.get(),
                askedEvents = job.events.count { it.type in setOf("layoutRefused", "layoutsCast", "providerCall", "candidateStarted", "layoutSaved") }
            )
        }

        return seen
    }

    @Test
    fun `a studio with no key ends a design job on the default path exactly as on the plain path`() {
        val onPlain = keyless(pinned = true)
        val onDefault = keyless(pinned = false)

        assertEquals(onPlain, onDefault)
        assertTrue(onDefault.refusal.startsWith("Not available"), onDefault.refusal)
        assertEquals("fallback", onDefault.outcome)
        assertEquals("unavailable", onDefault.reason)
        assertEquals(0, onDefault.calls)
        assertEquals(0, onDefault.writers)
        assertEquals(0, onDefault.askedEvents)
    }
}
