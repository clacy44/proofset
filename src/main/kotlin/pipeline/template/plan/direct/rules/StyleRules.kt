package io.github.clacy44.creative.pipeline.template.plan.direct.rules

import io.github.clacy44.creative.pipeline.template.plan.direct.model.AccentFace
import io.github.clacy44.creative.pipeline.template.plan.direct.model.AccentTarget
import io.github.clacy44.creative.pipeline.template.plan.direct.model.AlignWord
import io.github.clacy44.creative.pipeline.template.plan.direct.model.Arrangement
import io.github.clacy44.creative.pipeline.template.plan.direct.model.ArtDirection
import io.github.clacy44.creative.pipeline.template.plan.direct.model.Density
import io.github.clacy44.creative.pipeline.template.plan.direct.model.LEAN_CHOICES
import io.github.clacy44.creative.pipeline.template.plan.direct.model.MAX_RIDERS
import io.github.clacy44.creative.pipeline.template.plan.direct.model.Style
import io.github.clacy44.creative.pipeline.template.plan.model.LogoSize
import io.github.clacy44.creative.pipeline.template.plan.model.PictureMask
import io.github.clacy44.creative.pipeline.template.plan.model.PictureTone
import io.github.clacy44.creative.pipeline.template.plan.model.RiderKind
import io.github.clacy44.creative.pipeline.template.plan.model.RiderWeight
import io.github.clacy44.creative.pipeline.template.plan.model.Role
import io.github.clacy44.creative.pipeline.template.plan.model.SeamShape
import io.github.clacy44.creative.pipeline.template.plan.model.TypeSet

/**
 * The roles whose color in a brand kit is read as light when nothing else says so: the surface. A caller that has read
 * the brand's colors passes the roles that are light in them.
 */
val LIGHT_ROLES: Set<Role> = setOf(Role.SURFACE)

/** The masks of an inset window that are an arch, a circle or an ellipse, with or without their outline. */
private val roundMasks = setOf(
    PictureMask.ARCH,
    PictureMask.ARCH_OUTLINED,
    PictureMask.CIRCLE,
    PictureMask.CIRCLE_OUTLINED,
    PictureMask.ELLIPSE
)

/** The riders an editorial design may carry: a thin rule (a band) and a hairline frame (an outline), both drawn on a straight seam. */
private val ruleRiders = setOf(RiderKind.BAND, RiderKind.OUTLINE)

/** The riders that sit over another device or the photograph, and so are layered: all but the plain band. */
private val layeredRiders = setOf(RiderKind.GHOST, RiderKind.ECHO, RiderKind.OUTLINE, RiderKind.DOTS, RiderKind.SWATH)

/** The riders a quiet design leaves out: the ones that repeat or fill ground. */
private val loudRiders = setOf(RiderKind.GHOST, RiderKind.ECHO, RiderKind.DOTS)

/** The leans of a steep diagonal: 18 degrees and more. */
private val steepLeans = LEAN_CHOICES.filter { it >= 18 }

/**
 * One thing a style or a density asks of a direction: the [axis] it concerns, what it [asks] in words, as the model is
 * told, and whether a direction [holds] to it (given the roles that are light in the brand kit).
 */
private class Rule(
    val axis: String,
    val asks: String,
    val holds: (ArtDirection, Set<Role>) -> Boolean
)

private fun split(direction: ArtDirection, vararg shapes: SeamShape): Boolean =
    direction.arrangement == Arrangement.SPLIT && (direction.seam?.shape ?: SeamShape.STRAIGHT) in shapes

private fun inset(direction: ArtDirection, masks: Set<PictureMask>): Boolean =
    direction.arrangement == Arrangement.INSET && direction.photo.mask in masks

private fun skeletonRule(asks: String, holds: (ArtDirection) -> Boolean) = Rule("arrangement", asks) { d, _ -> holds(d) }

private fun ridersRule(kinds: Set<RiderKind>, most: Int = MAX_RIDERS): Rule {
    val count = if (most < MAX_RIDERS) "at most $most rider, and " else ""

    return Rule("riders", "${count}every rider is one of ${kinds.words()}") { d, _ ->
        d.riders.size <= most && d.riders.all { it.kind in kinds }
    }
}

/** The riders rule of [kinds] in which every band is thin: a rule on the edge, not a block. */
private fun thinRule(kinds: Set<RiderKind>) = Rule("riders", "every rider is one of ${kinds.words()}; every band is thin") { d, _ ->
    d.riders.size <= MAX_RIDERS && d.riders.all { it.kind in kinds && (it.kind != RiderKind.BAND || it.weight == RiderWeight.THIN) }
}

private fun toneRule(tones: Set<PictureTone>) = Rule("photo.tone", "one of ${tones.words()}") { d, _ -> d.photo.tone in tones }

private fun setRule(sets: Set<TypeSet>) = Rule("type.set", "one of ${sets.words()}") { d, _ -> d.type.set in sets }

private fun alignRule(aligns: Set<AlignWord>) = Rule("type.align", "one of ${aligns.words()}") { d, _ -> d.type.align in aligns }

private fun accentRule(targets: Set<AccentTarget>) = Rule("type.accent", "one of ${targets.words()}") { d, _ -> d.type.accent in targets }

/** What each style asks, axis by axis; an axis that a style does not name is free. */
private val styleRules: Map<Style, List<Rule>> = mapOf(
    Style.MINIMAL to listOf(
        skeletonRule("a split with a straight edge, or an inset in an arch, a circle or a frame") {
            split(it, SeamShape.STRAIGHT) || inset(it, roundMasks - PictureMask.ELLIPSE + PictureMask.FRAMED)
        },
        ridersRule(setOf(RiderKind.OUTLINE, RiderKind.DOTS), most = 1),
        toneRule(setOf(PictureTone.NONE, PictureTone.MONO)),
        Rule("type.accentFace", "same, no second face") { d, _ -> d.type.accentFace == AccentFace.SAME },
        accentRule(setOf(AccentTarget.NONE, AccentTarget.FIRST_LINE, AccentTarget.LAST_LINE))
    ),
    Style.EDITORIAL to listOf(
        skeletonRule("a split with a straight edge, or an inset in a frame") {
            split(it, SeamShape.STRAIGHT) || inset(it, setOf(PictureMask.FRAMED))
        },
        thinRule(ruleRiders),
        toneRule(setOf(PictureTone.NONE, PictureTone.MONO)),
        setRule(setOf(TypeSet.EDITORIAL, TypeSet.CAPS, TypeSet.KICKER)),
        alignRule(setOf(AlignWord.START, AlignWord.END))
    ),
    Style.GEOMETRIC to listOf(
        skeletonRule("a split with a diagonal edge that leans ${steepLeans.first()} to ${steepLeans.last()} degrees") {
            split(it, SeamShape.DIAGONAL) && it.seam?.lean in steepLeans
        },
        ridersRule(setOf(RiderKind.BAND, RiderKind.GHOST, RiderKind.OUTLINE, RiderKind.SWATH)),
        toneRule(setOf(PictureTone.NONE, PictureTone.MONO, PictureTone.DEEP)),
        accentRule(setOf(AccentTarget.FIRST_WORD, AccentTarget.FIRST_LINE))
    ),
    Style.ORGANIC to listOf(
        skeletonRule("a split with an arc edge, or an inset in an arch, a circle or an ellipse") {
            split(it, SeamShape.ARC) || inset(it, roundMasks)
        },
        ridersRule(setOf(RiderKind.ECHO, RiderKind.DOTS)),
        Rule("ground", "a light ground") { d, light -> d.ground in light },
        toneRule(setOf(PictureTone.NONE)),
        alignRule(setOf(AlignWord.CENTER, AlignWord.END)),
        accentRule(setOf(AccentTarget.MIDDLE_LINE, AccentTarget.LAST_LINE, AccentTarget.NONE))
    ),
    Style.BOLD to listOf(
        skeletonRule("a split with a straight or a diagonal edge, or an inset in a frame") {
            split(it, SeamShape.STRAIGHT, SeamShape.DIAGONAL) || inset(it, setOf(PictureMask.FRAMED))
        },
        ridersRule(setOf(RiderKind.SWATH, RiderKind.DOTS, RiderKind.BAND)),
        setRule(setOf(TypeSet.POSTER, TypeSet.CAPS)),
        Rule("type.accentFace", "script or text, or type.accent is lastWord") { d, _ ->
            d.type.accentFace != AccentFace.SAME || d.type.accent == AccentTarget.LAST_WORD
        }
    ),
    Style.PHOTO_LED to listOf(
        skeletonRule("a full photograph") { it.arrangement == Arrangement.FULL },
        ridersRule(setOf(RiderKind.DOTS, RiderKind.SWATH), most = 1),
        Rule("ground", "a dark ground, or photo.tone is tinted") { d, light ->
            d.photo.tone == PictureTone.TINTED || d.ground !in light
        },
        toneRule(setOf(PictureTone.TINTED, PictureTone.NONE)),
        setRule(setOf(TypeSet.KICKER, TypeSet.POSTER, TypeSet.CAPS)),
        Rule("logo.size", "large") { d, _ -> d.logo.size == LogoSize.LARGE }
    )
)

/** What each density asks. */
private val densityRules: Map<Density, List<Rule>> = mapOf(
    Density.QUIET to listOf(
        Rule("riders", "at most 1 rider, and no rider is one of ${loudRiders.words()}") { d, _ ->
            d.riders.size <= 1 && d.riders.none { it.kind in loudRiders }
        },
        Rule("type.accentFace", "same, no second face") { d, _ -> d.type.accentFace == AccentFace.SAME }
    ),
    Density.BALANCED to listOf(
        Rule("riders", "1 to 2 riders") { d, _ -> d.riders.size in 1..2 }
    ),
    Density.RICH to listOf(
        Rule("riders", "2 to $MAX_RIDERS riders, and at least one rider is layered, meaning one of ${layeredRiders.words()}") { d, _ ->
            d.riders.size in 2..MAX_RIDERS && d.riders.any { it.kind in layeredRiders }
        },
        Rule("type contrast", "type.accent is other than none, or type.accentFace is other than same") { d, _ ->
            d.type.accent != AccentTarget.NONE || d.type.accentFace != AccentFace.SAME
        }
    )
)

/** The most riders a design of [style] may have: the style's own cap, else [MAX_RIDERS]. */
fun ridersMost(style: Style): Int = when (style) {
    Style.MINIMAL, Style.PHOTO_LED -> 1
    else -> MAX_RIDERS
}

/** The fewest riders each density asks. */
private fun ridersLeast(density: Density): Int = when (density) {
    Density.QUIET -> 0
    Density.BALANCED -> 1
    Density.RICH -> 2
}

/**
 * What [style] asks of a direction, one sentence for each axis it constrains, as the model is told: the axis, a colon and
 * what it asks. It is written from the same rules as [styleProblems], so what the model is told is what is checked.
 */
fun styleSentences(style: Style): List<String> = styleRules.getValue(style).map { "${it.axis}: ${it.asks}" }

/**
 * Why [direction] is not of [style]: one sentence for each axis it misses, naming the axis and what the style asks;
 * empty when it is. [lightRoles] are the roles whose color in the brand kit is light, for the styles that ask for a
 * light or a dark ground.
 */
fun styleProblems(direction: ArtDirection, style: Style, lightRoles: Set<Role> = LIGHT_ROLES): List<String> =
    styleRules.getValue(style).filter { !it.holds(direction, lightRoles) }
        .map { "${it.axis}: this design's style is ${style.directionWord()}, which asks for ${it.asks}" }

/** What [density] asks of a direction, one sentence for each axis it constrains, as the model is told. */
fun densitySentences(density: Density): List<String> = densityRules.getValue(density).map { "${it.axis}: ${it.asks}" }

/** Why [direction] is not of [density]: one sentence for each axis it misses, naming the axis and what the density asks. */
fun densityProblems(direction: ArtDirection, density: Density): List<String> =
    densityRules.getValue(density).filter { !it.holds(direction, LIGHT_ROLES) }
        .map { "${it.axis}: this design's density is ${density.directionWord()}, which asks for ${it.asks}" }

/**
 * The densities a design of [style] can have at all: minimal and photoLed allow one rider, so a density that asks for
 * two or more is left out for them.
 */
fun densitiesOf(style: Style): List<Density> = Density.entries.filter { ridersLeast(it) <= ridersMost(style) }

/**
 * The density a design of [style] is asked in when the request names none: the richest the style allows, rich for editorial,
 * geometric, organic and bold, balanced for minimal and photoLed. A request that names a density keeps it for every style.
 */
fun defaultDensityOf(style: Style): Density = densitiesOf(style).last()
