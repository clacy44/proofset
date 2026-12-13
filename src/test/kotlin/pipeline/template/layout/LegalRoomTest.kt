package io.github.clacy44.creative.pipeline.template.layout

import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.template.Template
import io.github.clacy44.creative.pipeline.template.exampleFonts
import io.github.clacy44.creative.pipeline.template.galleryBrands
import io.github.clacy44.creative.pipeline.template.plan.codec.PlanForm
import io.github.clacy44.creative.pipeline.template.plan.codec.PlanResult
import io.github.clacy44.creative.pipeline.template.plan.codec.decodePlan
import io.github.clacy44.creative.pipeline.template.plan.compiler.compilePlan
import io.github.clacy44.creative.pipeline.template.plan.fit.strideon
import io.github.clacy44.creative.pipeline.template.plan.model.LayoutPlan
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.heroSubject
import java.nio.file.Files
import java.nio.file.Path
import kotlin.math.max
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

/**
 * A legal line that stands alone in a column too low for it, in a directed design, takes the missing height from the free gap above it, as far as that gap keeps its gap under the words, and nothing else
 * moves in the designs read here; where the gap cannot give the height the line is left out as it was, with the same sentence. In a design whose stack's box grows for the line the words may stand a pixel or two higher,
 * which is inherent to giving the line room. A rider that keeps off the copy may move when a line appears in a design that has one (LegalRoomReferencesTest reads the reference designs and asserts that every rider keeps
 * the build's clearance from every laid line of words and that none covers more of a product).
 */
class LegalRoomTest {
    private val brand = galleryBrands.first { it.id == "strideon" }
    private val content = brand.content(brand.productIds.first(), "en").copy(heroSubject = strideon.first().facts.heroSubject())
    private val sizes = builtInFormats().filter { it.id == "medium-rectangle" || it.id == "large-rectangle" }

    private fun templateOf(name: String): Template {
        val stored = Files.readString(Path.of("src/test/resources/layout-live/$name.json"))
        val plan = assertIs<PlanResult.Ok<LayoutPlan>>(decodePlan(stored, PlanForm.STORED)).value

        return assertIs<PlanResult.Ok<Template>>(compilePlan(plan, name)).value
    }

    private fun built(template: Template, format: io.github.clacy44.creative.pipeline.format.Format, options: BuildOptions) =
        (buildDocumentWith(template, format, content, brand.tokens, exampleFonts, options) as? BuildResult.Built)?.document

    /** [template] with the box of the stack that holds only the legal line, at the class of [format], set to start at [top] px, [height] px high, as shares of the frame's height, and as wide as the frame allows, so that the line stands on one line. */
    private fun withLegalColumn(template: Template, format: io.github.clacy44.creative.pipeline.format.Format, top: Double, height: Double): Template {
        val shape = layoutClassOf(template, format)
        val layout = template.layouts.getValue(shape)
        val stacks = layout.stacks.map { stack ->
            if (stack.items.singleOrNull()?.slot == "legal") stack.copy(box = stack.box.copy(x = "0.05w", y = "${top / format.height}h", w = "0.9w", h = "${height / format.height}h")) else stack
        }

        return template.copy(layouts = template.layouts + (shape to layout.copy(stacks = stacks)))
    }

    private fun legalOf(layers: List<Layer>): Layer? = layers.firstOrNull { it.slot == "legal" }

    @Test
    fun `a legal line whose column is too low takes the height from the gap above it, at its floor, and nothing else moves`() {
        var gained = 0
        var exact = 0
        var turned = 0

        for (name in listOf("live-strideon-diagonal-surge", "live-strideon-full-trail-poster", "live-strideon-crisp-trail-split")) {
            val template = templateOf(name)

            for (format in sizes) {
                val without = built(template, format, BuildOptions().withoutLegalRoom()) ?: continue
                val with = built(template, format, BuildOptions()) ?: continue

                if (legalOf(without.layers) != null || legalOf(with.layers) == null)
                    continue

                gained++
                val legal = checkNotNull(legalOf(with.layers))
                val above = with.layers.filter { it.visible && (it is Layer.Text || it is Layer.Cta) && it.slot != "legal" && it.y + it.height <= legal.y + 0.5 && it.x < legal.x + legal.width && legal.x < it.x + it.width }
                val foot = format.height - with.artboard.safeArea.bottom

                // Where the headline's turn would leave the legal line out, the line now decides that turn (the tilt's own rule says so): the words and the plate are then read level; every other layer is where it was.
                val tiltYields = with.origin?.tiltNote?.contains("legal") == true
                val yielded = setOf("eyebrow", "headline", "subheadline", "cta", "logo-plate")

                if (tiltYields)
                    turned++
                else
                    exact++

                assertEquals(
                    without.layers.filter { !tiltYields || it.slot !in yielded }.map { it.id to listOf(it.x, it.y, it.width, it.height) },
                    with.layers.filter { it.slot != "legal" && (!tiltYields || it.slot !in yielded) }.map { it.id to listOf(it.x, it.y, it.width, it.height) },
                    "$name ${format.id}: every other layer is where it was"
                )
                assertEquals(8.0, (legal as Layer.Text).fontSize, 1e-9, "$name ${format.id}: the line is drawn at its floor")
                assertTrue(legal.y + legal.height <= foot + 1e-6, "$name ${format.id}: the line stays inside the safe area's foot (${legal.y + legal.height} against $foot)")
                assertTrue(above.isNotEmpty() && legal.y - above.maxOf { it.y + it.height } >= max(FOLLOW_GAP * format.height.coerceAtMost(format.width), FOLLOW_GAP_FLOOR_PX) - 1e-6, "$name ${format.id}: the line keeps its gap under the words")
                assertTrue(without.origin?.dropped.orEmpty().any { it.slot == "legal" } && with.origin?.dropped.orEmpty().none { it.slot == "legal" }, "$name ${format.id}: the sentence of the line left out goes with it")
            }
        }

        assertTrue(gained > 0 && exact >= 3, "positive control: some sizes keep their legal line only because of the rule, with nothing else moved ($gained, of which $exact exact and $turned with a headline made level)")
    }

    @Test
    fun `where the gap above cannot give the height the legal line is left out as before, with the same sentence`() {
        var left = 0

        for (name in listOf("live-strideon-diagonal-surge", "live-strideon-full-trail-poster", "live-strideon-crisp-trail-split")) {
            val template = templateOf(name)

            for (format in sizes) {
                val without = built(template, format, BuildOptions().withoutLegalRoom()) ?: continue
                val with = built(template, format, BuildOptions()) ?: continue

                if (legalOf(with.layers) != null)
                    continue

                left++
                assertEquals(without.origin?.dropped, with.origin?.dropped, "$name ${format.id}: the same slots, the same sentences")
                assertEquals(without.layers.map { it.id to listOf(it.x, it.y, it.width, it.height) }, with.layers.map { it.id to listOf(it.x, it.y, it.width, it.height) }, "$name ${format.id}: nothing moved")
            }
        }

        assertTrue(left > 0, "positive control: some size cannot give its legal line the height ($left)")
    }

    @Test
    fun `a column of 6 px with 12 px of free gap above it draws the line at its floor and moves nothing, and with 3 px of free gap the line is left out as before`() {
        val template = templateOf("live-strideon-full-trail-poster")
        val format = sizes.first { it.id == "medium-rectangle" }
        val base = checkNotNull(built(template, format, BuildOptions().withoutLegalRoom()))
        val button = base.layers.filterIsInstance<Layer.Cta>().first()
        val buttonFoot = button.y + button.height

        for (free in listOf(12.0, 3.0)) {
            val fixture = withLegalColumn(template, format, top = buttonFoot + FOLLOW_GAP_FLOOR_PX + free, height = 6.0)
            val noRule = buildDocumentWith(fixture, format, content, brand.tokens, exampleFonts, BuildOptions().withoutLegalRoom())
            val rule = buildDocumentWith(fixture, format, content, brand.tokens, exampleFonts, BuildOptions())
            val without = assertIs<BuildResult.Built>(noRule, "free gap $free: $noRule").document
            val with = assertIs<BuildResult.Built>(rule, "free gap $free: $rule").document
            val frame = { document: io.github.clacy44.creative.pipeline.document.CreativeDocument -> document.layers.filter { it.slot != "legal" }.map { it.id to listOf(it.x, it.y, it.width, it.height) } }

            assertEquals(null, legalOf(without.layers), "free gap $free: the column is too low for the line without the rule")
            assertEquals(frame(without), frame(with), "free gap $free: every other layer is where it was")

            if (free > 5.0) {
                val legal = assertIs<Layer.Text>(legalOf(with.layers))
                assertEquals(8.0, legal.fontSize, 1e-9, "free gap $free: the line is drawn at its floor")
                assertTrue(legal.y - buttonFoot >= FOLLOW_GAP_FLOOR_PX - 1e-6, "free gap $free: the line keeps its gap under the button (${legal.y - buttonFoot})")
                assertTrue(legal.y + legal.height <= format.height - with.artboard.safeArea.bottom + 1e-6, "free gap $free: the line stays inside the safe area")
            } else {
                assertEquals(null, legalOf(with.layers), "free gap $free: the line is left out")
                assertEquals(without.origin?.dropped, with.origin?.dropped, "free gap $free: the same sentence")
            }
        }
    }
}
