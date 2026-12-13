package io.github.clacy44.creative.pipeline.template.plan.concept

import io.github.clacy44.creative.pipeline.render.color.contrastRatio
import io.github.clacy44.creative.pipeline.template.exampleBrands
import io.github.clacy44.creative.pipeline.template.plan.direct.model.ArtDirection
import io.github.clacy44.creative.pipeline.template.plan.direct.model.Density
import io.github.clacy44.creative.pipeline.template.plan.direct.model.DirectedAnswer
import io.github.clacy44.creative.pipeline.template.plan.direct.model.Style
import io.github.clacy44.creative.pipeline.template.plan.direct.rules.DirectionCell
import io.github.clacy44.creative.pipeline.template.plan.direct.rules.GroundClass
import io.github.clacy44.creative.pipeline.template.plan.direct.rules.Skeleton
import io.github.clacy44.creative.pipeline.template.plan.direct.rules.answerProblems
import io.github.clacy44.creative.pipeline.template.plan.direct.rules.cellProblems
import io.github.clacy44.creative.pipeline.template.plan.direct.rules.densitiesOf
import io.github.clacy44.creative.pipeline.template.plan.direct.rules.densityProblems
import io.github.clacy44.creative.pipeline.template.plan.direct.rules.styleProblems
import io.github.clacy44.creative.pipeline.template.plan.model.Role
import java.awt.Color
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** How many of the requests walked (for both seeded brands) the plain formula does not separate, which are tilted. */
private const val MOVED_REQUESTS = 48

/**
 * The cells a request's candidates are assigned: every cell is one a direction can honor, the cells of a request differ in
 * what is seen, and the styles rotate and avoid the ones the request already has.
 */
class ConceptCellsTest {
    /** One request: the [style] it names (null: none), its [density] (null: none), its [round] and its [count] of candidates. */
    private data class Request(
        val style: Style?,
        val density: Density?,
        val round: Int,
        val count: Int
    )

    private val brands = exampleBrands.map { it.id to lightRolesOf(it.tokens) }

    private val requests: List<Request> = (listOf<Style?>(null) + Style.entries).flatMap { style ->
        (listOf<Density?>(null) + (style?.let { densitiesOf(it) } ?: Density.entries)).flatMap { density ->
            (0..11).flatMap { round -> (1..3).map { count -> Request(style, density, round, count) } }
        }
    }

    private fun cellsOf(request: Request, light: Set<Role>, taken: Set<Style> = emptySet()) =
        cellsFor(request.count, request.style, request.density, request.round, taken, light, defaulted = false)

    private fun problemsOf(candidate: CandidateCell, density: Density?, light: Set<Role>): List<String> {
        val direction: ArtDirection = directionOfCell(candidate.style, density, candidate.cell, light)

        return answerProblems(DirectedAnswer("A test name", "A test idea", direction)) +
            styleProblems(direction, candidate.style, light) +
            (density?.let { densityProblems(direction, it) } ?: emptyList()) +
            cellProblems(direction, candidate.cell, light)
    }

    private val pinnedLightRoles: Map<String, Set<Role>> = mapOf(
        "migasol" to setOf(Role.ACCENT, Role.SURFACE),
        "larkwell" to setOf(Role.ACCENT, Role.SURFACE)
    )

    /** The axes of two cells that both assign and on which they differ. */
    private fun differingAxes(a: DirectionCell, b: DirectionCell): List<String> = listOf(
        "skeleton" to (a.skeleton to b.skeleton),
        "riders" to (a.riders to b.riders),
        "ground" to (a.ground to b.ground),
        "position" to (a.position to b.position),
        "contrast" to (a.contrast to b.contrast)
    ).filter { (_, values) -> values.first != null && values.second != null && values.first != values.second }.map { it.first }

    @Test
    fun `the requests walked are every style or none, every density it allows or none, rounds 0 to 11 and counts 1 to 3`() {
        // None and the six styles; with no style the three densities and none, with a style those it allows and none:
        // none 4, minimal 3, editorial 4, geometric 4, organic 4, bold 4, photoLed 3.
        assertEquals((4 + 3 + 4 + 4 + 4 + 4 + 3) * 12 * 3, requests.size)
        assertEquals(setOf(Density.QUIET, Density.BALANCED), densitiesOf(Style.MINIMAL).toSet())
        assertEquals(setOf(Density.QUIET, Density.BALANCED), densitiesOf(Style.PHOTO_LED).toSet())
        assertEquals(2, brands.size)
    }

    @Test
    fun `every cell's assigned axes are honored by a direction a test builder makes, which passes the reader, its style and its density`() {
        val failures = mutableListOf<String>()
        var cells = 0

        for ((brand, light) in brands)
            for (request in requests)
                for (candidate in cellsOf(request, light)) {
                    cells++
                    val problems = runCatching { problemsOf(candidate, request.density, light) }.getOrElse { listOf(it.message.orEmpty()) }

                    if (problems.isNotEmpty())
                        failures += "$brand $request $candidate: $problems"
                }

        assertEquals(emptyList(), failures.take(20), "${failures.size} of $cells cells are not honored")
        assertTrue(cells > 0)
    }

    @Test
    fun `every pair of cells of a request differs on at least two axes that both assign, for every style or none, density and round`() {
        val findings = mutableListOf<String>()
        var pairs = 0

        for ((brand, light) in brands)
            for (request in requests) {
                val cells = cellsOf(request, light)

                for (first in cells.indices)
                    for (second in first + 1 until cells.size) {
                        pairs++
                        val differing = differingAxes(cells[first].cell, cells[second].cell)

                        if (differing.size < 2)
                            findings += "$brand $request candidates $first and $second differ on $differing: ${cells[first]} ${cells[second]}"
                    }
            }

        assertEquals(emptyList(), findings.take(20), "${findings.size} pairs differ on too few axes")
        // Per brand and per (style, density): counts 1, 2 and 3 have 0, 1 and 3 pairs, in 12 rounds, over 26 of them.
        assertEquals(2 * 26 * 12 * (0 + 1 + 3), pairs)
    }

    @Test
    fun `two equal cells differ on no axis, and cells that differ on two axes are counted so`() {
        val cell = DirectionCell(Skeleton.SPLIT_STRAIGHT, null, GroundClass.LIGHT, null, null)
        assertEquals(emptyList(), differingAxes(cell, cell))
        val other = DirectionCell(Skeleton.SPLIT_ARC, setOf(), GroundClass.DARK, null, null)
        assertEquals(listOf("skeleton", "ground"), differingAxes(cell, other))
    }

    @Test
    fun `with a style every cell is of that style, and the same request gives the same cells`() {
        val (_, light) = brands.first()

        for (request in requests.filter { it.style != null }) {
            val cells = cellsOf(request, light)
            assertEquals(request.count, cells.size)
            assertTrue(cells.all { it.style == request.style }, request.toString())
            assertEquals(cells, cellsOf(request, light), request.toString())
        }
    }

    @Test
    fun `with no style the styles differ, and avoid the styles taken while others are left`() {
        val (_, light) = brands.first()
        val takens = listOf(
            emptySet(),
            setOf(Style.MINIMAL),
            setOf(Style.EDITORIAL, Style.BOLD),
            setOf(Style.GEOMETRIC, Style.ORGANIC, Style.PHOTO_LED),
            setOf(Style.MINIMAL, Style.EDITORIAL, Style.GEOMETRIC)
        )

        for (request in requests.filter { it.style == null && it.density != Density.RICH })
            for (taken in takens) {
                val styles = cellsOf(request, light, taken).map { it.style }
                assertEquals(request.count, styles.distinct().size, "$request $taken: $styles")
                assertTrue(styles.none { it in taken }, "$request $taken: $styles")
            }
    }

    @Test
    fun `with no style the styles rotate from the place round times count mod 6, and a density leaves out the styles it cannot have`() {
        val (_, light) = brands.first()
        val order = Style.entries
        assertEquals(order.take(3), cellsFor(3, null, null, 0, emptySet(), light, defaulted = false).map { it.style })
        assertEquals(order.drop(3), cellsFor(3, null, null, 1, emptySet(), light, defaulted = false).map { it.style })
        assertEquals(order.take(3), cellsFor(3, null, null, 2, emptySet(), light, defaulted = false).map { it.style })
        assertEquals(listOf(Style.GEOMETRIC), cellsFor(1, null, null, 2, emptySet(), light, defaulted = false).map { it.style })
        assertEquals(
            listOf(Style.EDITORIAL, Style.GEOMETRIC, Style.ORGANIC),
            cellsFor(3, null, Density.RICH, 0, emptySet(), light, defaulted = false).map { it.style }
        )
        assertEquals(
            listOf(Style.GEOMETRIC, Style.ORGANIC, Style.BOLD),
            cellsFor(3, null, null, 0, setOf(Style.MINIMAL, Style.EDITORIAL), light, defaulted = false).map { it.style }
        )
    }

    /** The cell of candidate [index] by the plain formula (i + k x round) mod size, as the concept rules write it. */
    private fun plainCell(grid: CellGrid, index: Int, round: Int): DirectionCell {
        fun <T> List<T>.at(axis: Int): T? = if (isEmpty()) null else this[(index + axis * round) % size]
        val skeleton = grid.skeletons.at(0)

        return DirectionCell(
            skeleton = skeleton,
            riders = if (skeleton in splitSkeletons) grid.ridersFor(skeleton).at(1) else null,
            ground = grid.groundsFor(skeleton).at(2),
            position = grid.positions.at(3),
            contrast = grid.contrasts.at(4)
        )
    }

    @Test
    fun `a request the plain formula separates has the plain cells, and one it does not has them moved on axes of two values only`() {
        var moved = 0
        var kept = 0

        for ((brand, light) in brands)
            for (request in requests) {
                val cells = cellsOf(request, light)
                val plain = cells.mapIndexed { index, candidate ->
                    plainCell(cellGridOf(candidate.style, request.density, light), index, request.round)
                }

                for (cell in cells.map { it.cell }.filter { it.skeleton !in splitSkeletons })
                    assertNull(cell.riders, "$brand $request")

                val separated = plain.indices.all { first ->
                    (first + 1 until plain.size).all { differingAxes(plain[first], plain[it]).size >= 2 }
                }

                if (separated) {
                    kept++
                    assertEquals(plain, cells.map { it.cell }, "$brand $request")
                    continue
                }

                moved++

                for ((index, candidate) in cells.withIndex()) {
                    val grid = cellGridOf(candidate.style, request.density, light)
                    val sizes = mapOf(
                        "skeleton" to grid.skeletons.size,
                        "ground" to grid.groundsFor(candidate.cell.skeleton).size,
                        "position" to grid.positions.size,
                        "contrast" to grid.contrasts.size,
                        "riders" to grid.ridersFor(candidate.cell.skeleton).size
                    )
                    val changed = differingAxes(plain[index], candidate.cell)
                    assertTrue(changed.all { sizes.getValue(it) == 2 }, "$brand $request candidate $index changed $changed of $sizes")
                }
            }

        assertTrue(moved > 0, "the control: some request is not separated by the plain formula")
        assertEquals(MOVED_REQUESTS, moved)
        assertEquals(2 * requests.size, moved + kept)
    }

    @Test
    fun `a round moves the cells, so that a second request of a campaign is asked for other systems`() {
        val (_, light) = brands.first()
        val first = cellsFor(3, Style.GEOMETRIC, Density.BALANCED, 0, emptySet(), light, defaulted = false)
        assertTrue((1..11).any { cellsFor(3, Style.GEOMETRIC, Density.BALANCED, it, emptySet(), light, defaulted = false) != first })
        assertNotEquals(cellsFor(3, Style.EDITORIAL, null, 0, emptySet(), light, defaulted = false), cellsFor(3, Style.EDITORIAL, null, 1, emptySet(), light, defaulted = false))
    }

    @Test
    fun `an axis with no value is left null, and a style that needs a light ground has none in a brand with no light role`() {
        val organic = cellsFor(3, Style.ORGANIC, null, 0, emptySet(), emptySet(), defaulted = false)
        assertTrue(organic.all { it.cell.ground == null })
        assertTrue(organic.all { it.cell.skeleton != null && it.cell.position != null })

        val withLight = cellsFor(3, Style.ORGANIC, null, 0, emptySet(), setOf(Role.SURFACE), defaulted = false)
        assertTrue(withLight.all { it.cell.ground == GroundClass.LIGHT })

        // A brand whose every role is light has no dark ground: the full photograph that is not tinted is left out.
        val photoLed = cellsFor(3, Style.PHOTO_LED, null, 0, emptySet(), Role.entries.toSet(), defaulted = false)
        assertTrue(photoLed.all { it.cell.skeleton == Skeleton.FULL_TINTED && it.cell.ground == GroundClass.TINTED })
    }

    @Test
    fun `a full photograph that is tinted has the tinted ground, and one that is not has none of it`() {
        val (_, light) = brands.first()
        val cells = (0..11).flatMap { round -> cellsFor(3, Style.PHOTO_LED, null, round, emptySet(), light, defaulted = false) }.map { it.cell }

        assertTrue(cells.any { it.skeleton == Skeleton.FULL_TINTED })
        assertTrue(cells.any { it.skeleton == Skeleton.FULL_SCRIM })

        for (cell in cells)
            when (cell.skeleton) {
                Skeleton.FULL_TINTED -> assertEquals(GroundClass.TINTED, cell.ground)
                Skeleton.FULL_SCRIM -> assertEquals(GroundClass.DARK, cell.ground)
                else -> error("a photo-led design is a full photograph")
            }
    }

    @Test
    fun `a role is light when black words contrast with it at least as much as white ones, for the two seeded brands`() {
        for (brand in exampleBrands) {
            val expected = Role.entries.filter { role ->
                val color = brand.tokens.colors.getValue(role.name.lowercase())
                contrastRatio(color, Color.BLACK) >= contrastRatio(color, Color.WHITE)
            }.toSet()
            assertEquals(expected, lightRolesOf(brand.tokens), brand.id)
            assertTrue(Role.SURFACE in lightRolesOf(brand.tokens), brand.id)
        }

        assertEquals(pinnedLightRoles, exampleBrands.associate { it.id to lightRolesOf(it.tokens) })
    }
}
