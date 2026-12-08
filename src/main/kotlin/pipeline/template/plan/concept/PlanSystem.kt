package io.github.clacy44.creative.pipeline.template.plan.concept

import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.template.plan.Area
import io.github.clacy44.creative.pipeline.template.plan.GRID
import io.github.clacy44.creative.pipeline.template.plan.LayoutPlan
import io.github.clacy44.creative.pipeline.template.plan.MAX_PICTURE_COVER
import io.github.clacy44.creative.pipeline.template.plan.MIN_COVER_OPACITY
import io.github.clacy44.creative.pipeline.template.plan.PICTURE_MAX_COVERED
import io.github.clacy44.creative.pipeline.template.plan.PanelShape
import io.github.clacy44.creative.pipeline.template.plan.PictureTone
import io.github.clacy44.creative.pipeline.template.plan.PlanConcept
import io.github.clacy44.creative.pipeline.template.plan.PlanGround
import io.github.clacy44.creative.pipeline.template.plan.PlanMotif
import io.github.clacy44.creative.pipeline.template.plan.PlanType
import io.github.clacy44.creative.pipeline.template.plan.Role
import io.github.clacy44.creative.pipeline.template.plan.ShapeLayout
import io.github.clacy44.creative.pipeline.template.plan.TypeSet
import io.github.clacy44.creative.pipeline.template.plan.UnderColor
import io.github.clacy44.creative.pipeline.template.plan.UnderProblem
import io.github.clacy44.creative.pipeline.template.plan.coversCell
import io.github.clacy44.creative.pipeline.template.plan.familyOrderOf
import io.github.clacy44.creative.pipeline.template.plan.groundDirectionProblems
import io.github.clacy44.creative.pipeline.template.plan.groundPreference
import io.github.clacy44.creative.pipeline.template.plan.groundsOfFamily
import io.github.clacy44.creative.pipeline.template.plan.isLine
import io.github.clacy44.creative.pipeline.template.plan.isMark
import io.github.clacy44.creative.pipeline.template.plan.model.PictureKind
import io.github.clacy44.creative.pipeline.template.plan.motifPreference
import io.github.clacy44.creative.pipeline.template.plan.planShapes
import io.github.clacy44.creative.pipeline.template.plan.promptWord
import io.github.clacy44.creative.pipeline.template.plan.shares
import io.github.clacy44.creative.pipeline.template.plan.systemPlan
import io.github.clacy44.creative.pipeline.template.plan.systemPlanIds
import io.github.clacy44.creative.pipeline.template.plan.underArea
import io.github.clacy44.creative.pipeline.template.plan.word
import io.github.clacy44.creative.pipeline.template.plan.wordsOfMotif

/**
 * One design system of the studio, read from its plan file (/layouts/systems/<id>.json) and nothing else: a system is
 * data, so a file and its id in [systemPlanIds] are all a new one needs. Its axes are derived from the plan by
 * [systemSpec]: the [family] is the plan's type; the [typeSet] is the plan's; the [tone] is the picture tone that
 * square, portrait and landscape all have (none where they differ); [wordsOn] is the color under the words in
 * landscape; [devices] are the panel words the plan draws in those three shapes, apart from the plain rectangles and
 * the fades that every design uses; the [motif] is the motif whose words cover most of the devices; the [ground] is the
 * first ground of the family that the plan meets; [needsFreeProduct] is true when the plan puts more over its picture
 * than a product that stands in its photograph may have covered ([coversPicture]), so that the system is for a product
 * the engine can place by itself, shown as a cut-out over its backdrop, and not for one uncut photograph.
 */
class SystemSpec(
    val id: String,
    val plan: LayoutPlan,
    val family: PlanType,
    val typeSet: TypeSet,
    val tone: PictureTone,
    val motif: PlanMotif,
    val ground: PlanGround?,
    val wordsOn: Role,
    val devices: List<PanelShape>,
    val needsFreeProduct: Boolean = false
)

/**
 * The shapes in which a system is read and checked: the three that have room for a design (the same as the studio's
 * ground checks).
 */
private val systemShapes = listOf(AspectClass.SQUARE, AspectClass.PORTRAIT, AspectClass.LANDSCAPE)

/**
 * The panel words that every design uses and that therefore tell nothing of a system: the plain rectangles and the four
 * fades.
 */
private val plainPanelWords = setOf(
    PanelShape.RECT,
    PanelShape.ROUNDED,
    PanelShape.FADE_FROM_TOP,
    PanelShape.FADE_FROM_BOTTOM,
    PanelShape.FADE_FROM_LEFT,
    PanelShape.FADE_FROM_RIGHT
)

/** The three layouts a system is read in, in the order of [systemShapes]. */
private fun layoutsOfSystem(id: String, plan: LayoutPlan): List<ShapeLayout> =
    systemShapes.map { plan.layouts[it] ?: error("the system plan $id has no layout for the shape ${it.word}") }

/**
 * True when [layout] lies over more of its picture than [PICTURE_MAX_COVERED] of it: its picture has a tone (which lies
 * over all of the window), or the panels over the picture that hide what is under them (opacity [MIN_COVER_OPACITY] or
 * more; not lines or texture marks, which the plan rules do not count either) cover more than that share of the cells
 * of its window, counted as the plan rules count them (PlanRules.kt, [MAX_PICTURE_COVER]).
 */
internal fun coversPicture(layout: ShapeLayout): Boolean {
    val picture = layout.picture ?: return false
    if (picture.tone != PictureTone.NONE) return true
    val cells = (0 until GRID).flatMap { y -> (0 until GRID).map { x -> Area(x, y, 1, 1) } }.filter { picture.area.shares(it) }
    val covering = layout.panels.filter { it.overPicture && it.opacity >= MIN_COVER_OPACITY && !it.shape.isLine && !it.shape.isMark }
    return cells.isNotEmpty() && cells.count { cell -> covering.any { it.coversCell(cell) } } > PICTURE_MAX_COVERED * cells.size
}

/**
 * The system [id] of [plan], with every axis derived from the plan; fails for a plan whose words sit on no color in
 * landscape, which no check would accept either.
 */
fun systemSpec(id: String, plan: LayoutPlan): SystemSpec {
    val layouts = layoutsOfSystem(id, plan)
    val tones = layouts.map { it.picture?.tone }.distinct()
    val landscape = plan.layouts.landscape
    val under = underArea("landscape", "text area", landscape, landscape.text.area)
    val wordsOn = (under as? UnderColor)?.role ?: error("the system plan $id has no color under its words in landscape: ${(under as UnderProblem).sentence}")
    val devices = PanelShape.entries.filter { shape -> shape !in plainPanelWords && layouts.any { layout -> layout.panels.any { it.shape == shape } } }
    val words = devices.map { it.word }.toSet()
    val preference = motifPreference.getValue(plan.type)
    val motif = PlanMotif.entries.sortedWith(
        compareByDescending<PlanMotif> { motif -> wordsOfMotif(motif).count { it in words } }.thenBy { motif -> preference.indexOf(motif).takeIf { it >= 0 } ?: Int.MAX_VALUE }
    ).first()
    val ground = groundPreference.getValue(plan.type).filter { it in groundsOfFamily.getValue(plan.type) }.firstOrNull { groundDirectionProblems(plan, it).isEmpty() }
    val needsFree = planShapes.any { shape -> plan.layouts[shape]?.let(::coversPicture) == true }
    return SystemSpec(
        id,
        plan,
        plan.type,
        plan.typeSet,
        tones.singleOrNull() ?: PictureTone.NONE,
        motif,
        ground,
        wordsOn,
        devices,
        needsFree
    )
}

/** The systems of the resources, in the order of [systemPlanIds], read and derived once. */
val systemSpecs: List<SystemSpec> by lazy {
    systemPlanIds.map { id -> systemSpec(id, systemPlan(id) ?: error("the system plan $id is missing from the resources")) }
}

/**
 * The systems of [specs] that are offered for a campaign whose photograph is [kind] (null: none) and whose offered type
 * sets are [typeSets]: a system whose family is one the campaign's candidates take (the order of its kind of
 * photograph), whose tone is none or whose photograph can be toned (a scene, or a product on its own backdrop: the tone
 * reaches the backdrop only and the product stays in color; a pack shot's own photograph is never toned), whose type
 * set is offered, and that does not [need the product free][SystemSpec.needsFreeProduct] unless the product is shown as
 * a cut-out over a backdrop ([cutOut]; the picture facts say so: a [PictureKind.PRODUCT], as the studio's Remove
 * background makes it, which is what the argument is when it is not given). Over one uncut photograph the product is
 * where the photograph puts it, and only a system that keeps off it can be drawn there; a campaign with no photograph
 * has no product to keep off.
 */
fun systemsOffered(
    kind: PictureKind?,
    typeSets: List<TypeSet>,
    specs: List<SystemSpec> = systemSpecs,
    cutOut: Boolean = kind == PictureKind.PRODUCT
): List<SystemSpec> {
    val families = familyOrderOf(kind)
    val toned = kind == PictureKind.SCENE || kind == PictureKind.PRODUCT
    return specs.filter { it.family in families && (it.tone == PictureTone.NONE || toned) && it.typeSet in typeSets && (cutOut || kind == null || !it.needsFreeProduct) }
}

/**
 * The fewest of a system's devices an answer must draw in square, portrait and landscape together: half of them,
 * rounded up, and one at least.
 */
private fun devicesNeeded(spec: SystemSpec): Int = maxOf(1, (spec.devices.size + 1) / 2)

/** The word of a picture tone as the plan writes it. */
internal fun PictureTone.promptWord(): String = PictureTone.serializer().descriptor.getElementName(ordinal)

/**
 * Why [plan] does not carry the system that [concept] asks for: one sentence, empty when it does, when the concept
 * carries no system or when the system is not among [specs]. The plan must have the system's type set; where the system
 * has a tone, the picture of square, portrait and landscape must have it; and at least half of the system's devices
 * (one at least) must be drawn in those three shapes together. The studio corrects an answer only by moving, trimming
 * and reordering panels, so a plan that passes this check before the corrections passes it after them.
 */
fun systemProblems(plan: LayoutPlan, concept: PlanConcept, specs: List<SystemSpec> = systemSpecs): List<String> {
    val spec = concept.system?.let { id -> specs.firstOrNull { it.id == id } } ?: return emptyList()
    val layouts = systemShapes.mapNotNull { plan.layouts[it] }
    val wrongType = plan.typeSet != spec.typeSet
    val wrongTone = spec.tone != PictureTone.NONE && layouts.any { it.picture?.tone != spec.tone }
    val used = spec.devices.count { device -> layouts.any { layout -> layout.panels.any { it.shape == device } } }
    val need = devicesNeeded(spec)
    val fewDevices = used < need
    if (!wrongType && !wrongTone && !fewDevices) return emptyList()
    val missing = listOfNotNull(
        "the type set".takeIf { wrongType },
        "the photograph tone".takeIf { wrongTone },
        "its devices".takeIf { fewDevices }
    )
    val where = "in square, portrait and landscape"
    val toneClause = "give the picture \"tone\": \"${spec.tone.promptWord()}\" $where"
    val clauses = listOfNotNull(
        "write \"typeSet\": \"${spec.typeSet.promptWord()}\"".takeIf { wrongType },
        toneClause.takeIf { wrongTone },
        "use $need of ${spec.devices.joinToString(", ") { it.word }} ${if (wrongTone) "there" else where}".takeIf { fewDevices }
    )
    val list = if (clauses.size < 2) clauses.joinToString() else clauses.dropLast(1).joinToString(", ") + ", and " + clauses.last()
    return listOf("system ${spec.id}: this candidate is the \"${spec.id}\" system and the answer is missing ${missing.joinToSentence()}; $list, as in the system's plan.")
}

private fun List<String>.joinToSentence(): String = if (size < 2) joinToString() else dropLast(1).joinToString(", ") + " and " + last()
