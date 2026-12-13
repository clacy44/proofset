package io.github.clacy44.creative.pipeline.template.plan.proof.ground

import io.github.clacy44.creative.pipeline.format.Format
import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.template.ExampleBrand
import io.github.clacy44.creative.pipeline.template.Template
import io.github.clacy44.creative.pipeline.template.builtInTemplates
import io.github.clacy44.creative.pipeline.template.exampleBrands
import io.github.clacy44.creative.pipeline.template.layout.BuildResult
import io.github.clacy44.creative.pipeline.template.layout.buildDocument
import io.github.clacy44.creative.pipeline.template.layout.layoutClassOf
import io.github.clacy44.creative.pipeline.template.limitCopy
import io.github.clacy44.creative.pipeline.template.plan.AcceptedPlan
import io.github.clacy44.creative.pipeline.template.plan.acceptPlan
import io.github.clacy44.creative.pipeline.template.plan.codec.PlanResult
import io.github.clacy44.creative.pipeline.template.plan.compiler.compiled
import io.github.clacy44.creative.pipeline.template.plan.compiler.proofCampaignOf
import io.github.clacy44.creative.pipeline.template.plan.compiler.readPlan
import io.github.clacy44.creative.pipeline.template.plan.compiler.typedTemplate
import io.github.clacy44.creative.pipeline.template.plan.model.TypeSet
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.PROOF_HERO
import io.github.clacy44.creative.pipeline.template.plan.systemPlanIds
import java.nio.file.Files
import java.nio.file.Path
import java.util.Locale
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Tag

private const val SYSTEMS_FOLDER = "src/main/resources/layouts/systems"

private const val BUILT_IN_FOLDER = "src/main/resources/layouts/built-in"

private const val TABLE = "build/ground-calibration.txt"

/** The four family templates that the plans of the studio are drawn from. */
private val FAMILIES = setOf("arch", "diagonal", "fullbleed", "orbit")

/**
 * What one text measured at one size, in one build: the template it was built from ([template]), the brand, the size and
 * the measure itself.
 */
private class Seen(
    val template: String,
    val brand: String,
    val format: Format,
    val measure: WordsGroundMeasure
)

private fun ratio(value: Double): String = String.format(Locale.ROOT, "%.1f", value)

private fun sizeOf(format: Format) = "${format.name} ${format.width}x${format.height}"

/**
 * Every text of [template] at every preset size, in every language of [brand], with the campaign's own copy and with
 * copy at the limits: what the ground measure says of it (the measure alone, with no exemption of any class).
 */
private fun seenIn(name: String, template: Template, brand: ExampleBrand): List<Seen> {
    val campaign = proofCampaignOf(brand)

    return buildList {
        for (format in builtInFormats())
            for (locale in campaign.locales)
                for (limit in listOf(false, true)) {
                    val own = campaign.copy.getValue(locale).copy(hero = PROOF_HERO)
                    val content = if (limit) limitCopy(own) else own
                    val built = assertIs<BuildResult.Built>(buildDocument(template, format, content, campaign.tokens, campaign.fonts), "$name ${sizeOf(format)}")
                    val measures = wordsGroundMeasures(built.document, campaign.tokens, campaign.fonts, layoutClassOf(template, format), sizeOf(format))
                    measures.mapTo(this) { Seen(name, brand.id, format, it) }
                }
    }
}

/**
 * The collisions of stated colors that the ground measure found and that are known: the
 * words of a text have less contrast than their size needs against a color a shape or a line puts under them. They are
 * defects, and the measure is right about them; each is pinned with its value. A new collision fails this test, and so
 * does a fixed one, until its entry is removed here. The wide banners of the flash-script system plan are removed with
 * the exemption of the wide and strip classes (the banner laws of the system); the two family entries are removed by the
 * design ladder or by a fix of the template.
 */
private val knownCollisions = listOf(
    "family arch kicker | Square social 1080x1080 | eyebrow | under the sun halo | 3.8 to 1, needs 4.5",
    "family diagonal poster | Vertical story 1080x1920 | eyebrow | under the stripe | 1.0 to 1, needs 3.0",
    "family diagonal script | Vertical story 1080x1920 | eyebrow | under the stripe | 1.0 to 1, needs 3.0",
    "family orbit caps | Portrait social 1080x1350 | eyebrow | under the orbit ring | 2.2 to 1, needs 3.0",
    "family orbit editorial | Portrait social 1080x1350 | eyebrow | under the orbit ring | 2.2 to 1, needs 3.0",
    "family orbit kicker | Portrait social 1080x1350 | eyebrow | under the orbit ring | 2.2 to 1, needs 3.0",
    "family orbit poster | Portrait social 1080x1350 | eyebrow | under the orbit ring | 2.2 to 1, needs 3.0",
    "system flash-script | Website hero banner 1920x640 | headline | under banner 4 m2 | 1.0 to 1, needs 3.0"
)

@Tag("slow")
class KnownGroundCollisionsTest {
    @Test
    fun `the four system plans and the four family templates have exactly the collisions of stated colors that are known, with their values`() = runBlocking {
        val plans = buildList {
            for (id in systemPlanIds) {
                val text = Files.readString(Path.of("$SYSTEMS_FOLDER/$id.json"))
                add("system $id" to assertIs<PlanResult.Ok<AcceptedPlan>>(acceptPlan(text, "system-$id"), id).value.template)
            }

            for (id in listOf("arch", "diagonal", "fullbleed", "orbit"))
                add("plan $id" to compiled(readPlan("$BUILT_IN_FOLDER/$id.json")))

            for (family in builtInTemplates().filter { it.id in FAMILIES })
                for (typeSet in TypeSet.entries)
                    add("family ${family.id} ${typeSet.name.lowercase()}" to typedTemplate(family, typeSet))
        }
        val seen = coroutineScope {
            plans.flatMap { (name, template) -> exampleBrands.map { brand -> async(Dispatchers.Default) { seenIn(name, template, brand) } } }
                .awaitAll()
                .flatten()
        }
        val collisions = seen
            .filter { it.measure.worst < it.measure.needed }
            .groupBy { "${it.template} | ${sizeOf(it.format)} | ${it.measure.slot} | under ${it.measure.worstLayer}" }
            .map { (key, group) -> "$key | ${ratio(group.minOf { it.measure.worst })} to 1, needs ${ratio(group.first().measure.needed)}" }
            .sorted()
        val table = buildList {
            for ((name, _) in plans) {
                add("## $name")

                for (format in builtInFormats()) {
                    val here = seen.filter { it.template == name && it.format.id == format.id }
                    val worst = here.minByOrNull { it.measure.worst }?.measure
                    val calm = here.filter { it.measure.small }.maxByOrNull { it.measure.calm }?.measure
                    val first = if (worst == null) "no text judged" else "worst ${String.format(Locale.ROOT, "%.2f", worst.worst)} (needs ${ratio(worst.needed)}) ${worst.slot} under ${worst.worstLayer}"
                    val second = if (calm == null) "no small text judged" else "largest calm ratio of a small text ${String.format(Locale.ROOT, "%.2f", calm.calm)}" + if (calm.calm > 1.0) " (${calm.calmLayer} under ${calm.slot})" else ""
                    add("${sizeOf(format)}: $first; $second")
                }
            }

            add("## collisions")
            addAll(collisions)
        }
        Files.createDirectories(Path.of("build"))
        Files.writeString(Path.of(TABLE), table.joinToString("\n") + "\n")

        for ((name, _) in plans.filter { it.first.startsWith("system ") }) {
            val calm = seen.filter { it.template == name && it.measure.small }.maxOf { it.measure.calm }
            assertTrue(calm <= CALM_GROUND_MAX, "$name: the ground under its small texts changes by ${ratio(calm)} to 1")
        }

        assertEquals(knownCollisions, collisions)
    }
}
