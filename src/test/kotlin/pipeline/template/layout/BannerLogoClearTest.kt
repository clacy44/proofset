package io.github.clacy44.creative.pipeline.template.layout

import io.github.clacy44.creative.pipeline.document.CreativeDocument
import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.render.Box
import io.github.clacy44.creative.pipeline.template.Template
import io.github.clacy44.creative.pipeline.template.exampleBrands
import io.github.clacy44.creative.pipeline.template.exampleFonts
import io.github.clacy44.creative.pipeline.template.limitCopy
import io.github.clacy44.creative.pipeline.template.plan.codec.PlanResult
import io.github.clacy44.creative.pipeline.template.plan.compiler.compilePlan
import io.github.clacy44.creative.pipeline.template.plan.concept.roleColorsOf
import io.github.clacy44.creative.pipeline.template.plan.direct.law.DirectionCampaign
import io.github.clacy44.creative.pipeline.template.plan.direct.law.expandDirection
import io.github.clacy44.creative.pipeline.template.plan.direct.model.AccentTarget
import io.github.clacy44.creative.pipeline.template.plan.direct.model.AlignWord
import io.github.clacy44.creative.pipeline.template.plan.direct.model.ArtDirection
import io.github.clacy44.creative.pipeline.template.plan.direct.model.Density
import io.github.clacy44.creative.pipeline.template.plan.direct.model.PhotoDirection
import io.github.clacy44.creative.pipeline.template.plan.direct.model.Style
import io.github.clacy44.creative.pipeline.template.plan.direct.model.TypeDirection
import io.github.clacy44.creative.pipeline.template.plan.model.LayoutPlan
import io.github.clacy44.creative.pipeline.template.plan.model.PictureKind
import io.github.clacy44.creative.pipeline.template.plan.model.PictureTone
import io.github.clacy44.creative.pipeline.template.plan.model.PlanType
import io.github.clacy44.creative.pipeline.template.plan.model.TypeSet
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** How far, in px, a logo may lie from the middle of the frame's height and still stand in it: the rounding of the layout. */
private const val MIDDLE_SLACK = 1.0

/** How far, in px, two boxes of a logo may differ and still be the same seat: the rounding of the layout. */
private const val SEAT_SLACK = 0.01

/**
 * From 600 px wide the words of a wide banner the plan wrote stand beside the logo, in the column the plan kept for it, where they had been held clear of it; and the logo
 * keeps the seat the plan gave it, at the corner of the build without that room. The smallest wide size, 320 by 100, keeps the room it needs.
 */
class BannerLogoClearTest {
    private val brand = exampleBrands.first()
    private val words = limitCopy(brand.content(brand.products.first(), "en"))

    private val direction = ArtDirection(
        photo = PhotoDirection(tone = PictureTone.MONO),
        type = TypeDirection(set = TypeSet.EDITORIAL, align = AlignWord.START, accent = AccentTarget.FIRST_LINE),
        style = Style.EDITORIAL,
        density = Density.RICH
    )

    private val plan: LayoutPlan = run {
        val campaign = DirectionCampaign("Wide", "A banner whose logo stands alone.", PlanType.DIAGONAL, PictureKind.SCENE, roleColorsOf(brand.tokens), true)

        expandDirection(direction, campaign).plan
    }

    private fun templateOf(of: LayoutPlan): Template = assertIs<PlanResult.Ok<Template>>(compilePlan(of, "banner-logo-clear")).value

    private val written = templateOf(plan)

    private class Built(
        val logo: Layer.Logo,
        val headline: Layer.Text,
        val legal: Layer.Text?,
        val height: Double
    )

    /** The builder's own rule at [id] with [options], which is not what the finish admits: the build before any share is tried. */
    private fun builtWith(template: Template, id: String, options: BuildOptions): CreativeDocument {
        val format = builtInFormats().first { it.id == id }
        val result = buildWithRetries(template, format, words, brand.tokens, exampleFonts, null, options)

        return assertIs<BuildResult.Built>(result, id).document
    }

    private fun built(template: Template, id: String, roomy: Boolean = true): Built {
        val format = builtInFormats().first { it.id == id }
        val document = builtWith(template, id, BuildOptions(roomyBanners = roomy))

        return Built(
            logo = document.layers.filterIsInstance<Layer.Logo>().first(),
            headline = document.layers.filterIsInstance<Layer.Text>().first { it.slot == "headline" },
            legal = document.layers.filterIsInstance<Layer.Text>().firstOrNull { it.slot == "legal" },
            height = format.height.toDouble()
        )
    }

    private fun Built.middle(): Boolean = abs(logo.y + logo.height / 2 - height / 2) <= MIDDLE_SLACK

    private fun Layer.Logo.seatedLike(other: Layer.Logo): Boolean =
        abs(x - other.x) <= SEAT_SLACK && abs(y - other.y) <= SEAT_SLACK && abs(width - other.width) <= SEAT_SLACK && abs(height - other.height) <= SEAT_SLACK

    @Test
    fun `from 600 px wide the words stand beside the logo and reach into the column that was reserved for it, and the logo keeps its seat`() {
        for (id in listOf("billboard", "email-banner", "web-hero")) {
            val format = builtInFormats().first { it.id == id }
            val now = built(written, id)
            val sideways = now.headline.x < now.logo.x + now.logo.width && now.logo.x < now.headline.x + now.headline.width
            val reserved = format.width / 4.0

            assertTrue(!sideways, "$id: the headline at ${now.headline.x} is beside the logo at ${now.logo.x}")
            assertTrue(!now.middle(), "control: the logo at y ${now.logo.y} of height ${now.logo.height} is not in the middle of ${now.height}")
            assertTrue(now.logo.seatedLike(built(written, id, roomy = false).logo), "$id: the logo at ${now.logo.x}, ${now.logo.y} is not where the build without the room seats it")
            assertTrue(
                now.headline.x < reserved - 1 || now.headline.x + now.headline.width > format.width - reserved + 1,
                "$id: the words do not reach into the column that was reserved for the logo"
            )
        }
    }

    @Test
    fun `the legal line stands beside the logo with the words and not alone under it`() {
        for (id in listOf("billboard", "email-banner", "web-hero")) {
            val now = built(written, id)
            val legal = assertNotNull(now.legal, "$id: the copy has a legal line")

            assertTrue(legal.x >= now.logo.x + now.logo.width, "$id: the legal line at ${legal.x} is under the logo, which ends at ${now.logo.x + now.logo.width}")
        }
    }

    @Test
    fun `the words of a wide banner stand after the logo's whole reach and the build's gap, whatever the logo's width`() {
        val format = builtInFormats().first { it.id == "billboard" }
        val builder = LayoutBuilder(written, format, words, brand.tokens, exampleFonts)
        val gap = LOGO_GAP * builder.frame.u
        val column = Box(x = 0.0, y = 0.0, width = 0.667 * format.width, height = format.height.toDouble())
        val wideLogo = Box(x = 12.0, y = 100.0, width = 0.28 * format.width, height = 50.0)

        // The column the plan kept for the logo, a quarter of the width, lies under a logo whose reach is over it.
        assertTrue(0.25 * format.width < wideLogo.x + wideLogo.width, "control: the quarter column is under the logo")

        val beside = assertNotNull(builder.clearOfWideLogo(column, wideLogo))
        assertTrue(beside.x >= wideLogo.x + wideLogo.width + gap - 0.01, "the words start at ${beside.x}, the logo ends at ${wideLogo.x + wideLogo.width} and the gap is $gap")

        val logoAtEnd = Box(x = format.width - 12.0 - 0.28 * format.width, y = 100.0, width = 0.28 * format.width, height = 50.0)
        val mirrored = assertNotNull(builder.clearOfWideLogo(column.copy(x = format.width - column.width), logoAtEnd))
        assertTrue(mirrored.x + mirrored.width <= logoAtEnd.x - gap + 0.01, "the words end at ${mirrored.x + mirrored.width}, the logo starts at ${logoAtEnd.x}")
    }

    @Test
    fun `the 320 by 100 banner keeps the column its logo needs and its logo stays at the corner`() {
        val now = built(written, "large-mobile-banner")
        val quarter = 320 / 4.0
        val left = now.headline.x
        val right = now.headline.x + now.headline.width

        assertTrue(left >= quarter - 1 || right <= 320 - quarter + 1, "the headline from $left to $right reaches into the quarter at the logo's side")
        assertTrue(!now.middle(), "the logo at y ${now.logo.y} stays at its corner of the 100 px")
    }

    @Test
    fun `a strip and a wide banner keep the logo where the build without the room places it`() {
        fun logoOf(id: String, roomy: Boolean) = builtWith(written, id, BuildOptions(roomyBanners = roomy)).layers.filterIsInstance<Layer.Logo>().first()

        assertEquals(logoOf("leaderboard", false), logoOf("leaderboard", true), "728 by 90")
        assertEquals(logoOf("large-leaderboard", false), logoOf("large-leaderboard", true), "970 by 90")

        for (id in listOf("billboard", "email-banner", "web-hero"))
            assertTrue(logoOf(id, true).seatedLike(logoOf(id, false)), "$id: the logo's seat")

        // Control: the words of the billboard do move with the room, so that the logo's seat is a finding and not a build that did not change.
        val words = { roomy: Boolean -> builtWith(written, "billboard", BuildOptions(roomyBanners = roomy)).layers.filterIsInstance<Layer.Text>().first { it.slot == "headline" }.x }
        assertTrue(words(true) != words(false), "control: the billboard's headline moves with the room")
    }
}
