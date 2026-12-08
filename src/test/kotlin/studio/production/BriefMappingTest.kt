package io.github.clacy44.creative.studio.production

import io.github.clacy44.creative.pipeline.localize.LocalizedMessage
import io.github.clacy44.creative.pipeline.localize.MessageSource
import io.github.clacy44.creative.pipeline.model.AdCopy
import io.github.clacy44.creative.pipeline.model.Market
import io.github.clacy44.creative.pipeline.model.Product
import io.github.clacy44.creative.pipeline.model.parseBrief
import io.github.clacy44.creative.studio.campaign.model.BriefFields
import io.github.clacy44.creative.studio.campaign.model.Campaign
import io.github.clacy44.creative.studio.campaign.model.CampaignCopy
import io.github.clacy44.creative.studio.workspace.Workspace
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.junit.jupiter.api.io.TempDir

class BriefMappingTest {
    @TempDir
    lateinit var dir: Path

    private val products = listOf(Product("alpha", "Alpha", "First"), Product("beta", "Beta", "Second"))

    private fun campaign(
        id: String = "mapping-test",
        message: String = "Hello",
        locale: String = "es-MX",
        translations: Map<String, String> = mapOf("es-MX" to "Hola")
    ) = Campaign(
        id = id,
        name = "Mapping",
        brandId = "larkwell",
        brief = BriefFields(Market("Mexico", locale), "Everyone", message, translations, products),
        formatIds = listOf("story"),
        createdAt = "t",
        updatedAt = "t"
    )

    @Test
    fun `the campaign becomes the pipeline's brief with its id as the campaign id`() {
        val brief = toBrief(campaign())
        assertEquals("mapping-test", brief.campaignId)
        assertEquals("Hello", brief.message)
        assertEquals(mapOf("es-MX" to "Hola"), brief.translations)
        assertEquals(products, brief.products)
        assertEquals(Market("Mexico", "es-MX"), brief.market)
    }

    @Test
    fun `problems are the pipeline's own validation, with its wording`() {
        assertEquals(
        emptyList(),
        briefProblems(campaign())
    )
        assertEquals(listOf("message must not be blank, but is \"\""), briefProblems(campaign(message = "")))
        assertTrue(
            briefProblems(campaign(id = "Bad Id"))
                .single()
                .startsWith("campaignId must be lowercase letters, digits and single hyphens")
        )
        val oneProduct = campaign().let { it.copy(brief = it.brief.copy(products = products.take(1))) }
        assertEquals(listOf("at least two products are required, but the brief has 1"), briefProblems(oneProduct))
    }

    @Test
    fun `a valid campaign's brief file is written, pretty, and read back by parseBrief`() {
        val ws = Workspace(dir.resolve("ws"))
        writeBriefFile(campaign(), ws)
        val file = ws.root.resolve("campaigns/mapping-test/brief.json")
        val text = Files.readString(file)
        assertEquals(toBrief(campaign()), parseBrief(text))
        assertFalse(text.contains("aspectRatios"), "aspectRatios is a default and stays out of the file")
        assertTrue(text.contains("\n"), "the file is pretty printed")
    }

    @Test
    fun `an invalid campaign keeps the previous brief file, or has none`() {
        val ws = Workspace(dir.resolve("ws"))
        val file = ws.root.resolve("campaigns/mapping-test/brief.json")
        writeBriefFile(campaign(message = ""), ws)
        assertFalse(Files.exists(file))
        writeBriefFile(campaign(), ws)
        val good = Files.readString(file)
        writeBriefFile(campaign(message = ""), ws)
        assertEquals(good, Files.readString(file))
        assertNull(briefText(campaign(message = "")))
    }

    @Test
    fun `the campaign copy becomes the content of a creative, with the message as the headline`() {
        val c = campaign().copy(
            copy = mapOf(
                "en" to CampaignCopy(eyebrow = "Eyebrow", subheadline = "Sub", cta = "Go", legal = "Legal", badge = listOf("New", " "), legalRequired = true),
                "es-MX" to CampaignCopy(eyebrow = " ", cta = "Ir")
            )
        )
        val en = campaignContent(c, products[0], "en", LocalizedMessage("Hello", MessageSource.SUPPLIED))
        assertEquals("alpha", en.productId)
        assertEquals("en", en.locale)
        assertEquals("Hello", en.headline)
        assertEquals("Eyebrow", en.eyebrow)
        assertEquals("Sub", en.subheadline)
        assertEquals("Go", en.cta)
        assertEquals("Legal", en.legal)
        assertEquals(listOf("New"), en.badge)
        assertTrue(en.legalRequired)
        assertNull(en.hero)
        val es = campaignContent(c, products[1], "es-MX", LocalizedMessage("Hola", MessageSource.SUPPLIED))
        assertEquals("Hola", es.headline)
        assertNull(es.eyebrow, "a blank string is no text")
        assertNull(es.subheadline)
        assertEquals("Ir", es.cta)
        assertEquals(emptyList(), es.badge)
        assertFalse(es.legalRequired)
        val none = campaignContent(campaign(), products[0], "fr", LocalizedMessage("Bonjour", MessageSource.SUPPLIED))
        assertEquals("Bonjour", none.headline)
        assertNull(none.cta)
    }

    @Test
    fun `the brand's default button text and legal line stand in for the ones the campaign leaves out, for the same locale only`() {
        val brand = mapOf(
            "en" to AdCopy(cta = "Brand go", legal = "Brand legal"),
            "es-MX" to AdCopy(cta = "Marca ir"),
            "es" to AdCopy(cta = "Solo es", legal = "Solo es legal")
        )
        val message = LocalizedMessage("Hello", MessageSource.SUPPLIED)
        // The campaign's own text wins.
        val own = campaign().copy(copy = mapOf("en" to CampaignCopy(cta = "Own go", legal = "Own legal")))
        val won = campaignContent(own, products[0], "en", message, brand)
        assertEquals("Own go", won.cta)
        assertEquals("Own legal", won.legal)
        // A blank one falls back to the brand's.
        val blank = campaign().copy(copy = mapOf("en" to CampaignCopy(cta = " ", legal = "")))
        val fell = campaignContent(blank, products[0], "en", message, brand)
        assertEquals("Brand go", fell.cta)
        assertEquals("Brand legal", fell.legal)
        // Neither: no text.
        val neither = campaignContent(campaign(), products[0], "fr", message, brand)
        assertNull(neither.cta)
        assertNull(neither.legal)
        // Copy without a legal line takes the brand's legal line for that locale, and the brand's "es" does not serve
        // es-MX.
        val partial = campaign().copy(copy = mapOf("es-MX" to CampaignCopy(cta = "Ir")))
        val es = campaignContent(partial, products[1], "es-MX", LocalizedMessage("Hola", MessageSource.SUPPLIED), brand)
        assertEquals("Ir", es.cta)
        assertNull(es.legal, "the brand has no legal line for es-MX, and its es one is another locale")
        assertEquals("Marca ir", campaignContent(campaign(), products[1], "es-MX", LocalizedMessage("Hola", MessageSource.SUPPLIED), brand).cta)
        // Without brand copy nothing changes (the default).
        assertNull(campaignContent(campaign(), products[0], "en", message).cta)
        // And the campaign itself is not touched.
        assertEquals(campaign(), campaign())
    }
}
