package io.github.clacy44.creative.pipeline.template.plan.concept

import io.github.clacy44.creative.pipeline.template.plan.direct.model.ArtDirection
import io.github.clacy44.creative.pipeline.template.plan.direct.model.Density
import io.github.clacy44.creative.pipeline.template.plan.direct.model.RiderDirection
import io.github.clacy44.creative.pipeline.template.plan.direct.model.SeamDirection
import io.github.clacy44.creative.pipeline.template.plan.direct.model.Style
import io.github.clacy44.creative.pipeline.template.plan.direct.rules.RiderFamily
import io.github.clacy44.creative.pipeline.template.plan.direct.rules.Skeleton
import io.github.clacy44.creative.pipeline.template.plan.direct.rules.hasUnreadEcho
import io.github.clacy44.creative.pipeline.template.plan.direct.rules.riderReadsOn
import io.github.clacy44.creative.pipeline.template.plan.model.RiderKind
import io.github.clacy44.creative.pipeline.template.plan.model.Role
import io.github.clacy44.creative.pipeline.template.plan.model.SeamShape
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** The cast promises only what reads: the echo needs an arc seam or a round inset, every other rider kind reads on every skeleton. */
class RoundsRuleTest {
    private val light = setOf(Role.SURFACE)

    @Test
    fun `the echo reads on an arc seam and a round inset only, and every other kind reads on every skeleton`() {
        assertTrue(riderReadsOn(RiderKind.ECHO, Skeleton.SPLIT_ARC))
        assertTrue(riderReadsOn(RiderKind.ECHO, Skeleton.INSET_ROUND))
        assertFalse(riderReadsOn(RiderKind.ECHO, Skeleton.SPLIT_STRAIGHT))
        assertFalse(riderReadsOn(RiderKind.ECHO, Skeleton.SPLIT_DIAGONAL))
        assertFalse(riderReadsOn(RiderKind.ECHO, Skeleton.INSET_FRAMED))

        for (kind in RiderKind.entries.filter { it != RiderKind.ECHO })
            for (skeleton in Skeleton.entries)
                assertTrue(riderReadsOn(kind, skeleton), "$kind on $skeleton")
    }

    @Test
    fun `a split with an echo on a straight or a diagonal seam has an echo that does not read, and dots do`() {
        fun split(shape: SeamShape, kind: RiderKind) =
            ArtDirection(seam = SeamDirection(shape), riders = listOf(RiderDirection(kind = kind, color = Role.PRIMARY)))

        assertTrue(hasUnreadEcho(split(SeamShape.STRAIGHT, RiderKind.ECHO)))
        assertTrue(hasUnreadEcho(split(SeamShape.DIAGONAL, RiderKind.ECHO)))
        assertFalse(hasUnreadEcho(split(SeamShape.ARC, RiderKind.ECHO)))
        assertFalse(hasUnreadEcho(split(SeamShape.DIAGONAL, RiderKind.DOTS)))
    }

    @Test
    fun `a family is offered when the style has a kind of it that reads on the skeleton`() {
        val rich = { style: Style -> cellGridOf(style, Density.RICH, light) }

        assertTrue(rich(Style.BOLD).ridersFor(Skeleton.SPLIT_DIAGONAL).any { RiderFamily.ROUNDS in it }, "bold's rounds are dots")
        assertTrue(rich(Style.BOLD).ridersFor(Skeleton.SPLIT_STRAIGHT).any { RiderFamily.ROUNDS in it })
        assertTrue(rich(Style.ORGANIC).ridersFor(Skeleton.SPLIT_ARC).any { RiderFamily.ROUNDS in it })
        assertTrue(
            cellGridOf(Style.EDITORIAL, Density.BALANCED, light).ridersFor(Skeleton.SPLIT_STRAIGHT).none { RiderFamily.ROUNDS in it },
            "editorial's only round kind is the echo"
        )
    }

    @Test
    fun `editorial at rich keeps a straight split whose only riders are the outline's family`() {
        val editorial = cellGridOf(Style.EDITORIAL, Density.RICH, light)

        assertEquals(listOf(Skeleton.SPLIT_STRAIGHT), editorial.skeletons)
        assertEquals(listOf(setOf(RiderFamily.BANDS)), editorial.ridersFor(Skeleton.SPLIT_STRAIGHT))
    }

    @Test
    fun `no cell of a style whose round kind is the echo has the rounds beside a straight or a diagonal seam`() {
        var withRounds = 0

        for (style in Style.entries)
            for (density in listOf<Density?>(null) + Density.entries)
                for (round in 0..5) {
                    for (cell in cellsFor(3, style, density, round, emptySet(), light, defaulted = false)) {
                        if (cell.style == Style.EDITORIAL && RiderFamily.ROUNDS in cell.cell.riders.orEmpty()) {
                            withRounds++
                            assertEquals(Skeleton.SPLIT_ARC, cell.cell.skeleton, "$style $density round $round")
                        }
                    }
                }

        assertEquals(0, withRounds, "editorial has no seam the echo reads on, so no cell of it has the rounds")
    }
}
