package io.github.clacy44.creative.studio.production

import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.document.style.Crop
import io.github.clacy44.creative.pipeline.generate.ImageGenerationException
import io.github.clacy44.creative.pipeline.template.plan.model.PictureFocus
import io.github.clacy44.creative.studio.GOLDEN
import io.github.clacy44.creative.studio.asset.model.Asset
import io.github.clacy44.creative.studio.design.conceptAnswers
import io.github.clacy44.creative.studio.design.designBlock
import io.github.clacy44.creative.studio.design.layout.ScriptedGemini
import io.github.clacy44.creative.studio.design.layout.candidateOf
import io.github.clacy44.creative.studio.design.layout.events
import io.github.clacy44.creative.studio.design.layout.goodAnswerFor
import io.github.clacy44.creative.studio.design.layout.number
import io.github.clacy44.creative.studio.design.layout.problems
import io.github.clacy44.creative.studio.design.layout.seededLocate
import io.github.clacy44.creative.studio.design.layout.timerNeverFires
import io.github.clacy44.creative.studio.design.startedProduction
import io.github.clacy44.creative.studio.design.store.LayoutLookup
import io.github.clacy44.creative.studio.job.model.Job
import io.github.clacy44.creative.studio.job.model.JobStatus
import io.github.clacy44.creative.studio.str
import io.github.clacy44.creative.studio.unsplit
import java.nio.file.Files
import java.nio.file.Path
import kotlin.math.roundToLong
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.io.TempDir

/**
 * The refusals, the calls, the adopted design and the creatives of a production whose model designs, as the tests below
 * compare them.
 */
private class Look(
    val refusals: List<Triple<Int, String, List<String>>>,
    val callsOfCandidate: Map<Int, Int>,
    val mends: List<Triple<Int, String, String>>,
    val outcome: String,
    val index: Int?,
    val portrait: Pair<PictureFocus, Int>,
    val crops: Map<String, Crop>
)

private fun Produced.look(): Look {
    val block = job.designBlock()
    val picture = checkNotNull(
        ((app.layouts.lookup(block.str("templateId")) as LayoutLookup.Found).accepted.plan.layouts.portrait.picture)
    )

    return Look(
        job.events("layoutRefused").map { Triple(it.number("index"), it.data!!.str("stage"), it.problems()) }.sortedBy { it.first },
        scripted.inputs.groupingBy { candidateOf(it) }.eachCount().toSortedMap(),
        job.events("layoutMended").flatMap { event ->
            event.data!!.getValue("mends").jsonArray.map { mend -> Triple(event.number("index"), mend.jsonObject.str("kind"), mend.jsonObject.str("sentence")) }
        },
        block.str("outcome"),
        block["index"]?.jsonPrimitive?.content?.toInt(),
        picture.focus to picture.zoom,
        heroCrops().mapValues { it.value.first }
    )
}

/** The crop and the asset of the hero layer of each portrait creative of the first product, by its key. */
private fun Produced.heroCrops(): Map<String, Pair<Crop, String>> =
    app.documents.keys(GOLDEN).filter { it.productId == PACK_SHOT_PRODUCT && it.formatId == "social-portrait" }.sortedBy { it.toString() }.associate { key ->
        val hero = app.documents.read(GOLDEN, key)!!.layers.filterIsInstance<Layer.Image>().first { it.slot == "hero" }
        key.toString() to (hero.crop to hero.asset)
    }

private fun Produced.generatedAssets() = app.assets.all().filter { it.provenance.pipelineKey?.startsWith("$PACK_SHOT_PRODUCT/generated-1x1-") == true }

/**
 * A production whose campaign has a product with no photograph generates one, and the designer looks at it: the
 * pictures come first, so that the design the model makes is asked for, judged and fitted with every photograph the
 * creatives will use, as it is for one a person uploaded. Every provider is a recorded one.
 */
@Tag("slow")
class PicturesFirstTest {
    @TempDir
    lateinit var dir: Path

    private fun golden(): String = Files.readString(Path.of("src/test/resources/layout-prompts/pictures-golden.txt"))

    @Test
    fun `the design of a product with no photograph is asked for, judged and fitted with the photograph the production generated, as with the same photograph uploaded`() {
        val control = produced(
            dir,
            liveBatchAnswers(),
            recordedGenerator(PACK_SHOT_FILE),
            folder = "control",
            prepare = { app ->
                app.unsplit()
                app.layoutDesign.productionTimer = timerNeverFires
            }
        )
        val generator = recordedGenerator(PACK_SHOT_FILE)
        val test = produced(
            dir,
            liveBatchAnswers(),
            generator,
            removed = listOf(PACK_SHOT_PRODUCT),
            folder = "test",
            prepare = { it.layoutDesign.productionTimer = timerNeverFires }
        )
        assertEquals(JobStatus.SUCCEEDED, control.job.status, control.job.error)
        assertEquals(JobStatus.SUCCEEDED, test.job.status, test.job.error)
        assertEquals(0, control.generator.calls.get(), "the control has its photograph and generates none")
        assertEquals(golden(), picturesSection(control.scripted.inputs.first()), "the control's request")
        assertEquals(
            golden(),
            picturesSection(test.scripted.inputs.first()),
            "the request of the production that generated the photograph says of it what it says of an uploaded one"
        )

        val expected = control.look()
        val actual = test.look()
        assertEquals(expected.refusals, actual.refusals)
        assertEquals(expected.callsOfCandidate, actual.callsOfCandidate)
        assertEquals(expected.mends, actual.mends)
        assertEquals(expected.outcome to expected.index, actual.outcome to actual.index)
        assertEquals(expected.portrait, actual.portrait)
        assertEquals(expected.crops, actual.crops)
        // The values the layouts route gives the same photograph (LayoutPictureRulesTest): the control is the reference
        // where they differ. The arch answer (candidate 1) was refused for its tall window under the size floor at the
        // story; the story is laid out as a square now (StoryFrame.kt) and the half-page draws that window above the
        // floor once the fit has set zoom and focus, so it is saved at its first request (LayoutPictureRulesTest). The
        // diagonal answer (candidate 2) was refused at the picture stage, which is what the order of the stages needed; the
        // studio lays the windows anew for every product whose box it knows, and its device ladder then fades and slides the
        // panels over the product, so that no answer is refused any more. What the stages need is proven by the mends instead,
        // equal in both productions above: panels that cover the product are told for the diagonal answer, and a panel can
        // only be judged to cover the product once the photograph is there.
        assertEquals(emptyList(), expected.refusals.map { it.first to it.second }.distinct())
        assertTrue(
            expected.mends.any { (index, _, sentence) -> index == 2 && "no longer covers the product" in sentence },
            "the diagonal answer's panels are mended for covering the product: " + expected.mends
        )
        assertEquals(mapOf(1 to 1, 2 to 1, 3 to 1), expected.callsOfCandidate)
        // The diagonal answer is saved now and is the richest of the three, so it is the design the production adopts, and the
        // portrait values below are those the fit sets for its window.
        assertEquals("made" to 2, expected.outcome to expected.index)
        assertEquals(PictureFocus.CENTER to 105, expected.portrait)
        val crop = expected.crops.values.first()
        assertEquals(
            listOf(0.5, 0.5, 1.05),
            listOf(crop.focusX, crop.focusY, crop.zoom).map { (it * 1000).roundToLong() / 1000.0 }
        )
        assertEquals(
            5,
            Json.parseToJsonElement(
                Files.readString(test.app.workspace.root.resolve("layouts/answers/${test.job.id}-3-1.json"))
            ).jsonObject.getValue("fitted").jsonArray.size
        )

        // The test's creatives draw the generated photograph, once, and the design came after it.
        assertEquals(1, generator.calls.get())
        val generated = test.generatedAssets().single()
        assertEquals(
            setOf(generated.id),
            test.heroCrops().values.map { it.second }.toSet(),
            "the hero layer names the generated asset"
        )
        val resolved = test.job.events("heroResolved").first { it.field("productId") == PACK_SHOT_PRODUCT }
        assertEquals("generatedNow", resolved.field("source"))
        assertTrue(
            test.job.events.indexOf(resolved) < test.job.indexOf("stageStarted", "design"),
            "the photograph was generated before the design was asked for"
        )
    }

    @Test
    fun `a generated scene is looked at as an uploaded scene is, and is located with the same request`() {
        val answers = { ScriptedGemini { _, input, _ -> goodAnswerFor(input) } }
        val controlLocate = seededLocate()
        val control = produced(
            dir,
            answers(),
            recordedGenerator(SCENE_FILE),
            campaign = SUMMER_REFRESH,
            locate = controlLocate,
            folder = "control"
        )
        val generator = recordedGenerator(SCENE_FILE)
        val testLocate = seededLocate()
        val test = produced(
            dir,
            answers(),
            generator,
            campaign = SUMMER_REFRESH,
            removed = listOf(SCENE_PRODUCT),
            locate = testLocate,
            folder = "test"
        )
        assertEquals(JobStatus.SUCCEEDED, control.job.status, control.job.error)
        assertEquals(JobStatus.SUCCEEDED, test.job.status, test.job.error)
        assertTrue(control.scripted.calls.get() > 0, "the model was asked in the control")
        assertTrue(controlLocate.calls.get() > 0, "the control's scenes were located")
        assertEquals(picturesSection(control.scripted.inputs.first()), picturesSection(test.scripted.inputs.first()))
        assertEquals(controlLocate.calls.get(), testLocate.calls.get(), "the generated scene is located once, as the uploaded one is")
        assertEquals(1, generator.calls.get())
        assertEquals(
            "generatedNow",
            test.job.events("heroResolved").first { it.field("productId") == SCENE_PRODUCT }.field("source")
        )
    }

    @Test
    fun `a photograph is generated once, with the prompt the hero stage told, and a later production reuses it`() {
        lateinit var second: Job
        val generator = recordedGenerator(PACK_SHOT_FILE)
        val run = produced(
            dir, liveBatchAnswers(), generator, removed = listOf(PACK_SHOT_PRODUCT),
            then = { client, made -> second = made.app.awaitJob(client.startedProduction(GOLDEN, KEEPING_BODY)) }
        )
        assertEquals(JobStatus.SUCCEEDED, run.job.status, run.job.error)
        val asset = run.generatedAssets().single()
        assertEquals("gemini", asset.provenance.provider)
        assertEquals(run.job.id, asset.provenance.jobId)
        assertEquals(1, run.job.events("heroResolved").count { it.field("source") == "generatedNow" })
        assertEquals(1, generator.calls.get())
        assertEquals(
            run.job.events("heroStarted").single { it.field("productId") == PACK_SHOT_PRODUCT }.field("prompt"),
            generator.prompts.single()
        )
        assertEquals(JobStatus.SUCCEEDED, second.status, second.error)
        assertEquals(1, generator.calls.get(), "the production that follows makes no call")
        assertEquals(
            "supplied",
            second.events("heroResolved").first { it.field("productId") == PACK_SHOT_PRODUCT }.field("source")
        )
    }

    @Test
    fun `every asset that existed before a production keeps its record and its files, and the generated picture is the only new one`() {
        lateinit var before: Map<String, Pair<Asset, Map<String, String>>>
        val run = produced(
            dir,
            liveBatchAnswers(),
            recordedGenerator(PACK_SHOT_FILE),
            removed = listOf(PACK_SHOT_PRODUCT),
            prepare = { before = assetFingerprints(it) },
            then = { client, made -> made.app.awaitJob(client.startedProduction(GOLDEN, KEEPING_BODY)) }
        )
        assertEquals(JobStatus.SUCCEEDED, run.job.status, run.job.error)
        val after = assetFingerprints(run.app)

        for ((id, was) in before)
            assertEquals(was, after[id], "asset $id")

        assertEquals(run.generatedAssets().map { it.id }, (after.keys - before.keys).toList())
    }

    @Test
    fun `the pictures are made, then the design is asked for, then the creatives are built`() {
        val run = produced(
            dir,
            liveBatchAnswers(),
            recordedGenerator(PACK_SHOT_FILE),
            removed = listOf(PACK_SHOT_PRODUCT)
        )
        val job = run.job
        val order = listOf(
            job.indexOf("stageFinished", "resolveHeroes"), job.indexOf("stageStarted", "design"), job.indexOf("stageStarted", "ask"), job.indexOf("stageFinished", "ask"),
            job.indexOf("stageFinished", "design"), job.indexOf("stageStarted", "composeAndCheck")
        )
        assertTrue(order.all { it >= 0 } && order == order.sorted() && order.distinct().size == order.size, "pictures, design, creatives: $order")
        assertTrue(job.imageCalls().isNotEmpty() && job.imageCalls().all { job.events.indexOf(it) < order[1] }, "the picture was asked for before the design started")
    }

    @Test
    fun `a model that is not set up is told at once, as it always was, before the copy is localized`() {
        val fell = produced(
            dir,
            conceptAnswers(),
            recordedGenerator(PACK_SHOT_FILE),
            extra = mapOf("GEMINI_LAYOUT_MODEL" to "Not A Model")
        ).job
        val order = listOf(
            fell.indexOf("stageStarted", "design"),
            fell.indexOf("warning", "design"),
            fell.indexOf("stageFinished", "design"),
            fell.indexOf("stageStarted", "localize")
        )
        assertEquals("unavailable", fell.events("warning").first { it.stage == "design" }.field("reason"))
        assertTrue(
            order.all { it >= 0 } && order == order.sorted() && order.distinct().size == order.size,
            "the fallback is told before the pictures: $order"
        )
    }

    @Test
    fun `a legal flag still stops the pictures, the design is made as before, and the job fails with the sentence it always had`() {
        val generator = recordedGenerator(PACK_SHOT_FILE)
        val flagged = produced(
            dir, conceptAnswers(), generator, removed = listOf(PACK_SHOT_PRODUCT),
            prepare = { app -> app.campaigns.write(app.campaigns.require(GOLDEN).let { c -> c.copy(copy = c.copy.mapValues { (_, v) -> v.copy(cta = "Free shipping today") }) }) }
        ).job
        assertEquals(JobStatus.FAILED, flagged.status)
        assertTrue(
            flagged.error!!.startsWith(
                "The run was stopped before anything was made: the copy contains prohibited words, "
            ),
            flagged.error
        )
        assertEquals(0, generator.calls.get())
        assertTrue(flagged.events.none { it.type == "heroStarted" || it.type == "heroResolved" || it.type == "creativeDone" })
        assertTrue(flagged.indexOf("stageStarted", "resolveHeroes") >= 0 && flagged.indexOf("stageFinished", "resolveHeroes") >= 0)
        assertTrue(flagged.indexOf("stageStarted", "design") >= 0, "the design was made")
        assertTrue(flagged.events.any { it.type == "legalFlag" })
    }

    @Test
    fun `a product whose picture could not be made is told so to the designer, and its failure is known before the design is asked for, while the other product is built`() {
        val some = produced(
            dir,
            conceptAnswers(),
            FakeGenerator(failure = { ImageGenerationException("the model refused") }),
            removed = listOf(PACK_SHOT_PRODUCT)
        )
        assertEquals(JobStatus.SUCCEEDED, some.job.status, some.job.error)
        assertTrue(NO_PHOTOGRAPH_YET in some.scripted.inputs.first(), "the request says the first product has no photograph")
        assertEquals(setOf("maple-style-syrup"), some.app.documents.keys(GOLDEN).map { it.productId }.toSet())
        assertEquals("1", some.job.result!!.getValue("failed").jsonPrimitive.content)
        val failed = some.job.indexOf("heroFailed", "resolveHeroes")
        assertTrue(
            failed >= 0 && failed < some.job.indexOf("stageStarted", "design"),
            "the failure was known before the design was asked for"
        )
        assertTrue(some.job.imageCalls().isNotEmpty())
        assertTrue(some.job.imageCalls().all { it.field("ok") == "false" && some.job.events.indexOf(it) < some.job.indexOf("stageStarted", "design") })
    }

    @Test
    fun `when no product has a picture and every call fails the job fails with the first failure line`() {
        val none = produced(
            dir,
            conceptAnswers(),
            FakeGenerator(failure = { ImageGenerationException("the model refused") }),
            removed = listOf(PACK_SHOT_PRODUCT, "maple-style-syrup")
        )
        assertEquals(JobStatus.FAILED, none.job.status)
        // The run's report is no longer kept as a file, so the job's error is compared with the failure line of each of
        // the two products it can be.
        assertTrue(
            none.job.error in setOf("product hot-cake-mix (1:1): the model refused", "product maple-style-syrup (1:1): the model refused"),
            none.job.error
        )
    }

    @Test
    fun `a stand-in picture is never looked at, so the designer is told the product has no photograph`() {
        val stand = produced(
            dir,
            conceptAnswers(),
            recordedGenerator(PACK_SHOT_FILE),
            removed = listOf(PACK_SHOT_PRODUCT),
            body = "{\"provider\":\"placeholder\",\"formatIds\":[\"social-portrait\"]}"
        )
        assertEquals(JobStatus.SUCCEEDED, stand.job.status, stand.job.error)
        assertTrue(NO_PHOTOGRAPH_YET in stand.scripted.inputs.first())
        assertEquals(0, stand.generator.calls.get())
    }
}
