package io.github.clacy44.creative.pipeline.template.plan.richness

import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.template.migasol
import io.github.clacy44.creative.pipeline.template.plan.compiler.proofCampaignOf
import io.github.clacy44.creative.pipeline.template.plan.concept.planTypeWord
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.PROOF_HERO
import io.github.clacy44.creative.studio.design.RICHNESS_STEP
import java.util.Locale
import kotlin.math.floor
import kotlin.system.measureTimeMillis
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Tag

/** The job id the oldest stored plans carry: no job is known, so no two of them are siblings. */
private const val NO_JOB = "not recorded"

/** One plan of the calibration with its richness and the milliseconds one scoring took. */
private class Scored(
    val plan: CalibrationPlan,
    val richness: PlanRichness,
    val millis: Long
)

private val campaign = proofCampaignOf(migasol)

/** The one campaign of the calibration: the words of the proof's own fixture, in English, with the proof's picture. */
private val content = campaign.copy.getValue("en").copy(hero = PROOF_HERO)

private val formats = builtInFormats()

private fun scoreOf(plan: CalibrationPlan): Scored {
    var richness: PlanRichness? = null
    val millis = measureTimeMillis {
        richness = runBlocking { richnessOf(plan.accepted, formats, content, campaign.tokens, campaign.fonts) }
    }

    return Scored(plan, checkNotNull(richness), millis)
}

/** Every plan of the calibration scored once for the whole class, and the table printed. */
private val scores: List<Scored> by lazy {
    val scored = calibrationPlans().map { scoreOf(it) }
    println(tableOf(scored))

    scored
}

private fun f(value: Double) = String.format(Locale.ROOT, "%.3f", value)

private fun tableOf(scored: List<Scored>): String {
    val header = "id | group | family | pv | R | standard | gain | " +
        AspectClass.entries.joinToString(" ") { it.name.lowercase() } +
        " | " + RichnessTerm.entries.joinToString(" ") { it.name.lowercase() } + " | ms"
    val rows = scored.map { s ->
        val classes = AspectClass.entries.joinToString(" ") { c -> s.richness.classes[c]?.let { f(it) } ?: "-----" }
        val terms = RichnessTerm.entries.joinToString(" ") { f(s.richness.terms.getValue(it)) }

        "${s.plan.id} | ${s.plan.group} | ${s.plan.family} | ${s.plan.promptVersion ?: "-"} | ${f(s.richness.richness)} | ${f(s.richness.standard)} | ${f(s.richness.gain)} | $classes | $terms | ${s.millis}"
    }
    val times = scored.map { it.millis.toDouble() }
    val timing = "scoring of 17 builds and of the standard design (34 builds): first ${scored.first().millis} ms, median ${medianOf(times).toLong()} ms, max ${times.max().toLong()} ms (the first includes warming up)"

    return (listOf("RICHNESS CALIBRATION (${scored.size} plans)", header) + rows + quantilesOf(scored) + o6Facts(scored) + timing)
        .joinToString("\n")
}

private fun quantilesOf(scored: List<Scored>): List<String> = listOf(
    "R" to scored.map { it.richness.richness },
    "gain" to scored.map { it.richness.gain }
).map { (name, values) ->
    "quantiles of $name over all ${values.size} plans: " +
        listOf(0.10, 0.35, 0.40, 0.65, 0.70).joinToString(" ") { "q${(it * 100).toInt()}=${f(quantileOf(values, it))}" }
}

/** The facts the calibration prints: the spread of the gain of the model's plans and the jobs richness decides. */
private fun o6Facts(scored: List<Scored>): List<String> {
    val model = scored.filter { it.plan.group == MODEL_GROUP }
    val gains = model.map { it.richness.gain }
    val jobs = model.filter { it.plan.jobId != NO_JOB }.groupBy { it.plan.jobId }.filterValues { it.size >= 2 }
    val decided = jobs.values.count { plans ->
        val best = plans.map { it.richness.gain }.sortedDescending()

        best[0] - best[1] >= RICHNESS_STEP - 1e-9
    }

    return listOf(
        "gain over the ${gains.size} model plans: q25=${f(quantileOf(gains, 0.25))} median=${f(medianOf(gains))} q75=${f(quantileOf(gains, 0.75))} interquartile range=${f(quantileOf(gains, 0.75) - quantileOf(gains, 0.25))} min=${f(gains.min())} max=${f(gains.max())}",
        "richness decides in $decided of ${jobs.size} jobs (jobs with two or more stored plans and a recorded job id; ${model.count { it.plan.jobId == NO_JOB }} plans have no recorded job; a job is decided when the best gain leads the second by at least $RICHNESS_STEP)"
    )
}

/** The [share] quantile of [values] by linear interpolation between neighbors. */
private fun quantileOf(values: List<Double>, share: Double): Double {
    val sorted = values.sorted()
    val at = share * (sorted.size - 1)
    val lower = floor(at).toInt()
    val upper = minOf(lower + 1, sorted.size - 1)

    return sorted[lower] + (at - lower) * (sorted[upper] - sorted[lower])
}

private fun medianOf(values: List<Double>): Double = quantileOf(values, 0.5)

/**
 * The orderings a richness score must keep before it may choose between designs (as restated
 * after the first calibration). The plans are scored once; a printed table of every plan opens the output. If an ordering
 * fails, the weights and the thresholds are not tuned: the table goes to a reviewer.
 */
@Tag("slow")
class RichnessCalibrationTest {
    private fun group(name: String) = scores.filter { it.plan.group == name }

    private fun text(scored: Scored) = "${scored.plan.id}: R ${scored.richness.richness}, gain ${scored.richness.gain}"

    @Test
    fun `all 64 plans are scored, 51 of them written by a model`() {
        assertEquals(64, scores.size)
        assertEquals(51, group(MODEL_GROUP).size)
        assertEquals(4, group(SYSTEM_GROUP).size)
        assertEquals(4, group(WORKED_GROUP).size)
        assertEquals(4, group(BUILT_IN_GROUP).size)
    }

    @Test
    fun `the gain of a built-in plan over its own standard is nothing`() {
        for (plan in group(BUILT_IN_GROUP))
            assertEquals(0.0, plan.richness.gain, 1e-9, text(plan))
    }

    @Test
    fun `a standard scored once and passed in gives the same richness and gain as the call that scores it`() {
        val own = scores.first { it.plan.group == SYSTEM_GROUP }
        val accepted = own.plan.accepted
        val standard = runBlocking {
            standardRichnessOf(planTypeWord(accepted.plan.type), formats, content, campaign.tokens, campaign.fonts)
        }
        val passedIn = runBlocking { richnessOf(accepted, formats, content, campaign.tokens, campaign.fonts, standard) }

        assertEquals(own.richness.standard, standard, 1e-9)
        assertEquals(own.richness.richness, passedIn.richness, 1e-9)
        assertEquals(own.richness.gain, passedIn.gain, 1e-9)
    }

    @Test
    fun `the gain of each of the four system plans is at least one step`() {
        val failures = group(SYSTEM_GROUP).filter { it.richness.gain < RICHNESS_STEP - 1e-9 }.map { text(it) }

        println("system plan gains: " + group(SYSTEM_GROUP).joinToString("; ") { "${it.plan.id} ${f(it.richness.gain)}" })
        assertEquals(emptyList(), failures)
    }

    @Test
    fun `the gain of each worked plan is above nothing`() {
        val failures = group(WORKED_GROUP).filter { it.richness.gain <= 0.0 }.map { text(it) }

        println("worked plan gains: " + group(WORKED_GROUP).joinToString("; ") { "${it.plan.id} ${f(it.richness.gain)}" })
        assertEquals(emptyList(), failures)
    }

    @Test
    fun `taking out every device lowers the richness when one is seen and leaves it when none is`() {
        val margins = mutableListOf<String>()
        val failures = scores.filter { it.plan.accepted.plan.deviceCount() > 0 }.mapNotNull { s ->
            val seen = seenDeviceCount(s.plan.accepted, formats, content, campaign.tokens, campaign.fonts)
            val plain = uncheckedPlan(s.plan.accepted.plan.withoutDevices(), s.plan.id)
            val without = scoreOf(CalibrationPlan(s.plan.id, s.plan.group, plain)).richness.richness
            val margin = s.richness.richness - without
            margins += "${s.plan.id} seen=$seen with=${f(s.richness.richness)} without=${f(without)} margin=${f(margin)}"

            when {
                seen > 0 && without < s.richness.richness -> null
                seen == 0 && without == s.richness.richness -> null
                else -> "${s.plan.id}: $seen devices seen, ${s.richness.richness} with, $without without"
            }
        }

        println("device margins (" + margins.size + " plans with a device panel):\n" + margins.joinToString("\n"))
        assertEquals(emptyList(), failures)
    }

    @Test
    fun `each system plan scores above the same plan without its banner devices`() {
        val margins = mutableListOf<String>()
        val failures = group(SYSTEM_GROUP).mapNotNull { s ->
            val bare = uncheckedPlan(s.plan.accepted.plan.copy(banners = null), s.plan.id)
            val without = scoreOf(CalibrationPlan(s.plan.id, s.plan.group, bare)).richness.richness
            margins += "${s.plan.id} with=${f(s.richness.richness)} without=${f(without)} margin=${f(s.richness.richness - without)}"

            if (s.richness.richness > without) null else "${s.plan.id}: ${s.richness.richness} with, $without without"
        }

        println("banner device margins:\n" + margins.joinToString("\n"))
        assertEquals(emptyList(), failures)
    }

    @Test
    fun `in each family the plans of prompt versions 5 to 8 have a higher median than those of versions 1 to 4`() {
        val model = group(MODEL_GROUP)
        val facts = mutableListOf<String>()
        val failures = model.map { it.plan.family }.distinct().mapNotNull { family ->
            val own = model.filter { it.plan.family == family }
            val early = own.filter { it.plan.promptVersion in 1..4 }.map { it.richness.richness }
            val late = own.filter { it.plan.promptVersion in 5..8 }.map { it.richness.richness }

            if (early.isEmpty() || late.isEmpty())
                return@mapNotNull null

            facts += "$family: versions 1 to 4 median ${f(medianOf(early))} (${early.size} plans), versions 5 to 8 ${f(medianOf(late))} (${late.size} plans)"

            if (medianOf(late) > medianOf(early)) null else facts.last()
        }

        println("family medians:\n" + facts.joinToString("\n"))
        assertEquals(emptyList(), failures)
    }

    @Test
    fun `the spread of the gain among the stored model plans is printed and asserts nothing`() {
        assertTrue(scores.any { it.plan.group == MODEL_GROUP })
    }
}
