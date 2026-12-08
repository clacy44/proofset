package io.github.clacy44.creative.studio.production

import io.github.clacy44.creative.pipeline.document.CtaLayer
import io.github.clacy44.creative.studio.campaign.model.ProductMedia
import io.github.clacy44.creative.studio.document.store.DocKey
import io.github.clacy44.creative.studio.job.model.JobStatus
import io.github.clacy44.creative.studio.obj
import io.github.clacy44.creative.studio.postJson
import io.github.clacy44.creative.studio.realApp
import io.github.clacy44.creative.studio.str
import io.github.clacy44.creative.studio.studioModule
import io.github.clacy44.creative.studio.testApplication
import io.ktor.client.statement.bodyAsText
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.junit.jupiter.api.io.TempDir

/**
 * F8a: the studio's job says what happened in the studio's words. The pipeline words its warnings for the command line
 * and gives them no kind, so the studio recognizes each by its wording; this test runs the real pipeline, so a pipeline
 * that rewords one fails here.
 */
class ProductionWarningsTest {
    @TempDir
    lateinit var dir: Path

    private val summer = "summer-refresh"
    private val product = "citrus-sparkling-water"

    @Test
    fun `the warnings of a production run speak of the studio, not of the command line, for the placeholder, the reference photo and the missing ad copy`() = testApplication {
        val app = providerApp(dir, keys = false) { error("never") }
        application { studioModule(app) }
        val c = app.campaigns.require(summer)
        // The seed brand carries ad copy (button text and a legal line) for en and es-MX, which a creative with none of
        // its own now takes: this brand has none.
        app.brands.write(
            c.brandId,
            app.brands.readBrand(c.brandId)!!.copy(adCopy = emptyMap()),
            app.brands.readMeta(c.brandId)!!
        )
        val someAsset = c.media.values.mapNotNull { it.heroAssetId }.first()
        app.campaigns.write(
            c.copy(
                media = c.media + (product to ProductMedia(heroAssetId = null, referenceAssetId = someAsset)),
                copy = emptyMap() // no call to action or legal line in any language
            )
        )
        val body = "{\"productIds\":[\"$product\"],\"formatIds\":[\"social-square\"],\"provider\":\"placeholder\"}"
        val job = app.awaitJob(client.postJson("/api/campaigns/$summer/produce", body).bodyAsText().obj().str("jobId"))
        assertEquals(JobStatus.SUCCEEDED, job.status, job.error)
        val warnings = job.events.filter { it.type == "warning" }.map { it.message }
        assertTrue(warnings.any { it.startsWith("1 placeholder picture was used: the placeholder was chosen for this run, or no provider key is set") }, warnings.toString())
        assertTrue(warnings.any { it.startsWith("The reference photo of ") && it.endsWith(" was not used, because the placeholder generator cannot take one.") }, warnings.toString())
        assertTrue(warnings.any { it.startsWith("There is no call to action or legal line for en: add them for that language in the brand kit's ad copy.") }, warnings.toString())
        val spoken = buildList {
            job.events.mapTo(this) { it.message }
            job.events.mapNotNullTo(this) { it.data?.toString() }
        }
        assertTrue(
            spoken.none { it.contains("--generator") || it.contains("brand.json") || it.contains("adCopy[") },
            "the command line's wording: " + spoken.filter { it.contains("--generator") || it.contains("brand.json") }
        )
    }

    @Test
    fun `a brand's default button text and legal line serve a campaign that has none, so the run draws a button and does not warn about missing copy`() = testApplication {
        val app = providerApp(dir, keys = false) { error("never") }
        application { studioModule(app) }
        val c = app.campaigns.require(summer)
        app.campaigns.write(c.copy(copy = emptyMap())) // nothing of its own in any language
        val brandCopy = app.brands.readBrand(c.brandId)!!.adCopy
        assertTrue(brandCopy.getValue("en").cta!!.isNotBlank(), "the control: the seed brand has a button text for en")
        val body = "{\"productIds\":[\"$product\"],\"formatIds\":[\"social-square\"],\"provider\":\"placeholder\"}"
        val job = app.awaitJob(client.postJson("/api/campaigns/$summer/produce", body).bodyAsText().obj().str("jobId"))
        assertEquals(JobStatus.SUCCEEDED, job.status, job.error)
        val warnings = job.events.filter { it.type == "warning" }.map { it.message }
        assertTrue(warnings.none { it.startsWith("There is no call to action or legal line") }, warnings.toString())
        val doc = app.documents.read(summer, DocKey(product, "social-square", "en"))!!
        val cta = doc.layers.filterIsInstance<CtaLayer>().single()
        assertEquals(brandCopy.getValue("en").cta, cta.text)
        // And the campaign itself was not given the brand's words.
        assertEquals(emptyMap(), app.campaigns.require(summer).copy)
    }

    @Test
    fun `the three recognized wordings are said in the studio's terms and any other warning is passed on as it is`() {
        val c = realApp(dir).campaigns.require(summer)
        assertEquals("3 placeholder pictures were used: the placeholder was chosen for this run, or no provider key is set. A creative that uses one is marked To fix in review until a real picture replaces it.",
            studioWarning("3 placeholder image(s) used: the placeholder generator ran (chosen with --generator, or because no image API key is set)", c))
        assertEquals("Some other warning", studioWarning("Some other warning", c))
    }
}
