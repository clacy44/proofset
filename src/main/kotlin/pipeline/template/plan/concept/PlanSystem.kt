package io.github.clacy44.creative.pipeline.template.plan.concept

import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.template.plan.compiler.decor.coversCell
import io.github.clacy44.creative.pipeline.template.plan.compiler.decor.isLine
import io.github.clacy44.creative.pipeline.template.plan.compiler.decor.word
import io.github.clacy44.creative.pipeline.template.plan.compiler.marks.isMark
import io.github.clacy44.creative.pipeline.template.plan.model.Area
import io.github.clacy44.creative.pipeline.template.plan.model.LayoutPlan
import io.github.clacy44.creative.pipeline.template.plan.model.PanelShape
import io.github.clacy44.creative.pipeline.template.plan.model.PictureKind
import io.github.clacy44.creative.pipeline.template.plan.model.PictureTone
import io.github.clacy44.creative.pipeline.template.plan.model.PlanType
import io.github.clacy44.creative.pipeline.template.plan.model.Role
import io.github.clacy44.creative.pipeline.template.plan.model.ShapeLayout
import io.github.clacy44.creative.pipeline.template.plan.model.TypeSet
import io.github.clacy44.creative.pipeline.template.plan.model.planShapes
import io.github.clacy44.creative.pipeline.template.plan.prompt.promptWord
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.PICTURE_MAX_COVERED
import io.github.clacy44.creative.pipeline.template.plan.rules.GRID
import io.github.clacy44.creative.pipeline.template.plan.rules.MAX_PICTURE_COVER
import io.github.clacy44.creative.pipeline.template.plan.rules.MIN_COVER_OPACITY
import io.github.clacy44.creative.pipeline.template.plan.rules.Under
import io.github.clacy44.creative.pipeline.template.plan.rules.groundDirectionProblems
import io.github.clacy44.creative.pipeline.template.plan.rules.shares
import io.github.clacy44.creative.pipeline.template.plan.rules.underArea
import io.github.clacy44.creative.pipeline.template.plan.rules.word
import io.github.clacy44.creative.pipeline.template.plan.systemPlan
import io.github.clacy44.creative.pipeline.template.plan.systemPlanIds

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

    if (picture.tone != PictureTone.NONE)
        return true

    val grid = (0 until GRID).flatMap { y ->
        (0 until GRID).map { x ->
            Area(
                x = x,
                y = y,
                w = 1,
                h = 1
            )
        }
    }
    val cells = grid.filter { picture.area.shares(it) }
    val covering = layout.panels.filter {
        it.overPicture && it.opacity >= MIN_COVER_OPACITY && !it.shape.isLine && !it.shape.isMark
    }
    val coveredCells = cells.count { cell -> covering.any { it.coversCell(cell) } }

    return cells.isNotEmpty() && coveredCells > PICTURE_MAX_COVERED * cells.size
}

/**
 * The system [id] of [plan], with every axis derived from the plan; fails for a plan whose words sit on no color in
 * landscape, which no check would accept either.
 */
fun systemSpec(id: String, plan: LayoutPlan): SystemSpec {
    val layouts = layoutsOfSystem(id, plan)
    val tones = layouts.map { it.picture?.tone }.distinct()
    val landscape = plan.layouts.landscape
    val under = underArea(
        where = "landscape",
        what = "text area",
        layout = landscape,
        area = landscape.text.area
    )
    val wordsOn = (under as? Under.Color)?.role ?: error("the system plan $id has no color under its words in landscape: ${(under as Under.Problem).sentence}")

    val devices = PanelShape.entries.filter { shape ->
        shape !in plainPanelWords && layouts.any { layout -> layout.panels.any { it.shape == shape } }
    }
    val words = devices.map { it.word }.toSet()
    val preference = motifPreference.getValue(plan.type)
    val wordCount = compareByDescending<PlanMotif> { motif -> wordsOfMotif(motif).count { it in words } }
    val rank = wordCount.thenBy { motif -> preference.indexOf(motif).takeIf { it >= 0 } ?: Int.MAX_VALUE }
    val motif = PlanMotif.entries.sortedWith(rank).first()

    val allowed = groundPreference.getValue(plan.type).filter { it in groundsOfFamily.getValue(plan.type) }
    val ground = allowed.firstOrNull { groundDirectionProblems(plan, it).isEmpty() }
    val needsFree = planShapes.any { shape -> plan.layouts[shape]?.let(::coversPicture) == true }

    return SystemSpec(
        id = id,
        plan = plan,
        family = plan.type,
        typeSet = plan.typeSet,
        tone = tones.singleOrNull() ?: PictureTone.NONE,
        motif = motif,
        ground = ground,
        wordsOn = wordsOn,
        devices = devices,
        needsFreeProduct = needsFree
    )
}

/** The systems of the resources, in the order of [systemPlanIds], read and derived once. */
val systemSpecs: List<SystemSpec> by lazy {
    systemPlanIds.map { id ->
        systemSpec(id, systemPlan(id) ?: error("the system plan $id is missing from the resources"))
    }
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
 * has no product to keep off. A pack shot's own photograph is never toned, but a system whose tone is not its idea (its
 * bands, outlines and type are) is offered for a pack shot with the tone dropped ([dropsTone]); and where [cleared] is
 * given (the studio's trial of each system on the campaign's measured pack shot, SystemTrial.kt) a pack shot is offered
 * the systems it names in place of the cells test of [SystemSpec.needsFreeProduct].
 */
fun systemsOffered(
    kind: PictureKind?,
    typeSets: List<TypeSet>,
    specs: List<SystemSpec> = systemSpecs,
    cutOut: Boolean = kind == PictureKind.PRODUCT,
    cleared: Set<String>? = null,
    located: Boolean = false
): List<SystemSpec> {
    val families = familyOrderOf(kind)
    // A scene whose product is located is never toned (a tone would recolor the product), so no system that tones it is offered.
    val toned = (kind == PictureKind.SCENE && !located) || kind == PictureKind.PRODUCT
    val packShot = kind == PictureKind.PACK_SHOT

    return specs.filter { spec ->
        val toneShows = spec.tone == PictureTone.NONE || toned || (packShot && spec.dropsTone())
        val free = if (packShot && cleared != null) spec.id in cleared else !spec.needsFreeProduct
        val productFits = cutOut || kind == null || free

        spec.family in families && toneShows && spec.typeSet in typeSets && productFits
    }
}

/**
 * Whether a system keeps its idea when its photograph has no tone: a deep or mono tone is a darkening that carries light
 * words, which the system's own bands, outlines and type do without; a tinted tone is the whole idea of the tinted-field
 * system, so that one is not dropped.
 */
internal fun SystemSpec.dropsTone(): Boolean = tone != PictureTone.TINTED

/**
 * The fewest of a system's devices an answer must draw in square, portrait and landscape together: half of them,
 * rounded up, and one at least.
 */
private fun devicesNeeded(spec: SystemSpec): Int = maxOf(1, (spec.devices.size + 1) / 2)

/** The word of a picture tone as the plan writes it. */
internal fun PictureTone.promptWord(): String {
    val descriptor = PictureTone.serializer().descriptor

    return descriptor.getElementName(ordinal)
}

/**
 * Why [plan] does not carry the system that [concept] asks for: one sentence, empty when it does, when the concept
 * carries no system or when the system is not among [specs]. The plan must have the system's type set; where the system
 * has a tone, the picture of square, portrait and landscape must have it (the concept's stance names the tone where it
 * has one: a pack shot's own photograph is never toned, so a system offered for one is asked for none); and at least half of the system's devices
 * (one at least) must be drawn in those three shapes together. The studio corrects an answer only by moving, trimming
 * and reordering panels, so a plan that passes this check before the corrections passes it after them.
 */
fun systemProblems(plan: LayoutPlan, concept: PlanConcept, specs: List<SystemSpec> = systemSpecs): List<String> {
    val spec = concept.system?.let { id -> specs.firstOrNull { it.id == id } } ?: return emptyList()
    val layouts = systemShapes.mapNotNull { plan.layouts[it] }
    val wrongType = plan.typeSet != spec.typeSet
    val tone = concept.stance?.tone ?: spec.tone
    val wrongTone = tone != PictureTone.NONE && layouts.any { it.picture?.tone != tone }
    val used = spec.devices.count { device -> layouts.any { layout -> layout.panels.any { it.shape == device } } }
    val need = devicesNeeded(spec)
    val fewDevices = used < need

    if (!wrongType && !wrongTone && !fewDevices)
        return emptyList()

    val missing = listOfNotNull(
        "the type set".takeIf { wrongType },
        "the photograph tone".takeIf { wrongTone },
        "its devices".takeIf { fewDevices }
    )
    val where = "in square, portrait and landscape"
    val toneClause = "give the picture \"tone\": \"${tone.promptWord()}\" $where"
    val deviceNames = spec.devices.joinToString(", ") { it.word }
    val devicesClause = "use $need of $deviceNames ${if (wrongTone) "there" else where}"
    val clauses = listOfNotNull(
        "write \"typeSet\": \"${spec.typeSet.promptWord()}\"".takeIf { wrongType },
        toneClause.takeIf { wrongTone },
        devicesClause.takeIf { fewDevices }
    )

    val list = if (clauses.size < 2) {
        clauses.joinToString()
    } else {
        clauses.dropLast(1).joinToString(", ") + ", and " + clauses.last()
    }

    return listOf("system ${spec.id}: this candidate is the \"${spec.id}\" system and the answer is missing ${missing.joinToSentence()}; $list, as in the system's plan.")
}

private fun List<String>.joinToSentence(): String =
    if (size < 2) joinToString() else dropLast(1).joinToString(", ") + " and " + last()
