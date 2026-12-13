package io.github.clacy44.creative.pipeline.template.layout

import io.github.clacy44.creative.pipeline.document.CreativeDocument
import io.github.clacy44.creative.pipeline.document.DropKind
import io.github.clacy44.creative.pipeline.document.DroppedSlot
import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.document.SqueezedSlot
import io.github.clacy44.creative.pipeline.format.Format
import io.github.clacy44.creative.pipeline.format.FormatGroup
import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.render.Box
import io.github.clacy44.creative.pipeline.render.RenderContext
import io.github.clacy44.creative.pipeline.render.layerBox
import io.github.clacy44.creative.pipeline.render.measureLayer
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
import io.github.clacy44.creative.pipeline.template.plan.model.LayoutPlan
import io.github.clacy44.creative.pipeline.template.plan.model.PictureKind
import io.github.clacy44.creative.pipeline.template.plan.proof.ProofCampaign
import io.github.clacy44.creative.pipeline.template.plan.proof.proveTemplate
import java.nio.file.Files
import java.nio.file.Path
import java.util.Locale
import kotlin.math.hypot
import kotlin.math.max
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking

/** px: how far the ink of the last line may stand below the safe foot after the foot refit (rounding of a measured line). */
private const val FOOT_RESIDUE_PX = 0.05

/**
 * The smallest sizes of three live designs (Strideon's) at all seventeen sizes: the legal line is drawn at the floor the build holds for it or is left out, and the proof says how many sizes leave it out once a design; a frame under
 * 100 px high draws no eyebrow, and the proof says so once; the ink of the last line of the words stays inside the frame's foot; and a logo keeps the gap a button keeps from it that it keeps from words.
 */
class SmallSizesTest {
    private val brand = galleryBrands.first { it.id == "strideon" }
    private val formats = builtInFormats()
    private val names = listOf("live-strideon-diagonal-surge", "live-strideon-crisp-trail-split", "live-strideon-full-trail-poster")

    private fun templateOf(name: String): Template {
        val plan = assertIs<PlanResult.Ok<LayoutPlan>>(
            decodePlan(Files.readString(Path.of("src/test/resources/layout-live/$name.json")), PlanForm.STORED)
        ).value

        return assertIs<PlanResult.Ok<Template>>(compilePlan(plan, "small-$name")).value
    }

    private fun built(template: Template, format: Format): CreativeDocument? =
        (buildDocument(template, format, brand.content(brand.productIds.first(), "en"), brand.tokens, exampleFonts) as? BuildResult.Built)?.document

    private val proofOf = ProofCampaign(brand.tokens, exampleFonts, listOf("en"), emptyList(), mapOf("en" to brand.content(brand.productIds.first(), "en")))

    private val context = RenderContext(brand.tokens, exampleFonts, { null }, Locale.ENGLISH)

    private fun distance(a: Box, b: Box): Double {
        val dx = max(0.0, max(a.x - (b.x + b.width), b.x - (a.x + a.width)))
        val dy = max(0.0, max(a.y - (b.y + b.height), b.y - (a.y + a.height)))

        return hypot(dx, dy)
    }

    @Test
    fun `the legal line is drawn at no less than its floor or is left out, and the proof tells the count of sizes that leave it out once a design`() {
        var drawn = 0

        for (name in names) {
            val template = templateOf(name)

            for (format in formats) {
                val document = built(template, format) ?: continue
                val legal = document.layers.firstOrNull { it.slot == "legal" } as? Layer.Text

                if (legal == null)
                    continue

                drawn++
                val size = checkNotNull(measureLayer(legal, context).text).fontSize
                assertTrue(size >= sizeFloors.getValue("legal") - 0.01, "$name ${format.id}: the legal line is set at $size px, under its floor")
            }

            val proof = runBlocking { proveTemplate(template, proofOf) }
            val told = proof.notes.filter { "the legal line is left out" in it }
            val byReason = formats.mapNotNull { format ->
                val document = built(template, format) ?: return@mapNotNull null
                val reason = document.origin?.dropped.orEmpty().firstOrNull { it.slot == "legal" }?.reason ?: return@mapNotNull null

                val clause = when {
                    reason == NO_ROOM_REASON -> "there was not enough room for it in its column at its smallest size"
                    reason == "this layout has no place for the legal line" -> "this layout has no place for it"
                    else -> reason
                }

                clause
            }.groupingBy { it }.eachCount()

            assertEquals(byReason.map { (clause, count) -> "At $count of ${formats.size} sizes the legal line is left out: $clause." }.toSet(), told.toSet(), "$name: one sentence a reason: ${proof.notes}")
            assertTrue(told.none { "8 px" in it }, "$name: no size is told it could not be set at 8 px")
            assertTrue(proof.notes.none { "legal is left out" in it }, "$name: told once, not size by size")
            assertTrue(byReason.isNotEmpty(), "$name: positive control: some size leaves the legal line out")
        }

        assertTrue(drawn > 0, "positive control: the legal line is drawn at some size")
    }

    @Test
    fun `a frame under 100 px high draws no eyebrow and says so, and a frame of 100 px keeps it`() {
        var kept = 0
        var leftOut = 0
        var toldAt = 0

        for (name in names) {
            val template = templateOf(name)
            val toldBefore = toldAt

            for (format in formats.filter { it.safeArea == null }) {
                val document = built(template, format) ?: continue
                val eyebrow = document.layers.any { it.slot == "eyebrow" }
                val told = document.origin?.dropped.orEmpty().any { it.slot == "eyebrow" && it.reason == EYEBROW_SMALL_REASON }

                if (format.height < 100) {
                    assertTrue(!eyebrow, "$name ${format.id} (${format.width}x${format.height}): no eyebrow in a frame under 100 px high")
                    leftOut++
                    assertTrue(told || document.origin?.dropped.orEmpty().any { it.slot == "eyebrow" }, "$name ${format.id}: the eyebrow is not drawn")

                    if (told)
                        toldAt++
                } else {
                    assertTrue(!told, "$name ${format.id}: the rule is for frames under 100 px")

                    if (eyebrow)
                        kept++
                }
            }

            val proof = runBlocking { proveTemplate(template, proofOf) }

            // A design whose layout has no place for the eyebrow in its small sizes has nothing for the rule to leave out; the others tell it once.
            if (toldAt > toldBefore)
                assertTrue(proof.notes.any { it.startsWith("At ") && " sizes the eyebrow is left out: a frame under 100 px high draws none." in it }, "$name: ${proof.notes}")
        }

        assertTrue(leftOut > 0 && kept > 0, "positive controls: frames under 100 px ($leftOut) and frames that keep the eyebrow ($kept)")
    }

    /** The Summer Refresh design whose script headline has descenders, as the laws expand it again for the brand's colors: its strips are the plan's own. */
    private fun scriptTemplate(): Template {
        val plan = assertIs<PlanResult.Ok<LayoutPlan>>(
            decodePlan(Files.readString(Path.of("src/test/resources/layout-live/live-summer-refresh-warm-arc-script.json")), PlanForm.STORED)
        ).value
        val expanded = expandDirection(
            checkNotNull(plan.direction),
            DirectionCampaign(plan.name, plan.idea, plan.type, PictureKind.SCENE, roleColorsOf(larkwellBrand.tokens), true)
        ).plan

        return assertIs<PlanResult.Ok<Template>>(compilePlan(expanded, "script-ink")).value
    }

    private val larkwellBrand = larkwell

    /** The px by which the lowest ink of the words of [document] reaches below the safe foot, over the words that stand in a column ending at it. */
    private fun belowFoot(document: CreativeDocument, format: Format): Double {
        val ctx = RenderContext(larkwellBrand.tokens, exampleFonts, { null }, Locale.ENGLISH)
        val foot = format.height - checkNotNull(document.artboard.safeArea).bottom
        val words = document.layers.filter { (it is Layer.Text || it is Layer.Cta) && it.slot in setOf("headline", "subheadline", "cta", "legal") }

        return words.maxOfOrNull { measureLayer(it, ctx).bounds.let { b -> b.y + b.height } - foot } ?: -1000.0
    }

    @Test
    fun `the ink of the last line stays inside the safe foot of the frame at every size, a script's descenders included, and a column whose ink reaches below it is refitted`() {
        val template = scriptTemplate()
        val base = larkwellBrand.content(larkwellBrand.products.first(), "en")
        var crossing = 0
        var refit = 0
        val faults = mutableListOf<String>()

        for (headline in listOf(base.headline, "Jumpy happy gypsy quay", "Gypsy jig by the quay", "Pygmy jockeys enjoy the day"))
            for (format in formats.filter { it.safeArea == null }) {
                val content = base.copy(headline = headline)
                val kept = (buildDocumentWith(template, format, content, larkwellBrand.tokens, exampleFonts, BuildOptions()) as? BuildResult.Built)?.document ?: continue
                val free = (buildDocumentWith(template, format, content, larkwellBrand.tokens, exampleFonts, BuildOptions().withoutInkAtFoot()) as? BuildResult.Built)?.document ?: continue
                val over = belowFoot(free, format)

                if (over > 0.01) {
                    crossing++

                    if (belowFoot(kept, format) < over - 0.01)
                        refit++
                }

                if (belowFoot(kept, format) > 0.5)
                    faults += "$headline ${format.id}: the ink stands ${belowFoot(kept, format)} px below the safe foot"
            }

        assertTrue(crossing > 0, "positive control: with no refit the ink of the script's last line crosses the safe foot at $crossing sizes")
        assertTrue(refit == crossing, "the refit moves the ink up at each of them: $refit of $crossing")
        assertEquals(emptyList(), faults)

        val last = PlacedItem(slot = "headline", size = 12.0, width = 100.0, height = 14.0, y = 30.0, inkBelow = 3.0)
        val fit = StackFit.Fitted(items = listOf(last), dropped = emptyList())

        assertEquals(3.0, footDeficit(fit, Box(0.0, 0.0, 100.0, 44.0), 44.0), 1e-9, "the line's box ends at the foot and its ink reaches 3 px below it")
        assertEquals(0.0, footDeficit(fit, Box(0.0, 0.0, 100.0, 30.0), 44.0), 1e-9, "a column that does not reach the foot is left as it is")
        assertEquals(3.0, footDeficit(fit, Box(0.0, 0.0, 100.0, 41.0), 44.0, reached = true), 1e-9, "a column that has been shortened is still measured against the foot it reached: its words that moved up by half what it lost still show a deficit")
    }

    /** The three summer-refresh designs of the live set as the laws expand them again for the brand's colors, so that their strips and wide banners are the plan's own. */
    private fun summerTemplates(): List<Template> = listOf("live-summer-refresh-warm-arc-script", "live-summer-refresh-angled-brush-cut", "live-summer-refresh-deep-scrim-corner").map { name ->
        val plan = assertIs<PlanResult.Ok<LayoutPlan>>(
            decodePlan(Files.readString(Path.of("src/test/resources/layout-live/$name.json")), PlanForm.STORED)
        ).value
        val expanded = expandDirection(
            checkNotNull(plan.direction),
            DirectionCampaign(plan.name, plan.idea, plan.type, PictureKind.SCENE, roleColorsOf(larkwellBrand.tokens), true)
        ).plan

        assertIs<PlanResult.Ok<Template>>(compilePlan(expanded, "foot-$name")).value
    }

    /** One build of the sweep below with the foot refit and the same build without it, at one size. */
    private class Swept(val label: String, val format: Format, val kept: CreativeDocument, val free: CreativeDocument)

    /** The summer-refresh designs at every size that has no safe area of its own and at strips of other heights, with headlines whose last line has descenders, each built with the refit and without it. */
    private fun footSweep(): List<Swept> {
        val base = larkwellBrand.content(larkwellBrand.products.first(), "en")
        val strips = listOf(40, 50, 60, 70, 90, 100).flatMap { height -> listOf(320, 728, 970).map { width -> Format("strip-$width-$height", "Strip $width by $height", FormatGroup.DISPLAY, width, height) } }
        val swept = mutableListOf<Swept>()

        for (template in summerTemplates())
            for (headline in listOf(base.headline, "Jumpy happy gypsy quay", "Gypsy jig by the quay", "Pygmy jockeys enjoy the day"))
                for (format in formats.filter { it.safeArea == null } + strips) {
                    val content = base.copy(headline = headline)
                    val kept = (buildDocumentWith(template, format, content, larkwellBrand.tokens, exampleFonts, BuildOptions()) as? BuildResult.Built)?.document ?: continue
                    val free = (buildDocumentWith(template, format, content, larkwellBrand.tokens, exampleFonts, BuildOptions().withoutInkAtFoot()) as? BuildResult.Built)?.document ?: continue

                    swept += Swept("${template.id} ${format.id} '$headline'", format, kept, free)
                }

        return swept
    }

    private fun CreativeDocument.headlineAt(): Layer? = layers.firstOrNull { it.slot == "headline" }

    @Test
    fun `a column whose words are refitted for the ink of the last line ends with the ink inside the safe foot, whether its words stand at the foot or in the middle`() {
        var refit = 0
        val faults = mutableListOf<String>()

        for (swept in footSweep()) {
            val over = belowFoot(swept.free, swept.format)

            if (over <= 0.01)
                continue

            // A refit that is refused (it would leave out a slot) leaves the column as the first fit had it: only a column that was refitted is held to the foot.
            val left = belowFoot(swept.kept, swept.format)

            if (left >= over - 0.01)
                continue

            refit++

            if (left > FOOT_RESIDUE_PX)
                faults += "${swept.label}: the ink was ${"%.2f".format(over)} px below the foot and is ${"%.2f".format(left)} px"
        }

        println("FOOT-REFIT sweep: refitted at $refit builds, faults ${faults.size}")
        assertTrue(refit > 0, "positive control: the refit moves the ink up in some build ($refit)")
        assertEquals(emptyList(), faults)
    }

    @Test
    fun `a foot refit that is not kept leaves the builder's notes, plates and accent face as the first fit had them`() {
        var refused = 0
        var told = 0

        for (swept in footSweep()) {
            val over = belowFoot(swept.free, swept.format)
            val kept = swept.kept.headlineAt()
            val free = swept.free.headlineAt()
            val sameFit = kept != null && free != null && kept.y == free.y && kept.x == free.x

            if (over <= 0.01 || !sameFit)
                continue

            // The ink crossed the foot and the column stands where the first fit put it: the refit was refused, so every note and layer is the first fit's.
            refused++

            if (swept.free.origin?.stripNote != null)
                told++

            assertEquals(swept.free.origin?.stripNote, swept.kept.origin?.stripNote, "${swept.label}: the strip's note")
            assertEquals(swept.free.origin?.accentFaceDropped, swept.kept.origin?.accentFaceDropped, "${swept.label}: the accent's face")
            assertEquals(swept.free.layers.map { it.id }, swept.kept.layers.map { it.id }, "${swept.label}: the layers, the plates included")
        }

        println("FOOT-REFIT sweep: refused at $refused builds, of which told by the first fit $told")
        assertTrue(refused > 0, "positive control: some refit is refused ($refused)")
    }

    private fun fitted(vararg squeezed: SqueezedSlot, dropped: List<DroppedSlot> = emptyList()) = StackFit.Fitted(items = emptyList(), dropped = dropped, squeezed = squeezed.toList())

    @Test
    fun `a refit is kept only where it keeps every slot, leaves out nothing more and squeezes no slot that was not squeezed nor any further`() {
        val slots = listOf("headline", "cta")
        val first = fitted(SqueezedSlot("headline", 15.5, 20.0))
        val subLeftOut = listOf(DroppedSlot("subheadline", "no room", DropKind.NO_ROOM))

        assertTrue(footRefitKept(first, slots, fitted(SqueezedSlot("headline", 15.5, 20.0)), slots), "control: the same squeeze is kept")
        assertTrue(footRefitKept(first, slots, fitted(), slots), "control: no squeeze is kept")
        assertTrue(footRefitKept(first, slots, fitted(SqueezedSlot("headline", 16.0, 20.0)), slots), "a smaller squeeze is kept")
        assertTrue(!footRefitKept(first, slots, fitted(SqueezedSlot("headline", 13.0, 20.0)), slots), "the same slot squeezed further is not kept")
        assertTrue(!footRefitKept(first, slots, fitted(SqueezedSlot("cta", 9.0, 12.0)), slots), "a slot the first did not squeeze is not kept")
        assertTrue(!footRefitKept(first, slots, fitted(dropped = subLeftOut), slots), "a slot left out that the first kept is not kept")
        assertTrue(footRefitKept(fitted(dropped = subLeftOut), slots, fitted(dropped = subLeftOut), slots), "a slot the first left out may stay out")
        assertTrue(!footRefitKept(first, slots, fitted(), listOf("headline")), "a refit that keeps other slots is not kept")
        assertTrue(!footRefitKept(first, slots, StackFit.Failed("headline", "no room", 10.0, 5.0), slots), "a refit that fails is not kept")
    }

    @Test
    fun `a logo keeps from the button in a frame under 100 px high the gap it keeps from the words, in every size of the three designs`() {
        var measured = 0

        for (name in names) {
            val template = templateOf(name)

            for (format in formats.filter { it.safeArea == null && it.height < 100 }) {
                val document = built(template, format) ?: continue
                val logo = document.layers.firstOrNull { it is Layer.Logo } ?: continue
                val button = document.layers.firstOrNull { it is Layer.Cta } ?: continue
                val gap = distance(layerBox(logo), measureLayer(button, context).bounds)

                measured++
                assertTrue(gap >= LOGO_WORDS_GAP_FLOOR_PX - 0.01, "$name ${format.id}: the logo and the button are $gap px apart")
            }
        }

        assertTrue(measured >= 3, "positive control: $measured sizes were measured")
    }



    @Test
    fun `a design that fails at a strip size with the logo's gap is built there with the gap it had before, and keeps its own banner`() {
        val larkwell = larkwell
        val content = larkwell.content(larkwell.products.first(), "en")
        var kept = 0

        for (name in listOf("live-summer-refresh-deep-scrim-corner", "live-summer-refresh-warm-arc-script")) {
            val plan = assertIs<PlanResult.Ok<LayoutPlan>>(
                decodePlan(Files.readString(Path.of("src/test/resources/layout-live/$name.json")), PlanForm.STORED)
            ).value
            val template = assertIs<PlanResult.Ok<Template>>(compilePlan(plan, "gap-$name")).value
            val format = formats.first { it.width == 320 && it.height == 50 }
            val laid = layoutSetupOf(template, format).template
            val withGap = buildWithRetries(laid, format, content, larkwell.tokens, exampleFonts, bannerShare = null, options = BuildOptions())
            val before = buildDocumentWith(template, format, content, larkwell.tokens, exampleFonts, BuildOptions().withoutSmallGap())
            val asked = buildDocument(template, format, content, larkwell.tokens, exampleFonts)

            println("SMALL-GAP $name with the gap: ${(withGap as? BuildResult.Failed)?.failure?.let { it.slot + ": " + it.reason } ?: "built"}")
            assertIs<BuildResult.Failed>(withGap, "$name: control: the build with the gap alone fails at 320 by 50")
            assertIs<BuildResult.Built>(before, "$name: the gap it had before builds")
            assertIs<BuildResult.Built>(asked, "$name: the build the studio asks for keeps its own banner")
            kept++
        }

        assertEquals(2, kept)
    }

    @Test
    fun `a design that has an eyebrow in its small frames draws none under 100 px high, tells it with the sentence, and the proof counts the sizes once`() {
        val larkwell = larkwell
        val content = larkwell.content(larkwell.products.first(), "en")
        val plan = assertIs<PlanResult.Ok<LayoutPlan>>(
            decodePlan(Files.readString(Path.of("src/test/resources/layout-live/live-summer-refresh-angled-brush-cut.json")), PlanForm.STORED)
        ).value
        // The laws expand the direction again, as the studio does for the recorded job: the strip and the wide banner are the plan's own, and carry an eyebrow.
        val expanded = expandDirection(
            checkNotNull(plan.direction),
            DirectionCampaign(plan.name, plan.idea, plan.type, PictureKind.SCENE, roleColorsOf(larkwell.tokens), true)
        ).plan
        val template = assertIs<PlanResult.Ok<Template>>(compilePlan(expanded, "eyebrow-small")).value
        var told = 0
        var kept = 0
        val seen = mutableListOf<String>()

        for (format in formats.filter { it.safeArea == null }) {
            val built = buildDocument(template, format, content, larkwell.tokens, exampleFonts)

            if (format.height < 100)
                seen += "${format.id}: ${(built as? BuildResult.Built)?.document?.origin?.dropped?.map { it.slot + "=" + it.reason.take(30) } ?: (built as BuildResult.Failed).failure.reason.take(60)}"

            val document = (built as? BuildResult.Built)?.document ?: continue
            val has = document.layers.any { it.slot == "eyebrow" }
            val said = document.origin?.dropped.orEmpty().any { it.slot == "eyebrow" && it.reason == EYEBROW_SMALL_REASON }

            if (format.height < 100) {
                assertTrue(!has, "${format.id}: no eyebrow under 100 px high")

                if (said)
                    told++
            } else {
                assertTrue(!said, "${format.id}: the rule is for frames under 100 px")

                if (has)
                    kept++
            }
        }

        val proof = runBlocking { proveTemplate(template, ProofCampaign(larkwell.tokens, exampleFonts, listOf("en"), emptyList(), mapOf("en" to content))) }

        assertTrue(told > 0 && kept > 0, "positive controls: told at $told small sizes, kept at $kept larger ones: $seen")
        assertTrue(proof.notes.any { it == "At $told of ${formats.size} sizes the eyebrow is left out: a frame under 100 px high draws none." }, proof.notes.toString())
    }

    @Test
    fun `the two designs that keep their own 320 by 50 keep the plate's air from every edge there, the logo seated inward as a widened logo is`() {
        val format = formats.first { it.width == 320 && it.height == 50 }
        var checked = 0

        for (name in listOf("live-strideon-diagonal-surge", "live-strideon-full-trail-poster")) {
            val document = (buildDocumentFinished(templateOf(name), format, brand.content(brand.productIds.first(), "en"), brand.tokens, exampleFonts) as? BuildResult.Built)?.document ?: continue
            val plate = document.layers.firstOrNull { it.slot == "logo-plate" } ?: continue
            val logo = document.layers.first { it is Layer.Logo }
            checked++

            assertTrue(plate.x >= 6.0 - 0.01 && plate.y >= 6.0 - 0.01 && format.width - plate.x - plate.width >= 6.0 - 0.01 && format.height - plate.y - plate.height >= 6.0 - 0.01, "$name: the plate stands at ${plate.x}, ${plate.y}, ${plate.width} by ${plate.height}")
            assertTrue(logo.x >= 6.0 - 0.01, "$name: the logo stands at ${logo.x}")
        }

        assertEquals(2, checked, "positive control: both designs have a plate at 320 by 50")
    }
}
