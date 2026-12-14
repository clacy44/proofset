package io.github.clacy44.creative.pipeline.check.document

import io.github.clacy44.creative.pipeline.check.CheckOutcome
import io.github.clacy44.creative.pipeline.check.CreativeFacts
import io.github.clacy44.creative.pipeline.check.Status
import io.github.clacy44.creative.pipeline.check.builtCreative
import io.github.clacy44.creative.pipeline.check.of
import io.github.clacy44.creative.pipeline.check.review
import io.github.clacy44.creative.pipeline.document.CreativeDocument
import io.github.clacy44.creative.pipeline.document.DroppedSlot
import io.github.clacy44.creative.pipeline.document.Insets
import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.document.Origin
import io.github.clacy44.creative.pipeline.document.SqueezedSlot
import io.github.clacy44.creative.pipeline.document.style.BadgeShape
import io.github.clacy44.creative.pipeline.document.style.CtaIcon
import io.github.clacy44.creative.pipeline.document.style.Fill
import io.github.clacy44.creative.pipeline.document.style.GradientStop
import io.github.clacy44.creative.pipeline.document.style.LinkField
import io.github.clacy44.creative.pipeline.document.style.ShapeKind
import io.github.clacy44.creative.pipeline.render.badgeLayer
import io.github.clacy44.creative.pipeline.render.color.contrastRatio
import io.github.clacy44.creative.pipeline.render.ctaLayer
import io.github.clacy44.creative.pipeline.render.ImageSource
import io.github.clacy44.creative.pipeline.render.doc
import io.github.clacy44.creative.pipeline.render.imageLayer
import io.github.clacy44.creative.pipeline.render.measureLayer
import io.github.clacy44.creative.pipeline.render.migasolContext
import io.github.clacy44.creative.pipeline.render.migasolKit
import io.github.clacy44.creative.pipeline.render.seedImages
import io.github.clacy44.creative.pipeline.render.shapeLayer
import io.github.clacy44.creative.pipeline.render.solid
import io.github.clacy44.creative.pipeline.render.textLayer
import io.github.clacy44.creative.pipeline.template.larkwell
import java.awt.Color
import java.awt.image.BufferedImage
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

private fun headline(
    text: String = "Good mornings",
    x: Double = 40.0,
    y: Double = 40.0,
    w: Double = 400.0,
    h: Double = 80.0,
    size: Double = 40.0,
    color: String = "#FFFFFF",
    weight: Int = 400,
    family: String = "Inter"
) = (textLayer("headline", text, x, y, w, h, size, family = family, weight = weight, color = color)).copy(slot = "headline")

private fun logo(x: Double = 40.0, y: Double = 200.0, w: Double = 120.0, h: Double = 60.0) =
    Layer.Logo(id = "logo", name = "Logo", x = x, y = y, width = w, height = h)

private fun picture(asset: String = "hero-asset") = imageLayer("hero", asset, 300.0, 20.0, 150.0, 150.0).copy(
    slot = "hero"
)

private fun legal(text: String = "MigaSol is a fictional brand.") =
    textLayer("legal", text, 40.0, 280.0, 400.0, 20.0, 10.0, color = "#FFFFFF").copy(slot = "legal")

private fun backdrop(color: String, w: Double = 480.0, h: Double = 320.0) = shapeLayer(
    "background",
    ShapeKind.RECT,
    0.0,
    0.0,
    w,
    h,
    fill = solid(color)
)

/** A 64 x 64 picture of one color, with its last pixel changed when [speck] is set. */
private fun flatPicture(speck: Boolean): BufferedImage {
    val image = BufferedImage(64, 64, BufferedImage.TYPE_INT_RGB)
    val graphics = image.createGraphics()
    graphics.color = Color(0x1E, 0x40, 0x7A)
    graphics.fillRect(0, 0, 64, 64)
    graphics.dispose()

    if (speck)
        image.setRGB(63, 63, 0xFFFFFF)

    return image
}

private fun checks(d: CreativeDocument, facts: CreativeFacts = CreativeFacts()): List<CheckOutcome> =
    review(d, migasolContext(), migasolKit, facts)

private fun on(
    color: String,
    vararg layers: Layer,
    safe: Insets = Insets(0.0, 0.0, 0.0, 0.0)
): CreativeDocument = doc(480, 320, backdrop(color), *layers).let { it.copy(artboard = it.artboard.copy(safeArea = safe)) }

class DocumentChecksTest {
    @Test
    fun `white on black has a contrast ratio of 21 to 1`() {
        assertEquals(21.0, contrastRatio(Color.WHITE, Color.BLACK), 1e-9)
    }

    @Test
    fun `text_contrast passes for white text on a dark background, stating that it passed`() {
        val result = checks(on("#000000", headline(), logo())).of("text_contrast").single()
        assertEquals(Status.PASS, result.status)
    }

    @Test
    fun `text_contrast fails when the text color is close to its background, and names the layer, the ratio and the limit`() {
        val result = checks(on("#222222", headline(color = "#282828", size = 20.0), logo()))
            .of("text_contrast")
            .single()
        assertEquals(Status.WARNING, result.status)
        assertEquals("headline", result.layerId)
        assertTrue(result.measured!!.endsWith(" to 1") && result.limit == "4.5 to 1", result.toString())
    }

    @Test
    fun `text_contrast fails for white text on a white background`() {
        assertEquals(Status.WARNING, checks(on("#FFFFFF", headline(), logo())).of("text_contrast").single().status)
    }

    @Test
    fun `text_contrast has no background pixels to measure when the text is off the artboard`() {
        val result = checks(on("#000000", headline(x = 900.0), logo())).of("text_contrast").single()
        assertEquals(Status.WARNING, result.status)
        assertTrue("no background pixels" in result.message, result.message)
    }

    @Test
    fun `large text needs only 3 to 1 and bold text from 18_67 px counts as large`() {
        // #8A8A8A on white is about 3.45 to 1.
        fun status(size: Double, weight: Int) =
            checks(on("#FFFFFF", headline(color = "#8A8A8A", size = size, weight = weight, h = 100.0), logo()))
                .of("text_contrast")
                .single()
                .status
        assertEquals(Status.PASS, status(30.0, 400))
        assertEquals(Status.WARNING, status(14.0, 400))
        assertEquals(Status.PASS, status(20.0, 700))
        assertEquals(Status.WARNING, status(20.0, 400))
    }

    @Test
    fun `a CTA is judged against its fill and a badge against its fill`() {
        val cta = ctaLayer("cta", "Shop now", 40.0, 140.0, 200.0, 50.0, 22.0, solid("#FFD000"), "#FFFFFF", 25.0)
        val badge = badgeLayer(
            "badge",
            BadgeShape.CIRCLE,
            listOf("New"),
            320.0,
            140.0,
            100.0,
            100.0,
            30.0,
            solid("#000000"),
            "#FFFFFF"
        )
        val out = checks(on("#000000", headline(), logo(), cta, badge)).of("text_contrast")
        assertEquals(listOf("cta"), out.map { it.layerId }, out.toString()) // white on yellow fails; the badge passes
        assertEquals(Status.WARNING, out.single().status)
    }

    @Test
    fun `a gradient fill is judged by the mean of its stops`() {
        val gradient = Fill.Linear(
            0.0,
            listOf(
                GradientStop(0.0, "#000000"),
                GradientStop(1.0, "#202020")
            )
        )
        val cta = ctaLayer("cta", "Shop now", 40.0, 140.0, 200.0, 50.0, 22.0, gradient, "#FFFFFF", 25.0)
        assertEquals(
            Status.PASS,
            checks(on("#FFFFFF", headline(color = "#000000"), logo(), cta)).of("text_contrast").single().status
        )
    }

    @Test
    fun `text_overflow is a warning when the text leaves its box and blocking when it leaves the artboard`() {
        val long = "A very long headline that cannot possibly fit in this box ".repeat(3)
        val wraps = "A long headline that wraps onto several lines"
        val warn = checks(
            on(
                "#000000",
                textLayer("headline", wraps, 40.0, 40.0, 200.0, 40.0, 30.0, color = "#FFFFFF").copy(slot = "headline"),
                logo()
            )
        )
            .of("text_overflow").single()
        assertEquals(Status.WARNING, warn.status)
        assertEquals("headline", warn.layerId)
        val block = checks(
            on(
                "#000000",
                textLayer("headline", long, 40.0, 220.0, 400.0, 40.0, 30.0, color = "#FFFFFF").copy(slot = "headline"),
                logo()
            )
        )
            .of("text_overflow").single()
        assertEquals(Status.BLOCKING, block.status)
    }

    @Test
    fun `text that stays inside its box passes text_overflow`() {
        assertEquals(Status.PASS, checks(on("#000000", headline(), logo())).of("text_overflow").single().status)
    }

    private fun subline(y: Double, text: String = "Small treats for long summer days.") =
        textLayer("subheadline", text, 40.0, y, 400.0, 40.0, 20.0, color = "#FFFFFF").copy(slot = "subheadline")

    private fun inkBottom(layer: Layer.Text) = measureLayer(layer, migasolContext()).bounds.let { it.y + it.height }

    private fun inkTop(layer: Layer.Text) = measureLayer(layer, migasolContext()).bounds.y

    @Test
    fun `copy_spacing blocks two pieces of copy that overlap, naming the lower one`() {
        val result = checks(on("#000000", headline(), subline(y = 60.0), logo())).of("copy_spacing").single()
        assertEquals(Status.BLOCKING, result.status)
        assertEquals("subheadline", result.layerId)
        assertTrue("overlaps" in result.message && "\"headline\"" in result.message, result.message)
    }

    @Test
    fun `copy_spacing warns when two pieces of copy are closer than the clearance and passes beyond it`() {
        val head = headline(h = 50.0)
        val bottom = inkBottom(head)
        // The clearance of a 480 x 320 artboard is 0.008 of its shorter side, 2.6 px.
        fun below(gap: Double) = subline(y = bottom + gap - inkTop(subline(y = 0.0)))
        val close = checks(on("#000000", head, below(1.0), logo())).of("copy_spacing").single()
        assertEquals(Status.WARNING, close.status, close.toString())
        assertEquals("subheadline", close.layerId)
        assertEquals(Status.PASS, checks(on("#000000", head, below(12.0), logo())).of("copy_spacing").single().status)
    }

    @Test
    fun `copy_spacing leaves out copy that is not one of the layout's pieces and a button beside the text it keeps clear of`() {
        val own = textLayer("note", "Added by a person", 40.0, 60.0, 400.0, 40.0, 20.0, color = "#FFFFFF")
        assertEquals(Status.PASS, checks(on("#000000", headline(), own, logo())).of("copy_spacing").single().status)
    }

    @Test
    fun `a built-in creative passes copy_spacing and blocks once its headline is three times as long`() {
        val built = builtCreative(larkwell, "social-square", "en", withBadge = false)
        assertEquals(Status.PASS, review(built.document, built.renderContext, larkwell.kit).of("copy_spacing").single().status)
        val headline = built.document.layers.first { it.slot == "headline" } as Layer.Text
        val longer = built.document.copy(layers = built.document.layers.map { if (it === headline) headline.copy(text = (headline.text + " ").repeat(3).trim()) else it })
        val outcomes = review(longer, built.renderContext, larkwell.kit).of("copy_spacing")
        assertTrue(outcomes.isNotEmpty() && outcomes.all { it.status == Status.BLOCKING }, outcomes.toString())
        assertTrue(outcomes.all { it.layerId != null && it.measured!!.startsWith("overlaps by") }, outcomes.toString())
    }

    @Test
    fun `safe_area warns outside the safe area, blocks outside the artboard and passes inside`() {
        val safe = Insets(30.0, 30.0, 30.0, 30.0)
        assertEquals(
            Status.PASS,
            checks(on("#000000", headline(), logo(), safe = safe)).of("safe_area").single().status
        )
        val warn = checks(on("#000000", headline(x = 10.0), logo(), safe = safe)).of("safe_area").single()
        assertEquals(Status.WARNING, warn.status)
        assertEquals("headline", warn.layerId)
        assertEquals(
            Status.BLOCKING,
            checks(on("#000000", headline(x = -60.0), logo(), safe = safe)).of("safe_area").single().status
        )
    }

    @Test
    fun `safe_area uses the rotated bounds`() {
        val safe = Insets(5.0, 5.0, 5.0, 5.0)
        // Upright, a 40 x 200 pill at x 430..470 is inside the safe area; turned a quarter about its center it spans x
        // 350..550.
        fun pill(rotation: Double) = badgeLayer(
            "badge",
            BadgeShape.PILL,
            listOf("New"),
            430.0,
            60.0,
            40.0,
            200.0,
            24.0,
            solid("#FF0000"),
            "#FFFFFF",
            rotation = rotation
        )
        assertEquals(
            Status.PASS,
            checks(on("#000000", headline(), logo(), pill(0.0), safe = safe)).of("safe_area").single().status
        )
        val turned = checks(on("#000000", headline(), logo(), pill(90.0), safe = safe)).of("safe_area").single()
        assertEquals(Status.BLOCKING, turned.status)
        assertEquals("badge", turned.layerId)
    }

    @Test
    fun `logo_min_size warns below the larger of 5 percent of the short side and 20 px`() {
        assertEquals(Status.PASS, checks(on("#000000", headline(), logo(h = 60.0))).of("logo_min_size").single().status)
        val small = checks(on("#000000", headline(), logo(w = 30.0, h = 15.0))).of("logo_min_size").single()
        assertEquals(Status.WARNING, small.status)
        assertEquals("logo", small.layerId)
    }

    @Test
    fun `required_content blocks a missing headline and a missing logo`() {
        // Restated for the picture warning: the passing case and the single-outcome case now carry a picture, so that
        // the headline and logo alone decide.
        assertEquals(
            Status.PASS,
            checks(on("#000000", headline(), logo(), picture())).of("required_content").single().status
        )
        assertEquals(
            1,
            checks(on("#000000", logo(), picture())).of("required_content").count { it.status == Status.BLOCKING }
        )
        assertEquals(
            1,
            checks(on("#000000", headline(), picture())).of("required_content").count { it.status == Status.BLOCKING }
        )
        val hidden = headline().copy(visible = false)
        assertEquals(
            Status.BLOCKING,
            checks(on("#000000", hidden, logo(), picture())).of("required_content").single().status
        )
    }

    private fun requiredContent(
        vararg layers: Layer,
        legalRequired: Boolean = false
    ): List<CheckOutcome> =
        checks(
            on("#000000", *layers).copy(origin = Origin("diagonal", "social-square", "p", "en", legalRequired = legalRequired))
        )
            .of("required_content")

    @Test
    fun `required_content warns, and does not block, when the creative shows no picture`() {
        val noImageLayer = checks(on("#000000", headline(), logo())).of("required_content").single()
        assertEquals(Status.WARNING, noImageLayer.status)
        assertEquals(
            "The creative shows no picture: add one, or approve it as it is if that is intended.",
            noImageLayer.message
        )
        assertEquals(null, noImageLayer.layerId)
        // An image layer with no picture set shows none, and is named.
        val noAsset = checks(on("#000000", headline(), logo(), picture(asset = ""))).of("required_content").single()
        assertEquals(Status.WARNING, noAsset.status)
        assertEquals("hero", noAsset.layerId)
        // A picture that is hidden is not shown.
        assertEquals(
            Status.WARNING,
            checks(on("#000000", headline(), logo(), picture().copy(visible = false)))
                .of("required_content")
                .single()
                .status
        )
        // With a picture shown there is no such outcome, and a picture the source cannot load is still missing_image's
        // to report.
        val shown = checks(on("#000000", headline(), logo(), picture()))
        assertEquals(listOf(Status.PASS), shown.of("required_content").map { it.status })
        assertEquals(Status.BLOCKING, shown.of("missing_image").single().status)
    }

    @Test
    fun `required_content blocks a creative that no longer shows a legal line the brief marks required`() {
        val ok = listOf(headline(), logo(), picture())
        // required and present: passes
        assertEquals(
            listOf(Status.PASS),
            requiredContent(*ok.toTypedArray(), legal(), legalRequired = true).map { it.status }
        )
        // required and hidden: blocks, and names the layer
        val hidden = requiredContent(*ok.toTypedArray(), legal().copy(visible = false), legalRequired = true).single()
        assertEquals(Status.BLOCKING, hidden.status)
        assertEquals("legal", hidden.layerId)
        assertEquals("The brief marks the legal line required and this creative does not show it: show the hidden layer or add the line back.", hidden.message)
        // required and deleted: blocks
        assertEquals(
            listOf(Status.BLOCKING),
            requiredContent(*ok.toTypedArray(), legalRequired = true).map { it.status }
        )
        // required, shown, but with no words: blocks
        assertEquals(
            listOf(Status.BLOCKING),
            requiredContent(*ok.toTypedArray(), legal(text = "  "), legalRequired = true).map { it.status }
        )
        // not required and deleted: says nothing about the legal line
        assertEquals(listOf(Status.PASS), requiredContent(*ok.toTypedArray(), legalRequired = false).map { it.status })
        // a layer is the legal line by its link when its slot is gone (an edited copy of the line)
        val relinked = legal().copy(slot = null, link = LinkField.LEGAL)
        assertEquals(
            listOf(Status.PASS),
            requiredContent(*ok.toTypedArray(), relinked, legalRequired = true).map { it.status }
        )
        // a document with no origin (a blank one) has no mark
        assertEquals(
            listOf(Status.PASS),
            checks(on("#000000", *ok.toTypedArray())).of("required_content").map { it.status }
        )
    }

    @Test
    fun `missing_image blocks an image the source cannot find, and a logo it cannot find`() {
        val missing = imageLayer("hero", "nowhere", 0.0, 0.0, 100.0, 100.0)
        assertEquals(
            Status.BLOCKING,
            checks(on("#000000", headline(), logo(), missing)).of("missing_image").single().status
        )
        val noLogo = logo().copy(asset = "also-nowhere")
        assertEquals("logo", checks(on("#000000", headline(), noLogo)).of("missing_image").single().layerId)
        assertEquals(Status.PASS, checks(on("#000000", headline(), logo())).of("missing_image").single().status)
    }

    @Test
    fun `image_resolution warns above 1_5 times, informs from 1_0 to 1_5 and passes below`() {
        // The pack photograph's own size is read from the picture, so the enlargement is exactly the factor.
        val pack = seedImages.image("pack")!!
        fun at(factor: Double) = checks(
            on(
                "#000000",
                headline(),
                logo(),
                imageLayer("hero", "pack", 0.0, 0.0, pack.width * factor, pack.height * factor)
            )
        ).of("image_resolution").single()
        assertEquals(Status.PASS, at(0.8).status)
        assertEquals(Status.INFO, at(1.2).status)
        val warn = at(2.0)
        assertEquals(Status.WARNING, warn.status)
        assertEquals("hero", warn.layerId)
        assertNotNull(warn.measured)
    }

    @Test
    fun `image_resolution passes a picture of one flat color however far it is enlarged, and still warns for a small photograph`() {
        val flat = flatPicture(speck = false)
        val speckled = flatPicture(speck = true)
        val pictures = ImageSource { ref ->
            when (ref) {
                "plain" -> flat
                "speckled" -> speckled
                else -> seedImages.image(ref)
            }
        }
        fun outcomesOf(asset: String, factor: Double): List<CheckOutcome> {
            val pack = pictures.image(asset)!!
            val picture = imageLayer("hero", asset, 0.0, 0.0, pack.width * factor, pack.height * factor)

            return review(on("#000000", headline(), logo(), picture), migasolContext(pictures), migasolKit, CreativeFacts())
        }

        val plain = outcomesOf("plain", 17.7)
        assertEquals(Status.PASS, plain.of("image_resolution").single().status, plain.of("image_resolution").toString())
        // The one warning the creative had is gone, so nothing in its review is worse than a note and it counts as ready.
        assertTrue(plain.none { it.check == "image_resolution" && it.status > Status.INFO }, plain.toString())
        assertEquals(Status.WARNING, outcomesOf("speckled", 17.7).of("image_resolution").single().status)
        assertEquals(Status.WARNING, outcomesOf("pack", 2.0).of("image_resolution").single().status)
    }

    @Test
    fun `missing_glyphs blocks text the font cannot draw`() {
        val result = checks(on("#000000", headline(text = "\u6F22\u5B57"), logo())).of("missing_glyphs").single()
        assertEquals(Status.BLOCKING, result.status)
        assertEquals("headline", result.layerId)
    }

    @Test
    fun `font_fallback warns when the family is not registered`() {
        val result = checks(on("#000000", headline(family = "No Such Family"), logo())).of("font_fallback").single()
        assertEquals(Status.WARNING, result.status)
    }

    @Test
    fun `layout_dropped gives one INFO per dropped slot and a pass when nothing was dropped`() {
        val base = on("#000000", headline(), logo())
        assertEquals(Status.PASS, checks(base).of("layout_dropped").single().status)
        val dropped = base.copy(
            origin = Origin(
                "diagonal",
                "mobile-banner",
                "p",
                "en",
                listOf(DroppedSlot("eyebrow", "not enough room"), DroppedSlot("subheadline", "not enough room"))
            )
        )
        val out = checks(dropped).of("layout_dropped")
        assertEquals(listOf("eyebrow", "subheadline"), out.map { it.layerId })
        assertTrue(out.all { it.status == Status.INFO })
    }

    @Test
    fun `text_squeezed warns once per squeezed slot, names the size reached and passes when nothing was squeezed`() {
        val base = on("#000000", headline(), logo())
        assertEquals(Status.PASS, checks(base).of("text_squeezed").single().status)
        val squeezed = base.copy(
            origin = Origin(
                "arch", "skyscraper", "p", "es-MX",
                squeezed = listOf(SqueezedSlot("headline", 9.7, 10.2), SqueezedSlot("cta", 8.0, 10.0))
            )
        )
        val out = checks(squeezed).of("text_squeezed")
        assertEquals(listOf("headline", "cta"), out.map { it.layerId })
        assertTrue(out.all { it.status == Status.WARNING })
        assertEquals(
            "The headline was reduced to 9.7 px to fit this size (the layout's minimum is 10.2 px). Shorten the copy or edit this size by hand.",
            out.first().message
        )
        assertEquals("9.7 px", out.first().measured)
        assertEquals("10.2 px", out.first().limit)
        // Restated: the button was "button text" and is now "the button label", the layout's own name for it (one
        // owner, slotSentenceName).
        assertEquals(
            "The button label was reduced to 8.0 px to fit this size (the layout's minimum is 10.0 px). Shorten the copy or edit this size by hand.",
            out.last().message
        )
    }

    @Test
    fun `layout_dropped and text_squeezed name every slot in plain words, never by its id`() {
        val base = on("#000000", headline(), logo())
        val dropped = listOf("eyebrow", "subheadline", "legal", "badge", "hero", "sun-halo").map { DroppedSlot(it, "the reason") }
        val sentences = checks(base.copy(origin = Origin("arch", "skyscraper", "p", "en", dropped))).of("layout_dropped")
        assertEquals(
            listOf(
                "The eyebrow was left out: the reason.",
                "The subheadline was left out: the reason.",
                "The legal line was left out: the reason.",
                "The badge was left out: the reason.",
                "The hero image was left out: the reason.",
                "The sun-halo layer was left out: the reason."
            ),
            sentences.map { it.message }
        )
        // the slot id stays the data (layerId); only the sentence changes
        assertEquals(
            listOf("eyebrow", "subheadline", "legal", "badge", "hero", "sun-halo"),
            sentences.map { it.layerId }
        )
        val squeezed = checks(
            base.copy(
                origin = Origin(
                    "arch",
                    "skyscraper",
                    "p",
                    "en",
                    squeezed = listOf(SqueezedSlot("headline", 9.7, 10.2), SqueezedSlot("cta", 8.0, 10.0))
                )
            )
        )
        assertEquals(
            listOf("The headline was reduced to 9.7 px", "The button label was reduced to 8.0 px"),
            squeezed.of("text_squeezed").map { it.message.substringBefore(" to fit") }
        )
    }

    @Test
    fun `a layer that is hidden is not checked`() {
        val hidden = headline(color = "#282828").copy(visible = false)
        assertEquals(
            Status.PASS,
            checks(
                on(
                    "#222222",
                    hidden,
                    logo(),
                    textLayer("headline2", "x", 40.0, 40.0, 100.0, 40.0, 30.0, color = "#FFFFFF")
                )
            ).of("text_contrast").single().status
        )
    }

    @Test
    fun `an icon-bearing CTA that fits is not an overflow`() {
        val cta = ctaLayer(
            "cta",
            "Shop now",
            40.0,
            140.0,
            220.0,
            50.0,
            22.0,
            solid("#FFD000"),
            "#000000",
            25.0,
            icon = CtaIcon.ARROW
        )
        assertEquals(Status.PASS, checks(on("#000000", headline(), logo(), cta)).of("text_overflow").single().status)
    }

    // ---- a check with nothing to measure never says PASS (NOT_CHECKED sorts above INFO and below WARNING, so the worst status of a
    // creative that only has not-checked findings is NOT_CHECKED, and any warning or blocking finding still outranks
    // it)

    @Test
    fun `image_resolution is not checked for a picture that did not load, beside the blocking missing_image`() {
        val outcomes = checks(on("#000000", headline(), logo(), imageLayer("hero", "nowhere", 0.0, 0.0, 100.0, 100.0)))
        val resolution = outcomes.of("image_resolution").single()
        assertEquals(Status.NOT_CHECKED, resolution.status)
        assertEquals("hero", resolution.layerId)
        assertTrue("did not load" in resolution.message, resolution.message)
        assertEquals(Status.BLOCKING, outcomes.of("missing_image").single().status)
    }

    @Test
    fun `image_resolution is not checked when the creative has no picture`() {
        val resolution = checks(on("#000000", headline(), logo())).of("image_resolution").single()
        assertEquals(Status.NOT_CHECKED, resolution.status)
        assertTrue("no picture" in resolution.message, resolution.message)
    }

    @Test
    fun `logo_min_size is not checked when there is no visible logo`() {
        val none = checks(on("#000000", headline())).of("logo_min_size").single()
        assertEquals(Status.NOT_CHECKED, none.status)
        assertTrue("no visible logo" in none.message, none.message)
        val hidden = checks(on("#000000", headline(), logo().copy(visible = false))).of("logo_min_size").single()
        assertEquals(Status.NOT_CHECKED, hidden.status)
    }

    @Test
    fun `text_contrast is not checked when there is no text`() {
        val result = checks(on("#000000", logo())).of("text_contrast").single()
        assertEquals(Status.NOT_CHECKED, result.status)
        assertTrue("no text" in result.message, result.message)
    }

    @Test
    fun `text_overflow is not checked when there is no text`() {
        val result = checks(on("#000000", logo())).of("text_overflow").single()
        assertEquals(Status.NOT_CHECKED, result.status)
        assertTrue("no text" in result.message, result.message)
    }

    @Test
    fun `a badge with no visible fill is measured against what is behind it`() {
        fun badge() = badgeLayer(
            "badge",
            BadgeShape.PILL,
            listOf("New"),
            320.0,
            140.0,
            120.0,
            50.0,
            28.0,
            solid("#00000000"),
            "#FFFFFF"
        )
        val onWhite = checks(on("#FFFFFF", headline(color = "#000000"), logo(), badge())).of("text_contrast").single()
        assertEquals(Status.WARNING, onWhite.status)
        assertEquals("badge", onWhite.layerId)
        assertTrue("no background pixels" !in onWhite.message, onWhite.message)
        assertEquals("1.0 to 1", onWhite.measured)
        assertEquals(
            Status.PASS,
            checks(on("#000000", headline(), logo(), badge())).of("text_contrast").single().status
        )
    }
}
