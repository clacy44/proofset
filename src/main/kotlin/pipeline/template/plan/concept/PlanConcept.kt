package io.github.clacy44.creative.pipeline.template.plan.concept

import io.github.clacy44.creative.pipeline.render.color.BrandTokens
import io.github.clacy44.creative.pipeline.template.plan.direct.model.Density
import io.github.clacy44.creative.pipeline.template.plan.direct.model.Style
import io.github.clacy44.creative.pipeline.template.plan.model.FillRole
import io.github.clacy44.creative.pipeline.template.plan.model.LayoutPlan
import io.github.clacy44.creative.pipeline.template.plan.model.PictureKind
import io.github.clacy44.creative.pipeline.template.plan.model.PlanType
import io.github.clacy44.creative.pipeline.template.plan.model.Role
import io.github.clacy44.creative.pipeline.template.plan.model.TypeSet
import io.github.clacy44.creative.pipeline.template.plan.model.planShapes
import io.github.clacy44.creative.pipeline.template.plan.rules.Under
import io.github.clacy44.creative.pipeline.template.plan.rules.directionProblems
import io.github.clacy44.creative.pipeline.template.plan.rules.underArea
import io.github.clacy44.creative.pipeline.template.plan.rules.word
import java.awt.Color

/**
 * What one candidate of a request is asked to make: its own [family] (the plan's "type"), the color [wordsOn] that the
 * words sit on in all five shapes, the color of the [button], and a [brief] of two sentences, the family's and the
 * position's. Three candidates of one request are given three concepts, so that they differ by construction and not by
 * chance. The [id] is the family and the position, for example "arch-1". The [motif] and the [ground] are two more axes
 * on which the three differ (PlanMotif.kt, PlanGround.kt); null asks for neither. The [typeSet] is the look of the type
 * that the candidate is asked for (PlanTypeSet.kt). A candidate that carries a studio design system has its id in
 * [system] (PlanSystem.kt): its [wordsOn], [motif], [ground] and [typeSet] are the system's, and its worked example is
 * the system's plan. The [stance] is what the studio fixes about the candidate before it asks (PlanStance.kt): the place of
 * the picture, the alignment of the words, the logo, the button form and the picture's tone; null leaves all of it to the
 * model. The [style] and the [density] are the ones the request asked for (null: any); the concept's other axes lie
 * inside the style's sets ([styleSets]), and the [density] is told to the model ([appendConcept]).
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
    val system: String? = null,
    val stance: PlanStance? = null,
    val style: Style? = null,
    val density: Density? = null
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

private val familySentence = mapOf(
    PlanType.ARCH to "A light page; the photograph stands whole in a tall arch window, the decoration of your motif rises behind it, and a badge, where the campaign has badge words, sits on the arch's shoulder.",
    PlanType.DIAGONAL to "A block of color carries the words and meets the photograph along a slanted edge, drawn over the photograph's edge in the block's color: a slantUp, a slantDown or a bottom corner (cornerBottomLeft, cornerBottomRight) where the block lies below the photograph, a cornerTopLeft or cornerTopRight where it lies above it, a corner where it lies beside it. " +
        "A thin accent band runs beside the slanted edge.",
    PlanType.ORBIT to "The photograph in a round window on a calm ground, the decoration of your motif around it; the words beside or below it.",
    PlanType.FULLBLEED to "The photograph covers most of the artboard; the words sit on a block or a fade of one color that keeps clear of the product."
)

internal val positionSentence = listOf(
    "Picture on the right in square and landscape, above the words in tall, portrait and skyscraper.",
    "Picture on the left in square and landscape, below the words in tall and portrait.",
    "Picture large and central: the upper two thirds in square, tall and portrait, the right two thirds in landscape."
)

internal fun hexOf(role: Role, tokens: BrandTokens): Color? = tokens.colors[role.name.lowercase()]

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
 * same way, from the family's preferences (PlanMotif.kt), skipping any that an earlier candidate has taken; the grounds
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
 * the concepts are those above; for a pack shot [cleared] names the systems that the studio's trial of them on the
 * campaign's own photograph has cleared (null: no trial was made). Each concept carries a [PlanStance] from its position
 * ([stanceFor]), so that the three of a request are far apart on the axes that the answer does not decide. A request
 * of a [style] has each preference list (families, motifs, grounds, type sets, and the systems offered) kept to the style's
 * set before the choice is made, and a list that would be left empty is not kept; a request of no style gets three
 * candidates of three different styles ([motifsOfRound]); a [density] moves the heads of the motif preference
 * ([forDensity]). There is no randomness: the same arguments give the same concepts.
 */
fun conceptsFor(
    count: Int,
    kind: PictureKind?,
    tokens: BrandTokens,
    round: Int = 0,
    typeSets: List<TypeSet> = TypeSet.entries,
    systems: List<SystemSpec> = emptyList(),
    cutOut: Boolean = kind == PictureKind.PRODUCT,
    cleared: Set<String>? = null,
    style: Style? = null,
    density: Density? = null,
    located: Boolean = false
): List<PlanConcept> {
    require(round >= 0) { "the round is not negative, but is $round" }

    val order = familyOrderOf(kind).within(style?.let { styleSets.getValue(it).families })
    val taken = mutableListOf<Color>()
    val motifs = motifsOfRound(order, count, round, style, density)
    val sets = typeSetsOfRounds(
        order = order,
        count = count,
        round = round,
        offered = typeSets.within(style?.let { styleSets.getValue(it).typeSets }),
        style = style,
        density = density
    )
    val stride = roundStride(count, order.size)
    val grounds = kind?.let { found ->
        val lists = (1..count).map { number ->
            val running = round * stride + number - 1

            groundsOf(order[running % order.size], running / order.size, found, style)
        }
        groundsOfRound(lists)
    }
    val concepts = (1..count).map { number ->
        val running = round * stride + (number - 1)
        val family = order[running % order.size]
        val later = (number until count).map { wordsOnPreferenceOf(round * stride + it, order) }
        val wordsOn = wordsOnFor(
            preference = wordsOnPreferenceOf(running, order),
            later = later,
            tokens = tokens,
            taken = taken
        )
        hexOf(wordsOn, tokens)?.let { taken += it }

        val position = (running + positionTurn(round, order.size)) % positionSentence.size
        val ground = grounds?.get(number - 1) ?: PlanGround.FLAT.takeIf { family != PlanType.FULLBLEED }

        PlanConcept(
            id = planTypeWord(family) + "-" + (position + 1),
            family = family,
            wordsOn = wordsOn,
            button = if (wordsOn == Role.ACCENT) FillRole.PRIMARY else FillRole.ACCENT,
            brief = familySentence.getValue(family) + " " + positionSentence[position],
            motif = motifs[number - 1],
            ground = ground,
            typeSet = sets[number - 1],
            stance = stanceFor(position + 1, round, kind, family, ground, located),
            style = style,
            density = density
        )
    }
    val offered = systemsOffered(
        kind = kind,
        typeSets = typeSets,
        specs = if (style == null) systems else systems.filter { it.fitsStyle(style) },
        cutOut = cutOut,
        cleared = cleared,
        located = located
    )

    return withSystems(
        concepts = concepts,
        order = order,
        count = count,
        round = round,
        kind = kind,
        offered = offered
    )
}

/**
 * [concepts], the candidates of [round], with the systems of [offered] laid over them. A candidate whose family has an
 * offered system takes the one that its family's candidates have taken the fewest turns of: the system at the place of
 * the family's occurrences so far, counted over every earlier round of the same size and this request, so that the
 * repeated requests of a campaign alternate between the systems of a family. A system is carried by one candidate of a
 * request: where it is taken already, the next of the family's systems is tried, and a candidate with none left is as
 * the plain concept has it. The candidate keeps its family and its position; what the system sets is its own: the
 * color under the words and the button that goes with it, the motif, the ground, the type set and the id; and its stance
 * takes the system plan's own places, button and tone ([ofSystem]), for a campaign whose photograph is [kind].
 */
private fun withSystems(
    concepts: List<PlanConcept>,
    order: List<PlanType>,
    count: Int,
    round: Int,
    kind: PictureKind?,
    offered: List<SystemSpec>
): List<PlanConcept> {
    if (offered.none { system -> order.any { it == system.family } })
        return concepts

    val stride = roundStride(count, order.size)
    val seen = mutableMapOf<PlanType, Int>()

    for (earlier in 0 until round * stride)
        if (earlier % stride < count)
            seen.merge(order[earlier % order.size], 1, Int::plus)

    val carried = mutableListOf<String>()

    return concepts.map { concept ->
        val turn = seen.merge(concept.family, 1, Int::plus)!! - 1
        val own = offered.filter { it.family == concept.family }
        val system = own.rotatedLeft(turn).firstOrNull { it.id !in carried } ?: return@map concept
        carried += system.id

        concept.copy(
            id = system.id + "-" + concept.id.substringAfterLast('-'),
            wordsOn = system.wordsOn,
            button = if (system.wordsOn == Role.ACCENT) FillRole.PRIMARY else FillRole.ACCENT,
            motif = system.motif,
            ground = system.ground,
            typeSet = system.typeSet,
            system = system.id,
            stance = concept.stance?.ofSystem(system, kind)
        )
    }
}

/**
 * Why [plan] is not the one [concept] asks for: the sentences, empty when it is. The type must be the concept's family,
 * and the words must sit on the concept's color in each of the five shapes (what they sit on is what the written rules
 * compute, see [underArea]). A shape whose words sit on something the written rules refuse is left to those rules,
 * which have said so already. The concept's motif and ground are not part of this check: they are checked by
 * [directionProblems] (DirectionRules.kt).
 */
fun conceptProblems(plan: LayoutPlan, concept: PlanConcept): List<String> = buildList {
    if (plan.type != concept.family)
        add("type: is \"${planTypeWord(plan.type)}\"; this candidate's family is \"${planTypeWord(concept.family)}\"; write \"type\": \"${planTypeWord(concept.family)}\"")

    for (shape in planShapes) {
        val layout = plan.layouts[shape] ?: continue
        val under = underArea(
            where = shape.word,
            what = "text area",
            layout = layout,
            area = layout.text.area
        )

        if (under is Under.Color && under.role != concept.wordsOn)
            add("${shape.word} text area: the words sit on ${under.role.name.lowercase()}; in this candidate they sit on ${concept.wordsOn.name.lowercase()}")
    }
}
