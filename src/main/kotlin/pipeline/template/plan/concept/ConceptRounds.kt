package io.github.clacy44.creative.pipeline.template.plan.concept

import io.github.clacy44.creative.pipeline.render.color.BrandTokens
import io.github.clacy44.creative.pipeline.template.plan.direct.model.Density
import io.github.clacy44.creative.pipeline.template.plan.direct.model.Style
import io.github.clacy44.creative.pipeline.template.plan.model.PictureKind
import io.github.clacy44.creative.pipeline.template.plan.model.PlanType
import io.github.clacy44.creative.pipeline.template.plan.model.Role
import io.github.clacy44.creative.pipeline.template.plan.model.TypeSet
import java.awt.Color

/**
 * The colors the words of a family may sit on, best first: a light page for arch and orbit, a block of color for
 * diagonal and fullbleed.
 */
internal val wordsOnPreference = mapOf(
    PlanType.ARCH to listOf(Role.SURFACE, Role.ACCENT, Role.PRIMARY),
    PlanType.ORBIT to listOf(Role.SURFACE, Role.ACCENT, Role.PRIMARY),
    PlanType.DIAGONAL to listOf(Role.PRIMARY, Role.INK, Role.ACCENT),
    PlanType.FULLBLEED to listOf(Role.PRIMARY, Role.INK, Role.ACCENT)
)

/**
 * The type sets each of the four sets stands next to, its own first and then the sets most like it; classic is never in
 * these lists, it is added last, because it is the family's plain type and a candidate is given it only when nothing
 * else is offered or left.
 */
private val typeSetNeighbors = mapOf(
    TypeSet.POSTER to listOf(TypeSet.POSTER, TypeSet.CAPS, TypeSet.KICKER, TypeSet.EDITORIAL),
    TypeSet.EDITORIAL to listOf(TypeSet.EDITORIAL, TypeSet.KICKER, TypeSet.CAPS, TypeSet.POSTER),
    TypeSet.KICKER to listOf(TypeSet.KICKER, TypeSet.EDITORIAL, TypeSet.POSTER, TypeSet.CAPS),
    TypeSet.CAPS to listOf(TypeSet.CAPS, TypeSet.POSTER, TypeSet.EDITORIAL, TypeSet.KICKER)
)

/**
 * The type set each motif asks for first: screen and bands the poster, print and frames the editorial, rays and
 * triangles the kicker, ticket and rounds the caps; quiet the editorial.
 */
internal val typeSetOfMotif = mapOf(
    PlanMotif.SCREEN to TypeSet.POSTER,
    PlanMotif.BANDS to TypeSet.POSTER,
    PlanMotif.PRINT to TypeSet.EDITORIAL,
    PlanMotif.FRAMES to TypeSet.EDITORIAL,
    PlanMotif.QUIET to TypeSet.EDITORIAL,
    PlanMotif.RAYS to TypeSet.KICKER,
    PlanMotif.TRIANGLES to TypeSet.KICKER,
    PlanMotif.TICKET to TypeSet.CAPS,
    PlanMotif.ROUNDS to TypeSet.CAPS
)

/**
 * The type sets a candidate of [motif] takes in [round], best first: its motif's own set and the sets next to it,
 * turned left by one place for each round, and classic last.
 */
internal fun typeSetPreference(motif: PlanMotif, round: Int): List<TypeSet> {
    val neighbors = typeSetNeighbors.getValue(typeSetOfMotif.getValue(motif))

    return neighbors.rotatedLeft(round) + TypeSet.CLASSIC
}

/**
 * The type set of each candidate of [round], whose motifs are [motifs] in candidate order and whose type sets are
 * [offered]: the first of the candidate's own preference ([typeSetPreference], kept to what is offered) that no earlier
 * candidate has, and that is not the set the candidate with the same number had in the round before ([before]); where
 * that leaves nothing, a set no earlier candidate has, then one that differs from [before], then the first of the list.
 * With one set offered, every candidate has it.
 */
private fun typeSetsOfRound(
    motifs: List<PlanMotif>,
    round: Int,
    offered: List<TypeSet>,
    before: List<TypeSet>
): List<TypeSet> =
    motifs.foldIndexed(emptyList()) { i, taken, motif ->
        val list = typeSetPreference(motif, round)
            .filter { it in offered }
            .ifEmpty { offered.ifEmpty { listOf(TypeSet.CLASSIC) } }
        val free = list.filter { it !in taken }
        val last = before.getOrNull(i)
        val chosen = free.firstOrNull { it != last } ?: free.firstOrNull() ?: list.firstOrNull { it != last } ?: list.first()

        taken + chosen
    }

/**
 * The type sets of the candidates of [round] of a request of [count], for the families of [order]: [typeSetsOfRound]
 * after the round before, back to round 0. The motifs are those a request of [style] and [density] gets
 * ([motifsOfRound]).
 */
internal fun typeSetsOfRounds(
    order: List<PlanType>,
    count: Int,
    round: Int,
    offered: List<TypeSet>,
    style: Style? = null,
    density: Density? = null
): List<TypeSet> {
    val before = if (round == 0) {
        emptyList()
    } else {
        typeSetsOfRounds(
            order = order,
            count = count,
            round = round - 1,
            offered = offered,
            style = style,
            density = density
        )
    }

    return typeSetsOfRound(
        motifs = motifsOfRound(order, count, round, style, density),
        round = round,
        offered = offered,
        before = before
    )
}

/**
 * The fewest candidates of a round for which the round is made to offer a motif of texture marks: three, the usual
 * round.
 */
private const val TEXTURE_ROUND = 3

/**
 * The motif of each candidate of [round], in candidate order, for the families of [order]: each takes the first of its
 * family's list, turned left by the number of times the cycle of families has come back to it, that no earlier
 * candidate has taken. A request of a [style] takes its lists kept to the style's motifs, and one of a [density] has
 * their heads moved ([forDensity]) after the lists are turned, so that the density holds in every round; a request of
 * no style takes from three different styles ([styleOfMotif]): a motif whose style an earlier candidate's motif
 * already has is skipped where the candidate's list has one that is free. A motif is taken twice only where a
 * candidate's list has none left (the set of a style holds fewer motifs than the round has candidates, organic with
 * rich), and then only from a candidate that differs from the first in its family and in its place of the picture
 * ([mayShare]). A round of [TEXTURE_ROUND] or more that has none of the [textureMotifs] gives its last candidate the
 * first of its own list that is one and is not taken, so that every round offers one, the style of an earlier
 * candidate's motif avoided where the request has no style; a quiet round leaves texture to the lists' own heads.
 */
internal fun motifsOfRound(
    order: List<PlanType>,
    count: Int,
    round: Int,
    style: Style? = null,
    density: Density? = null
): List<PlanMotif> {
    val stride = roundStride(count, order.size)
    val allowed = style?.let { styleSets.getValue(it).motifs }
    val families = (0 until count).map { order[(round * stride + it) % order.size] }
    val places = (0 until count).map { (round * stride + it + positionTurn(round, order.size)) % positionSentence.size }
    val lists = (0 until count).map { i ->
        val running = round * stride + i
        val own = motifPreference.getValue(order[running % order.size]).within(allowed)

        own.rotatedLeft(running / order.size).forDensity(density)
    }
    val taken = mutableListOf<PlanMotif>()
    val motifs = lists.mapIndexed { i, list ->
        val unlike = if (style == null) list.firstOrNull { it !in taken && styleOfMotif(it) !in taken.map(::styleOfMotif) } else null
        val chosen = unlike
            ?: list.firstOrNull { it !in taken }
            ?: list.firstOrNull { mayShare(it, i, taken, families, places) }
            ?: list.first()

        taken += chosen
        chosen
    }

    if (count < TEXTURE_ROUND || density == Density.QUIET || motifs.any { it in textureMotifs })
        return motifs

    val free = lists.last().filter { it in textureMotifs && it !in taken }
    val styles = motifs.dropLast(1).map(::styleOfMotif)
    val apart = if (style == null) free.firstOrNull { styleOfMotif(it) !in styles } else null
    val texture = apart ?: free.firstOrNull() ?: return motifs

    return motifs.dropLast(1) + texture
}

/**
 * Whether candidate [index] may take [motif], which candidates before it [taken] have: only where each of those that has
 * it differs from the candidate in its family ([families]) and in its place of the picture ([places]).
 */
private fun mayShare(
    motif: PlanMotif,
    index: Int,
    taken: List<PlanMotif>,
    families: List<PlanType>,
    places: List<Int>
): Boolean =
    taken.indices.all { earlier -> taken[earlier] != motif || (families[earlier] != families[index] && places[earlier] != places[index]) }

/** [this] with its first [places] items moved to the end (a list that has gone round once is as it was). */
internal fun <T> List<T>.rotatedLeft(places: Int): List<T> {
    if (isEmpty())
        return this

    val shift = places % size

    return drop(shift) + take(shift)
}

/**
 * The colors the words of the candidate with running number [running] may sit on: its family's preference, rotated
 * left once for each time the cycle of families has come back to it.
 */
internal fun wordsOnPreferenceOf(running: Int, order: List<PlanType>): List<Role> =
    wordsOnPreference.getValue(order[running % order.size]).rotatedLeft(running / order.size)

/**
 * Whether each of the candidates whose preferences are [later] can still be given a color of its own list that is not
 * in [taken] and not the color of an earlier one of them.
 */
private fun canColorAll(later: List<List<Role>>, tokens: BrandTokens, taken: List<Color>): Boolean {
    if (later.isEmpty())
        return true

    return later.first().any { role ->
        hexOf(role, tokens)?.let { it !in taken && canColorAll(later.drop(1), tokens, taken + it) } ?: false
    }
}

/**
 * The grounds a candidate of [family] that has gone round [turns] times may take, best first: the family's preference
 * list rotated left by [turns] places, and for a pack shot without the tinted ground, because a dark tint laid at low
 * opacity over a product photographed on a plain light ground turns that ground a muddy gray; a product on its own
 * backdrop takes only the windowed, flat and tinted grounds: faded and split ask for a photograph too large to keep the
 * product whole beside the words. Its tinted ground is the photograph toned in the background color (a tone, not a
 * panel), which leaves the product's own cut-out in its colors. A family takes only the grounds that do not contradict
 * it ([groundsOfFamily]).
 */
internal fun groundsOf(family: PlanType, turns: Int, kind: PictureKind, style: Style? = null): List<PlanGround> {
    val unstyled = groundsAllowed(family, turns, kind, null)
    val allowed = style?.let { styleSets.getValue(it).grounds } ?: return unstyled

    return groundsAllowed(family, turns, kind, allowed).ifEmpty { unstyled }
}

/**
 * The grounds of [groundsOf] with the family's preference list kept to [styled] first, where there is one (a style's
 * grounds): the result may be empty, which [groundsOf] answers by leaving the style out.
 */
private fun groundsAllowed(family: PlanType, turns: Int, kind: PictureKind, styled: Set<PlanGround>?): List<PlanGround> =
    groundPreference.getValue(family)
        .filter { styled == null || it in styled }
        .rotatedLeft(turns)
        .filter { it in groundsOfFamily.getValue(family) }
        .filter { ground ->
            when (kind) {
                PictureKind.PACK_SHOT -> ground != PlanGround.TINTED
                PictureKind.PRODUCT ->
                    ground == PlanGround.WINDOWED || ground == PlanGround.FLAT || ground == PlanGround.TINTED
                PictureKind.SCENE -> true
            }
        }

/**
 * The ground of each candidate of a round, whose lists of grounds are [lists] in candidate order: the first of each
 * list that no earlier candidate has taken and that leaves every later candidate a ground of its own list; where no
 * choice gives every candidate a ground of its own, each takes the first of its list that is not taken, or the first of
 * its list.
 */
internal fun groundsOfRound(lists: List<List<PlanGround>>): List<PlanGround> {
    val distinct = distinctGrounds(lists = lists, taken = emptyList())

    return distinct ?: lists.fold(emptyList()) { taken, list -> taken + firstFree(list, taken) }
}

/**
 * One ground from each of [lists], in order, no two alike and none of [taken], taking the first that lets the later
 * lists be served; null when there is no such choice.
 */
private fun distinctGrounds(lists: List<List<PlanGround>>, taken: List<PlanGround>): List<PlanGround>? {
    if (lists.isEmpty())
        return emptyList()

    return lists.first().firstNotNullOfOrNull { ground ->
        if (ground in taken) null else distinctGrounds(lists.drop(1), taken + ground)?.let { listOf(ground) + it }
    }
}

/**
 * The color under the words of a candidate whose own rotated list is [preference] and whose later candidates' lists
 * are [later]: the first role of the list whose color is not in [taken] and that leaves every later candidate a color
 * of its own list; where no role does both, the first role whose color is not taken, and where every color of the
 * list is taken, the first role of the list.
 */
internal fun wordsOnFor(
    preference: List<Role>,
    later: List<List<Role>>,
    tokens: BrandTokens,
    taken: List<Color>
): Role {
    val free = preference.filter { role -> hexOf(role, tokens)?.let { it !in taken } ?: false }
    val leavesRoom = free.firstOrNull { role ->
        hexOf(role, tokens)?.let { canColorAll(later, tokens, taken + it) } ?: false
    }

    return leavesRoom ?: free.firstOrNull() ?: preference.first()
}

/**
 * How many places the cycle of families moves from one round to the next: [count], and one place less than a whole turn
 * of the cycle when [count] is a whole number of turns of it (a cycle of three families and three candidates would give
 * every round the same candidates in the same order). A round therefore never starts where the last one did, and no
 * candidate of a round has the family that the candidate with the same number had in the round before.
 */
internal fun roundStride(count: Int, cycle: Int): Int = if (count % cycle == 0) count + cycle - 1 else count

/**
 * How many places further the position sentence moves in [round]: none, except where the cycle of families is a whole
 * number of the position sentences (three families, three sentences), where family and position would otherwise always
 * go together (arch always on the right) and so one more place is added for each round.
 */
internal fun positionTurn(round: Int, cycle: Int): Int = if (cycle % positionSentence.size == 0) round else 0
