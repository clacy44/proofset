package io.github.clacy44.creative.pipeline.template.plan.compiler

import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.document.style.TextTransform
import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.template.ClassLayout
import io.github.clacy44.creative.pipeline.template.ItemSpec
import io.github.clacy44.creative.pipeline.template.LengthTerm
import io.github.clacy44.creative.pipeline.template.LengthUnit
import io.github.clacy44.creative.pipeline.template.Template
import io.github.clacy44.creative.pipeline.template.builtInTemplate
import io.github.clacy44.creative.pipeline.template.exampleBrands
import io.github.clacy44.creative.pipeline.template.exampleFonts
import io.github.clacy44.creative.pipeline.template.galleryBrands
import io.github.clacy44.creative.pipeline.template.layout.BuildResult
import io.github.clacy44.creative.pipeline.template.layout.buildDocument
import io.github.clacy44.creative.pipeline.template.migasol
import io.github.clacy44.creative.pipeline.template.parseLength
import io.github.clacy44.creative.pipeline.template.plan.builtInPlan
import io.github.clacy44.creative.pipeline.template.plan.codec.encodePlan
import io.github.clacy44.creative.pipeline.template.plan.model.LayoutPlan
import io.github.clacy44.creative.pipeline.template.plan.model.PictureMask
import io.github.clacy44.creative.pipeline.template.plan.model.TypeSet
import io.github.clacy44.creative.pipeline.template.plan.model.planShapes
import io.github.clacy44.creative.pipeline.template.plan.planFamilyIds
import io.github.clacy44.creative.pipeline.template.plan.proof.ProofCampaign
import io.github.clacy44.creative.pipeline.template.plan.proof.proveTemplate
import io.github.clacy44.creative.pipeline.template.plan.rules.word
import io.github.clacy44.creative.pipeline.template.templateProblems
import java.nio.file.Files
import java.nio.file.Path
import kotlin.system.measureTimeMillis
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Tag

private val otherSets = TypeSet.entries - TypeSet.CLASSIC

/** [provedTypeSets] for a test, which is not a coroutine. */
internal fun fittingTypeSets(base: Template, campaign: ProofCampaign): List<TypeSet> = runBlocking { provedTypeSets(base, campaign) }

private fun ClassLayout.item(slot: String): ItemSpec = stacks.flatMap { it.items }.single { it.slot == slot }

@Tag("slow")
class PlanTypeSetTest {
    private fun plan(family: String, typeSet: TypeSet) = checkNotNull(builtInPlan(family)).copy(typeSet = typeSet)

    @Test
    fun `classic changes nothing, so the same layout objects come back, with the same bytes, and the plan's text has no key`() {
        for (family in planFamilyIds) {
            val classic = compiled(plan(family, TypeSet.CLASSIC))

            for ((shape, layout) in classic.layouts)
                assertSame(layout, withTypeSet(layout, TypeSet.CLASSIC, shape), "$family ${shape.word}")

            assertEquals(encodeTemplate(compiled(checkNotNull(builtInPlan(family)))), encodeTemplate(classic), family)
            assertFalse("typeSet" in encodePlan(plan(family, TypeSet.CLASSIC)), family)
            assertTrue("typeSet" in encodePlan(plan(family, TypeSet.POSTER)), family)
        }
    }

    @Test
    fun `the styles of each set are the ones of the table, in the square, as literals`() {
        fun square(typeSet: TypeSet) = compiled(plan("diagonal", typeSet)).layouts.getValue(AspectClass.SQUARE)
        val classic = square(TypeSet.CLASSIC)
        val expected = mapOf(
            TypeSet.POSTER to listOf(Triple(700, TextTransform.UPPERCASE, 0.22), Triple(900, TextTransform.UPPERCASE, -0.01)),
            TypeSet.EDITORIAL to listOf(Triple(600, TextTransform.UPPERCASE, 0.30), Triple(400, TextTransform.UPPERCASE, 0.10)),
            TypeSet.KICKER to listOf(Triple(400, TextTransform.NONE, 0.0), Triple(900, TextTransform.UPPERCASE, 0.005)),
            TypeSet.CAPS to listOf(Triple(600, TextTransform.UPPERCASE, 0.24), Triple(800, TextTransform.UPPERCASE, -0.01))
        )

        for ((typeSet, styles) in expected) {
            val layout = square(typeSet)
            val (eyebrow, headline) = styles
            assertEquals(
                eyebrow,
                layout.item("eyebrow").style.let { Triple(it.weight, it.transform, it.letterSpacing) },
                "${typeSet.name} eyebrow"
            )
            assertEquals(
                headline,
                layout.item("headline").style.let { Triple(it.weight, it.transform, it.letterSpacing) },
                "${typeSet.name} headline"
            )

            for (slot in listOf("subheadline", "legal"))
                assertEquals(classic.item(slot), layout.item(slot), "${typeSet.name} $slot")
        }

        // A capital with an accent must clear the line above it: no capital headline is set tighter than 1.05.
        for (typeSet in otherSets - TypeSet.SCRIPT)
            assertEquals(
                1.05,
                square(typeSet).item("headline").style.lineHeight,
                typeSet.name
            )

        // The script headline is in the case the copy has, in the script face, with the family's own spacing and line
        // height; the eyebrow and the button are the family's.
        val script = square(TypeSet.SCRIPT)
        assertEquals(
            Triple(400, TextTransform.NONE, 0.0),
            script.item("headline").style.let { Triple(it.weight, it.transform, it.letterSpacing) }
        )
        assertEquals("Kaushan Script", script.item("headline").style.font)
        assertEquals(classic.item("headline").style.lineHeight, script.item("headline").style.lineHeight)
        assertEquals(classic.item("eyebrow"), script.item("eyebrow"))
        assertEquals(classic.item("cta"), script.item("cta"))
    }

    @Test
    fun `the kicker eyebrow is as written and up to one and six tenths of the family's, down to the family's own smallest size`() {
        for (family in planFamilyIds) {
            val classic = compiled(plan(family, TypeSet.CLASSIC))
            val kicker = compiled(plan(family, TypeSet.KICKER))

            for (shape in planShapes) {
                val before = classic.layouts.getValue(shape).item("eyebrow").style
                val after = kicker.layouts.getValue(shape).item("eyebrow").style
                assertEquals(scaled(before.maxSize, 1.6), after.maxSize, "$family ${shape.word}")
                assertEquals(before.minSize, after.minSize, "$family ${shape.word}")
            }
        }
    }

    @Test
    fun `every set restyles the eyebrow, the headline and the button in every shape of every family, the wide and strip included, and nothing else of the text`() {
        for (family in planFamilyIds)
            for (typeSet in otherSets) {
                val style = checkNotNull(typeSetStyles[typeSet])
                val classic = compiled(plan(family, TypeSet.CLASSIC))
                val set = compiled(plan(family, typeSet))
                assertEquals(emptyList(), templateProblems(set), "$family ${typeSet.name}")

                for (shape in AspectClass.entries) {
                    val where = "$family ${typeSet.name} ${shape.word}"
                    val factor = typeSetFactors.getValue(typeSet)[shape] ?: SizeFactor()
                    val before = classic.layouts.getValue(shape)
                    val after = set.layouts.getValue(shape)
                    assertEquals(before.stacks.map { it.id }, after.stacks.map { it.id }, where)
                    before.stacks.flatMap { it.items }.forEach { was ->
                        val now = after.item(was.slot)

                        val type = when (was.slot) {
                            "eyebrow" -> style.eyebrow
                            "headline" -> if (shape == AspectClass.STRIP) style.headline.inStrip() else style.headline
                            "cta" -> style.button
                            else -> null
                        }

                        if (type == null) {
                            assertEquals(was, now, "$where ${was.slot}")
                            return@forEach
                        }

                        assertEquals(type.font ?: was.style.font, now.style.font, "$where ${was.slot} face")
                        assertEquals(type.weight ?: was.style.weight, now.style.weight, "$where ${was.slot} weight")
                        assertEquals(type.transform ?: was.style.transform, now.style.transform, "$where ${was.slot} case")
                        // The skyscraper's eyebrow has no tracking: tracked capitals of a 15-letter eyebrow do not fit its
                        // 106 px column (WorkedExamplePlansTest is the proof).
                        val tracking = if (was.slot == "eyebrow" && shape == AspectClass.SKYSCRAPER) 0.0 else type.tracking
                        assertEquals(
                            tracking ?: was.style.letterSpacing,
                            now.style.letterSpacing,
                            "$where ${was.slot} tracking"
                        )
                        assertEquals(
                            type.lineHeight ?: was.style.lineHeight,
                            now.style.lineHeight,
                            "$where ${was.slot} line height"
                        )
                        assertEquals(was.style.color, now.style.color, "$where ${was.slot} color")
                        assertEquals(was.style.maxLines, now.style.maxLines, "$where ${was.slot} lines")
                        assertEquals(was.cta, now.cta, "$where ${was.slot} button")
                        val by = when (was.slot) { "eyebrow" -> factor.eyebrow; "headline" -> factor.headline; else -> 1.0 }
                        assertEquals(scaled(was.style.minSize, by), now.style.minSize, "$where ${was.slot} smallest size")
                        assertEquals(scaled(was.style.maxSize, by * type.scale), now.style.maxSize, "$where ${was.slot} largest size")
                    }
                }
            }
    }

    @Test
    fun `the headline of the strip is in the set's case and line height with the family's tracking, and a headline of capitals gets more space above it than the family's, in the wide`() {
        for (family in planFamilyIds)
            for (typeSet in otherSets) {
                val classic = compiled(plan(family, TypeSet.CLASSIC)).layouts.getValue(AspectClass.STRIP).item("headline")
                val strip = compiled(plan(family, typeSet)).layouts.getValue(AspectClass.STRIP).item("headline")
                val style = typeSetStyles.getValue(typeSet)
                assertEquals(style.headline.transform ?: classic.style.transform, strip.style.transform, "$family ${typeSet.name} case")
                assertEquals(classic.style.letterSpacing, strip.style.letterSpacing, "$family ${typeSet.name} tracking")
                assertEquals(style.headline.lineHeight ?: classic.style.lineHeight, strip.style.lineHeight, "$family ${typeSet.name} line height")
                assertEquals(
                    lengthOf(parseLength(classic.gapBefore).terms + LengthTerm(style.headline.gap * headlineShare(classic.style.maxSize, classic.style.headroom), LengthUnit.U)).takeIf { style.headline.gap != 0.0 } ?: classic.gapBefore,
                    strip.gapBefore,
                    "$family ${typeSet.name} gap"
                )
            }

        // The positive control: a set of capitals sets its strip in capitals and the family's own strip does not.
        val poster = compiled(plan("diagonal", TypeSet.POSTER)).layouts.getValue(AspectClass.STRIP).item("headline").style.transform
        val classic = compiled(plan("diagonal", TypeSet.CLASSIC)).layouts.getValue(AspectClass.STRIP).item("headline").style.transform
        assertEquals(TextTransform.UPPERCASE, poster)
        assertNotEquals(TextTransform.UPPERCASE, classic)
        val wide = { typeSet: TypeSet -> compiled(plan("diagonal", typeSet))
            .layouts
            .getValue(AspectClass.WIDE)
            .item("headline")
            .gapBefore }

        for (typeSet in otherSets - TypeSet.SCRIPT)
            assertNotEquals(wide(TypeSet.CLASSIC), wide(typeSet), typeSet.name)

        // A headline of script keeps the case it is written in, so it needs no more space above it than the family's.
        assertEquals(wide(TypeSet.CLASSIC), wide(TypeSet.SCRIPT))
        val square = { typeSet: TypeSet -> compiled(plan("diagonal", typeSet))
            .layouts
            .getValue(AspectClass.SQUARE)
            .item("headline")
            .gapBefore }
        val classicSquare = square(TypeSet.CLASSIC)
        val fullGap = lengthOf(parseLength(classicSquare).terms + LengthTerm(0.024, LengthUnit.U))
        assertNotEquals(classicSquare, square(TypeSet.POSTER), "poster headline gap in the square")
        assertNotEquals(fullGap, square(TypeSet.POSTER), "the square's gap is smaller than the wide's")
    }

    @Test
    fun `the hairline sets draw every ring and arc as a hairline, and poster and classic keep the heavy line`() {
        val orbit = { typeSet: TypeSet -> compiled(plan("orbit", typeSet))
            .layouts.values
            .flatMap { it.shapes }
            .mapNotNull { it.stroke?.width }
            .toSet() }
        assertEquals(setOf(RING_WIDTH), orbit(TypeSet.CLASSIC))
        assertEquals(setOf(RING_WIDTH), orbit(TypeSet.POSTER))

        for (typeSet in listOf(TypeSet.EDITORIAL, TypeSet.KICKER, TypeSet.CAPS))
            assertEquals(setOf(HAIRLINE_WIDTH), orbit(typeSet), typeSet.name)

        // The ring of the wide and strip comes from the family's own banner, which only the set restyles.
        assertEquals(
            RING_WIDTH,
            compiled(plan("orbit", TypeSet.CLASSIC)).layouts.getValue(AspectClass.WIDE).shapes.single().stroke?.width
        )
        assertEquals(
            HAIRLINE_WIDTH,
            compiled(plan("orbit", TypeSet.EDITORIAL)).layouts.getValue(AspectClass.WIDE).shapes.single().stroke?.width
        )
        assertEquals(RING_WIDTH, lineWidth(TypeSet.POSTER))
        assertEquals(OUTLINE_WIDTH, outlineWidth(TypeSet.POSTER))
        assertEquals(HAIRLINE_WIDTH, outlineWidth(TypeSet.CAPS))
    }

    @Test
    fun `the arch window's outline is a hairline in a hairline set, and a frame stays a frame`() {
        val outlined = checkNotNull(builtInPlan("arch")).withShape(AspectClass.SQUARE) { it.copy(picture = it.picture?.copy(mask = PictureMask.ARCH_OUTLINED)) }
        val framed = outlined.withShape(AspectClass.SQUARE) { it.copy(picture = it.picture?.copy(mask = PictureMask.FRAMED)) }
        fun stroke(plan: LayoutPlan) = compiled(plan).layouts.getValue(AspectClass.SQUARE).hero?.stroke?.width
        assertEquals(OUTLINE_WIDTH, stroke(outlined))
        assertEquals(HAIRLINE_WIDTH, stroke(outlined.copy(typeSet = TypeSet.EDITORIAL)))
        assertEquals(OUTLINE_WIDTH, stroke(outlined.copy(typeSet = TypeSet.POSTER)))
        assertEquals(FRAME_WIDTH, stroke(framed.copy(typeSet = TypeSet.EDITORIAL)))
    }

    @Test
    fun `the size factors are one table, every set has a row, a factor is between seven tenths and one, and these are the rows`() {
        assertEquals(otherSets.toSet(), typeSetFactors.keys)

        for ((typeSet, row) in typeSetFactors)
            for ((shape, factor) in row)
                assertTrue(
                    factor.headline in 0.7..1.0 && factor.eyebrow in 0.7..1.0,
                    "${typeSet.name} ${shape.word} $factor"
                )

        assertEquals(
            mapOf(
                TypeSet.POSTER to emptyMap(),
                TypeSet.EDITORIAL to mapOf(AspectClass.SKYSCRAPER to SizeFactor(0.9, 0.9), AspectClass.SQUARE to SizeFactor(0.95, 0.95)),
                TypeSet.KICKER to emptyMap(),
                TypeSet.CAPS to emptyMap(),
                TypeSet.SCRIPT to emptyMap()
            ),
            typeSetFactors
        )
    }

    @Test
    fun `a set never names a weight its family lacks, the nearest weight the brand's own fonts have is drawn, in each gallery brand and example brand`() {
        val formats = builtInFormats().filter { it.id in listOf("social-square", "story") }
        assertEquals(2, formats.size)
        val contents = galleryBrands.map { Triple(it.id, it.tokens) { it.content(it.productIds.first(), "en") } } +
            exampleBrands.map { brand -> Triple(brand.id, brand.tokens) { brand.content(brand.products.first(), "en") } }

        for ((id, tokens, content) in contents)
            for (typeSet in TypeSet.entries)
                for (format in formats) {
                    val built = assertIs<BuildResult.Built>(
                        buildDocument(compiled(plan("arch", typeSet)), format, content(), tokens, exampleFonts),
                        "$id ${typeSet.name} ${format.id}"
                    )

                    for (layer in built.document.layers.filterIsInstance<Layer.Text>()) {
                        val family = when (layer.font.family) { "brand:display" -> tokens.display.family; "brand:text" -> tokens.text.family; else -> layer.font.family }
                        val weights = exampleFonts.families().firstOrNull { it.family.equals(family, ignoreCase = true) }?.weights ?: continue
                        assertTrue(layer.font.weight in weights, "$id ${typeSet.name} ${format.id} ${layer.id}: weight ${layer.font.weight} of $family, which has $weights")
                    }
                }
    }

    @Test
    fun `a set is offered when its proof finds no fault that the family's own type does not, and classic always is`() {
        val campaign = proofCampaignOf(migasol)
        fun wordy(letters: Int): ProofCampaign = ProofCampaign(
            campaign.tokens, campaign.fonts, campaign.locales, campaign.customFormats,
            campaign.copy.mapValues { (_, copy) -> copy.copy(headline = "m".repeat(letters)) }
        )
        val diagonal = checkNotNull(builtInTemplate("diagonal"))
        val arch = checkNotNull(builtInTemplate("arch"))
        assertEquals(TypeSet.entries, fittingTypeSets(arch, campaign))
        // One word of fourteen letters is too wide for the widest tracking of the editorial set at the smallest sizes,
        // and for no other.
        assertEquals(TypeSet.entries - TypeSet.EDITORIAL, fittingTypeSets(diagonal, wordy(15)))
        // Sixteen letters are too wide for the family's own type already, in five sizes (the square social, the medium
        // rectangle, the wide skyscraper, the skyscraper and the mobile banner), and the family's own faults are not
        // counted against a set. The proof runs to its end (it no longer stops at ten problems), so each set is judged
        // on all of its faults: poster, kicker and caps find the same five and no other, and are offered. Editorial
        // finds those five and a sixth of its own (the large rectangle, where its tracking makes the word wider than
        // the column and the family's does not), so it is not.
        assertEquals(listOf(TypeSet.CLASSIC, TypeSet.POSTER, TypeSet.KICKER, TypeSet.CAPS, TypeSet.SCRIPT), fittingTypeSets(arch, wordy(16)))
        assertEquals(TypeSet.entries, runBlocking { provedTypeSets(checkNotNull(builtInTemplate("diagonal")), proofCampaignOf(exampleBrands.last())) })
    }

    @Test
    fun `the gallery brands' own words and fonts are proved in each set before the model is asked, and the time of each proof is written down`() {
        val lines = mutableListOf<String>()

        for (brand in galleryBrands) {
            val campaign = brand.proofCampaign()
            val base = checkNotNull(builtInTemplate("arch"))
            val times = otherSets.associateWith { measureTimeMillis { runBlocking { proveTemplate(typedTemplate(base, it), campaign) } } }
            var kept: List<TypeSet> = emptyList()
            val total = measureTimeMillis { kept = fittingTypeSets(base, campaign) }
            assertEquals(TypeSet.CLASSIC, kept.first(), brand.id)
            lines += "${brand.id} arch: fits ${kept.joinToString { it.name.lowercase() }}; one proof at a time: ${times.entries.joinToString { "${it.key.name.lowercase()} ${it.value} ms" }}; all together $total ms"
        }

        Files.createDirectories(Path.of("build/typesets"))
        Files.writeString(Path.of("build/typesets/fitting-gallery.txt"), lines.joinToString("\n") + "\n")
    }
}
