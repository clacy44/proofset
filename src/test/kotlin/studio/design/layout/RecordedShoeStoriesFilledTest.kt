package io.github.clacy44.creative.studio.design.layout

import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.render.layerBox
import io.github.clacy44.creative.pipeline.template.CreativeContent
import io.github.clacy44.creative.pipeline.template.Template
import io.github.clacy44.creative.pipeline.template.exampleFonts
import io.github.clacy44.creative.pipeline.template.galleryBrands
import io.github.clacy44.creative.pipeline.template.layout.BuildResult
import io.github.clacy44.creative.pipeline.template.layout.buildDocument
import io.github.clacy44.creative.pipeline.template.plan.AcceptedPlan
import io.github.clacy44.creative.pipeline.template.plan.codec.PlanForm
import io.github.clacy44.creative.pipeline.template.plan.codec.PlanResult
import io.github.clacy44.creative.pipeline.template.plan.codec.decodePlan
import io.github.clacy44.creative.pipeline.template.plan.compiler.compilePlan
import io.github.clacy44.creative.pipeline.template.plan.fit.strideon
import io.github.clacy44.creative.pipeline.template.plan.model.LayoutPlan
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.LabeledFacts
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.heroedBy
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.io.TempDir

/**
 * The three recorded shoe designs, filled and judged as the studio does: each story stands at the head of the frame in a window of
 * five rows, with the law's sentence told.
 */
@Tag("slow")
class RecordedShoeStoriesFilledTest {
    @TempDir
    lateinit var dir: Path

    private val brand = galleryBrands.first { it.id == "strideon" }
    private val story = builtInFormats().first { it.id == "story" }
    private val copy: Map<String, CreativeContent> = listOf("de-DE", "en").associateWith { brand.content(brand.productIds.first(), it) }
    private val pictures = strideon.mapIndexed { index, shown -> LabeledFacts(shown.label, "hero/" + brand.productIds[index], shown.facts) }

    @Test
    fun `the story of each recorded shoe design stands at the head of the frame in 800 px, and the law's sentence is told`() = runBlocking {
        val app = layoutApp(dir, ScriptedGemini { _, _, _ -> modelReply("") })

        for (name in listOf("diagonal-surge", "full-trail-poster", "crisp-trail-split")) {
            val judging = app.judgingOf(brand.tokens, copy, pictures)
            val stored = Files.readString(Path.of("src/test/resources/layout-live/live-strideon-$name.json"))
            val plan = assertIs<PlanResult.Ok<LayoutPlan>>(decodePlan(stored, PlanForm.STORED)).value
            val given = AcceptedPlan(plan, assertIs<PlanResult.Ok<Template>>(compilePlan(plan, name)).value)
            val kept = assertNotNull(
                filledJudgment(judging.design, judging.plan, given, judging.look, null, emptyList(), true),
                "$name: the fill is kept"
            )
            val content = copy.getValue("en").heroedBy(pictures.first())
            val template = kept.judgment.accepted.template
            val built = assertIs<BuildResult.Built>(buildDocument(template, story, content, brand.tokens, exampleFonts))
            val hero = layerBox(built.document.layers.filterIsInstance<Layer.Image>().first { it.slot == "hero" })
            val told = kept.mends.map { it.sentence }

            assertEquals(0.0, hero.y, 0.5, "$name: the story's photograph begins at the head of the frame")
            assertEquals(800.0, hero.height, 0.5, "$name: the story's photograph is five rows")
            assertTrue(told.any { it.startsWith("The story sets its photograph") }, "$name: the law's sentence is told: $told")
        }
    }
}
