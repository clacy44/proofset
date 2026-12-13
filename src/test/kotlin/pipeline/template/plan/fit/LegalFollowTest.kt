package io.github.clacy44.creative.pipeline.template.plan.fit

import io.github.clacy44.creative.pipeline.document.CreativeDocument
import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.format.Format
import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.render.Box
import io.github.clacy44.creative.pipeline.template.BoxSpec
import io.github.clacy44.creative.pipeline.template.StackSpec
import io.github.clacy44.creative.pipeline.template.Template
import io.github.clacy44.creative.pipeline.template.exampleFonts
import io.github.clacy44.creative.pipeline.template.layout.BuildOptions
import io.github.clacy44.creative.pipeline.template.layout.BuildResult
import io.github.clacy44.creative.pipeline.template.layout.FOLLOW_GAP_FLOOR_PX
import io.github.clacy44.creative.pipeline.template.layout.LayoutBuilder
import io.github.clacy44.creative.pipeline.template.layout.buildDocumentFinishedWith
import io.github.clacy44.creative.pipeline.template.layout.buildDocumentWith
import io.github.clacy44.creative.pipeline.template.layout.crossesBand
import io.github.clacy44.creative.pipeline.template.layout.frameOf
import io.github.clacy44.creative.pipeline.template.layout.platedBox
import io.github.clacy44.creative.pipeline.template.layout.seam.seamLayers
import io.github.clacy44.creative.pipeline.template.limitCopy
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.heroedBy
import java.util.Locale
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import org.junit.jupiter.api.Tag

/**
 * The legal line of a skyscraper stands with its grouped words: under the button at the gap the finished build keeps, whatever side of the frame the photograph is on. Where the
 * band between the button and the legal line holds the photograph, the seam or the logo's plate, the legal line stays where the plan put it: the seam and the plate are set after the
 * copy, so the band is read against where the plan puts them, and every rider counts, not the first alone.
 */
@Tag("slow")
class LegalFollowTest {
    private val skyscrapers = builtInFormats().filter { it.id == "skyscraper" || it.id == "wide-skyscraper" }
    /** The layers of the seam's riders that the build sets before the words are placed' neighbors are known: not the corner marks (swath, dots), which the build draws after the product, kept off the words. */
    private val riderSlot = Regex("rider-\\d+-(band|ghost|outline|echo)(-\\d+)?")

    private fun gapOf(document: CreativeDocument): Double? {
        val button = document.layers.firstOrNull { it is Layer.Cta } ?: return null
        val legal = document.layers.firstOrNull { it.slot == "legal" } ?: return null

        return legal.y - (button.y + button.height)
    }

    /** True when the photograph, the seam's wedge or any rider, or the logo's plate lies in the band between the button's foot and the legal line. */
    private fun crossed(document: CreativeDocument): Boolean = crossing(document).isNotEmpty()

    /** The layers that [crossed] finds, with their boxes, and the button and legal line. */
    private fun crossing(document: CreativeDocument): List<String> {
        val button = document.layers.first { it is Layer.Cta }
        val legal = document.layers.first { it.slot == "legal" }
        // The band that the follower tests runs from the floor under the button to the legal line's own foot: a line that stands at the floor has that box alone in it.
        val top = button.y + button.height + FOLLOW_GAP_FLOOR_PX
        val bottom = legal.y + legal.height

        return document.layers.filter { it.visible && (it is Layer.Image || it.slot == "logo-plate" || it.slot?.startsWith("seam-") == true || it.slot?.let(riderSlot::matches) == true) }
            .filter {
                val meets = it.x < legal.x + legal.width && legal.x < it.x + it.width && it.y < bottom && top < it.y + it.height
                val holds = it is Layer.Image && it.x <= legal.x && it.y <= top && it.x + it.width >= legal.x + legal.width && it.y + it.height >= bottom

                meets && !holds
            }.map { "${it.slot}@${it.x.toInt()},${it.y.toInt()},${it.width.toInt()},${it.height.toInt()} (button foot ${top.toInt()}, legal ${legal.y.toInt()} to ${bottom.toInt()})" }
    }

    /**
     * True when a layer the plan writes for the seam (the wedge, any rider) lies in the band that the follower tests: it may not be drawn in the end (a rider that would lie over the badge or the logo is left out
     * after the copy is placed), and the legal line has then stayed for a rider that is not there, which is the safe side of the plan's own geometry.
     */
    private fun plannedCrosses(template: Template, format: Format, document: CreativeDocument): Boolean {
        val layout = checkNotNull(template.layouts[AspectClass.SKYSCRAPER])
        val button = document.layers.first { it is Layer.Cta }
        val legal = document.layers.first { it.slot == "legal" }
        val top = button.y + button.height + FOLLOW_GAP_FLOOR_PX
        val bottom = legal.y + legal.height

        return seamLayers(layout.seam, layout.hero, frameOf(format)).any { it.x < legal.x + legal.width && legal.x < it.x + it.width && it.y < bottom && top < it.y + it.height }
    }

    /** [template] with the photograph of its skyscraper across the foot of the frame from [top] of its height: the words stand above it, and the window is not on top. */
    private fun withWindowFrom(template: Template, top: Double): Template {
        val layout = checkNotNull(template.layouts[AspectClass.SKYSCRAPER])
        val hero = checkNotNull(layout.hero)
        val box = BoxSpec(x = "0w", y = String.format(Locale.ROOT, "%.2fh", top), w = "1w", h = String.format(Locale.ROOT, "%.2fh", 1.0 - top))

        return template.copy(layouts = template.layouts + (AspectClass.SKYSCRAPER to layout.copy(hero = hero.copy(box = box))))
    }

    @Test
    fun `a legal line left at the foot of a skyscraper's column joins its words, and one whose band holds the picture stays`() {
        var stranded = 0
        var joined = 0

        for (case in wordsCases()) {
            val template = fitLawWords(case.given, lawWordsMeter(builtInFormats(), case.copy, case.brand.tokens, exampleFonts, case.pictures)).accepted.template
            val first = case.pictures.first()

            for (format in skyscrapers)
                for ((language, content) in case.copy)
                    for ((name, words) in listOf("campaign" to content, "limit" to limitCopy(content))) {
                        val drawn = words.heroedBy(first)
                        val grouped = buildDocumentFinishedWith(template, format, drawn, case.brand.tokens, exampleFonts, BuildOptions()) as? BuildResult.Built ?: continue
                        val stood = buildDocumentFinishedWith(template, format, drawn, case.brand.tokens, exampleFonts, BuildOptions().ungrouped()) as? BuildResult.Built ?: continue
                        val was = gapOf(stood.document) ?: continue
                        val now = gapOf(grouped.document) ?: continue
                        val where = "${case.name} ${format.id} $language $name"

                        assertTrue(now <= maxOf(was, FOLLOW_GAP_FLOOR_PX + 0.5), "$where: the legal line stands $now px under the button, and stood $was px")

                        if (was > FOLLOW_GAP_FLOOR_PX + 0.5) {
                            stranded++
                            assertTrue(now <= FOLLOW_GAP_FLOOR_PX + 0.5 && !crossed(grouped.document), "$where: the legal line did not join its words, or joined across the picture, the seam or the plate")
                            joined++
                        }
                    }
        }

        println("LEGAL-FOLLOW references: stranded=$stranded joined=$joined")
        assertTrue(stranded > 0, "positive control: some reference leaves its legal line at the foot of the column")
        assertTrue(joined == stranded, "every stranded legal line joins its words")
    }

    @Test
    fun `with the photograph across the foot of the frame the legal line follows its words where the band is clear and stays where the seam or its riders lie in it, whatever the build`() {
        var stranded = 0
        var joined = 0
        var stays = 0
        var unfinished = 0

        for (case in wordsCases()) {
            val given = fitLawWords(case.given, lawWordsMeter(builtInFormats(), case.copy, case.brand.tokens, exampleFonts, case.pictures)).accepted.template
            val first = case.pictures.first()

            for (top in listOf(0.8)) {
                val template = withWindowFrom(given, top)

                for (format in skyscrapers)
                    for ((language, content) in case.copy.entries.take(1))
                        for ((name, words) in listOf("campaign" to content, "limit" to limitCopy(content))) {
                            val drawn = words.heroedBy(first)
                            val where = "${case.name} ${format.id} $language $name, window from $top"
                            val grouped = buildDocumentFinishedWith(template, format, drawn, case.brand.tokens, exampleFonts, BuildOptions()) as? BuildResult.Built ?: continue
                            val stood = buildDocumentFinishedWith(template, format, drawn, case.brand.tokens, exampleFonts, BuildOptions().ungrouped()) as? BuildResult.Built ?: continue
                            val was = gapOf(stood.document) ?: continue
                            val now = gapOf(grouped.document) ?: continue

                            // Stranded: left clearly short of the floor's reach, not at the gap its own stack keeps under the button (11 px in one column).
                            if (was <= FOLLOW_GAP_FLOOR_PX + 5.0)
                                continue

                            stranded++

                            if (now < was - 0.5) {
                                joined++
                                assertFalse(crossed(grouped.document), "$where: the legal line joined its words across the picture, the seam, a rider or the plate: ${crossing(grouped.document)}")
                            } else {
                                stays++
                                assertTrue(
                                    crossed(grouped.document) || plannedCrosses(template, format, grouped.document),
                                    "$where: the legal line stays $now px under the button, with nothing in the band between"
                                )
                            }

                            // The build that is judged is not the finished one: the legal line stands the floor under the button there too, where it follows.
                            val plain = buildDocumentWith(template, format, drawn, case.brand.tokens, exampleFonts, BuildOptions()) as? BuildResult.Built ?: continue
                            val plainNow = gapOf(plain.document) ?: continue

                            if (plainNow < was - 0.5) {
                                assertTrue(plainNow >= FOLLOW_GAP_FLOOR_PX - 0.5, "$where: the unfinished build stands the legal line $plainNow px under the button")
                                unfinished++
                            }
                        }
            }
        }

        println("LEGAL-FOLLOW fixtures: stranded=$stranded joined=$joined stays=$stays unfinished=$unfinished")
        assertTrue(stranded > 0, "positive control: some skyscraper with its photograph at the foot leaves the legal line at the foot of the column")
        assertTrue(joined > 0, "control: a legal line with a clear band follows its words")
        assertTrue(stays > 0, "control: a legal line with the seam or a rider in its band stays")
        assertTrue(unfinished > 0, "control: the build that is judged moves the legal line up to the floor")
        assertTrue(stranded == joined + stays, "every stranded legal line either joins or stays with its reason")
    }

    @Test
    fun `the band is read against the seam's wedge and every rider the plan writes, and the logo's plate, which the copy is placed before`() {
        var wedges = 0
        val riders = mutableSetOf<String>()
        var plates = 0

        for (case in wordsCases()) {
            val template = case.given.template
            val layout = template.layouts[AspectClass.SKYSCRAPER] ?: continue

            for (format in skyscrapers) {
                val builder = LayoutBuilder(template, format, case.copy.values.first(), case.brand.tokens, exampleFonts)
                val plain = layout.copy(seam = null)

                for (planned in seamLayers(layout.seam, layout.hero, frameOf(format))) {
                    val stack = StackSpec(id = "probe", box = BoxSpec(x = "${planned.x}px", y = "${planned.y}px", w = "${planned.width}px", h = "${planned.height}px"), items = emptyList())

                    assertTrue(builder.crossesBand(stack, layout, planned.y, planned.y + planned.height), "${case.name} ${format.id}: a band over ${planned.slot} is crossed")
                    assertFalse(builder.crossesBand(stack, plain, planned.y, planned.y + planned.height), "control: with the seam taken out nothing is in the band over ${planned.slot}")

                    if (planned.slot.orEmpty().startsWith("seam-wedge"))
                        wedges++

                    Regex("rider-(\\d+)-").find(planned.slot.orEmpty())?.let { riders += it.groupValues[1] }
                }

                val logo = Box(x = 10.0, y = 10.0, width = 60.0, height = 30.0)
                val probe = StackSpec(id = "probe", box = BoxSpec(x = "0px", y = "0px", w = "${format.width}px", h = "${format.height}px"), items = emptyList())
                val outside = platedBox(logo)
                builder.logoBox = logo
                assertFalse(builder.crossesBand(probe, layout.copy(seam = null), outside.y, outside.y + outside.height), "control: a logo that needs no plate and lies on no picture has none in the band")
                builder.logoNeedsPlate = true
                assertTrue(builder.crossesBand(probe, layout.copy(seam = null), outside.y, outside.y + outside.height), "${case.name} ${format.id}: the plate of a logo that needs one is in the band")
                plates++
            }
        }

        assertTrue(wedges > 0, "positive control: a wedge was read ($wedges)")
        assertTrue(riders.containsAll(setOf("1", "2", "3")), "positive control: the first, the second and the third rider were read: $riders")
        assertTrue(plates > 0, "positive control: the plate was read")
    }
}
