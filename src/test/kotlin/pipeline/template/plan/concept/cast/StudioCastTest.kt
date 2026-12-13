package io.github.clacy44.creative.pipeline.template.plan.concept.cast

import io.github.clacy44.creative.pipeline.template.plan.concept.CandidateCell
import io.github.clacy44.creative.pipeline.template.plan.concept.cellsFor
import io.github.clacy44.creative.pipeline.template.plan.concept.differentDesigns
import io.github.clacy44.creative.pipeline.template.plan.direct.model.Density
import io.github.clacy44.creative.pipeline.template.plan.direct.model.Style
import io.github.clacy44.creative.pipeline.template.plan.direct.rules.densitiesOf
import io.github.clacy44.creative.pipeline.template.plan.model.Role
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The sentence a cast's note ends with when the chosen style leaves no room for more difference. */
private const val NO_ROOM = "The style leaves no room for more difference between them."

/**
 * The studio's own cast under LAYOUT_CAST=model (the whole fallback and the replacement cells): it takes the first of the
 * rounds from the seeded one to five rounds after it whose cells are pairwise different designs and, where the style and
 * density leave a skeleton for each place, have no skeleton twice; and says so when the chosen style's grid has no two cells
 * that are pairwise different.
 */
class StudioCastTest {
    /** One request: the [style] and [density] the person chose (null: none), the [round] and the [count] of candidates. */
    private data class Request(
        val style: Style?,
        val density: Density?,
        val round: Int,
        val count: Int,
        val light: Set<Role>
    ) {

        fun rules() = CastRules(count, style, density, round, light, campaignId = "a campaign", defaulted = false)
    }

    /** Every set of roles a brand kit may have light, as the grids read them. */
    private val lightSets: List<Set<Role>> = (0 until (1 shl Role.entries.size)).map { mask ->
        Role.entries.filterIndexed { at, _ -> (mask shr at) and 1 == 1 }.toSet()
    }

    private fun requestsOf(style: Style?, density: Density?): List<Request> =
        lightSets.flatMap { light -> (0..11).flatMap { round -> (1..3).map { count -> Request(style, density, round, count, light) } } }

    private fun densitiesOfStyle(style: Style?): List<Density?> = listOf<Density?>(null) + (style?.let { densitiesOf(it) } ?: Density.entries)

    private fun pairwiseDifferent(cells: List<CandidateCell>): Boolean =
        cells.indices.all { first -> (first + 1 until cells.size).all { differentDesigns(cells[first].cell, cells[it].cell) } }

    private fun cellsAt(request: Request, step: Int): List<CandidateCell> = with(request.rules()) {
        cellsFor(count, style, density, studioRound + step, emptySet(), lightRoles, defaulted = false)
    }

    @Test
    fun `with no style chosen, the studio's cast is pairwise different designs for every density, light role set, round and count`() {
        val findings = mutableListOf<String>()
        var casts = 0

        for (density in densitiesOfStyle(null))
            for (request in requestsOf(null, density)) {
                val cast = studioCast(request.rules(), "a test")
                casts++

                if (!pairwiseDifferent(cast.picks.map { it.cell }) || cast.notes.single().contains(NO_ROOM))
                    findings += "$request"
            }

        assertEquals(emptyList(), findings.take(10), "${findings.size} of $casts casts are not pairwise different designs")
        assertEquals(4 * 32 * 12 * 3, casts)
        assertTrue(lightSets.size == 32 && lightSets.distinct().size == 32)
    }

    @Test
    fun `for a chosen style, these are the densities that cannot always be cast as different designs, and a cast that cannot says so`() {
        // Editorial in any density (its only round kind, the echo, reads on none of its seams), organic in any density and photoLed in any
        // but rich have no three cells that are different designs; photoLed has no two such cells for some brand kits in some rounds.
        // A change of a grid shows here.
        val expected: Map<Style, List<Density?>> = mapOf(
            Style.MINIMAL to emptyList(),
            Style.EDITORIAL to listOf(null, Density.QUIET, Density.BALANCED, Density.RICH),
            Style.GEOMETRIC to emptyList(),
            Style.ORGANIC to listOf(null, Density.QUIET, Density.BALANCED, Density.RICH),
            Style.BOLD to emptyList(),
            Style.PHOTO_LED to listOf(null, Density.QUIET, Density.BALANCED)
        )
        val found = Style.entries.associateWith { style ->
            densitiesOfStyle(style).filter { density ->
                requestsOf(style, density).any { request ->
                    val cast = studioCast(request.rules(), "a test")
                    val separated = pairwiseDifferent(cast.picks.map { it.cell })

                    assertEquals(!separated, cast.notes.single().endsWith(NO_ROOM), "$request: the note says it when the cells are not separated")

                    !separated
                }
            }
        }

        assertEquals(expected, found)
    }

    @Test
    fun `the cast is the cells of the first of the five rounds after the seeded one that is pairwise different with a skeleton for each place, else of the first that is pairwise different, else of the seeded one`() {
        val sets = listOf(emptySet(), setOf(Role.SURFACE), Role.entries.toSet())
        val requests = (listOf<Style?>(null) + Style.entries).flatMap { style ->
            densitiesOfStyle(style).flatMap { density -> requestsOf(style, density).filter { it.light in sets } }
        }

        for (request in requests) {
            val rounds = (0..5).map { cellsAt(request, it) }
            val needed = needsOwnSkeletons(request.rules())
            val expected = rounds.firstOrNull { pairwiseDifferent(it) && (!needed || ownSkeletons(it)) }
                ?: rounds.firstOrNull(::pairwiseDifferent)
                ?: rounds.first()
            val cast = studioCast(request.rules(), "a test")

            assertEquals(expected.map { it.style to it.cell }, cast.picks.map { it.cell.style to it.cell.cell }, "$request")
            assertTrue(cast.picks.none { it.byModel }, "$request")
        }

        assertEquals(26 * 3 * 12 * 3, requests.size)
    }

    @Test
    fun `no two places of the studio's cast have one skeleton where the style and density leave one for each, and these are the requests that cannot`() {
        val everyRequest = (listOf<Style?>(null) + Style.entries).flatMap { style ->
            densitiesOfStyle(style).flatMap { density -> (1..3).flatMap { count -> lightSets.map { Request(style, density, 0, count, it) } } }
        }
        val cannot = sortedMapOf<Int, MutableSet<String>>()
        var requests = 0
        var needed = 0
        var repeatedBefore = 0
        var repeatedNow = 0

        for (shape in everyRequest)
            for (round in 0..11) {
                val request = shape.copy(round = round)
                val rules = request.rules()
                val rounds = (0..5).map { cellsAt(request, it) }
                val before = (rounds.firstOrNull(::pairwiseDifferent) ?: rounds.first())
                val now = studioCast(rules, "a test").picks.map { it.cell }

                requests++

                if (needsOwnSkeletons(rules)) {
                    needed++

                    if (!ownSkeletons(before))
                        repeatedBefore++

                    if (!ownSkeletons(now))
                        repeatedNow++
                } else
                    cannot.getOrPut(request.count) { sortedSetOf() }.add("${request.style} ${request.density}")
            }

        // 416 of the 4608 requests that name no style had a skeleton twice in the cast the studio made before the rule.
        assertEquals(29_952, requests)
        assertEquals(21_816, needed)
        assertEquals(416, repeatedBefore)
        assertEquals(0, repeatedNow)

        // Three places have no three skeletons in editorial, geometric, organic and photoLed (photoLed for some brand kits
        // only, in the densities it has), and two places have no two in geometric, in editorial with a balanced or rich
        // design, and in photoLed for some brand kits. One place always has one.
        val organic = Density.entries.map { "ORGANIC $it" } + "ORGANIC null"
        val editorial = Density.entries.map { "EDITORIAL $it" } + "EDITORIAL null"
        val geometric = Density.entries.map { "GEOMETRIC $it" } + "GEOMETRIC null"
        val photoLed = listOf("PHOTO_LED null", "PHOTO_LED QUIET", "PHOTO_LED BALANCED")

        assertEquals(setOf(3, 2), cannot.keys)
        assertEquals((organic + editorial + geometric + photoLed).toSortedSet(), cannot.getValue(3))
        assertEquals(
            (geometric + photoLed + listOf("EDITORIAL BALANCED", "EDITORIAL RICH")).toSortedSet(),
            cannot.getValue(2)
        )
    }

    @Test
    fun `a style that leaves no room takes the cells of its own round, with a note that says so after the cause`() {
        val rules = CastRules(3, Style.ORGANIC, null, 4, setOf(Role.SURFACE), campaignId = "a campaign", defaulted = false)
        val cast = studioCast(rules, "the call failed")
        val own = cellsFor(3, Style.ORGANIC, null, rules.studioRound, emptySet(), rules.lightRoles, defaulted = false)

        assertEquals(own.map { it.cell }, cast.picks.map { it.cell.cell })
        assertEquals(listOf("The studio chose the systems of the 3 layouts itself, because the call failed. $NO_ROOM"), cast.notes)
    }
}
