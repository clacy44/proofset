package io.github.clacy44.creative.pipeline.template.plan.concept

import io.github.clacy44.creative.pipeline.template.migasol
import io.github.clacy44.creative.pipeline.template.plan.direct.model.Density
import io.github.clacy44.creative.pipeline.template.plan.direct.model.Style
import io.github.clacy44.creative.pipeline.template.plan.model.PictureKind
import io.github.clacy44.creative.pipeline.template.plan.model.PlanType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

private val kinds = listOf(PictureKind.PACK_SHOT, PictureKind.SCENE, PictureKind.PRODUCT, null)

private val densities = listOf<Density?>(null) + Density.entries

private val twelveRounds = 0..11

/** The concepts of a request of a style and a density. */
class StyleConceptTest {
    private fun concepts(kind: PictureKind?, round: Int, style: Style?, density: Density?) =
        conceptsFor(3, kind, migasol.tokens, round, style = style, density = density)

    private fun place(concept: PlanConcept) = concept.id.substringAfterLast('-')

    private fun line(concept: PlanConcept) = "${concept.id} ${concept.motif?.word} ${concept.ground?.word} ${concept.typeSet}"

    @Test
    fun `every motif belongs to the first of geometric, organic, bold, photoLed, editorial and minimal whose motifs hold it`() {
        assertEquals(
            mapOf(
                PlanMotif.BANDS to Style.GEOMETRIC,
                PlanMotif.TRIANGLES to Style.GEOMETRIC,
                PlanMotif.SCREEN to Style.GEOMETRIC,
                PlanMotif.ROUNDS to Style.ORGANIC,
                PlanMotif.QUIET to Style.ORGANIC,
                PlanMotif.RAYS to Style.ORGANIC,
                PlanMotif.TICKET to Style.BOLD,
                PlanMotif.FRAMES to Style.EDITORIAL,
                PlanMotif.PRINT to Style.EDITORIAL
            ),
            PlanMotif.entries.associateWith { styleOfMotif(it) }
        )

        for (motif in PlanMotif.entries)
            assertTrue(motif in styleSets.getValue(styleOfMotif(motif)).motifs, motif.name)
    }

    @Test
    fun `every style has a set, and the set of each holds at least three motifs, two families and two type sets`() {
        assertEquals(Style.entries.toSet(), styleSets.keys)

        for ((style, set) in styleSets) {
            assertTrue(set.motifs.size >= 3, style.name)
            assertTrue(set.families.size >= 2, style.name)
            assertTrue(set.typeSets.size >= 2, style.name)
        }
    }

    @Test
    fun `a list is kept to the items of the set, and a list the filter would empty, and a request of no set, are left as they are`() {
        assertEquals(listOf(1, 3), listOf(1, 2, 3).within(setOf(1, 3, 5)))
        assertEquals(listOf(1, 2, 3), listOf(1, 2, 3).within(setOf(7, 8)))
        assertEquals(listOf(1, 2, 3), listOf(1, 2, 3).within(emptySet()))
        assertEquals(listOf(1, 2, 3), listOf(1, 2, 3).within(null))
    }

    @Test
    fun `each style gives three concepts inside its families, motifs and type sets, and the grounds of a scene inside its grounds, in 12 rounds of every kind and density`() {
        for (style in Style.entries)
            for (kind in kinds)
                for (density in densities)
                    for (round in twelveRounds) {
                        val set = styleSets.getValue(style)
                        val concepts = concepts(kind, round, style, density)
                        val where = "$style $kind $density round $round: ${concepts.map { line(it) }}"

                        assertEquals(3, concepts.size, where)

                        for (concept in concepts) {
                            assertEquals(style, concept.style, where)
                            assertEquals(density, concept.density, where)
                            assertTrue(concept.family in set.families, where)
                            assertTrue(concept.motif in set.motifs, where)
                            assertTrue(concept.typeSet in set.typeSets, where)

                            if (kind == PictureKind.SCENE)
                                assertTrue(
                                    concept.ground in set.grounds || groundsOfFamily.getValue(concept.family).none { it in set.grounds },
                                    where
                                )
                        }
                    }
    }

    @Test
    fun `a ground list that the style would empty is the family's own list, and any other is kept to the style's grounds`() {
        var emptied = 0

        for (style in Style.entries)
            for (family in PlanType.entries)
                for (kind in PictureKind.entries)
                    for (turns in 0..3) {
                        val set = styleSets.getValue(style).grounds
                        val own = groundsOf(family, turns, kind)
                        val styled = groundsOf(family, turns, kind, style)
                        val where = "$style $family $kind $turns"

                        if (own.none { it in set }) {
                            emptied++
                            assertEquals(own, styled, where)
                        } else
                            assertTrue(styled.isNotEmpty() && styled.all { it in set }, where)
                    }

        assertTrue(emptied > 0, "the premise: some style, family and kind leave no ground, so the fallback is exercised")
    }

    @Test
    fun `a request of no style takes its three motifs from three different styles, in 12 rounds of every kind and density`() {
        for (kind in kinds)
            for (density in densities)
                for (round in twelveRounds) {
                    val concepts = concepts(kind, round, null, density)

                    assertEquals(
                        3,
                        concepts.mapNotNull { it.motif }.map { styleOfMotif(it) }.toSet().size,
                        "$kind $density round $round: ${concepts.map { line(it) }}"
                    )
                }
    }

    @Test
    fun `the three concepts of any style and density differ pairwise in at least two of family, motif, picture position and ground, in 12 rounds`() {
        for (style in Style.entries.toList() + null)
            for (kind in kinds)
                for (density in densities)
                    for (round in twelveRounds) {
                        val concepts = concepts(kind, round, style, density)
                        val where = "$style $kind $density round $round: ${concepts.map { line(it) }}"

                        for (first in concepts.indices)
                            for (second in first + 1 until concepts.size) {
                                val a = concepts[first]
                                val b = concepts[second]
                                val differing = listOf(a.family != b.family, a.motif != b.motif, place(a) != place(b), a.ground != b.ground).count { it }

                                assertTrue(differing >= 2, "candidates ${first + 1} and ${second + 1} differ in $differing: $where")
                            }
                    }
    }

    @Test
    fun `a motif is taken twice only where the set of the style holds fewer than three at that density, and by two that differ in family and in position`() {
        var shared = 0

        for (style in Style.entries)
            for (kind in kinds)
                for (density in densities)
                    for (round in twelveRounds) {
                        val concepts = concepts(kind, round, style, density)
                        val available = PlanMotif.entries.within(styleSets.getValue(style).motifs).forDensity(density).size
                        val where = "$style $kind $density round $round: ${concepts.map { line(it) }}"

                        if (available >= 3)
                            assertEquals(3, concepts.map { it.motif }.toSet().size, where)

                        for (first in concepts.indices)
                            for (second in first + 1 until concepts.size) {
                                if (concepts[first].motif != concepts[second].motif)
                                    continue

                                shared++
                                assertTrue(concepts[first].family != concepts[second].family, "same motif and family: $where")
                                assertTrue(place(concepts[first]) != place(concepts[second]), "same motif and position: $where")
                            }
                    }

        assertTrue(shared > 0, "the premise: organic with rich has two motifs, so a motif is shared")
    }

    @Test
    fun `organic with rich has no quiet motif and shares one of two, and rich never gives quiet to any style`() {
        for (kind in kinds)
            for (round in twelveRounds) {
                val organic = concepts(kind, round, Style.ORGANIC, Density.RICH)

                assertEquals(setOf(PlanMotif.ROUNDS, PlanMotif.RAYS), organic.map { it.motif }.toSet(), "$kind round $round")
            }

        for (style in Style.entries.toList() + null)
            for (kind in kinds)
                for (round in twelveRounds)
                    assertTrue(
                        concepts(kind, round, style, Density.RICH).none { it.motif == PlanMotif.QUIET },
                        "$style $kind round $round"
                    )
    }

    @Test
    fun `a quiet design takes quiet and frames first, print is no head, and balanced and no density leave the list as it is`() {
        for (family in PlanType.entries) {
            val own = motifPreference.getValue(family)

            assertEquals(listOf(PlanMotif.QUIET, PlanMotif.FRAMES), own.forDensity(Density.QUIET).take(2), family.name)
            assertEquals(own.toSet(), own.forDensity(Density.QUIET).toSet(), family.name)
            assertEquals(own, own.forDensity(Density.BALANCED))
            assertEquals(own, own.forDensity(null))
            assertTrue(own.forDensity(Density.RICH).take(5).all { it in textureMotifs || it == PlanMotif.BANDS }, family.name)
        }

        assertEquals(
            listOf(PlanMotif.QUIET, PlanMotif.FRAMES, PlanMotif.PRINT),
            listOf(PlanMotif.PRINT, PlanMotif.FRAMES, PlanMotif.QUIET).forDensity(Density.QUIET),
            "print follows the quiet heads, it does not lead them"
        )
        assertEquals(
            listOf(PlanMotif.QUIET),
            listOf(PlanMotif.QUIET).forDensity(Density.RICH),
            "quiet is kept only where it is all there is"
        )
    }

    @Test
    fun `a quiet request of the minimal style gives quiet, frames and print, and one of no style has quiet or frames among its motifs`() {
        for (kind in kinds)
            for (round in twelveRounds) {
                val motifs = concepts(kind, round, Style.MINIMAL, Density.QUIET).map { it.motif }

                assertEquals(setOf(PlanMotif.QUIET, PlanMotif.FRAMES, PlanMotif.PRINT), motifs.toSet(), "$kind round $round")
            }

        for (kind in kinds)
            for (round in twelveRounds) {
                val motifs = concepts(kind, round, null, Density.QUIET).map { it.motif }

                assertTrue(PlanMotif.QUIET in motifs || PlanMotif.FRAMES in motifs, "$kind round $round: $motifs")
            }
    }

    @Test
    fun `the systems offered to a request of a style are the ones that lie inside its sets`() {
        val cleared = systemSpecs.map { it.id }.toSet()

        for (style in Style.entries)
            for (round in 0..3) {
                val concepts = conceptsFor(
                    count = 3,
                    kind = PictureKind.PACK_SHOT,
                    tokens = migasol.tokens,
                    round = round,
                    systems = systemSpecs,
                    cutOut = false,
                    cleared = cleared,
                    style = style
                )

                for (concept in concepts)
                    concept.system?.let { id ->
                        assertTrue(systemSpecs.first { it.id == id }.fitsStyle(style), "$style round $round: $id")
                    }
            }
    }

    @Test
    fun `a request of no style and no density is the concepts it was before`() {
        for (kind in kinds)
            for (round in twelveRounds) {
                val plain = conceptsFor(3, kind, migasol.tokens, round)

                assertEquals(plain, concepts(kind, round, null, null))
                assertTrue(plain.all { it.style == null && it.density == null })
            }
    }
}
