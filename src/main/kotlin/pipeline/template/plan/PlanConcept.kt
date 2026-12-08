package io.github.clacy44.creative.pipeline.template.plan

import io.github.clacy44.creative.pipeline.render.color.BrandTokens
import io.github.clacy44.creative.pipeline.template.plan.concept.SystemSpec
import io.github.clacy44.creative.pipeline.template.plan.concept.systemsOffered
import io.github.clacy44.creative.pipeline.template.plan.model.PictureKind
import java.awt.Color

/**
 * What one candidate of a request is asked to make: its own [family] (the plan's "type"), the color [wordsOn] that the
 * words sit on in all five shapes, the color of the [button], and a [brief] of two sentences, the family's and the
 * position's. Three candidates of one request are given three concepts, so that they differ by construction and not by
 * chance. The [id] is the family and the position, for example "arch-1". The [motif] and the [ground] are two more axes
 * on which the three differ (PlanAxes.kt); null asks for neither. The [typeSet] is the look of the type that the
 * candidate is asked for (PlanTypeSet.kt). A candidate that carries a studio design system has its id in [system]
 * (PlanSystem.kt): its [wordsOn], [motif], [ground] and [typeSet] are the system's, and its worked example is the
 * system's plan.
 */
data class PlanConcept(
    val id: String,
    val family: PlanType,
    val wordsOn: Role,
    val button: FillRole,
    val brief: String,
    val motif: PlanMotif? = null,
    val ground: PlanGround? = null,
    val typeSet: TypeSet = TypeSet.CLASSIC,
    val system: String? = null
)

/**
 * The families in the order that candidates take them, by what the campaign's photograph is: a pack shot, a scene, or
 * none yet.
 */
private val familyOrder = mapOf(
    PictureKind.PACK_SHOT to listOf(PlanType.ARCH, PlanType.DIAGONAL, PlanType.ORBIT, PlanType.FULLBLEED),
    PictureKind.SCENE to listOf(PlanType.FULLBLEED, PlanType.DIAGONAL, PlanType.ARCH, PlanType.ORBIT),
    PictureKind.PRODUCT to listOf(PlanType.ARCH, PlanType.DIAGONAL, PlanType.ORBIT, PlanType.FULLBLEED)
)

private val familyWithoutPicture = listOf(PlanType.ARCH, PlanType.DIAGONAL, PlanType.FULLBLEED, PlanType.ORBIT)

/**
 * The families in the order that candidates take them for a campaign whose photograph is [kind] (null: none chosen
 * yet).
 */
internal fun familyOrderOf(kind: PictureKind?): List<PlanType> = kind?.let { familyOrder.getValue(it) } ?: familyWithoutPicture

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

private val familySentence = mapOf(
    PlanType.ARCH to "A light page; the photograph stands whole in a tall arch window, the decoration of your motif rises behind it, and a badge, where the campaign has badge words, sits on the arch's shoulder.",
    PlanType.DIAGONAL to "A block of color carries the words and meets the photograph along a slanted edge, drawn over the photograph's edge in the block's color: a slantUp, a slantDown or a bottom corner (cornerBottomLeft, cornerBottomRight) where the block lies below the photograph, a cornerTopLeft or cornerTopRight where it lies above it, a corner where it lies beside it. A thin accent band runs beside the slanted edge.",
    PlanType.ORBIT to "The photograph in a round window on a calm ground, the decoration of your motif around it; the words beside or below it.",
    PlanType.FULLBLEED to "The photograph covers most of the artboard; the words sit on a block or a fade of one color that keeps clear of the product."
)

private val positionSentence = listOf(
    "Picture on the right in square and landscape, above the words in tall, portrait and skyscraper.",
    "Picture on the left in square and landscape, below the words in tall and portrait.",
    "Picture large and central: the upper two thirds in square, tall and portrait, the right two thirds in landscape."
)

private fun hexOf(role: Role, tokens: BrandTokens): Color? = tokens.colors[role.name.lowercase()]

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
    PlanMotif.SCREEN to TypeSet.POSTER, PlanMotif.BANDS to TypeSet.POSTER,
    PlanMotif.PRINT to TypeSet.EDITORIAL, PlanMotif.FRAMES to TypeSet.EDITORIAL, PlanMotif.QUIET to TypeSet.EDITORIAL,
    PlanMotif.RAYS to TypeSet.KICKER, PlanMotif.TRIANGLES to TypeSet.KICKER,
    PlanMotif.TICKET to TypeSet.CAPS, PlanMotif.ROUNDS to TypeSet.CAPS
)

/**
 * The type sets a candidate of [motif] takes in [round], best first: its motif's own set and the sets next to it,
 * turned left by one place for each round, and classic last.
 */
internal fun typeSetPreference(motif: PlanMotif, round: Int): List<TypeSet> = typeSetNeighbors.getValue(
    typeSetOfMotif.getValue(motif)
).rotatedLeft(round) + TypeSet.CLASSIC

/**
 * The type set of each candidate of [round], whose motifs are [motifs] in candidate order and whose type sets are
 * [offered]: the first of the candidate's own preference
 * ([typeSetPreference], kept to what is offered) that no earlier candidate has, and that is not the set the candidate with the same number had in the round before ([before]);
 * where that leaves nothing, a set no earlier candidate has, then one that differs from [before], then the first of the
 * list. With one set offered, every candidate has it.
 */
private fun typeSetsOfRound(
    motifs: List<PlanMotif>,
    round: Int,
    offered: List<TypeSet>,
    before: List<TypeSet>
): List<TypeSet> =
    motifs.foldIndexed(emptyList()) { i, taken, motif ->
        val list = typeSetPreference(motif, round).filter { it in offered }.ifEmpty { offered.ifEmpty { listOf(TypeSet.CLASSIC) } }
        val free = list.filter { it !in taken }
        val last = before.getOrNull(i)
        taken + (free.firstOrNull { it != last } ?: free.firstOrNull() ?: list.firstOrNull { it != last } ?: list.first())
    }

/**
 * The type sets of the candidates of [round] of a request of [count], for the families of [order]: [typeSetsOfRound]
 * after the round before, back to round 0.
 */
private fun typeSetsOfRounds(order: List<PlanType>, count: Int, round: Int, offered: List<TypeSet>): List<TypeSet> {
    val before = if (round == 0) emptyList() else typeSetsOfRounds(order, count, round - 1, offered)
    return typeSetsOfRound(motifsOfRound(order, count, round), round, offered, before)
}

/**
 * The fewest candidates of a round for which the round is made to offer a motif of texture marks: three, the usual
 * round.
 */
private const val TEXTURE_ROUND = 3

/**
 * The motif of each candidate of [round], in candidate order, for the families of [order]: each takes the first of its
 * family's list, turned left by the number of times the cycle of families has come back to it, that no earlier
 * candidate has taken. A round of [TEXTURE_ROUND] or more that has none of the [textureMotifs] gives its last candidate
 * the first of its own list that is one and is not taken, so that every round offers one.
 */
private fun motifsOfRound(order: List<PlanType>, count: Int, round: Int): List<PlanMotif> {
    val stride = roundStride(count, order.size)
    val lists = (0 until count).map { i -> (round * stride + i).let { motifPreference
        .getValue(order[it % order.size])
        .rotatedLeft(it / order.size) } }
    val taken = mutableListOf<PlanMotif>()
    val motifs = lists.map { firstFree(it, taken).also { motif -> taken += motif } }
    if (count < TEXTURE_ROUND || motifs.any { it in textureMotifs }) return motifs
    val texture = lists.last().firstOrNull { it in textureMotifs && it !in taken } ?: return motifs
    return motifs.dropLast(1) + texture
}

/** The word of a family in a plan, which is also the id of its built-in design. */
internal fun planTypeWord(type: PlanType): String = type.name.lowercase()

/**
 * What the job tells when candidate [index] is asked for: its family and the color its words sit on, with the right
 * article ("an arch design", "a diagonal design").
 */
fun PlanConcept.startedSentence(index: Int): String {
    val family = planTypeWord(this.family)
    val article = if (family.first() in "aeiou") "an" else "a"
    val system = this.system?.let { "the $it system on " } ?: ""
    return "Layout $index is $system$article $family design with the words on ${wordsOn.name.lowercase()}."
}

/** [this] with its first [places] items moved to the end (a list that has gone round once is as it was). */
private fun <T> List<T>.rotatedLeft(places: Int): List<T> = if (isEmpty()) this else (places % size).let { drop(it) + take(it) }

/**
 * The colors the words of the candidate with running number [running] may sit on: its family's preference, rotated
 * left once for each time the cycle of families has come back to it.
 */
private fun wordsOnPreferenceOf(running: Int, order: List<PlanType>): List<Role> =
    wordsOnPreference.getValue(order[running % order.size]).rotatedLeft(running / order.size)

/**
 * Whether each of the candidates whose preferences are [later] can still be given a color of its own list that is not
 * in [taken] and not the color of an earlier one of them.
 */
private fun canColorAll(later: List<List<Role>>, tokens: BrandTokens, taken: List<Color>): Boolean =
    later.isEmpty() || later.first().any { role -> hexOf(role, tokens)?.let { it !in taken && canColorAll(later.drop(1), tokens, taken + it) } ?: false }

/**
 * The grounds a candidate of [family] that has gone round [turns] times may take, best first: the family's preference
 * list rotated left by [turns] places, and for a pack shot without the tinted ground, because a dark tint laid at low
 * opacity over a product photographed on a plain light ground turns that ground a muddy gray; a product on its own
 * backdrop takes only the windowed, flat and tinted grounds: faded and split ask for a photograph too large to keep the
 * product whole beside the words. Its tinted ground is the photograph toned in the background color (a tone, not a
 * panel), which leaves the product's own cut-out in its colors. A family takes only the grounds that do not contradict
 * it ([groundsOfFamily]).
 */
private fun groundsOf(family: PlanType, turns: Int, kind: PictureKind): List<PlanGround> =
    groundPreference.getValue(family).rotatedLeft(turns).filter { it in groundsOfFamily.getValue(family) }.filter { ground ->
        when (kind) {
            PictureKind.PACK_SHOT -> ground != PlanGround.TINTED
            PictureKind.PRODUCT -> ground == PlanGround.WINDOWED || ground == PlanGround.FLAT || ground == PlanGround.TINTED
            PictureKind.SCENE -> true
        }
    }

/**
 * The ground of each candidate of a round, whose lists of grounds are [lists] in candidate order: the first of each
 * list that no earlier candidate has taken and that leaves every later candidate a ground of its own list; where no
 * choice gives every candidate a ground of its own, each takes the first of its list that is not taken, or the first of
 * its list.
 */
private fun groundsOfRound(lists: List<List<PlanGround>>): List<PlanGround> =
    distinctGrounds(lists, emptyList()) ?: lists.fold(emptyList()) { taken, list -> taken + firstFree(list, taken) }

/**
 * One ground from each of [lists], in order, no two alike and none of [taken], taking the first that lets the later
 * lists be served; null when there is no such choice.
 */
private fun distinctGrounds(lists: List<List<PlanGround>>, taken: List<PlanGround>): List<PlanGround>? =
    if (lists.isEmpty()) emptyList() else lists.first().firstNotNullOfOrNull { ground ->
        if (ground in taken) null else distinctGrounds(lists.drop(1), taken + ground)?.let { listOf(ground) + it }
    }

/**
 * The color under the words of a candidate whose own rotated list is [preference] and whose later candidates' lists
 * are [later]: the first role of the list whose color is not in [taken] and that leaves every later candidate a color
 * of its own list; where no role does both, the first role whose color is not taken, and where every color of the
 * list is taken, the first role of the list.
 */
private fun wordsOnFor(preference: List<Role>, later: List<List<Role>>, tokens: BrandTokens, taken: List<Color>): Role {
    val free = preference.filter { role -> hexOf(role, tokens)?.let { it !in taken } ?: false }
    val leavesRoom = free.firstOrNull { role -> hexOf(role, tokens)?.let { canColorAll(later, tokens, taken + it) } ?: false }
    return leavesRoom ?: free.firstOrNull() ?: preference.first()
}

/**
 * How many places the cycle of families moves from one round to the next: [count], and one place less than a whole turn
 * of the cycle when [count] is a whole number of turns of it (a cycle of three families and three candidates would give
 * every round the same candidates in the same order). A round therefore never starts where the last one did, and no
 * candidate of a round has the family that the candidate with the same number had in the round before.
 */
private fun roundStride(count: Int, cycle: Int): Int = if (count % cycle == 0) count + cycle - 1 else count

/**
 * How many places further the position sentence moves in [round]: none, except where the cycle of families is a whole
 * number of the position sentences (three families, three sentences), where family and position would otherwise always
 * go together (arch always on the right) and so one more place is added for each round.
 */
private fun positionTurn(round: Int, cycle: Int): Int = if (cycle % positionSentence.size == 0) round else 0

/**
 * The concepts of the first [count] candidates of a request, for a campaign whose photograph is [kind] (null: none
 * chosen yet), in [round] (0 for the first request of a campaign, one more for each earlier job that started
 * candidates). Candidate i of a round has the running number n = round * [roundStride] + (i - 1): its family is the
 * n-th of the order for its kind (round again past its length) and its position sentence the n-th of the sentences
 * (round again past three; [positionTurn] moves it on where the cycle of families is a multiple of three). Each time
 * the cycle of families has come back to a family (k = n / the length of the order times) its three preference lists,
 * for the color under its words, the motif and the ground, are rotated left by k places, so that the next request
 * takes the family's next choices; round 0 is the concepts of the first request exactly. The color its words sit on is
 * always a role of the family's own rotated preference list, chosen in candidate order: the first role whose hex no
 * earlier candidate of this request has taken (so that a brand whose primary and ink are one color does not give two
 * candidates the same ground) and with which every later candidate can still be given a color of its own list; where
 * no role does both, the first one not taken, and where all are taken, the first of the list. A color from outside the
 * family's list is never taken. The button is accent, or primary when the words sit on accent. The motif is chosen the
 * same way, from the family's preferences (PlanAxes.kt), skipping any that an earlier candidate has taken; the grounds
 * of a round are chosen together ([groundsOfRound]), so that no two candidates share one where each can be given a
 * ground of its own list; the tinted ground is never chosen for a pack shot ([groundsOf]), and a campaign with no
 * photograph gets the flat ground for every candidate, because no other ground can be shown, except a full-bleed one,
 * which has none: its photograph covers most of the page, which a flat ground forbids. The motifs of a round of three
 * or more offer at least one motif of texture marks ([motifsOfRound]). The type set of a candidate comes from its
 * motif: [typeSets] are the sets that may be given, and the candidate takes the first of its motif's preference
 * ([typeSetPreference]) that no earlier candidate of the round has and that the candidate with its number did not have
 * in the round before ([typeSetsOfRound]), classic last; with one set offered, every candidate has it. The [systems]
 * that are offered for the campaign ([systemsOffered]) are laid over the candidates of their families ([withSystems];
 * [cutOut], whether the product is shown as a cut-out over a backdrop, decides which of them are offered); with none,
 * the concepts are those above. There is no randomness: the same arguments give the same concepts.
 */
fun conceptsFor(
    count: Int,
    kind: PictureKind?,
    tokens: BrandTokens,
    round: Int = 0,
    typeSets: List<TypeSet> = TypeSet.entries,
    systems: List<SystemSpec> = emptyList(),
    cutOut: Boolean = kind == PictureKind.PRODUCT
): List<PlanConcept> {
    require(round >= 0) { "the round is not negative, but is $round" }
    val order = familyOrderOf(kind)
    val taken = mutableListOf<Color>()
    val motifs = motifsOfRound(order, count, round)
    val sets = typeSetsOfRounds(order, count, round, typeSets)
    val stride = roundStride(count, order.size)
    val grounds = kind?.let { found ->
        groundsOfRound((1..count).map { number -> (round * stride + number - 1).let { groundsOf(order[it % order.size], it / order.size, found) } })
    }
    val concepts = (1..count).map { number ->
        val running = round * stride + (number - 1)
        val family = order[running % order.size]
        val later = (number until count).map { wordsOnPreferenceOf(round * stride + it, order) }
        val wordsOn = wordsOnFor(wordsOnPreferenceOf(running, order), later, tokens, taken)
        hexOf(wordsOn, tokens)?.let { taken += it }
        val position = (running + positionTurn(round, order.size)) % positionSentence.size
        val ground = grounds?.get(number - 1) ?: PlanGround.FLAT.takeIf { family != PlanType.FULLBLEED }
        PlanConcept(
            id = planTypeWord(family) + "-" + (position + 1), family = family, wordsOn = wordsOn,
            button = if (wordsOn == Role.ACCENT) FillRole.PRIMARY else FillRole.ACCENT,
            brief = familySentence.getValue(family) + " " + positionSentence[position],
            motif = motifs[number - 1], ground = ground, typeSet = sets[number - 1]
        )
    }
    return withSystems(concepts, order, count, round, systemsOffered(kind, typeSets, systems, cutOut))
}

/**
 * [concepts], the candidates of [round], with the systems of [offered] laid over them. A candidate whose family has an
 * offered system takes the one that its family's candidates have taken the fewest turns of: the system at the place of
 * the family's occurrences so far, counted over every earlier round of the same size and this request, so that the
 * repeated requests of a campaign alternate between the systems of a family. A system is carried by one candidate of a
 * request: where it is taken already, the next of the family's systems is tried, and a candidate with none left is as
 * the plain concept has it. The candidate keeps its family and its position; what the system sets is its own: the
 * color under the words and the button that goes with it, the motif, the ground, the type set and the id.
 */
private fun withSystems(
    concepts: List<PlanConcept>,
    order: List<PlanType>,
    count: Int,
    round: Int,
    offered: List<SystemSpec>
): List<PlanConcept> {
    if (offered.none { system -> order.any { it == system.family } }) return concepts
    val stride = roundStride(count, order.size)
    val seen = mutableMapOf<PlanType, Int>()
    for (earlier in 0 until round * stride) if (earlier % stride < count) seen.merge(
        order[earlier % order.size],
        1,
        Int::plus
    )
    val carried = mutableListOf<String>()
    return concepts.map { concept ->
        val turn = seen.merge(concept.family, 1, Int::plus)!! - 1
        val own = offered.filter { it.family == concept.family }
        val system = own.rotatedLeft(turn).firstOrNull { it.id !in carried } ?: return@map concept
        carried += system.id
        concept.copy(
            id = system.id + "-" + concept.id.substringAfterLast('-'), wordsOn = system.wordsOn, button = if (system.wordsOn == Role.ACCENT) FillRole.PRIMARY else FillRole.ACCENT,
            motif = system.motif, ground = system.ground, typeSet = system.typeSet, system = system.id
        )
    }
}

/**
 * Why [plan] is not the one [concept] asks for: the sentences, empty when it is. The type must be the concept's family,
 * and the words must sit on the concept's color in each of the five shapes (what they sit on is what the written rules
 * compute, see [underArea]). A shape whose words sit on something the written rules refuse is left to those rules,
 * which have said so already. The concept's motif and ground are not part of this check: they are checked by
 * [directionProblems] (PlanAxes.kt).
 */
fun conceptProblems(plan: LayoutPlan, concept: PlanConcept): List<String> = buildList {
    if (plan.type != concept.family) {
        add("type: is \"${planTypeWord(plan.type)}\"; this candidate's family is \"${planTypeWord(concept.family)}\"; write \"type\": \"${planTypeWord(concept.family)}\"")
    }
    for (shape in planShapes) {
        val layout = plan.layouts[shape] ?: continue
        val under = underArea(shape.word, "text area", layout, layout.text.area)
        if (under is UnderColor && under.role != concept.wordsOn) {
            add("${shape.word} text area: the words sit on ${under.role.name.lowercase()}; in this candidate they sit on ${concept.wordsOn.name.lowercase()}")
        }
    }
}

/**
 * The design that a concept shows as its worked example, and what it is: [kind] is [ExampleKind.SYSTEM_DESIGN] for the
 * plan of a system, [ExampleKind.FINISHED_DESIGN] for a worked plan and [ExampleKind.BUILT_IN_DESIGN] for a built-in
 * one.
 */
class WorkedExample(
    val plan: LayoutPlan,
    val kind: ExampleKind
)

/**
 * The design that a concept shows as its worked example: the plan of its system where it carries one, else the family's
 * worked plan (a resource under /layouts/worked, a finished design that shows what the family can do) where it has one,
 * and otherwise the family's built-in plan, or null when there is none.
 */
fun workedPlanFor(concept: PlanConcept): LayoutPlan? = workedExampleFor(concept)?.plan

/**
 * [workedPlanFor] with the worked plans given by [worked], so that the fall back to the built-in plan can be tested
 * whatever files the resources hold.
 */
internal fun workedPlanFor(concept: PlanConcept, worked: (PlanType) -> LayoutPlan?): LayoutPlan? = workedExampleFor(
    concept,
    worked
)?.plan

/**
 * The worked example of [concept] with what it is, found with one lookup: the studio decides the header of the example
 * from it, and reads no resource a second time.
 */
fun workedExampleFor(concept: PlanConcept): WorkedExample? = workedExampleFor(concept, ::workedPlan)

/** [workedExampleFor] with the worked plans given by [worked]. */
internal fun workedExampleFor(concept: PlanConcept, worked: (PlanType) -> LayoutPlan?): WorkedExample? =
    concept.system?.let { id -> systemPlan(id)?.let { WorkedExample(it, ExampleKind.SYSTEM_DESIGN) } }
        ?: worked(concept.family)?.let { WorkedExample(it, ExampleKind.FINISHED_DESIGN) }
        ?: builtInPlan(planTypeWord(concept.family))?.let { WorkedExample(it, ExampleKind.BUILT_IN_DESIGN) }
