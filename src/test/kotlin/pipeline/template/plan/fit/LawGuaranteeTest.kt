package io.github.clacy44.creative.pipeline.template.plan.fit

import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.template.exampleFonts
import io.github.clacy44.creative.pipeline.template.plan.AcceptedPlan
import io.github.clacy44.creative.pipeline.template.plan.fill.HEADLINE_TOLERANCE
import io.github.clacy44.creative.pipeline.template.plan.fill.airyProblems
import io.github.clacy44.creative.pipeline.template.plan.fill.campaignMeter
import io.github.clacy44.creative.pipeline.template.plan.fill.smallHeadlineProblems
import io.github.clacy44.creative.pipeline.template.plan.mend.Mend
import io.github.clacy44.creative.pipeline.template.plan.mend.mendPictures
import io.github.clacy44.creative.pipeline.template.plan.model.planShapes
import io.github.clacy44.creative.pipeline.template.plan.proof.ProofCampaign
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.pictureProblems
import io.github.clacy44.creative.pipeline.template.plan.proof.proveTemplate
import io.github.clacy44.creative.pipeline.template.plan.rules.checkPlan
import java.nio.file.Files
import java.nio.file.Path
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Tag

/** Where what the guarantee found and did not blame on the stage is written (the tests run from the repository root). */
private val reportFile: Path = Path.of("build/law-fill/law-guarantee.txt")

/** What a plan comes to after the studio's order: the plan, the proof's findings and the picture mend's corrections. */
private class Ordered(
    val accepted: AcceptedPlan,
    val before: AcceptedPlan,
    val problems: List<String>,
    val mends: List<Mend>,
    /** The classes whose window the picture fit laid anew (the pack step): the words stage did not read them as they stand. */
    val relaid: Set<AspectClass>
)

/**
 * The classes whose headline the picture fit moves on purpose, pinned as they stand (which lays the window of a cut pack shot
 * anew, with the button in the words' column before the window narrows): the case, the size key, what the stage read as a share of its target and what the
 * studio's order ends with, each within [PIN_TOLERANCE]. The pack is shown whole before the headline's size, so the portrait's headline falls by a quarter.
 */
private class RelaidPin(val case: String, val key: String, val stage: Double, val final: Double)

private val relaidPins = listOf(
    RelaidPin("ref-2-navy migasol photograph", "social-portrait/en", 0.817, 0.612),
    RelaidPin("ref-2-navy migasol photograph", "social-portrait/es-MX", 0.730, 0.612),
    RelaidPin("ref-2-navy migasol photograph", "half-page/es-MX", 0.868, 1.019)
)

/** How far a pinned share may lie from what is measured. */
private const val PIN_TOLERANCE = 0.01

/** The share of what the stage read that the headline of a class the fit laid anew keeps at least: a relay that costs more comes back to a person (the navy portrait keeps 0.749). */
private const val RELAID_KEEP = 0.70


/**
 * The guarantee of the fit of the words: every case of the four references on both brands, with the photograph and with
 * the cut-out product, goes through the studio's order (mendPlan, fitLawWords, fitPlan, mendPictures) and comes out with a plan that
 * passes the written rules, no airy shape, no small headline that the same order without the fit did not have (a share the product
 * guard refuses leaves the headline small, and a hidden product is worse than a small headline), and a proof with no finding that the plan as given, put through the
 * same order without the fit, did not have (the proof holds the text-overflow and copy-spacing checks of every size, in both copy
 * cases; the findings the plan has without the fit, which are in the strip and the wide that the fit does not decide, are written
 * to build/law-fill/law-guarantee.txt). At every size the final headline is what the stage read at the cells it kept, unless the
 * picture mend changed that class; where it did, the reach rule holds on the final template, or the reach is within REACH_SLACK of what the plan as given reached.
 * A class whose window the picture fit laid anew counts as changed too (a pack shot is never cut, the window is laid anew with the
 * button in the words' column before it narrows): its headline is compared after the fit, must keep [RELAID_KEEP] of what the stage read, and the three
 * relays of the navy photograph are pinned as they stand ([relaidPins]).
 */
@Tag("slow")
class LawGuaranteeTest {
    private fun ordered(case: WordsCase, fitted: Boolean): Ordered {
        val content = case.copy.getValue("en")
        val start = if (fitted) fitLawWords(case.given, case.meter()).accepted else case.given
        val placed = fitPlan(start, case.formats, content, case.brand.tokens, exampleFonts, case.pictures)
        val faults = pictureProblems(placed.accepted.template, case.formats, content, case.brand.tokens, exampleFonts, case.pictures)

        val mended = if (faults.isEmpty()) {
            null
        } else {
            mendPictures(placed.accepted, case.formats, content, case.brand.tokens, exampleFonts, case.pictures)
        }

        val accepted = mended?.accepted ?: placed.accepted
        val campaign = ProofCampaign(case.brand.tokens, exampleFonts, wordsLocales, emptyList(), case.copy)

        val problems = runBlocking { proveTemplate(accepted.template, campaign) }.problems

        return Ordered(accepted, placed.accepted, problems, mended?.mends.orEmpty(), placed.mends.mapNotNull { it.shape }.toSet())
    }

    /** The shape and the size a small-headline sentence is about, so that the same finding is told with different figures. */
    private fun sizeOf(sentence: String): String =
        Regex("^(\\S+): .*? at the (\\S+) size").find(sentence)?.groupValues?.drop(1)?.joinToString(" ") ?: sentence

    @Test
    fun `every reference on both brands comes out of the studio's order clean, with the headline the stage measured`() {
        val failures = mutableListOf<String>()
        val report = StringBuilder()
        val pinned = mutableSetOf<Pair<String, String>>()

        for (case in wordsCases()) {
            val meter = case.meter()
            val fit = fitLawWords(case.given, meter)
            val order = ordered(case, fitted = true)
            val without = ordered(case, fitted = false)
            val accepted = order.accepted
            val plain = campaignMeter(case.formats, case.copy, case.brand.tokens, exampleFonts)

            failures += checkPlan(accepted.plan).map { "${case.name} rules: $it" }
            failures += (order.problems - without.problems.toSet()).map { "${case.name} proof: $it" }
            failures += airyProblems(accepted.plan).map { "${case.name} airy: $it" }
            val smallWithout = smallHeadlineProblems(without.accepted, plain).map { sizeOf(it) }.toSet()
            val small = smallHeadlineProblems(accepted, plain)

            failures += small.filter { sizeOf(it) !in smallWithout }.map { "${case.name} small headline: $it" }
            small.filter { sizeOf(it) in smallWithout }.forEach { report.appendLine("  small headline as without the fit: $it") }
            report.appendLine("${case.name}: the proof has ${order.problems.size} findings, ${without.problems.size} without the fit")
            order.problems.filter { it in without.problems }.forEach { report.appendLine("  as without the fit: $it") }
            order.mends.forEach { report.appendLine("  picture mend ${it.shape} ${it.kind}: ${it.sentence}") }

            for (shape in planShapes) {
                val changed = accepted.plan.layouts[shape] != order.before.plan.layouts[shape]
                val line = fit.lines.firstOrNull { it.shape == shape }
                val stage = meter.read(fit.accepted.template, shape).filter { !it.key.endsWith(LIMIT_SUFFIX) }.associateBy { it.key }

                for (reading in meter.read(accepted.template, shape).filter { !it.key.endsWith(LIMIT_SUFFIX) }) {
                    val read = stage.getValue(reading.key)

                    if (shape in order.relaid) {
                        // the fit laid this window anew; the headline is compared after the fit, and may not fall below the share the pack step costs at most.
                        if (reading.headline < RELAID_KEEP * read.headline)
                            failures += "${case.name} ${reading.key}: the fit laid the window anew and the headline is ${reading.headline}, under ${RELAID_KEEP} of the ${read.headline} the stage read"

                        relaidPins.firstOrNull { it.case == case.name && it.key == reading.key }?.let { pin ->
                            pinned += pin.case to pin.key
                            val stageShare = read.headline / reading.target(shape)
                            val finalShare = reading.headline / reading.target(shape)

                            if (abs(stageShare - pin.stage) > PIN_TOLERANCE || abs(finalShare - pin.final) > PIN_TOLERANCE)
                                failures += "${case.name} ${reading.key}: the stage read $stageShare and the fit ends with $finalShare, pinned ${pin.stage} and ${pin.final}"
                        }
                    } else if (!changed && abs(reading.headline - read.headline) > HEADLINE_TOLERANCE)
                        failures += "${case.name} ${reading.key}: the headline is ${reading.headline}, the stage read ${read.headline}"

                    if (changed) {
                        val reach = reading.headline / reading.target(shape)
                        val fell = "headline ${read.headline} to ${reading.headline}, reach $reach"
                        report.appendLine("  $shape changed by the picture mend: ${reading.key} $fell")
                        val given = meter.read(case.given.template, shape).first { it.key == reading.key }
                        val givenReach = given.headline / given.target(shape)
                        val short = line != null && reach < WORDS_REACH && reach < givenReach - REACH_SLACK && reading.key !in line.fixed

                        if (line != null && line.chosen != line.given && short)
                            failures += "${case.name} ${reading.key}: after the picture mend the reach is $reach, the plan as given reached $givenReach"
                    }
                }
            }
        }

        Files.createDirectories(reportFile.parent)
        Files.writeString(reportFile, report.toString())
        assertEquals(relaidPins.map { it.case to it.key }.toSet(), pinned, "positive control: every pinned relaid row was measured")
        assertEquals(emptyList(), failures)
    }
}
