package io.github.clacy44.creative.pipeline.template.plan.variety

import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.template.migasol
import io.github.clacy44.creative.pipeline.template.plan.compiler.proofCampaignOf
import io.github.clacy44.creative.pipeline.template.plan.model.LayoutPlan
import io.github.clacy44.creative.pipeline.template.plan.model.planShapes
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.PROOF_HERO
import io.github.clacy44.creative.pipeline.template.plan.richness.BUILT_IN_GROUP
import io.github.clacy44.creative.pipeline.template.plan.richness.CalibrationPlan
import io.github.clacy44.creative.pipeline.template.plan.richness.MODEL_GROUP
import io.github.clacy44.creative.pipeline.template.plan.richness.SYSTEM_GROUP
import io.github.clacy44.creative.pipeline.template.plan.richness.WORKED_GROUP
import io.github.clacy44.creative.pipeline.template.plan.richness.calibrationPlans
import java.util.Locale
import kotlin.math.floor
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Tag

private val campaign = proofCampaignOf(migasol)

/** The one campaign of the calibration: the words of the proof's own fixture, in English, with the proof's picture. */
private val content = campaign.copy.getValue("en").copy(hero = PROOF_HERO)

private val formats = builtInFormats()

/**
 * One plan of the calibration with its two signatures: [declared] reads the devices from the panels the plan writes,
 * which is how the signature's calibration was first made; [seen] reads them from the built documents, which is
 * what the studio uses.
 */
private class Signed(
    val plan: CalibrationPlan,
    val declared: PlanSignature,
    val seen: PlanSignature
)

/** One pair of plans and how far apart they are. */
private class PlanPair(
    val a: Signed,
    val b: Signed,
    val distance: Double
) {

    val label = "${a.plan.id} / ${b.plan.id}"
}

private fun declaredSignatureOf(plan: LayoutPlan): PlanSignature = signatureOf(
    plan,
    planShapes.associateWith { shape -> checkNotNull(plan.layouts[shape]).panels.mapNotNull { familyOf(it.shape) }.toSet() }
)

private val signed: List<Signed> by lazy {
    calibrationPlans().map { plan ->
        val seen = runBlocking { signatureOf(plan.accepted, formats, content, campaign.tokens, campaign.fonts) }

        Signed(plan, declaredSignatureOf(plan.accepted.plan), seen)
    }
}

private fun f(value: Double) = String.format(Locale.ROOT, "%.3f", value)

/** The [share] quantile of [values] by linear interpolation between neighbors. */
private fun quantileOf(values: List<Double>, share: Double): Double {
    val sorted = values.sorted()
    val at = share * (sorted.size - 1)
    val lower = floor(at).toInt()
    val upper = minOf(lower + 1, sorted.size - 1)

    return sorted[lower] + (at - lower) * (sorted[upper] - sorted[lower])
}

private fun spreadOf(name: String, pairs: List<PlanPair>): String {
    if (pairs.isEmpty())
        return "$name: no pairs"

    val values = pairs.map { it.distance }

    return "$name: ${pairs.size} pairs, min ${f(values.min())}, q25 ${f(quantileOf(values, 0.25))}, median ${f(quantileOf(values, 0.5))}, q75 ${f(quantileOf(values, 0.75))}, max ${f(values.max())}"
}

private fun pairsOf(plans: List<Signed>, reading: (Signed) -> PlanSignature): List<PlanPair> =
    plans.indices.flatMap { i ->
        (i + 1 until plans.size).map { j -> PlanPair(plans[i], plans[j], distanceOf(reading(plans[i]), reading(plans[j]))) }
    }

private fun report(name: String, reading: (Signed) -> PlanSignature): String {
    val model = signed.filter { it.plan.group == MODEL_GROUP }
    val all = pairsOf(model, reading)
    val siblings = all.filter { it.a.plan.jobId == it.b.plan.jobId }
    val across = all.filter { it.a.plan.jobId != it.b.plan.jobId }
    val sameFamily = across.filter { it.a.plan.family == it.b.plan.family }
    val otherFamily = across.filter { it.a.plan.family != it.b.plan.family }
    val jobs = model.groupBy { it.plan.jobId }.filterValues { it.size >= 2 }
    val byJob = jobs.map { (job, plans) -> job to pairsOf(plans, reading).minBy { it.distance } }
    val clearing = byJob.filter { it.second.distance >= MIN_SIBLING_DISTANCE }
    val groups = listOf(SYSTEM_GROUP, WORKED_GROUP, BUILT_IN_GROUP).map { group ->
        group + ": " + pairsOf(signed.filter { it.plan.group == group }, reading).joinToString("; ") { "${it.label} ${f(it.distance)}" }
    }

    return (
        listOf(
            "SIGNATURE CALIBRATION, reading: $name",
            "plans: ${model.size} model plans in ${model.groupBy { it.plan.jobId }.size} jobs; ${jobs.size} jobs have two or more; ${siblings.size} sibling pairs",
            spreadOf("all pairs", all),
            spreadOf("siblings (same job)", siblings),
            spreadOf("across jobs", across),
            spreadOf("across jobs, same family", sameFamily),
            spreadOf("across jobs, other family", otherFamily),
            "siblings under $MIN_SIBLING_DISTANCE: ${siblings.count { it.distance < MIN_SIBLING_DISTANCE }} of ${siblings.size}; under $MIN_SHOWN_DISTANCE: ${siblings.count { it.distance < MIN_SHOWN_DISTANCE }}",
            "across jobs under $MIN_SIBLING_DISTANCE: ${across.count { it.distance < MIN_SIBLING_DISTANCE }} of ${across.size}; under $MIN_SHOWN_DISTANCE: ${across.count { it.distance < MIN_SHOWN_DISTANCE }}",
            "jobs whose closest sibling pair clears $MIN_SIBLING_DISTANCE: ${clearing.size} of ${byJob.size}",
            "closest sibling pair of each job:"
        ) + byJob.sortedBy { it.second.distance }.map {
            "  ${it.first} (${jobs.getValue(it.first).size} plans): ${it.second.label} ${f(it.second.distance)} " +
                if (it.second.distance >= MIN_SIBLING_DISTANCE) "clears" else "UNDER"
        } + groups
        ).joinToString("\n")
}

private fun matrixOf(reading: (Signed) -> PlanSignature): String =
    pairsOf(signed, reading).joinToString("\n") { "D ${it.a.plan.id} ${it.b.plan.id} ${f(it.distance)}" }

private fun lineOf(plan: Signed): String {
    val layouts = plan.plan.accepted.plan.layouts

    return "SIG ${plan.plan.id} | ${plan.plan.group} | ${plan.plan.family} | job ${plan.plan.jobId} | typeSet=${plan.seen.typeSet} accent=${plan.seen.headlineAccent} | " +
        listOf(AspectClass.SQUARE, AspectClass.PORTRAIT, AspectClass.LANDSCAPE).joinToString(" | ") { shape ->
            val c = plan.seen.classes.getValue(shape)
            val own = checkNotNull(layouts[shape])

            "${shape.name.lowercase()}: ${c.place} ${f(c.share)} ${c.mask} ground=${c.ground} dev=${c.devices.sorted()} tone=${c.tone} align=${c.align} logo=${c.logo} btn=${c.buttonShape}/${c.buttonIcon} badge=${c.badge} bg=${own.background} panels=${own.panels.size}"
        }
}

/**
 * The measure of visible difference put to the stored plans: the distances between
 * every pair of the 51 plans a model wrote, within a job and across jobs, between the studio's own plans, and the
 * reading of the devices from the built documents beside the reading from the panels, which the first calibration's numbers
 * were made with. The thresholds are the first values and are not tuned here.
 */
@Tag("slow")
class SignatureCalibrationTest {
    private val model get() = signed.filter { it.plan.group == MODEL_GROUP }

    private val siblings get() = pairsOf(model, { it.declared }).filter { it.a.plan.jobId == it.b.plan.jobId }

    @Test
    fun `the stored plans are 64, 51 of them a model's, in 24 jobs of which 16 have two or more`() {
        assertEquals(64, signed.size)
        assertEquals(51, model.size)
        assertEquals(24, model.map { it.plan.jobId }.distinct().size)
        assertEquals(16, model.groupBy { it.plan.jobId }.count { it.value.size >= 2 })
        assertEquals(38, siblings.size)
    }

    @Test
    fun `with the devices read from the panels, 11 of the 38 sibling pairs are under the sibling threshold, as measured`() {
        assertEquals(11, siblings.count { it.distance < MIN_SIBLING_DISTANCE })
    }

    @Test
    fun `the near copies of the studio's systems are under the sibling threshold and the opposites over it, in both readings`() {
        val systems = signed.filter { it.plan.group == SYSTEM_GROUP }.associateBy { it.plan.id }

        for (reading in listOf<(Signed) -> PlanSignature>({ it.declared }, { it.seen })) {
            val calm = reading(systems.getValue("calm-round"))
            val red = reading(systems.getValue("red-geometric"))
            val flash = reading(systems.getValue("flash-script"))
            val tinted = reading(systems.getValue("tinted-field"))

            assertTrue(distanceOf(calm, red) < MIN_SIBLING_DISTANCE)
            assertTrue(distanceOf(flash, tinted) > MIN_SIBLING_DISTANCE)
        }
    }

    @Test
    fun `the numbers of both readings are printed`() {
        println(report("devices read from the built documents (seen)") { it.seen })
        println(report("devices read from the panels (declared; the first calibration's)") { it.declared })
        println(signed.joinToString("\n") { lineOf(it) })
        println("MATRIX seen\n" + matrixOf { it.seen })
        println("MATRIX declared\n" + matrixOf { it.declared })
        assertTrue(signed.isNotEmpty())
    }
}
