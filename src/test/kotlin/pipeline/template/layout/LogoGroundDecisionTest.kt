package io.github.clacy44.creative.pipeline.template.layout

import io.github.clacy44.creative.pipeline.document.CreativeDocument
import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.document.style.Fill
import io.github.clacy44.creative.pipeline.document.style.LogoVariant
import io.github.clacy44.creative.pipeline.document.style.ShapeKind
import io.github.clacy44.creative.pipeline.format.aspectClassOf
import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.render.Box
import io.github.clacy44.creative.pipeline.render.color.BrandTokens
import io.github.clacy44.creative.pipeline.render.logo.InkShare
import io.github.clacy44.creative.pipeline.render.logo.LogoInk
import io.github.clacy44.creative.pipeline.render.logo.flatGroundsUnder
import io.github.clacy44.creative.pipeline.render.logo.isReadable
import io.github.clacy44.creative.pipeline.template.Template
import io.github.clacy44.creative.pipeline.template.exampleFonts
import io.github.clacy44.creative.pipeline.template.galleryBrands
import io.github.clacy44.creative.pipeline.template.larkwell
import io.github.clacy44.creative.pipeline.template.plan.codec.PlanForm
import io.github.clacy44.creative.pipeline.template.plan.codec.PlanResult
import io.github.clacy44.creative.pipeline.template.plan.codec.decodePlan
import io.github.clacy44.creative.pipeline.template.plan.compiler.compilePlan
import io.github.clacy44.creative.pipeline.template.plan.fit.strideon
import io.github.clacy44.creative.pipeline.template.plan.model.LayoutPlan
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.heroSubject
import java.awt.Color
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

private fun templateOf(name: String): Template {
    val stored = Files.readString(Path.of("src/test/resources/layout-live/$name.json"))
    val plan = assertIs<PlanResult.Ok<LayoutPlan>>(decodePlan(stored, PlanForm.STORED)).value

    return assertIs<PlanResult.Ok<Template>>(compilePlan(plan, name)).value
}

/** One measure of the ground under a logo decides both its variant and its plate, the samples reach the rim of its box, and the flags the build sets say what is drawn. */
class LogoGroundDecisionTest {
    private val formats = builtInFormats().filter { it.safeArea == null }
    private val navy = Color(0x0c, 0x3b, 0x49)

    /** The larkwell kit with a primary logo whose ink is the color of its navy panel and a light variant in white: the primary cannot be read on navy and the light one can. */
    private fun kitWithLightVariant(primary: Color = Color(0x0b, 0x3c, 0x49)): BrandTokens {
        val base = larkwell.tokens
        val primaryAspect = base.logoAspects.getValue(LogoVariant.PRIMARY)

        return BrandTokens(
            base.colors,
            base.display,
            base.text,
            base.logos + (LogoVariant.LIGHT to base.logos.getValue(LogoVariant.PRIMARY)),
            base.logoAspects + (LogoVariant.LIGHT to primaryAspect),
            base.revision,
            mapOf(
                LogoVariant.PRIMARY to LogoInk(listOf(InkShare(primary, 1.0)), carriesGround = false),
                LogoVariant.LIGHT to LogoInk(listOf(InkShare(Color.WHITE, 1.0)), carriesGround = false)
            )
        )
    }

    @Test
    fun `on one flat color the logo has one variant and one treatment, whether the color is a panel or the solid part of a scrim`() {
        val tokens = kitWithLightVariant()
        val template = templateOf("live-larkwell-deep-scrim-corner")
        val content = larkwell.content(larkwell.products.first(), "en")
        val onNavy = mutableListOf<String>()
        val faults = mutableListOf<String>()
        var seenOnlyThroughTheScrim = 0

        for (format in formats) {
            val document = (buildDocument(template, format, content, tokens, exampleFonts) as? BuildResult.Built)?.document ?: continue
            val at = document.layers.indexOfFirst { it is Layer.Logo }
            val logo = document.layers[at] as Layer.Logo
            val box = Box(logo.x, logo.y, logo.width, logo.height)
            val below = document.layers.subList(0, at).filter { it.slot != "logo-plate" }
            val flat = flatGroundsUnder(below, box, tokens, gradients = true, edges = true)?.map { it.rgb and 0xffffff }?.distinct()

            if (flat != listOf(navy.rgb and 0xffffff))
                continue

            if (flatGroundsUnder(below, box, tokens) == null)
                seenOnlyThroughTheScrim++

            onNavy += format.id

            if (logo.variant != LogoVariant.LIGHT || document.layers.any { it.slot == "logo-plate" })
                faults += "${format.id}: variant ${logo.variant}, plate ${document.layers.any { it.slot == "logo-plate" }}"
        }

        assertTrue(onNavy.size >= 8, "positive control: the logo stands on the navy at ${onNavy.size} sizes")
        assertTrue(seenOnlyThroughTheScrim >= 1, "control: a measure that ignores gradients saw no flat color under the logo at $seenOnlyThroughTheScrim sizes, so it kept the primary there")
        assertEquals(emptyList(), faults)
    }

    @Test
    fun `a logo on the color a wash makes under it has the variant and the treatment that color gives on a panel, at every size where the wash lies under it`() {
        // A gray that reads on the page's navy (3.5 to 1) and not on the wash's olive over it (2.7 to 1); the light variant, white, reads on both.
        val tokens = kitWithLightVariant(Color(0x8c, 0x8c, 0x8c))
        val template = templateOf("live-strideon-diagonal-surge")
        val content = larkwell.content(larkwell.products.first(), "en")
        val primary = tokens.logoInks.getValue(LogoVariant.PRIMARY)
        val underWash = mutableListOf<String>()
        val faults = mutableListOf<String>()

        for (format in formats) {
            val document = (buildDocument(template, format, content, tokens, exampleFonts) as? BuildResult.Built)?.document ?: continue
            val at = document.layers.indexOfFirst { it is Layer.Logo }
            val logo = document.layers[at] as Layer.Logo
            val box = Box(logo.x, logo.y, logo.width, logo.height)
            val below = document.layers.subList(0, at).filter { it.slot != "logo-plate" }
            val flat = flatGroundsUnder(below, box, tokens, gradients = true, edges = true)
            val early = flatGroundsUnder(below.filter { !it.slot.orEmpty().startsWith("wash-") && !it.slot.orEmpty().startsWith("seam-wedge-") }, box, tokens, gradients = true, edges = true)

            if (flat == null || early == null || early.map { it.rgb } == flat.map { it.rgb } || isReadable(primary, flat))
                continue

            underWash += format.id
            val plate = document.layers.any { it.slot == "logo-plate" }

            if (logo.variant != LogoVariant.LIGHT || plate)
                faults += "${format.id}: variant ${logo.variant}, plate $plate, on ${flat.map { "%06x".format(it.rgb and 0xffffff) }}"
        }

        assertTrue(underWash.size >= 2, "positive control: the primary cannot be read on the color the wash makes under the logo at ${underWash.size} sizes: $underWash")
        assertEquals(emptyList(), faults)
    }

    @Test
    fun `a build that decided on a plate and finds the logo on a color it can be read on draws none and says none of the fit, and the other way round`() {
        val template = templateOf("live-larkwell-deep-scrim-corner")
        val content = larkwell.content(larkwell.products.first(), "en")
        var reread = 0

        for (format in formats) {
            val setup = layoutSetupOf(template, format)
            val builder = LayoutBuilder(setup.template, setup.format, content, larkwell.tokens, exampleFonts)
            val built = (builder.run() as? BuildResult.Built)?.document ?: continue

            if (built.layers.none { it.slot == "logo-plate" })
                continue

            val layout = checkNotNull(setup.template.layouts[aspectClassOf(setup.format)])
            val plateAt = builder.layers.indexOfFirst { it.slot == "logo-plate" }
            val logoAt = builder.layers.indexOfFirst { it is Layer.Logo }
            val logo = builder.layers[logoAt] as Layer.Logo
            builder.layers.removeAt(plateAt)
            builder.layers.add(
                logoAt - 1,
                Layer.Shape(id = "panel", name = "Panel", slot = "panel-1", x = logo.x - 4, y = logo.y - 4, width = logo.width + 8, height = logo.height + 8, shape = ShapeKind.RECT, fill = Fill.Solid("#0c3b49"))
            )
            builder.logoNeedsPlate = true
            builder.logoFitted = true
            builder.logoPlateLeftOut = false
            builder.addLogoPlate(layout)
            reread++

            assertTrue(builder.layers.none { it.slot == "logo-plate" }, "${format.id}: a plate is drawn on the navy panel")
            assertTrue(!builder.logoNeedsPlate && !builder.logoFitted, "${format.id}: the build still says the logo is drawn smaller for a plate that is not drawn")
            assertTrue(builder.logoPlateLeftOut, "${format.id}: the build does not say the plate was left out")
        }

        assertTrue(reread >= 2, "positive control: a plate decided first and a panel found last at $reread sizes")
    }

    @Test
    fun `a plate decided only on the ground as finally drawn is drawn cut back to the room the logo has, keeps its edge air, lies under no word, and says what was cut`() {
        // The gray reads on the page's navy and not on the wash's color, and the kit has no other variant to try there, so the plate is first decided at the end of the build.
        val base = larkwell.tokens
        val tokens = BrandTokens(
            base.colors,
            base.display,
            base.text,
            base.logos,
            base.logoAspects,
            base.revision,
            mapOf(LogoVariant.PRIMARY to LogoInk(listOf(InkShare(Color(0x8c, 0x8c, 0x8c), 1.0)), carriesGround = false))
        )
        val template = templateOf("live-strideon-diagonal-surge")
        val content = larkwell.content(larkwell.products.first(), "en")
        var late = 0
        var told = 0
        val faults = mutableListOf<String>()

        for (format in formats) {
            val plain = (buildDocument(template, format, content, tokens, exampleFonts) as? BuildResult.Built)?.document ?: continue
            val document = (buildDocumentFinished(template, format, content, tokens, exampleFonts) as? BuildResult.Built)?.document ?: continue
            val at = document.layers.indexOfFirst { it is Layer.Logo }
            val logo = document.layers[at] as Layer.Logo
            val box = Box(logo.x, logo.y, logo.width, logo.height)
            val below = plain.layers.subList(0, plain.layers.indexOfFirst { it is Layer.Logo }).filter { it.slot != "logo-plate" }
            val early = flatGroundsUnder(below.filter { !it.slot.orEmpty().startsWith("wash-") && !it.slot.orEmpty().startsWith("seam-wedge-") }, box, tokens, gradients = true, edges = true)
            val final = flatGroundsUnder(below, box, tokens, gradients = true, edges = true)

            if (early == null || final == null || isReadable(tokens.logoInks.getValue(LogoVariant.PRIMARY), early) == isReadable(tokens.logoInks.getValue(LogoVariant.PRIMARY), final))
                continue

            late++
            val plate = document.layers.firstOrNull { it.slot == "logo-plate" }

            if (plate == null) {
                faults += "${format.id}: no plate on a ground the logo cannot be read on"
                continue
            }

            val shape = plate.let { Box(it.x, it.y, it.width, it.height) }
            val air = plateAirFloor(minOf(format.width, format.height).toDouble())
            val sides = listOf(shape.x, shape.y, format.width - shape.x - shape.width, format.height - shape.y - shape.height)

            if (sides.any { it < air - 0.01 })
                faults += "${format.id}: the plate is nearer an edge than $air px: $sides"

            val words = document.layers.filter { it.slot in wordSlots }.filter { Box(it.x, it.y, it.width, it.height).overlaps(shape) }.map { it.slot }

            if (words.isNotEmpty())
                faults += "${format.id}: the plate lies under $words"

            val wanted = listOf(plateReach(box), platePadY(box), plateReach(box), platePadY(box))
            val paddings = listOf(box.x - shape.x, box.y - shape.y, shape.x + shape.width - box.x - box.width, shape.y + shape.height - box.y - box.height)
            val cut = paddings.zip(wanted).any { (padding, want) -> padding < want - 0.5 }
            val said = document.origin?.plateNote.orEmpty()

            if (cut && PLATE_EDGE_NOTE !in said && PLATE_WORDS_NOTE !in said)
                faults += "${format.id}: the plate is cut back ($paddings of $wanted) and the origin does not say so: $said"

            if (cut)
                told++
        }

        assertTrue(late >= 2, "positive control: the plate is decided only on the final ground at $late sizes")
        assertTrue(told >= 1, "control: the plate is cut back and told at $told sizes")
        assertEquals(emptyList(), faults)
    }

    private fun sliver(): List<Layer> = listOf(
        Layer.Shape(id = "background", name = "Background", slot = "background", x = 0.0, y = 0.0, width = 400.0, height = 200.0, shape = ShapeKind.RECT, fill = Fill.Solid("#0c3b49")),
        Layer.Image(id = "hero", name = "Hero", slot = "hero", x = 0.0, y = 0.0, width = 109.0, height = 200.0, asset = "hero/x")
    )

    @Test
    fun `a picture that covers only the outer tenth of the logo's box is found when the samples reach the rim, and is no flat ground`() {
        val box = Box(100.0, 50.0, 120.0, 30.0)
        val tokens = larkwell.tokens

        assertNotNull(flatGroundsUnder(sliver(), box, tokens), "control: the interior grid never sees a picture that ends 9 px into the box")
        assertNull(flatGroundsUnder(sliver(), box, tokens, edges = true))
        assertEquals(LogoTreatment.PLATE, logoTreatment(LogoInk(listOf(InkShare(Color.WHITE, 1.0)), false), flatGroundsUnder(sliver(), box, tokens, edges = true), directed = true, overPicture = true))
    }

    @Test
    fun `the notes of a finished build say what is drawn, the fit's sentence only with a plate and the left-out sentence only without one, at every size of the live designs`() {
        val strideonBrand = galleryBrands.first { it.id == "strideon" }
        val strideonContent = strideonBrand.content(strideonBrand.productIds.first(), strideonBrand.locales.first()).copy(heroSubject = strideon.first().facts.heroSubject())
        val larkwellContent = larkwell.content(larkwell.products.first(), "en")
        val designs = listOf(
            Triple("live-strideon-diagonal-surge", strideonBrand.tokens, strideonContent),
            Triple("live-strideon-full-trail-poster", strideonBrand.tokens, strideonContent),
            Triple("live-strideon-crisp-trail-split", strideonBrand.tokens, strideonContent),
            Triple("live-larkwell-deep-scrim-corner", larkwell.tokens, larkwellContent),
            Triple("live-larkwell-warm-arc-script", larkwell.tokens, larkwellContent)
        )
        var checked = 0
        var fitSaid = 0
        var leftOutSaid = 0
        val faults = mutableListOf<String>()

        for ((name, tokens, content) in designs) {
            val template = templateOf(name)

            for (format in formats) {
                val document: CreativeDocument = (buildDocumentFinished(template, format, content, tokens, exampleFonts) as? BuildResult.Built)?.document ?: continue
                val plate = document.layers.any { it.slot == "logo-plate" }
                val note = document.origin?.plateNote.orEmpty()
                checked++

                if (PLATE_FIT_NOTE in note && plate)
                    fitSaid++

                if (document.origin?.logoNote == LOGO_BARE_NOTE && !plate)
                    leftOutSaid++

                if (PLATE_FIT_NOTE in note && !plate)
                    faults += "$name ${format.id}: the logo is said to be drawn smaller for its plate and there is none"

                if (document.origin?.logoNote == LOGO_BARE_NOTE && plate)
                    faults += "$name ${format.id}: a plate is said to be left out and one is drawn"
            }
        }

        assertTrue(checked >= 60, "positive control: $checked sizes checked")
        assertTrue(fitSaid >= 1, "control: the fit sentence is told with a plate at $fitSaid sizes")
        assertTrue(leftOutSaid >= 1, "control: the left-out sentence is told without a plate at $leftOutSaid sizes")
        assertEquals(emptyList(), faults)
    }
}
