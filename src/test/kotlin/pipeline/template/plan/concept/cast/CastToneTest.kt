package io.github.clacy44.creative.pipeline.template.plan.concept.cast

import io.github.clacy44.creative.pipeline.template.plan.concept.CandidateCell
import io.github.clacy44.creative.pipeline.template.plan.direct.model.Density
import io.github.clacy44.creative.pipeline.template.plan.direct.model.Style
import io.github.clacy44.creative.pipeline.template.plan.direct.rules.DirectionCell
import io.github.clacy44.creative.pipeline.template.plan.direct.rules.GroundClass
import io.github.clacy44.creative.pipeline.template.plan.direct.rules.Skeleton
import io.github.clacy44.creative.pipeline.template.plan.model.PictureKind
import io.github.clacy44.creative.pipeline.template.plan.model.PictureTone
import io.github.clacy44.creative.pipeline.template.plan.model.Role
import kotlin.test.Test
import kotlin.test.assertEquals

/** One candidate of a cut-out campaign has a toned backdrop; a scene, a pack shot, one candidate and the styles that take no tone are left as they are. */
class CastToneTest {
    private val light = setOf(Role.SURFACE, Role.ACCENT)

    private fun cell(style: Style, ground: GroundClass = GroundClass.LIGHT, skeleton: Skeleton = Skeleton.SPLIT_STRAIGHT) =
        CandidateCell(style, DirectionCell(skeleton = skeleton, ground = ground))

    private val three = listOf(cell(Style.MINIMAL), cell(Style.ORGANIC, skeleton = Skeleton.SPLIT_ARC), cell(Style.GEOMETRIC, skeleton = Skeleton.SPLIT_DIAGONAL))

    private fun tones(cells: List<CandidateCell>) = cells.map { it.cell.tone }

    private fun stamped(cells: List<CandidateCell>, kind: PictureKind?) = withBackdropTone(cells, kind, { Density.BALANCED }, light)

    @Test
    fun `a cut-out campaign of three has exactly one toned cell, deep on a light ground where the style allows it`() {
        assertEquals(listOf(null, null, PictureTone.DEEP), tones(stamped(three, PictureKind.PRODUCT)))
        assertEquals(listOf(null, null, PictureTone.MONO), tones(stamped(listOf(cell(Style.PHOTO_LED, GroundClass.DARK, Skeleton.FULL_SCRIM), cell(Style.ORGANIC), cell(Style.EDITORIAL)), PictureKind.PRODUCT)))
    }

    @Test
    fun `a located scene, a pack shot, no photograph and one candidate are given no tone, and so are styles that take none`() {
        for (kind in listOf(PictureKind.SCENE, PictureKind.PACK_SHOT, null))
            assertEquals(listOf(null, null, null), tones(stamped(three, kind)), "$kind")

        assertEquals(listOf<PictureTone?>(null), tones(stamped(three.take(1), PictureKind.PRODUCT)))
        assertEquals(listOf(null, null), tones(stamped(listOf(cell(Style.ORGANIC), cell(Style.PHOTO_LED, GroundClass.DARK, Skeleton.FULL_SCRIM)), PictureKind.PRODUCT)))
    }

    @Test
    fun `a request that already has a tinted cell is left as it is`() {
        val tinted = three + cell(Style.PHOTO_LED, GroundClass.TINTED, Skeleton.FULL_TINTED)

        assertEquals(listOf<PictureTone?>(null, null, null, null), tones(stamped(tinted, PictureKind.PRODUCT)))
    }

    /** The styles whose tone rules take a mono or a deep photograph (StyleRules): organic takes none, and photoLed only a tint. */
    private val takers = setOf(Style.MINIMAL, Style.EDITORIAL, Style.GEOMETRIC, Style.BOLD)

    private fun permutations(of: List<Style>, size: Int): List<List<Style>> =
        if (size == 0) listOf(emptyList()) else of.flatMap { first -> permutations(of - first, size - 1).map { listOf(first) + it } }

    @Test
    fun `for every ordered pair and triple of styles exactly one cell is toned when a style takes a tone, none when none does, and it is the last that can`() {
        var toned = 0
        var untoned = 0

        for (size in listOf(2, 3)) for (styles in permutations(Style.entries, size)) {
            val result = tones(stamped(styles.map { cell(it) }, PictureKind.PRODUCT))
            val last = styles.indexOfLast { it in takers }

            if (last < 0) {
                assertEquals(List<PictureTone?>(size) { null }, result, "$styles: no style takes a tone")
                untoned++
            } else {
                val want = if (styles[last] == Style.GEOMETRIC || styles[last] == Style.BOLD) PictureTone.DEEP else PictureTone.MONO

                assertEquals(List(size) { if (it == last) want else null }, result, "$styles: the last style that takes one")
                toned++
            }
        }

        assertEquals(true, toned > 0 && untoned > 0, "positive controls: $toned toned, $untoned untoned")
    }
}
