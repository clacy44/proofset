package io.github.clacy44.creative.studio.document

import io.github.clacy44.creative.pipeline.storage.impl.MemoryObjectStore
import io.github.clacy44.creative.studio.GOLDEN
import io.github.clacy44.creative.studio.SQUARE_ES
import io.github.clacy44.creative.studio.build
import io.github.clacy44.creative.studio.document.store.DocKey
import io.github.clacy44.creative.studio.studioModule
import io.github.clacy44.creative.studio.testApplication
import io.github.clacy44.creative.studio.workspace.HoldingStore
import io.github.clacy44.creative.studio.workspace.mirroredApp
import java.nio.file.Path
import java.util.concurrent.TimeUnit
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.junit.jupiter.api.io.TempDir

private const val LEADERBOARD = "hot-cake-mix/leaderboard/es-MX"

class BuildKeysCancelTest {
    @TempDir
    lateinit var dir: Path

    @Test
    fun `a rebuild whose caller is cancelled after the first key still rebuilds every key`() = testApplication {
        val store = HoldingStore(MemoryObjectStore()) { "/documents/" in it && !it.endsWith("failures.json") }
        val app = mirroredApp(dir, store)
        application { studioModule(app) }
        client.build(GOLDEN, listOf(SQUARE_ES, LEADERBOARD))
        val keys = listOf(SQUARE_ES, LEADERBOARD).map { checkNotNull(DocKey.parse(it)) }
        keys.forEach { assertEquals(1L, app.documents.read(GOLDEN, it)!!.revision, "built once") }
        // A new call to action in the campaign, so that the rebuild of each creative changes it.
        val campaign = app.campaigns.require(GOLDEN)
        val spanish = campaign.copy.getValue("es-MX")
        app.campaigns.write(campaign.copy(copy = campaign.copy + ("es-MX" to spanish.copy(cta = "Compra hoy"))))

        try {
            store.armed = true
            coroutineScope {
                val rebuild = launch(Dispatchers.Default) {
                    app.documentService.rebuildKeys(app.campaigns.require(GOLDEN), keys)
                }
                assertTrue(
                    withContext(Dispatchers.IO) { store.entered.await(60, TimeUnit.SECONDS) },
                    "the rebuild never reached its first write"
                )
                rebuild.cancel()
                store.release.countDown()
                rebuild.join()
            }
            keys.forEach { assertEquals(2L, app.documents.read(GOLDEN, it)!!.revision, "$it was rebuilt") }
        } finally {
            store.release.countDown()
        }
    }
}
