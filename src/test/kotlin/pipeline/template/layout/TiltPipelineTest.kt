package io.github.clacy44.creative.pipeline.template.layout

import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.render.renderDocument
import io.github.clacy44.creative.pipeline.template.SheetSection
import io.github.clacy44.creative.pipeline.template.SheetTile
import io.github.clacy44.creative.pipeline.template.Template
import io.github.clacy44.creative.pipeline.template.contactSheet
import io.github.clacy44.creative.pipeline.template.exampleBrands
import io.github.clacy44.creative.pipeline.template.exampleFonts
import io.github.clacy44.creative.pipeline.template.exampleLocales
import io.github.clacy44.creative.pipeline.template.galleryBrands
import io.github.clacy44.creative.pipeline.template.plan.codec.PlanForm
import io.github.clacy44.creative.pipeline.template.plan.codec.PlanResult
import io.github.clacy44.creative.pipeline.template.plan.codec.decodePlan
import io.github.clacy44.creative.pipeline.template.plan.compiler.compilePlan
import io.github.clacy44.creative.pipeline.template.plan.compiler.familyOf
import io.github.clacy44.creative.pipeline.template.plan.direct.ReferenceDirection
import io.github.clacy44.creative.pipeline.template.plan.direct.law.DirectionCampaign
import io.github.clacy44.creative.pipeline.template.plan.direct.law.expandDirection
import io.github.clacy44.creative.pipeline.template.plan.direct.model.DirectedAnswer
import io.github.clacy44.creative.pipeline.template.plan.direct.model.HeadlineTilt
import io.github.clacy44.creative.pipeline.template.plan.direct.model.loudStyles
import io.github.clacy44.creative.pipeline.template.plan.direct.referenceDirections
import io.github.clacy44.creative.pipeline.template.plan.direct.tiltedReferenceDirections
import io.github.clacy44.creative.pipeline.template.plan.concept.roleColorsOf
import io.github.clacy44.creative.pipeline.template.plan.fit.strideon
import io.github.clacy44.creative.pipeline.template.plan.model.LayoutPlan
import io.github.clacy44.creative.pipeline.template.plan.model.PlanType
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.LabeledFacts
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.heroSubject
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.heroedBy
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.measurePicture
import io.github.clacy44.creative.pipeline.template.plan.rules.checkPlan
import io.github.clacy44.creative.pipeline.template.writeFlat
import io.github.clacy44.creative.studio.design.model.MadeLayout
import io.github.clacy44.creative.studio.studioJson
import java.nio.file.Files
import java.nio.file.Path
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.Tag

private val sheetFolder: Path = Path.of("build/tilt-sheets")

/** The reference's style, which the studio stamps on a direction after it is written. */
/** The variable that names the saved layout (made-*.json of a workspace) of the design to draw with its tilt asked for. */
private const val STRIDEON_LAYOUT = "TILT_STRIDEON_LAYOUT"

private fun ReferenceDirection.stamped(): DirectedAnswer = answer.copy(direction = answer.direction.copy(style = style))

/**
 * The studio's own pipeline over the two tilted fixtures and their level twins (the same direction without the word), on the example brand
 * and with the located photograph of its first product, and the cost of the angle. Written to build/tilt-sheets.
 */
@Tag("slow")
class TiltPipelineTest {
    private val brand = exampleBrands.first()
    private val product = brand.products.first()
    private val facts = measurePicture(ImageIO.read(Path.of(product.picture).toFile()))
    private val world = TiltWorld(
        brand.tokens,
        brand.content(product, "en").copy(heroSubject = facts.heroSubject()),
        exampleLocales.associateWith { brand.content(product, it).copy(heroSubject = facts.heroSubject()) },
        listOf(LabeledFacts("product 1", "hero/" + product.id, facts))
    )
    private val formats = builtInFormats()
    private val report = StringBuilder()

    private fun planOf(reference: ReferenceDirection, brandTokensWorld: TiltWorld = world): LayoutPlan {
        val answer = reference.stamped()
        val expansion = expandDirection(answer.direction, DirectionCampaign(answer.name, answer.idea, familyOf(reference), facts.kind, roleColorsOf(brandTokensWorld.tokens)))
        assertEquals(emptyList(), checkPlan(expansion.plan), reference.file)

        return expansion.plan
    }

    @Test
    fun `each tilted fixture passes the plan rules, compiles, proves, and shows no finding that its level twin lacks`() {
        Files.createDirectories(sheetFolder)

        for (fixture in tiltedReferenceDirections) {
            val twin = referenceDirections.first { it.file == fixture.file.removeSuffix("-tilted") }
            val tilted = judgedPlan(planOf(fixture), "tilt-${fixture.file}", world)
            val level = judgedPlan(planOf(twin), "level-${twin.file}", world)
            val added = newFindings(tilted, level)
            val turned = turnedSizes(tilted.accepted.template, formats, world.content, world.tokens)

            leveledSizes(tilted.accepted.template, formats, world.content, world.tokens).forEach { report.appendLine("  level: $it") }
            report.appendLine("${fixture.file}: findings tilted ${tilted.findings.size}, level ${level.findings.size}, new in tilted ${added.size}; turned at ${turned}")
            added.forEach { report.appendLine("  new: ${it.key}") }
            assertEquals(HeadlineTilt.TILTED, checkNotNullDirection(tilted).type.tilt, fixture.file)
            assertTrue(turned.isNotEmpty(), "${fixture.file}: at least one size is turned")
            assertEquals(emptyList(), added.map { it.key }, fixture.file)

            val planted = TiltJudged(tilted.accepted, tilted.mends, tilted.findings + TiltFinding("proof", "square", "planted: a finding the level twin lacks"))
            assertEquals(listOf("proof|square|planted: a finding the level twin lacks"), newFindings(planted, level).map { it.key }, "the comparison catches a planted finding")
        }

        Files.writeString(sheetFolder.resolve("pipeline-findings.txt"), report.toString())
        println(report)
    }

    private fun checkNotNullDirection(judged: TiltJudged) = checkNotNull(judged.accepted.plan.direction)

    @Test
    fun `the recorded direction of the Strideon campaign named Diagonal Surge, asked to tilt, is drawn through the studio's pipeline on the gallery's Strideon brand`() {
        val path = System.getenv(STRIDEON_LAYOUT)
        assumeTrue(path != null, "the saved layout of the Diagonal Surge design is named by the variable ¤STRIDEON_LAYOUT")
        Files.createDirectories(sheetFolder)
        val strideonBrand = galleryBrands.first { it.id == "strideon" }
        val productId = strideonBrand.productIds.first()
        val located = LabeledFacts("product 1", "hero/" + productId, strideon.first().facts)
        val en = strideonBrand.content(productId, "en").copy(heroSubject = located.facts.heroSubject())
        val strideonWorld = TiltWorld(
            strideonBrand.tokens,
            en,
            strideonBrand.locales.associateWith { strideonBrand.content(productId, it).copy(heroSubject = located.facts.heroSubject()) },
            listOf(located)
        )
        val saved = Files.readString(Path.of(checkNotNull(path)))
        val layout = studioJson.decodeFromString(MadeLayout.serializer(), saved)
        val plan = assertIs<PlanResult.Ok<LayoutPlan>>(decodePlan(layout.plan.toString(), PlanForm.STORED)).value
        val direction = checkNotNull(plan.direction)
        assertTrue(direction.style in loudStyles, "the recorded direction of Diagonal Surge is in a loud style, which is ${direction.style}")
        val answer = DirectedAnswer(layout.name, layout.idea, direction.copy(type = direction.type.copy(tilt = HeadlineTilt.TILTED)))
        val levelAnswer = DirectedAnswer(layout.name, layout.idea, direction)

        fun planFor(of: DirectedAnswer) = expandDirection(of.direction, DirectionCampaign(of.name, of.idea, plan.type, located.facts.kind, roleColorsOf(strideonBrand.tokens))).plan

        val tilted = judgedPlan(planFor(answer), "tilt-strideon", strideonWorld)
        val level = judgedPlan(planFor(levelAnswer), "level-strideon", strideonWorld)
        val added = newFindings(tilted, level)
        val tiles = formats.map { format ->
            val shown = en.heroedBy(located)

            when (val built = buildDocument(tilted.accepted.template, format, shown, strideonBrand.tokens, exampleFonts)) {
                is BuildResult.Failed -> SheetTile(format, null, "cannot lay out: ${built.failure.reason}")
                is BuildResult.Built -> SheetTile(format, renderDocument(built.document, strideonBrand.context("en"), 1.0).image, tiltCaption(built.document))
            }
        }

        writeFlat(sheetFolder.resolve("tilt-strideon-diagonal-surge.png"), contactSheet(listOf(SheetSection("${layout.name} (Strideon), tilted, through the studio's pipeline", tiles))))
        val line = "strideon diagonal surge: findings tilted ${tilted.findings.size}, level ${level.findings.size}, new in tilted ${added.size}; turned at ${turnedSizes(tilted.accepted.template, formats, en.heroedBy(located), strideonBrand.tokens)}"
        Files.writeString(sheetFolder.resolve("tilt-strideon-diagonal-surge.txt"), line + "\n" + added.joinToString("\n") { "  new: ${it.key}" } + "\n" + tilted.findings.joinToString("\n") { "  tilted: ${it.key}" })
        println(line)
        assertTrue(tiles.any { it.image != null })
    }

    @Test
    fun `the cost of the angle, one tilted design over the 17 sizes against its level twin, is printed`() {
        val tilted = assertIs<PlanResult.Ok<Template>>(compilePlan(planOf(tiltedReferenceDirections.first { it.file.startsWith("ref-3") }), "cost-tilted")).value
        val level = tilted.planReading().let { it.copy(productBreaksOut = tilted.productBreaksOut) }

        fun milliseconds(template: Template): Long {
            val start = System.nanoTime()

            for (format in formats)
                assertIs<BuildResult.Built>(buildDocument(template, format, world.content, world.tokens, exampleFonts))

            return (System.nanoTime() - start) / 1_000_000
        }

        milliseconds(level)
        milliseconds(tilted)
        val levelMs = (1..3).map { milliseconds(level) }
        val tiltedMs = (1..3).map { milliseconds(tilted) }
        val line = "cost over 17 sizes, best of 3 after one warm-up: level ${levelMs.min()} ms (${levelMs}), tilted ${tiltedMs.min()} ms (${tiltedMs})"

        Files.createDirectories(sheetFolder)
        Files.writeString(sheetFolder.resolve("tilt-cost.txt"), line)
        println(line)
    }
}
