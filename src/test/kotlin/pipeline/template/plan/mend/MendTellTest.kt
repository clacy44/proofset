package io.github.clacy44.creative.pipeline.template.plan.mend

import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.template.Template
import io.github.clacy44.creative.pipeline.template.exampleBrands
import io.github.clacy44.creative.pipeline.template.exampleFonts
import io.github.clacy44.creative.pipeline.template.plan.AcceptedPlan
import io.github.clacy44.creative.pipeline.template.plan.codec.PlanResult
import io.github.clacy44.creative.pipeline.template.plan.compiler.compilePlan
import io.github.clacy44.creative.pipeline.template.plan.direct.law.DirectionCampaign
import io.github.clacy44.creative.pipeline.template.plan.direct.law.expandDirection
import io.github.clacy44.creative.pipeline.template.plan.fit.clearFullPhotographs
import io.github.clacy44.creative.pipeline.template.plan.fit.directedAnswerOf
import io.github.clacy44.creative.pipeline.template.plan.fit.fitLawWords
import io.github.clacy44.creative.pipeline.template.plan.fit.lawWordsMeter
import io.github.clacy44.creative.pipeline.template.plan.compiler.withShape
import io.github.clacy44.creative.pipeline.template.plan.model.LayoutPlan
import io.github.clacy44.creative.pipeline.template.plan.model.LogoCorner
import io.github.clacy44.creative.pipeline.template.plan.model.PictureKind
import io.github.clacy44.creative.pipeline.template.plan.model.PlanType
import io.github.clacy44.creative.pipeline.template.plan.model.planShapes
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.Frac
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.LabeledFacts
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.PictureFacts
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue
import org.junit.jupiter.api.Tag

/** The sentence of the fit's own mend for a window it lays anew (PackWindowFit.kt). */
private const val RELAID = "so that the whole product shows"

/** A scene's located box as the live run stored it: [ymin, xmin, ymax, xmax] in thousandths of the photograph. */
private fun located(label: String, ymin: Int, xmin: Int, ymax: Int, xmax: Int): LabeledFacts {
    val box = Frac(xmin / 1000.0, ymin / 1000.0, (xmax - xmin) / 1000.0, (ymax - ymin) / 1000.0)

    return LabeledFacts(label, "hero/$label", PictureFacts(2048, 2048, PictureKind.SCENE, box, null))
}

/** Strideon (as a live run recorded it): two scene photographs; product 2 is wider than a skyscraper's window shows. */
private val strideon = listOf(located("product 1", 375, 458, 595, 556), located("product 2", 356, 300, 656, 767))

/**
 * What the picture mend tells when it fits the plan again after its mends (PlanMend.kt): every window that the refit lays anew is told
 * as the fit itself tells it, once, after the mends before it, and a window that stays as it was tells nothing. The recorded first
 * answers of the Strideon run, with the logo taken to each corner, give plans where a mend of the logo is followed by a refit.
 */
@Tag("slow")
class MendTellTest {
    private val brand = exampleBrands.first()
    private val product = brand.products.first()
    private val formats = builtInFormats()
    private val content = brand.content(product, "en")

    /** The plan of the recorded answer [name] as the judging takes it to the fit of the windows. */
    private fun worded(name: String): LayoutPlan {
        val answer = directedAnswerOf("/known-products/$name.json")
        val campaign = DirectionCampaign(answer.name, answer.idea, PlanType.DIAGONAL, PictureKind.SCENE)
        val corrected = mendPlan(expandDirection(answer.direction, campaign).plan).plan
        val first = assertIs<PlanResult.Ok<Template>>(compilePlan(corrected, "tell-$name")).value
        val meter = lawWordsMeter(formats, mapOf("en" to content), brand.tokens, exampleFonts, strideon)
        val words = fitLawWords(AcceptedPlan(corrected, first), meter).accepted

        return clearFullPhotographs(words, formats, content, brand.tokens, exampleFonts, strideon).accepted.plan
    }

    private fun withLogoAt(plan: LayoutPlan, corner: LogoCorner): LayoutPlan =
        planShapes.fold(plan) { acc, shape -> acc.withShape(shape) { it.copy(logo = it.logo.copy(place = corner)) } }

    @Test
    fun `a mend that is followed by a refit that lays a window anew tells the window once, after the mend, and a window that stays tells nothing`() {
        var followed = 0

        for (name in listOf("strideon-1", "strideon-2", "strideon-3", "gstrideon-1", "gstrideon-2"))
            for (corner in LogoCorner.entries) {
                val plan = withLogoAt(worded(name), corner)
                val template = (compilePlan(plan, "tell-$name") as? PlanResult.Ok<Template>)?.value ?: continue
                val accepted = AcceptedPlan(plan, template)
                val made = mendPictures(accepted, formats, content, brand.tokens, exampleFonts, strideon) ?: continue

                val relaid = made.mends.filter { it.kind == MendKind.WINDOW_CUT && RELAID in it.sentence }
                val changed = planShapes.filter { shape ->
                    made.accepted.plan.layouts[shape]?.picture?.area != plan.layouts[shape]?.picture?.area
                }
                val label = "$name at $corner: " + made.mends.map { (it.shape?.name ?: "-") + " " + it.kind + " " + it.sentence.take(60) }

                assertEquals(relaid.size, relaid.map { it.shape to it.sentence }.distinct().size, "each window is told once: $label")
                assertTrue(relaid.all { it.shape in changed }, "a window that stays as it was tells nothing: $label")
                val rung = made.mends.indexOfFirst { it.kind == MendKind.LOGO_MOVED }

                if (rung >= 0 && relaid.isNotEmpty()) {
                    followed++
                    assertTrue(made.mends.indexOf(relaid.first()) > rung, "the window follows the mend that came before it: $label")
                }
            }

        assertTrue(followed > 0, "positive control: some mend of a logo is followed by a refit that lays a window anew")
    }
}
