package io.github.clacy44.creative.pipeline.template.plan.variety

import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.template.migasol
import io.github.clacy44.creative.pipeline.template.plan.compiler.basePlan
import io.github.clacy44.creative.pipeline.template.plan.compiler.proofCampaignOf
import io.github.clacy44.creative.pipeline.template.plan.model.Area
import io.github.clacy44.creative.pipeline.template.plan.model.Badge
import io.github.clacy44.creative.pipeline.template.plan.model.BadgeStyle
import io.github.clacy44.creative.pipeline.template.plan.model.FillRole
import io.github.clacy44.creative.pipeline.template.plan.model.HeadlineAccent
import io.github.clacy44.creative.pipeline.template.plan.model.Panel
import io.github.clacy44.creative.pipeline.template.plan.model.PanelShape
import io.github.clacy44.creative.pipeline.template.plan.model.Picture
import io.github.clacy44.creative.pipeline.template.plan.model.PictureFocus
import io.github.clacy44.creative.pipeline.template.plan.model.PictureMask
import io.github.clacy44.creative.pipeline.template.plan.model.PictureTone
import io.github.clacy44.creative.pipeline.template.plan.model.Role
import io.github.clacy44.creative.pipeline.template.plan.model.ShapeLayout
import io.github.clacy44.creative.pipeline.template.plan.model.TypeSet
import io.github.clacy44.creative.pipeline.template.plan.model.planShapes
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.PROOF_HERO
import io.github.clacy44.creative.pipeline.template.plan.richness.uncheckedPlan
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlinx.coroutines.runBlocking

/** What each axis of the signature reads from a small layout, and which devices the built size shows. */
class PlanSignatureTest {
    /** The example plan's square layout with no panels on a surface ground: nothing under the words but the ground. */
    private val bare: ShapeLayout = checkNotNull(basePlan.layouts[AspectClass.SQUARE])
        .copy(panels = emptyList(), background = Role.SURFACE)

    private fun picture(area: Area, mask: PictureMask = PictureMask.NONE, tone: PictureTone = PictureTone.NONE) =
        Picture(area, mask, PictureFocus.CENTER, 100, tone)

    private fun layoutWith(picture: Area?, text: Area) = bare.copy(
        picture = picture?.let { picture(it) },
        text = bare.text.copy(area = text)
    )

    private fun placeOf(picture: Area?, text: Area) = classSignatureOf(layoutWith(picture, text), emptySet()).place

    @Test
    fun `the picture on the right, on the left, above and below the words`() {
        assertEquals(PicturePlace.RIGHT, placeOf(Area(6, 0, 6, 12), Area(0, 3, 6, 6)))
        assertEquals(PicturePlace.LEFT, placeOf(Area(0, 0, 6, 12), Area(6, 3, 6, 6)))
        assertEquals(PicturePlace.TOP, placeOf(Area(0, 0, 12, 5), Area(0, 6, 12, 5)))
        assertEquals(PicturePlace.BOTTOM, placeOf(Area(0, 7, 12, 5), Area(0, 0, 12, 6)))
    }

    @Test
    fun `a picture that is as far across as it is down from the words counts as beside them`() {
        assertEquals(PicturePlace.RIGHT, placeOf(Area(8, 8, 4, 4), Area(2, 2, 4, 4)))
        assertEquals(PicturePlace.LEFT, placeOf(Area(0, 8, 4, 4), Area(6, 2, 4, 4)))
    }

    @Test
    fun `a picture of 100 cells or more is full, and so is one centered on the words, to within a cell`() {
        assertEquals(PicturePlace.FULL, placeOf(Area(0, 0, 12, 9), Area(0, 9, 12, 3)))
        assertEquals(PicturePlace.FULL, placeOf(Area(0, 0, 10, 10), Area(0, 9, 12, 3)))
        assertEquals(PicturePlace.FULL, placeOf(Area(2, 2, 8, 8), Area(2, 3, 8, 6)))
        assertEquals(PicturePlace.FULL, placeOf(Area(3, 2, 8, 8), Area(2, 3, 8, 6)))
        assertEquals(PicturePlace.RIGHT, placeOf(Area(4, 2, 8, 8), Area(2, 3, 8, 6)))
    }

    @Test
    fun `no picture is no place, no share, no mask and no tone`() {
        val signature = classSignatureOf(layoutWith(null, Area(0, 3, 6, 6)), emptySet())

        assertEquals(PicturePlace.NONE, signature.place)
        assertEquals(0.0, signature.share)
        assertEquals(MaskClass.NONE, signature.mask)
        assertEquals(PictureTone.NONE, signature.tone)
    }

    @Test
    fun `the share is the cells of the picture on the artboard over 144`() {
        assertEquals(0.5, classSignatureOf(layoutWith(Area(6, 0, 6, 12), Area(0, 3, 6, 6)), emptySet()).share)
        assertEquals(36.0 / 144, classSignatureOf(layoutWith(Area(0, 0, 6, 6), Area(0, 8, 6, 4)), emptySet()).share)
        assertEquals(0.5, classSignatureOf(layoutWith(Area(6, 0, 12, 12), Area(0, 3, 6, 6)), emptySet()).share)
    }

    @Test
    fun `each window shape falls in one of four classes`() {
        val expected = mapOf(
            PictureMask.NONE to MaskClass.RECT,
            PictureMask.ARCH to MaskClass.ARCH,
            PictureMask.ARCH_OUTLINED to MaskClass.ARCH,
            PictureMask.ELLIPSE to MaskClass.ROUND,
            PictureMask.CIRCLE to MaskClass.ROUND,
            PictureMask.CIRCLE_OUTLINED to MaskClass.ROUND,
            PictureMask.FRAMED to MaskClass.FRAMED
        )

        assertEquals(PictureMask.entries.toSet(), expected.keys)

        for ((mask, word) in expected)
            assertEquals(word, maskClassOf(picture(Area(6, 0, 6, 12), mask)), mask.name)
    }

    private fun groundOf(layout: ShapeLayout) = classSignatureOf(layout, emptySet()).ground

    private fun panel(area: Area, color: Role, overPicture: Boolean = false, opacity: Int = 100) =
        Panel(PanelShape.RECT, area, color, opacity, overPicture)

    @Test
    fun `the ground is the color the rules find under the text area`() {
        val words = Area(0, 3, 6, 6)

        assertEquals(TextGround.SURFACE, groundOf(layoutWith(Area(6, 0, 6, 12), words)))
        assertEquals(
            TextGround.ACCENT,
            groundOf(layoutWith(Area(6, 0, 6, 12), words).copy(panels = listOf(panel(Area(0, 0, 6, 12), Role.ACCENT))))
        )
        assertEquals(TextGround.INK, groundOf(layoutWith(null, words).copy(background = Role.INK)))
    }

    @Test
    fun `words on a tinted photograph are photo, and on an untoned one the rules cannot say`() {
        val words = Area(2, 3, 8, 6)
        val over = bare.copy(background = Role.PRIMARY, text = bare.text.copy(area = words))
        val tinted = over.copy(picture = picture(Area(0, 0, 12, 12), tone = PictureTone.TINTED))
        val plain = over.copy(picture = picture(Area(0, 0, 12, 12)))

        assertEquals(TextGround.PHOTO, groundOf(tinted))
        assertEquals(TextGround.UNKNOWN, groundOf(plain))
        assertEquals(TextGround.PRIMARY, groundOf(tinted.copy(panels = listOf(panel(Area(0, 0, 12, 12), Role.PRIMARY, true)))))
    }

    @Test
    fun `a panel that crosses the words, a see-through one and a secondary ground are unknown`() {
        val words = Area(0, 3, 6, 6)

        assertEquals(TextGround.UNKNOWN, groundOf(layoutWith(null, words).copy(panels = listOf(panel(Area(0, 0, 6, 5), Role.ACCENT)))))
        val seeThrough = panel(Area(0, 0, 12, 12), Role.ACCENT, opacity = 60)

        assertEquals(TextGround.UNKNOWN, groundOf(layoutWith(null, words).copy(panels = listOf(seeThrough))))
        assertEquals(TextGround.UNKNOWN, groundOf(layoutWith(null, words).copy(background = Role.SECONDARY)))
    }

    @Test
    fun `tone, alignment, logo, button and badge are read as written, and no badge is null`() {
        val layout = layoutWith(Area(6, 0, 6, 12), Area(0, 3, 6, 6))
        val toned = layout.copy(
            picture = picture(Area(6, 0, 6, 12), tone = PictureTone.DEEP),
            badge = Badge(Area(10, 0, 2, 2), BadgeStyle.RIBBON, FillRole.ACCENT, 0)
        )
        val signature = classSignatureOf(toned, emptySet())

        assertEquals(PictureTone.DEEP, signature.tone)
        assertEquals(toned.text.align, signature.align)
        assertEquals(toned.logo.place, signature.logo)
        assertEquals(toned.button.shape, signature.buttonShape)
        assertEquals(toned.button.icon, signature.buttonIcon)
        assertEquals(BadgeStyle.RIBBON, signature.badge)
        assertNull(classSignatureOf(layout.copy(badge = null), emptySet()).badge)
    }

    @Test
    fun `every panel word has its family, and a rect, a rounded rectangle and a fade have none`() {
        val none = setOf(
            PanelShape.RECT,
            PanelShape.ROUNDED,
            PanelShape.FADE_FROM_TOP,
            PanelShape.FADE_FROM_BOTTOM,
            PanelShape.FADE_FROM_LEFT,
            PanelShape.FADE_FROM_RIGHT
        )
        val families = PanelShape.entries.filter { it !in none }.groupBy { familyOf(it) }

        assertEquals(none, PanelShape.entries.filter { familyOf(it) == null }.toSet())
        assertEquals(
            setOf(
                PanelShape.BAND_UP,
                PanelShape.BAND_DOWN,
                PanelShape.SLANT_UP,
                PanelShape.SLANT_DOWN,
                PanelShape.LEAN_RIGHT,
                PanelShape.LEAN_LEFT,
                PanelShape.CHEVRONS
            ),
            families.getValue(DeviceFamily.BANDS).toSet()
        )
        assertEquals(
            setOf(
                PanelShape.CORNER_TOP_LEFT,
                PanelShape.CORNER_TOP_RIGHT,
                PanelShape.CORNER_BOTTOM_LEFT,
                PanelShape.CORNER_BOTTOM_RIGHT,
                PanelShape.TRIANGLE,
                PanelShape.TRIANGLE_OUTLINE
            ),
            families.getValue(DeviceFamily.TRIANGLES).toSet()
        )
        assertEquals(setOf(PanelShape.ELLIPSE, PanelShape.CIRCLE, PanelShape.ARCH), families.getValue(DeviceFamily.ROUNDS).toSet())
        assertEquals(
            setOf(
                PanelShape.RING,
                PanelShape.ARCS,
                PanelShape.RECT_OUTLINE,
                PanelShape.ROUNDED_OUTLINE,
                PanelShape.BAND_UP_OUTLINE,
                PanelShape.BAND_DOWN_OUTLINE,
                PanelShape.RULE
            ),
            families.getValue(DeviceFamily.LINES).toSet()
        )
        assertEquals(
            setOf(
                PanelShape.DOTS,
                PanelShape.HATCH,
                PanelShape.PERFORATION,
                PanelShape.BARCODE,
                PanelShape.RAYS,
                PanelShape.CORNER_MARKS,
                PanelShape.BRUSH
            ),
            families.getValue(DeviceFamily.MARKS).toSet()
        )
    }

    @Test
    fun `a plan's signature has the five classes it writes, its type set and its accent, and the devices it is given`() {
        val plan = basePlan.copy(typeSet = TypeSet.EDITORIAL, headlineAccent = HeadlineAccent.LAST_LINE)
        val signature = signatureOf(plan, mapOf(AspectClass.SQUARE to setOf(DeviceFamily.BANDS)))

        assertEquals(planShapes, signature.classes.keys.toList())
        assertEquals(setOf(DeviceFamily.BANDS), signature.classes.getValue(AspectClass.SQUARE).devices)
        assertEquals(emptySet(), signature.classes.getValue(AspectClass.PORTRAIT).devices)
        assertEquals(TypeSet.EDITORIAL, signature.typeSet)
        assertEquals(HeadlineAccent.LAST_LINE, signature.headlineAccent)
    }

    private val campaign = proofCampaignOf(migasol)
    private val content = campaign.copy.getValue("en").copy(hero = PROOF_HERO)
    private val squares = builtInFormats().filter { it.width == it.height }

    /** The base plan's square with a circle panel and a rect panel, in the order given, so that one hides the other. */
    private fun squareDevicesOf(vararg panels: Panel): Set<DeviceFamily> {
        val plan = basePlan.copy(layouts = basePlan.layouts.copy(square = basePlan.layouts.square.copy(panels = panels.toList())))
        val signature = runBlocking {
            signatureOf(uncheckedPlan(plan, "made-sig"), squares, content, campaign.tokens, campaign.fonts)
        }

        return signature.classes.getValue(AspectClass.SQUARE).devices
    }

    @Test
    fun `a device drawn over the ground is a family, and the same device under an opaque panel is not seen`() {
        val circle = Panel(PanelShape.CIRCLE, Area(2, 0, 3, 3), Role.ACCENT, 100, false)
        val cover = panel(Area(0, 0, 6, 12), Role.PRIMARY)

        assertEquals(setOf(DeviceFamily.ROUNDS), squareDevicesOf(cover, circle))
        assertEquals(emptySet(), squareDevicesOf(circle, cover))
    }
}
