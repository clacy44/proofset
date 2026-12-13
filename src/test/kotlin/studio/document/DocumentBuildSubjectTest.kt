package io.github.clacy44.creative.studio.document

import io.github.clacy44.creative.pipeline.document.CreativeDocument
import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.document.PICTURE_WINDOW_SLOTS
import io.github.clacy44.creative.pipeline.document.style.Crop
import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.generate.SubjectFound
import io.github.clacy44.creative.pipeline.generate.subjectBoxOf
import io.github.clacy44.creative.pipeline.localize.localizedMessages
import io.github.clacy44.creative.pipeline.render.ImageSource
import io.github.clacy44.creative.pipeline.template.layout.BuildOptions
import io.github.clacy44.creative.pipeline.template.layout.BuildResult
import io.github.clacy44.creative.pipeline.template.layout.buildDocument
import io.github.clacy44.creative.pipeline.template.layout.buildDocumentFinishedWith
import io.github.clacy44.creative.pipeline.template.plan.AcceptedPlan
import io.github.clacy44.creative.pipeline.template.plan.acceptPlan
import io.github.clacy44.creative.pipeline.template.plan.codec.PlanForm
import io.github.clacy44.creative.pipeline.template.plan.codec.PlanResult
import io.github.clacy44.creative.pipeline.template.plan.prompt.PROMPT_VERSION
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.heroSubject
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.locatedAt
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.measurePicture
import io.github.clacy44.creative.studio.GOLDEN
import io.github.clacy44.creative.studio.asset.image.inspectImage
import io.github.clacy44.creative.studio.asset.model.AssetKind
import io.github.clacy44.creative.studio.asset.model.AssetOrigin
import io.github.clacy44.creative.studio.asset.model.Provenance
import io.github.clacy44.creative.studio.asset.store.AssetDraft
import io.github.clacy44.creative.studio.design.model.LayoutProofRecord
import io.github.clacy44.creative.studio.design.model.LayoutProvenance
import io.github.clacy44.creative.studio.design.model.LayoutSource
import io.github.clacy44.creative.studio.design.model.LayoutStatus
import io.github.clacy44.creative.studio.design.model.MadeLayout
import io.github.clacy44.creative.studio.design.picture.HeroSubjects
import io.github.clacy44.creative.studio.design.picture.scaledForPrompt
import io.github.clacy44.creative.studio.design.store.templateDigest
import io.github.clacy44.creative.studio.document.store.DocKey
import io.github.clacy44.creative.studio.production.campaignContent
import io.github.clacy44.creative.studio.production.toBrief
import io.github.clacy44.creative.studio.realApp
import io.github.clacy44.creative.studio.render.encodePng
import io.github.clacy44.creative.studio.workspace.nowIso
import java.awt.image.BufferedImage
import java.nio.file.Files
import java.nio.file.Path
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.io.TempDir

/**
 * The studio draws a single photograph with where its product is, as the proof measured it: a pack shot's subject is
 * measured from its pixels, a scene's is the answer the store holds for the bytes the model was sent, and the content the
 * document is built from carries it.
 */
@Tag("slow")
class DocumentBuildSubjectTest {
    @TempDir
    lateinit var dir: Path

    private val key = DocKey("hot-cake-mix", "social-square", "es-MX")

    @Test
    fun `the subject of a pack shot is the one the designer measures, and an unknown or missing photograph has none`() = runBlocking {
        val app = realApp(dir)
        val campaign = app.campaigns.require(GOLDEN)
        val images = app.renderContexts.forBrand(campaign.brandId).images
        val hero = checkNotNull(campaign.media[key.productId]?.heroAssetId)
        val subjects = HeroSubjects(app.assets, app.subjects)

        val expected = measurePicture(checkNotNull(images.image(hero))).heroSubject()

        assertNotNull(expected, "the seeded photograph is a pack shot with a subject")
        assertEquals(expected, subjects.of(images, hero))
        assertNull(subjects.of(images, null))
        assertNull(subjects.of(images, "no-such-asset"))
    }

    @Test
    fun `the subject of a scene is the stored answer for the bytes the model was sent, and none while nothing is stored`() = runBlocking {
        val app = realApp(dir)
        val campaign = app.campaigns.require(GOLDEN)
        val hero = checkNotNull(campaign.media[key.productId]?.heroAssetId)
        val random = Random(20261209)
        val scene = BufferedImage(400, 300, BufferedImage.TYPE_INT_RGB).also { image ->
            for (x in 0 until image.width)
                for (y in 0 until image.height)
                    image.setRGB(x, y, random.nextInt(0x1000000))
        }
        val images = ImageSource { ref -> if (ref == hero) scene else null }
        val subjects = HeroSubjects(app.assets, app.subjects)
        val facts = measurePicture(scene)

        assertNull(facts.subject, "positive control: the picture is a scene that nothing located")
        assertNull(subjects.of(images, hero), "nothing is stored")

        val box = checkNotNull(subjectBoxOf(300, 300, 700, 600))
        val sent = encodePng(scaledForPrompt(scene))
        assertTrue(app.subjects.write(sent, SubjectFound(box), "test", "test"))

        val expected = facts.locatedAt(box).heroSubject()

        assertNotNull(expected)
        assertEquals(expected, subjects.of(images, hero))
    }

    @Test
    fun `the document the studio builds for a single photograph is the one built with the measured subject in its content`() = runBlocking {
        val app = realApp(dir)
        val campaign = app.campaigns.require(GOLDEN)
        val brand = app.renderContexts.forBrand(campaign.brandId)
        val hero = checkNotNull(campaign.media[key.productId]?.heroAssetId)
        val product = campaign.brief.products.first { it.id == key.productId }
        val message = localizedMessages(toBrief(campaign)).getValue(key.locale)
        val written = campaignContent(campaign, product, key.locale, message, brand.kit.brand.adCopy)
        val subject = measurePicture(checkNotNull(brand.images.image(hero))).heroSubject()
        val template = app.layoutChoice.templateFor(campaign.templateId, campaign.brandId)
        val format = checkNotNull(app.formats.find(key.formatId))

        val built = app.documentBuilder.freshDocument(campaign, key, campaign.templateId, split = null)
        val expected = buildDocument(template, format, written.copy(hero = hero, heroSubject = subject), brand.tokens, brand.fonts)

        assertNotNull(subject)
        assertEquals(assertIs<BuildResult.Built>(expected).document, assertIs<BuildResult.Built>(built).document)
    }

    @Test
    fun `a rebuild for edited words keeps the crop the closer drew for a located product in a scene, which the template's own crop is not`() = runBlocking {
        val app = realApp(dir)
        val campaign = app.campaigns.require(GOLDEN)
        val brand = app.renderContexts.forBrand(campaign.brandId)
        val random = Random(20261213)
        val scene = BufferedImage(1200, 1200, BufferedImage.TYPE_INT_RGB).also { image ->
            for (x in 0 until image.width)
                for (y in 0 until image.height)
                    image.setRGB(x, y, random.nextInt(0x1000000))
        }
        val asset = app.assets.create(
            AssetDraft("Scene", AssetKind.HERO, campaign.brandId, fileName = "scene.png"),
            inspectImage(encodePng(scene)),
            Provenance(origin = AssetOrigin.UPLOADED, createdAt = nowIso())
        )
        val located = checkNotNull(subjectBoxOf(375, 458, 595, 556))
        assertTrue(app.subjects.write(encodePng(scaledForPrompt(checkNotNull(brand.images.image(asset.id)))), SubjectFound(located), "test", "test"))

        // A directed design of the live corpus, stored as an accepted made layout of the campaign's brand.
        val text = Files.readString(Path.of("src/test/resources/layout-live/live-strideon-diagonal-surge.json"))
        val designId = app.layouts.newId()
        val digest = templateDigest(assertIs<PlanResult.Ok<AcceptedPlan>>(acceptPlan(text, designId, PlanForm.STORED)).value.template)
        app.layouts.write(
            MadeLayout(
                id = designId,
                name = "Directed",
                idea = "a trail shoe",
                status = LayoutStatus.ACCEPTED,
                plan = Json.parseToJsonElement(text).jsonObject,
                source = LayoutSource.FILE,
                provenance = LayoutProvenance(
                    promptVersion = PROMPT_VERSION,
                    campaignId = GOLDEN,
                    brandId = campaign.brandId,
                    attempts = 0,
                    createdAt = nowIso()
                ),
                proof = LayoutProofRecord(0, 0, 0, 0, 0, templateDigest = digest)
            )
        )
        val half = builtInFormats().first { it.width == 300 && it.height == 600 }
        val product = campaign.brief.products.first { it.id == key.productId }
        val used = campaign.copy(
            templateId = designId,
            formatIds = campaign.formatIds + half.id,
            media = campaign.media + (product.id to campaign.media.getValue(product.id).copy(heroAssetId = asset.id, productAssetId = null, backdropAssetId = null))
        )
        app.campaigns.write(used)
        val halfKey = DocKey(product.id, half.id, "es-MX")

        fun cropOf(document: CreativeDocument): Crop = document.layers.filterIsInstance<Layer.Image>().first { it.slot in PICTURE_WINDOW_SLOTS }.crop

        // What the template alone draws: the build with no closer, from the same content.
        val message = localizedMessages(toBrief(used)).getValue(halfKey.locale)
        val subject = HeroSubjects(app.assets, app.subjects).of(brand.images, asset.id)
        val content = campaignContent(used, product, halfKey.locale, message, brand.kit.brand.adCopy).copy(hero = asset.id, heroSubject = subject)
        val template = app.layoutChoice.templateFor(designId, campaign.brandId)
        val plain = cropOf(
            assertIs<BuildResult.Built>(
                buildDocumentFinishedWith(template, half, content, brand.tokens, brand.fonts, BuildOptions().withoutCloser())
            ).document
        )

        assertEquals(true, subject?.scene, "precondition: the photograph is a scene with a located product")
        val built = assertIs<BuildResult.Built>(app.documentBuilder.newDocument(used, halfKey)).document
        assertNotNull(built.origin?.closerZoom, "precondition: the first build drew the photograph closer")
        assertNotEquals(plain, cropOf(built), "the count: the template's own crop is another crop than the one the closer drew")

        val edited = built.copy(
            layers = built.layers.map {
                if (it is Layer.Text && it.slot == "headline") it.copy(text = it.text + " on every trail", overrides = it.overrides + "text") else it
            }
        )
        val restacked = app.documentBuilder.restackedDocument(used, halfKey, edited)

        println("rebuild for edited words: saved=${cropOf(edited)} restacked=${cropOf(restacked)} template=$plain zoom-told=${restacked.origin?.closerZoom}")
        assertTrue(restacked.layers.filterIsInstance<Layer.Text>().any { it.slot == "headline" && it.text.endsWith(" on every trail") }, "precondition: the words are the edited ones")
        assertEquals(cropOf(built), cropOf(restacked), "the picture does not move under an edit that did not touch it")
        assertEquals(built.origin?.closerZoom, restacked.origin?.closerZoom, "and it still tells the zoom the closer drew")
    }
}
