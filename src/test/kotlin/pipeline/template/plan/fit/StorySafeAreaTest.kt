package io.github.clacy44.creative.pipeline.template.plan.fit

import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.template.Template
import io.github.clacy44.creative.pipeline.template.galleryBrands
import io.github.clacy44.creative.pipeline.template.exampleFonts
import io.github.clacy44.creative.pipeline.template.layout.BuildResult
import io.github.clacy44.creative.pipeline.template.layout.buildDocument
import io.github.clacy44.creative.pipeline.template.limitCopy
import io.github.clacy44.creative.pipeline.template.plan.codec.PlanResult
import io.github.clacy44.creative.pipeline.template.plan.compiler.compilePlan
import io.github.clacy44.creative.pipeline.template.plan.direct.law.DirectionCampaign
import io.github.clacy44.creative.pipeline.template.plan.direct.law.expandDirection
import io.github.clacy44.creative.pipeline.template.plan.direct.law.referenceTemplate
import io.github.clacy44.creative.pipeline.template.plan.direct.referenceDirections
import io.github.clacy44.creative.pipeline.template.plan.mend.mendPlan
import io.github.clacy44.creative.pipeline.template.plan.model.PictureKind
import io.github.clacy44.creative.pipeline.template.plan.model.PlanType
import io.github.clacy44.creative.pipeline.template.plan.direct.model.LogoDirection
import io.github.clacy44.creative.pipeline.template.plan.model.LogoSize
import io.github.clacy44.creative.pipeline.template.plan.direct.model.UprightSide
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

/**
 * In the story the words never stand in a band the platform covers: every line of words of a story whose photograph is the whole frame and
 * whose words stand at the top (a full photograph with a tint, its photograph at the bottom), and of every split with its photograph at the
 * foot, lies inside the safe area, with the campaign's copy and with the longest copy the interface allows, in both languages.
 */
class StorySafeAreaTest {
    private val brand = galleryBrands.first { it.id == "strideon" }
    private val story = builtInFormats().first { it.id == "story" }

    private fun problems(name: String, template: Template): List<String> = buildList {
        for (locale in brand.locales)
            for (limit in listOf(false, true)) {
                val content = brand.content(brand.productIds[0], locale).let { if (limit) limitCopy(it) else it }
                val where = "$name $locale ${if (limit) "limit copy" else "campaign copy"}"
                val built = buildDocument(template, story, content, brand.tokens, exampleFonts)
                val document = (built as? BuildResult.Built)?.document

                if (document == null) {
                    add("$where: does not build: ${(built as BuildResult.Failed).failure.slot}: ${built.failure.reason}")
                    continue
                }

                val safe = checkNotNull(story.safeArea)

                for (layer in document.layers) {
                    if (layer !is Layer.Text && layer !is Layer.Cta)
                        continue

                    if (layer.slot !in setOf("headline", "eyebrow", "subheadline", "cta", "legal"))
                        continue

                    if (layer.y < safe.top - 0.5 || layer.y + layer.height > story.height - safe.bottom + 0.5)
                        add("$where: ${layer.slot} lies at ${layer.y.toInt()} to ${(layer.y + layer.height).toInt()} px, outside the safe rows ${safe.top.toInt()} to ${(story.height - safe.bottom).toInt()}")
                }
            }
    }

    @Test
    fun `a full photograph with a tint and its words at the top has every line of words inside the story's safe area`() {
        val formats = builtInFormats()
        val content = brand.content(brand.productIds[0], "en")
        val words = wordedAnswer("photoled-tinted", strideon, "story-safe", formats, content, brand.tokens)
        val fit = fitPlan(words, formats, content, brand.tokens, exampleFonts, strideon)

        assertEquals(emptyList(), problems("photoLed tinted, as the studio fits it", fit.accepted.template) + problems("photoLed tinted, as worded", words.template))
    }

    @Test
    fun `every reference with its photograph at the foot has every line of words inside the story's safe area`() {
        val found = referenceDirections.flatMap { problems(it.file, referenceTemplate(it, photoAtBottom = true)) }

        assertEquals(emptyList(), found)
    }

    @Test
    fun `a large logo turned to the foot of the story leaves the words a column above it, and never one outside the safe area`() {
        val found = referenceDirections.flatMap { reference ->
            val written = reference.answer.direction
            val direction = written.copy(photo = written.photo.copy(upright = UprightSide.BOTTOM), logo = LogoDirection(LogoSize.LARGE))
            val plan = mendPlan(expandDirection(direction, DirectionCampaign(reference.answer.name, reference.answer.idea, PlanType.DIAGONAL)).plan).plan
            val template = assertIs<PlanResult.Ok<Template>>(compilePlan(plan, "story-logo-${reference.file}")).value

            problems("${reference.file} with a large logo", template)
        }

        assertEquals(emptyList(), found)
    }
}
