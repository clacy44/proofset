package io.github.clacy44.creative.pipeline.template.plan.direct.rules

import io.github.clacy44.creative.pipeline.template.plan.direct.model.AccentFace
import io.github.clacy44.creative.pipeline.template.plan.direct.model.AccentTarget
import io.github.clacy44.creative.pipeline.template.plan.direct.model.AlignWord
import io.github.clacy44.creative.pipeline.template.plan.direct.model.Arrangement
import io.github.clacy44.creative.pipeline.template.plan.direct.model.ArtDirection
import io.github.clacy44.creative.pipeline.template.plan.direct.model.ButtonDirection
import io.github.clacy44.creative.pipeline.template.plan.direct.model.ButtonPlace
import io.github.clacy44.creative.pipeline.template.plan.direct.model.Density
import io.github.clacy44.creative.pipeline.template.plan.direct.model.HeadlineTilt
import io.github.clacy44.creative.pipeline.template.plan.direct.model.LogoDirection
import io.github.clacy44.creative.pipeline.template.plan.direct.model.PhotoDirection
import io.github.clacy44.creative.pipeline.template.plan.direct.model.RiderDirection
import io.github.clacy44.creative.pipeline.template.plan.direct.model.SeamDirection
import io.github.clacy44.creative.pipeline.template.plan.direct.model.Style
import io.github.clacy44.creative.pipeline.template.plan.direct.model.TypeDirection
import io.github.clacy44.creative.pipeline.template.plan.direct.referenceDirections
import io.github.clacy44.creative.pipeline.template.plan.model.LogoSize
import io.github.clacy44.creative.pipeline.template.plan.model.PictureMask
import io.github.clacy44.creative.pipeline.template.plan.model.PictureTone
import io.github.clacy44.creative.pipeline.template.plan.model.RiderKind
import io.github.clacy44.creative.pipeline.template.plan.model.RiderWeight
import io.github.clacy44.creative.pipeline.template.plan.model.Role
import io.github.clacy44.creative.pipeline.template.plan.model.SeamShape
import io.github.clacy44.creative.pipeline.template.plan.model.TypeSet
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The rules that say which choices a style and a density allow: the allowed sets, the bounds, and the four reference designs. */
class StyleRulesTest {
    private fun rider(kind: RiderKind) = RiderDirection(kind = kind, color = Role.ACCENT)

    private fun riders(vararg kinds: RiderKind) = kinds.map { rider(it) }

    /** The axes a style refuses [direction] on, in the order the style lists them. */
    private fun axes(direction: ArtDirection, style: Style): List<String> = styleProblems(direction, style).map { it.substringBefore(":") }

    private fun split(shape: SeamShape) = ArtDirection(seam = SeamDirection(shape))

    @Test
    fun `each reference direction passes its own style and density`() {
        for (reference in referenceDirections) {
            val direction = reference.answer.direction
            assertEquals(emptyList(), styleProblems(direction, reference.style), reference.file)
            assertEquals(emptyList(), densityProblems(direction, reference.density), reference.file)
            assertTrue(reference.density in densitiesOf(reference.style), reference.file)
        }
    }

    @Test
    fun `the four references fall in four different styles, and each fails every other style`() {
        assertEquals(4, referenceDirections.map { it.style }.toSet().size)

        for (reference in referenceDirections) {
            val direction = reference.answer.direction

            for (style in Style.entries - reference.style)
                assertTrue(styleProblems(direction, style).isNotEmpty(), reference.file + " under " + style)
        }
    }

    @Test
    fun `the references' own styles are told in sentences, one for each axis, from the same rules that check`() {
        for (style in Style.entries) {
            val sentences = styleSentences(style)
            assertTrue(sentences.size >= 3, style.toString())
            assertEquals(sentences.size, sentences.toSet().size, style.toString())
        }

        assertTrue("arrangement: a split with a diagonal edge that leans 18 to 36 degrees" in styleSentences(Style.GEOMETRIC))
        assertTrue("type.accent: one of firstWord, firstLine" in styleSentences(Style.GEOMETRIC))
        assertTrue("riders: at most 1 rider, and every rider is one of outline, dots" in styleSentences(Style.MINIMAL))
        assertTrue("type.set: one of poster, caps" in styleSentences(Style.BOLD))
        assertTrue("logo.size: large" in styleSentences(Style.PHOTO_LED))
    }

    @Test
    fun `no style refuses a tilted headline, because the compiler settles it and says so in the notes, and no style sentence names the tilt`() {
        for (reference in referenceDirections) {
            val direction = reference.answer.direction
            val tilted = direction.copy(type = direction.type.copy(tilt = HeadlineTilt.TILTED))

            for (style in Style.entries)
                assertEquals(styleProblems(direction, style), styleProblems(tilted, style), reference.file + " under " + style)
        }

        for (style in Style.entries)
            assertTrue(styleSentences(style).none { it.contains("tilt") }, style.toString())
    }

    @Test
    fun `minimal allows a straight split or a round or framed inset, one echo or dots, no second face and a light accent`() {
        val allowed = ArtDirection(riders = riders(RiderKind.OUTLINE), type = TypeDirection(accent = AccentTarget.LAST_LINE))
        assertEquals(emptyList(), styleProblems(allowed, Style.MINIMAL))
        assertEquals(emptyList(), styleProblems(allowed.copy(riders = riders(RiderKind.DOTS)), Style.MINIMAL))
        assertEquals(listOf("riders"), axes(allowed.copy(riders = riders(RiderKind.ECHO)), Style.MINIMAL), "an echo reads only on an arc or a round mask, which no drawn minimal rider is")
        assertEquals(emptyList(), styleProblems(allowed.copy(seam = SeamDirection(SeamShape.STRAIGHT)), Style.MINIMAL))

        for (mask in listOf(PictureMask.ARCH, PictureMask.ARCH_OUTLINED, PictureMask.CIRCLE, PictureMask.CIRCLE_OUTLINED, PictureMask.FRAMED))
            assertEquals(emptyList(), axes(ArtDirection(arrangement = Arrangement.INSET, photo = PhotoDirection(mask = mask)), Style.MINIMAL), mask.toString())

        assertEquals(listOf("arrangement"), axes(split(SeamShape.DIAGONAL), Style.MINIMAL))
        assertEquals(listOf("arrangement"), axes(ArtDirection(arrangement = Arrangement.INSET, photo = PhotoDirection(mask = PictureMask.ELLIPSE)), Style.MINIMAL))
        assertEquals(listOf("riders"), axes(allowed.copy(riders = riders(RiderKind.OUTLINE, RiderKind.DOTS)), Style.MINIMAL))
        assertEquals(listOf("riders"), axes(allowed.copy(riders = riders(RiderKind.BAND)), Style.MINIMAL))
        assertEquals(listOf("photo.tone"), axes(allowed.copy(photo = PhotoDirection(tone = PictureTone.DEEP)), Style.MINIMAL))
        assertEquals(emptyList(), axes(allowed.copy(photo = PhotoDirection(tone = PictureTone.MONO)), Style.MINIMAL))
        assertEquals(listOf("type.accentFace"), axes(allowed.copy(type = TypeDirection(accent = AccentTarget.LAST_LINE, accentFace = AccentFace.TEXT)), Style.MINIMAL))
        assertEquals(listOf("type.accent"), axes(allowed.copy(type = TypeDirection(accent = AccentTarget.MIDDLE_LINE)), Style.MINIMAL))
        assertEquals(listOf("type.accent"), axes(allowed.copy(type = TypeDirection(accent = AccentTarget.FIRST_WORD)), Style.MINIMAL))
    }

    @Test
    fun `editorial allows a straight split or a framed inset, a thin band and an outline only, plain tone and an editorial set aligned to a side`() {
        val allowed = ArtDirection(
            riders = riders(RiderKind.OUTLINE),
            type = TypeDirection(set = TypeSet.EDITORIAL, align = AlignWord.END)
        )
        val thin = RiderDirection(RiderKind.BAND, color = Role.INK, weight = RiderWeight.THIN)
        assertEquals(emptyList(), styleProblems(allowed, Style.EDITORIAL))
        assertEquals(emptyList(), styleProblems(allowed.copy(riders = listOf(thin) + riders(RiderKind.OUTLINE)), Style.EDITORIAL), "a thin rule and a hairline frame")
        assertEquals(listOf("riders"), axes(allowed.copy(riders = listOf(thin.copy(weight = RiderWeight.REGULAR))), Style.EDITORIAL), "a band that is not thin")
        assertEquals(listOf("riders"), axes(allowed.copy(riders = riders(RiderKind.ECHO)), Style.EDITORIAL), "an echo has no arc to read on")
        assertTrue("riders: every rider is one of band, outline; every band is thin" in styleSentences(Style.EDITORIAL))
        assertEquals(emptyList(), styleProblems(allowed.copy(arrangement = Arrangement.INSET, photo = PhotoDirection(mask = PictureMask.FRAMED)), Style.EDITORIAL))
        assertEquals(listOf("arrangement"), axes(allowed.copy(arrangement = Arrangement.INSET, photo = PhotoDirection(mask = PictureMask.ARCH)), Style.EDITORIAL))
        assertEquals(listOf("arrangement"), axes(allowed.copy(seam = SeamDirection(SeamShape.ARC)), Style.EDITORIAL))
        assertEquals(listOf("riders"), axes(allowed.copy(riders = riders(RiderKind.BAND)), Style.EDITORIAL))
        assertEquals(listOf("riders"), axes(allowed.copy(riders = riders(RiderKind.DOTS)), Style.EDITORIAL))
        assertEquals(listOf("type.set"), axes(allowed.copy(type = allowed.type.copy(set = TypeSet.POSTER)), Style.EDITORIAL))

        for (set in listOf(TypeSet.EDITORIAL, TypeSet.CAPS, TypeSet.KICKER))
            assertEquals(emptyList(), axes(allowed.copy(type = allowed.type.copy(set = set)), Style.EDITORIAL), set.toString())

        assertEquals(listOf("type.align"), axes(allowed.copy(type = allowed.type.copy(align = AlignWord.CENTER)), Style.EDITORIAL))
        assertEquals(listOf("photo.tone"), axes(allowed.copy(photo = PhotoDirection(tone = PictureTone.TINTED)), Style.EDITORIAL))
    }

    @Test
    fun `geometric asks for a diagonal split that leans 18 to 36 degrees, bands, ghosts, outlines or swaths, and a first word or line accent`() {
        val allowed = ArtDirection(
            seam = SeamDirection(SeamShape.DIAGONAL, lean = 30),
            riders = riders(RiderKind.BAND, RiderKind.GHOST, RiderKind.OUTLINE),
            photo = PhotoDirection(tone = PictureTone.DEEP),
            type = TypeDirection(accent = AccentTarget.FIRST_WORD)
        )
        assertEquals(emptyList(), styleProblems(allowed, Style.GEOMETRIC))

        for (lean in listOf(18, 24, 30, 36))
            assertEquals(emptyList(), axes(allowed.copy(seam = SeamDirection(SeamShape.DIAGONAL, lean = lean)), Style.GEOMETRIC), lean.toString())

        assertEquals(listOf("arrangement"), axes(allowed.copy(seam = SeamDirection(SeamShape.DIAGONAL, lean = 12)), Style.GEOMETRIC))
        assertEquals(listOf("arrangement"), axes(allowed.copy(seam = null), Style.GEOMETRIC))
        assertEquals(listOf("arrangement"), axes(allowed.copy(seam = SeamDirection(SeamShape.ARC)), Style.GEOMETRIC))
        assertEquals(listOf("riders"), axes(allowed.copy(riders = riders(RiderKind.ECHO)), Style.GEOMETRIC))
        assertEquals(listOf("photo.tone"), axes(allowed.copy(photo = PhotoDirection(tone = PictureTone.TINTED)), Style.GEOMETRIC))
        assertEquals(listOf("type.accent"), axes(allowed.copy(type = TypeDirection(accent = AccentTarget.LAST_WORD)), Style.GEOMETRIC))
        assertEquals(emptyList(), axes(allowed.copy(type = TypeDirection(accent = AccentTarget.FIRST_LINE)), Style.GEOMETRIC))
    }

    @Test
    fun `organic asks for an arc split or a round inset, echoes or dots, a light ground with plain tone, and a centered or end middle or last line`() {
        val allowed = ArtDirection(
            seam = SeamDirection(SeamShape.ARC),
            riders = riders(RiderKind.ECHO),
            type = TypeDirection(set = TypeSet.CAPS, align = AlignWord.END, accent = AccentTarget.MIDDLE_LINE),
            button = ButtonDirection(place = ButtonPlace.SEAM)
        )
        assertEquals(emptyList(), styleProblems(allowed, Style.ORGANIC))

        for (mask in listOf(PictureMask.ARCH, PictureMask.CIRCLE, PictureMask.ELLIPSE))
            assertEquals(emptyList(), axes(allowed.copy(seam = null, arrangement = Arrangement.INSET, photo = PhotoDirection(mask = mask)), Style.ORGANIC), mask.toString())

        assertEquals(listOf("arrangement"), axes(allowed.copy(seam = null), Style.ORGANIC))
        assertEquals(listOf("arrangement"), axes(allowed.copy(arrangement = Arrangement.INSET, seam = null, photo = PhotoDirection(mask = PictureMask.FRAMED)), Style.ORGANIC))
        assertEquals(listOf("riders"), axes(allowed.copy(riders = riders(RiderKind.BAND)), Style.ORGANIC))
        assertEquals(listOf("ground"), axes(allowed.copy(ground = Role.INK), Style.ORGANIC))
        assertEquals(emptyList(), styleProblems(allowed.copy(ground = Role.INK), Style.ORGANIC, lightRoles = setOf(Role.INK)))
        assertEquals(listOf("photo.tone"), axes(allowed.copy(photo = PhotoDirection(tone = PictureTone.MONO)), Style.ORGANIC))
        assertEquals(listOf("type.align"), axes(allowed.copy(type = allowed.type.copy(align = AlignWord.START)), Style.ORGANIC))
        assertEquals(listOf("type.accent"), axes(allowed.copy(type = allowed.type.copy(accent = AccentTarget.FIRST_WORD)), Style.ORGANIC))
        assertEquals(emptyList(), axes(allowed.copy(type = allowed.type.copy(accent = AccentTarget.NONE)), Style.ORGANIC))
    }

    @Test
    fun `bold asks for a straight or diagonal split or a framed inset, swaths, dots or bands, a poster or caps set and a second face or a last word`() {
        val allowed = ArtDirection(
            riders = riders(RiderKind.SWATH, RiderKind.DOTS),
            type = TypeDirection(set = TypeSet.POSTER, accent = AccentTarget.LAST_WORD)
        )
        assertEquals(emptyList(), styleProblems(allowed, Style.BOLD))
        assertEquals(emptyList(), styleProblems(allowed.copy(seam = SeamDirection(SeamShape.DIAGONAL)), Style.BOLD))
        assertEquals(emptyList(), axes(allowed.copy(type = TypeDirection(set = TypeSet.CAPS, accentFace = AccentFace.SCRIPT)), Style.BOLD))
        assertEquals(emptyList(), axes(allowed.copy(type = TypeDirection(set = TypeSet.CAPS, accentFace = AccentFace.TEXT)), Style.BOLD))
        assertEquals(emptyList(), axes(allowed.copy(ground = Role.INK), Style.BOLD))
        assertEquals(emptyList(), axes(allowed.copy(ground = Role.ACCENT), Style.BOLD))
        assertEquals(listOf("arrangement"), axes(allowed.copy(seam = SeamDirection(SeamShape.ARC)), Style.BOLD))
        assertEquals(listOf("riders"), axes(allowed.copy(riders = riders(RiderKind.GHOST)), Style.BOLD))
        assertEquals(listOf("type.set"), axes(allowed.copy(type = allowed.type.copy(set = TypeSet.KICKER)), Style.BOLD))
        assertEquals(listOf("type.accentFace"), axes(allowed.copy(type = allowed.type.copy(accent = AccentTarget.FIRST_LINE)), Style.BOLD))
    }

    @Test
    fun `photoLed asks for a full photograph, one dots or swath, a tinted or dark ground, a tinted or plain tone, a kicker, poster or caps set and a large logo`() {
        val allowed = ArtDirection(
            arrangement = Arrangement.FULL,
            photo = PhotoDirection(tone = PictureTone.TINTED),
            ground = Role.PRIMARY,
            riders = riders(RiderKind.DOTS),
            type = TypeDirection(set = TypeSet.KICKER),
            logo = LogoDirection(LogoSize.LARGE)
        )
        assertEquals(emptyList(), styleProblems(allowed, Style.PHOTO_LED))
        assertEquals(emptyList(), styleProblems(allowed.copy(photo = PhotoDirection(tone = PictureTone.NONE)), Style.PHOTO_LED))
        assertEquals(listOf("arrangement"), axes(allowed.copy(arrangement = Arrangement.SPLIT), Style.PHOTO_LED))
        assertEquals(listOf("riders"), axes(allowed.copy(riders = riders(RiderKind.DOTS, RiderKind.SWATH)), Style.PHOTO_LED))
        assertEquals(listOf("riders"), axes(allowed.copy(riders = riders(RiderKind.ECHO)), Style.PHOTO_LED))
        assertEquals(listOf("ground"), axes(allowed.copy(photo = PhotoDirection(tone = PictureTone.NONE), ground = Role.SURFACE), Style.PHOTO_LED))
        assertEquals(emptyList(), axes(allowed.copy(ground = Role.SURFACE), Style.PHOTO_LED))
        assertEquals(listOf("photo.tone"), axes(allowed.copy(photo = PhotoDirection(tone = PictureTone.DEEP)), Style.PHOTO_LED))
        assertEquals(listOf("type.set"), axes(allowed.copy(type = TypeDirection(set = TypeSet.CLASSIC)), Style.PHOTO_LED))
        assertEquals(listOf("logo.size"), axes(allowed.copy(logo = LogoDirection(LogoSize.REGULAR)), Style.PHOTO_LED))
    }

    @Test
    fun `a refusal names the axis, the style and what the style asks, so that the model can repair it`() {
        assertEquals(
            listOf("riders: this design's style is minimal, which asks for at most 1 rider, and every rider is one of outline, dots"),
            styleProblems(ArtDirection(riders = riders(RiderKind.BAND)), Style.MINIMAL)
        )
        assertEquals(
            listOf("arrangement: this design's style is photoLed, which asks for a full photograph", "logo.size: this design's style is photoLed, which asks for large"),
            styleProblems(ArtDirection(riders = riders(RiderKind.DOTS), photo = PhotoDirection(tone = PictureTone.TINTED), ground = Role.INK, type = TypeDirection(set = TypeSet.POSTER)), Style.PHOTO_LED)
        )
    }

    @Test
    fun `quiet is at most one rider, none of ghost, echo or dots, and no second face`() {
        assertEquals(emptyList(), densityProblems(ArtDirection(), Density.QUIET))
        assertEquals(emptyList(), densityProblems(ArtDirection(riders = riders(RiderKind.BAND)), Density.QUIET))
        assertEquals(emptyList(), densityProblems(ArtDirection(riders = riders(RiderKind.OUTLINE)), Density.QUIET))
        assertEquals(emptyList(), densityProblems(ArtDirection(riders = riders(RiderKind.SWATH)), Density.QUIET))
        assertEquals(listOf("riders"), densityProblems(ArtDirection(riders = riders(RiderKind.BAND, RiderKind.SWATH)), Density.QUIET).map { it.substringBefore(":") })

        for (kind in listOf(RiderKind.GHOST, RiderKind.ECHO, RiderKind.DOTS))
            assertEquals(listOf("riders"), densityProblems(ArtDirection(riders = riders(kind)), Density.QUIET).map { it.substringBefore(":") }, kind.toString())

        assertEquals(
            listOf("type.accentFace"),
            densityProblems(ArtDirection(type = TypeDirection(accentFace = AccentFace.SCRIPT)), Density.QUIET).map { it.substringBefore(":") }
        )
    }

    @Test
    fun `balanced is one or two riders`() {
        assertEquals(listOf("riders"), densityProblems(ArtDirection(), Density.BALANCED).map { it.substringBefore(":") })
        assertEquals(emptyList(), densityProblems(ArtDirection(riders = riders(RiderKind.BAND)), Density.BALANCED))
        assertEquals(emptyList(), densityProblems(ArtDirection(riders = riders(RiderKind.BAND, RiderKind.GHOST)), Density.BALANCED))
        assertEquals(listOf("riders"), densityProblems(ArtDirection(riders = riders(RiderKind.BAND, RiderKind.GHOST, RiderKind.DOTS)), Density.BALANCED).map { it.substringBefore(":") })
    }

    @Test
    fun `rich is two or three riders with one layered, and a type contrast`() {
        val contrast = TypeDirection(accent = AccentTarget.FIRST_WORD)
        assertEquals(emptyList(), densityProblems(ArtDirection(riders = riders(RiderKind.BAND, RiderKind.GHOST), type = contrast), Density.RICH))
        assertEquals(emptyList(), densityProblems(ArtDirection(riders = riders(RiderKind.BAND, RiderKind.GHOST, RiderKind.DOTS), type = TypeDirection(accentFace = AccentFace.TEXT)), Density.RICH))
        assertEquals(listOf("riders"), densityProblems(ArtDirection(riders = riders(RiderKind.BAND), type = contrast), Density.RICH).map { it.substringBefore(":") })
        assertEquals(listOf("riders"), densityProblems(ArtDirection(riders = riders(RiderKind.BAND, RiderKind.BAND), type = contrast), Density.RICH).map { it.substringBefore(":") })
        assertEquals(listOf("riders"), densityProblems(ArtDirection(riders = riders(RiderKind.BAND, RiderKind.GHOST, RiderKind.DOTS, RiderKind.ECHO), type = contrast), Density.RICH).map { it.substringBefore(":") })
        assertEquals(listOf("type contrast"), densityProblems(ArtDirection(riders = riders(RiderKind.BAND, RiderKind.GHOST)), Density.RICH).map { it.substringBefore(":") })
        assertEquals(listOf("riders", "type contrast"), densityProblems(ArtDirection(), Density.RICH).map { it.substringBefore(":") })
    }

    @Test
    fun `the densities a style can have leave out the ones that ask for more riders than the style allows`() {
        assertEquals(listOf(Density.QUIET, Density.BALANCED), densitiesOf(Style.MINIMAL))
        assertEquals(listOf(Density.QUIET, Density.BALANCED), densitiesOf(Style.PHOTO_LED))

        for (style in listOf(Style.EDITORIAL, Style.GEOMETRIC, Style.ORGANIC, Style.BOLD))
            assertEquals(Density.entries, densitiesOf(style), style.toString())

        assertEquals(listOf("riders: at most 1 rider, and no rider is one of ghost, echo, dots", "type.accentFace: same, no second face"), densitySentences(Density.QUIET))
        assertEquals(listOf("riders: 1 to 2 riders"), densitySentences(Density.BALANCED))
        assertEquals(2, densitySentences(Density.RICH).size)
    }
}
