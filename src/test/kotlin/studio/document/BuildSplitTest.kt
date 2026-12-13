package io.github.clacy44.creative.studio.document

import io.github.clacy44.creative.pipeline.template.layout.BuildResult
import io.github.clacy44.creative.studio.GOLDEN
import io.github.clacy44.creative.studio.document.store.DocKey
import io.github.clacy44.creative.studio.production.splitPictures
import io.github.clacy44.creative.studio.realApp
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.io.TempDir

/** What a build shows when the caller says which pictures to show, and when it does not. */
@Tag("slow")
class BuildSplitTest {
    @TempDir
    lateinit var dir: Path

    private val key = DocKey("hot-cake-mix", "social-square", "es-MX")

    private fun slotsOf(result: BuildResult): List<String> {
        val built = result as? BuildResult.Built ?: error("the layout failed: $result")

        return built.document.layers.mapNotNull { it.slot }
    }

    @Test
    fun `a build with no split is the build with the campaign's own split`() = runBlocking {
        val app = realApp(dir)
        val campaign = app.campaigns.require(GOLDEN)
        val own = app.assets.splitPictures(campaign, key.productId)
        assertNotNull(own, "the seeded hot cake mix is a product and a backdrop")

        val omitted = app.documentBuilder.freshDocument(campaign, key, campaign.templateId)
        val named = app.documentBuilder.freshDocument(campaign, key, campaign.templateId, split = own)

        assertEquals(omitted, named)
        assertTrue("product" in slotsOf(omitted) && "backdrop" in slotsOf(omitted))
    }

    @Test
    fun `a build with no split shows the hero for a product that is split in the campaign`() = runBlocking {
        val app = realApp(dir)
        val campaign = app.campaigns.require(GOLDEN)

        val slots = slotsOf(app.documentBuilder.freshDocument(campaign, key, campaign.templateId, split = null))

        assertTrue("hero" in slots)
        assertFalse("product" in slots)
    }

    @Test
    fun `a rebuild passes the split on to both builds it makes`() = runBlocking {
        val app = realApp(dir)
        val campaign = app.campaigns.require(GOLDEN)
        val first = app.documentBuilder.freshDocument(campaign, key, campaign.templateId)
        val saved = (first as BuildResult.Built).document

        val slots = slotsOf(app.documentBuilder.rebuiltDocument(campaign, key, saved, split = null))

        assertTrue("hero" in slots)
        assertFalse("product" in slots)
    }
}
