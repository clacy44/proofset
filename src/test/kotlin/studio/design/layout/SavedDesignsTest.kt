package io.github.clacy44.creative.studio.design.layout

import io.github.clacy44.creative.pipeline.generate.HttpReply
import io.github.clacy44.creative.pipeline.template.plan.model.Role
import io.github.clacy44.creative.studio.GOLDEN
import io.github.clacy44.creative.studio.StudioApp
import io.github.clacy44.creative.studio.design.model.GenerateLayoutsRequest
import io.github.clacy44.creative.studio.design.store.LayoutLookup
import java.nio.file.Path
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.io.TempDir

/** The designs already made for a campaign are read from the store once for a job, whoever of the job asks for them. */
class SavedDesignsTest {
    @TempDir
    lateinit var dir: Path

    private val first = "made-aaaaaaaa"

    private val second = "made-bbbbbbbb"

    private suspend fun planOf(app: StudioApp, from: String? = null) = DesignPlan(
        context = app.layoutContexts.layoutContext(GOLDEN),
        writer = app.providerService.layoutWriterFor(),
        count = 3,
        direction = null,
        request = GenerateLayoutsRequest(count = 3, fromLayoutId = from)
    )

    private fun appOf(): StudioApp = layoutApp(dir, ScriptedGemini { _, _, _ -> HttpReply(500, "{}") })

    @Test
    fun `the likeness check and the cast read the store once for a job, the cast without a signature`() = runBlocking {
        val app = appOf()
        val plan = planOf(app)
        val listed = AtomicInteger()
        val looked = ConcurrentLinkedQueue<String>()
        val saved = SavedDesigns(
            ids = {
                listed.incrementAndGet()
                listOf(first, second)
            },
            lookup = {
                looked += it
                LayoutLookup.Missing
            }
        )
        val variety = DesignVariety(design = app.layoutDesign, saved = saved)

        earlierDesigns(saved, plan, setOf(Role.SURFACE))
        variety.shownSignatures(plan)
        variety.shownSignatures(plan)
        earlierDesigns(saved, plan, emptySet())
        saved.of(plan)

        assertEquals(1, listed.get(), "the ids are listed once for the job")
        assertEquals(listOf(first, second), looked.sorted(), "each layout is looked up once for the job")
    }

    @Test
    fun `the layout a revision starts from is not read, and another job reads the store again`() = runBlocking {
        val app = appOf()
        val looked = ConcurrentLinkedQueue<String>()
        val listed = AtomicInteger()
        val saved = SavedDesigns(
            ids = {
                listed.incrementAndGet()
                listOf(first, second)
            },
            lookup = {
                looked += it
                LayoutLookup.Missing
            }
        )

        saved.of(planOf(app, from = first))
        saved.of(planOf(app))

        assertEquals(listOf(second, first, second), looked.toList())
        assertEquals(2, listed.get(), "a second job has its own reading")
    }
}
