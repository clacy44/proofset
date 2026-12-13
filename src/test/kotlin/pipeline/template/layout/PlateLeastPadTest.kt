package io.github.clacy44.creative.pipeline.template.layout

import io.github.clacy44.creative.pipeline.document.CreativeDocument
import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.format.Format
import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.render.Box
import io.github.clacy44.creative.pipeline.render.color.BrandTokens
import io.github.clacy44.creative.pipeline.template.CreativeContent
import io.github.clacy44.creative.pipeline.template.Template
import io.github.clacy44.creative.pipeline.template.exampleFonts
import io.github.clacy44.creative.pipeline.template.galleryBrands
import io.github.clacy44.creative.pipeline.template.larkwell
import io.github.clacy44.creative.pipeline.template.plan.codec.PlanForm
import io.github.clacy44.creative.pipeline.template.plan.codec.PlanResult
import io.github.clacy44.creative.pipeline.template.plan.codec.decodePlan
import io.github.clacy44.creative.pipeline.template.plan.compiler.compilePlan
import io.github.clacy44.creative.pipeline.template.plan.concept.roleColorsOf
import io.github.clacy44.creative.pipeline.template.plan.direct.law.DirectionCampaign
import io.github.clacy44.creative.pipeline.template.plan.direct.law.expandDirection
import io.github.clacy44.creative.pipeline.template.plan.fit.strideon
import io.github.clacy44.creative.pipeline.template.plan.model.LayoutPlan
import io.github.clacy44.creative.pipeline.template.plan.model.PictureKind
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.heroSubject
import java.nio.file.Files
import java.nio.file.Path
import kotlin.math.min
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

private val recordedDesigns = listOf(
    "live-strideon-diagonal-surge",
    "live-strideon-full-trail-poster",
    "live-strideon-crisp-trail-split",
    "live-larkwell-deep-scrim-corner",
    "live-larkwell-warm-arc-script",
    "live-summer-refresh-angled-brush-cut",
    "live-summer-refresh-deep-scrim-corner",
    "live-summer-refresh-full-frame-tide",
    "live-summer-refresh-strip",
    "live-summer-refresh-warm-arc-script"
)

/** px: how far a measure may differ and still be the same. */
private const val MEASURE = 0.05

/** The logo's least height in px, the height under which a logo is never drawn. */
private const val LEAST_LOGO_HEIGHT = 16.0

/** The least share of a plate's height that a corner of a design that is not square keeps. */
private const val LEAST_CORNER_SHARE = 0.25

/** The sizes whose plate keeps less than the least padding, with what stands in the way; each tells the plate's sentence, and a size that is not here fails the test. */
private const val HEADLINE_SMALLER = "a line of words stands under the plate at its gap, and the trial that moves the words down by the least padding is refused because the headline would be set smaller"
private const val LEGAL_LEFT_OUT = "the frame is full, so both trials that give the plate its padding are refused: the words would move and the legal line would be left out"
private const val ROOM_REFUSED = "the trial that seats the logo inward is refused because the words would move"
private const val LEAST_HEIGHT = "the logo is at its least height"

private val namedCuts = mapOf(
    "live-strideon-diagonal-surge social-landscape" to HEADLINE_SMALLER,
    "live-strideon-diagonal-surge widescreen" to HEADLINE_SMALLER,
    "live-strideon-full-trail-poster social-square" to HEADLINE_SMALLER,
    "live-strideon-diagonal-surge medium-rectangle" to LEGAL_LEFT_OUT,
    "live-strideon-full-trail-poster medium-rectangle" to LEGAL_LEFT_OUT,
    "live-strideon-crisp-trail-split wide-skyscraper" to ROOM_REFUSED,
    "live-strideon-crisp-trail-split skyscraper" to ROOM_REFUSED,
    "live-strideon-diagonal-surge mobile-banner" to LEAST_HEIGHT,
    "live-strideon-diagonal-surge large-mobile-banner" to LEAST_HEIGHT,
    "live-strideon-full-trail-poster mobile-banner" to LEAST_HEIGHT,
    "live-strideon-full-trail-poster large-mobile-banner" to LEAST_HEIGHT
)

/** How many sizes are named. */
private const val NAMED_CUT_COUNT = 11

/** A plate keeps its least padding on every side, its gap from the button, and its design's corners, at every size of the recorded designs. */
class PlateLeastPadTest {
    private val brand = galleryBrands.first { it.id == "strideon" }
    private val strideonContent = brand.content(brand.productIds.first(), "en").copy(heroSubject = strideon.first().facts.heroSubject())
    private val larkwellContent = larkwell.content(larkwell.products.first(), "en")
    private val formats = builtInFormats()

    private class Drawn(val label: String, val document: CreativeDocument, val plate: Layer.Shape, val logo: Layer.Logo)

    /** The saved design with its own wide and strip layouts as the laws write them, as the proof judges it. */
    private fun templateOf(name: String, tokens: BrandTokens): Template {
        val stored = Files.readString(Path.of("src/test/resources/layout-live/$name.json"))
        val plan = assertIs<PlanResult.Ok<LayoutPlan>>(decodePlan(stored, PlanForm.STORED)).value
        val direction = plan.direction ?: return assertIs<PlanResult.Ok<Template>>(compilePlan(plan, name)).value
        val campaign = DirectionCampaign(plan.name, plan.idea, plan.type, PictureKind.SCENE, roleColorsOf(tokens), true)
        val expanded = expandDirection(direction, campaign).plan
        val own = plan.copy(layouts = plan.layouts.copy(wide = expanded.layouts.wide, strip = expanded.layouts.strip))

        return assertIs<PlanResult.Ok<Template>>(compilePlan(own, name)).value
    }

    private fun finishedPlates(): List<Drawn> = recordedDesigns.flatMap { name ->
        val ofStrideon = name.startsWith("live-strideon")
        val tokens = if (ofStrideon) brand.tokens else larkwell.tokens
        val content: CreativeContent = if (ofStrideon) strideonContent else larkwellContent
        val template = templateOf(name, tokens)

        formats.mapNotNull { format: Format ->
            val document = (buildDocumentFinished(template, format, content, tokens, exampleFonts) as? BuildResult.Built)?.document ?: return@mapNotNull null
            val plate = document.layers.firstOrNull { it.slot == "logo-plate" } as? Layer.Shape ?: return@mapNotNull null
            val logo = document.layers.first { it is Layer.Logo } as Layer.Logo

            Drawn("$name ${format.id}", document, plate, logo)
        }
    }

    private val drawn by lazy { finishedPlates() }

    private fun padsOf(plate: Layer.Shape, logo: Layer.Logo): List<Double> =
        listOf(logo.x - plate.x, logo.y - plate.y, plate.x + plate.width - logo.x - logo.width, plate.y + plate.height - logo.y - logo.height)

    @Test
    fun `a plate keeps the least padding on every side at every size, except the counted cases that are named with what stands in the way, and each of those tells its sentence`() {
        val under = mutableMapOf<String, Drawn>()

        for (one in drawn) {
            val box = Box(one.logo.x, one.logo.y, one.logo.width, one.logo.height)
            val least = listOf(leastPlateReach(box), leastPlatePadY(box), leastPlateReach(box), leastPlatePadY(box))

            if (padsOf(one.plate, one.logo).zip(least).any { (pad, wanted) -> pad < wanted - MEASURE })
                under[one.label] = one
        }

        val told = under.filterValues { one ->
            val note = one.document.origin?.plateNote.orEmpty()

            PLATE_EDGE_NOTE in note || PLATE_WORDS_NOTE in note || PLATE_PRODUCT_NOTE in note
        }
        val atLeastHeight = under.filterValues { it.logo.height <= LEAST_LOGO_HEIGHT + MEASURE }.keys

        assertTrue(drawn.size >= 40, "positive control: ${drawn.size} plates are drawn")
        assertEquals(namedCuts.size, NAMED_CUT_COUNT, "the list names $NAMED_CUT_COUNT cases")
        assertEquals(namedCuts.keys.sorted(), under.keys.sorted(), "the sizes whose plate keeps less than the least padding, against the named list")
        assertEquals(under.keys.sorted(), told.keys.sorted(), "each of them tells the sentence that is true of it")
        assertEquals(namedCuts.filterValues { it == LEAST_HEIGHT }.keys.sorted(), atLeastHeight.sorted(), "the logo is at its least height exactly where the list says so")
    }

    @Test
    fun `a plate stands at its gap from the button at every size that draws both`() {
        var pairs = 0
        val faults = mutableListOf<String>()

        for (one in drawn) {
            val gap = one.document.plateButtonGap() ?: continue
            val floor = plateWordsGap(min(one.document.artboard.width, one.document.artboard.height).toDouble())
            pairs++

            if (gap < floor - PLATE_TOLERANCE)
                faults += "${one.label}: the plate stands %.1f px from the button, under its gap of $floor px".format(gap)
        }

        assertTrue(pairs >= 40, "positive control: a plate and a button are drawn together at $pairs sizes")
        assertEquals(emptyList(), faults)
    }

    @Test
    fun `a design that is not square never draws a plate whose corner is under a quarter of its height`() {
        val rounded = drawn.filter { it.plate.cornerRadius > 0.0 }
        val under = rounded.filter { it.plate.cornerRadius < LEAST_CORNER_SHARE * it.plate.height - MEASURE }.map { it.label }

        assertTrue(rounded.size >= 20, "positive control: ${rounded.size} plates have corners")
        assertEquals(emptyList(), under, "the plates whose corner is under a quarter of their height")
    }
}
