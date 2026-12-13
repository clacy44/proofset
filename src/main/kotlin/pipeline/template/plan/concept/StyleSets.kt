package io.github.clacy44.creative.pipeline.template.plan.concept

import io.github.clacy44.creative.pipeline.template.plan.direct.model.Style
import io.github.clacy44.creative.pipeline.template.plan.model.PlanType
import io.github.clacy44.creative.pipeline.template.plan.model.TypeSet

/**
 * The constraint of each style over the axes of a concept: the families, motifs,
 * grounds and type sets a candidate asked for in that style may have. Each preference list of a request in a style is
 * kept to its set before the choice is made ([within]).
 */
internal val styleSets: Map<Style, StyleSet> = mapOf(
    Style.MINIMAL to StyleSet(
        families = PlanType.entries.toSet(),
        motifs = setOf(PlanMotif.QUIET, PlanMotif.FRAMES, PlanMotif.PRINT),
        grounds = setOf(PlanGround.FLAT, PlanGround.WINDOWED, PlanGround.SPLIT),
        typeSets = setOf(TypeSet.EDITORIAL, TypeSet.KICKER, TypeSet.CLASSIC)
    ),
    Style.EDITORIAL to StyleSet(
        families = setOf(PlanType.ARCH, PlanType.ORBIT, PlanType.FULLBLEED),
        motifs = setOf(PlanMotif.PRINT, PlanMotif.FRAMES, PlanMotif.RAYS),
        grounds = setOf(PlanGround.WINDOWED, PlanGround.FLAT, PlanGround.FADED),
        typeSets = setOf(TypeSet.EDITORIAL, TypeSet.KICKER)
    ),
    Style.GEOMETRIC to StyleSet(
        families = setOf(PlanType.DIAGONAL, PlanType.FULLBLEED, PlanType.ARCH),
        motifs = setOf(PlanMotif.BANDS, PlanMotif.TRIANGLES, PlanMotif.SCREEN),
        grounds = setOf(PlanGround.SPLIT, PlanGround.FLAT, PlanGround.FADED),
        typeSets = setOf(TypeSet.CAPS, TypeSet.POSTER)
    ),
    Style.ORGANIC to StyleSet(
        families = setOf(PlanType.ORBIT, PlanType.ARCH),
        motifs = setOf(PlanMotif.ROUNDS, PlanMotif.QUIET, PlanMotif.RAYS),
        grounds = setOf(PlanGround.WINDOWED, PlanGround.FLAT),
        typeSets = setOf(TypeSet.CAPS, TypeSet.EDITORIAL)
    ),
    Style.BOLD to StyleSet(
        families = setOf(PlanType.DIAGONAL, PlanType.FULLBLEED),
        motifs = setOf(PlanMotif.SCREEN, PlanMotif.BANDS, PlanMotif.TICKET),
        grounds = setOf(PlanGround.SPLIT, PlanGround.FADED, PlanGround.TINTED),
        typeSets = setOf(TypeSet.POSTER, TypeSet.CAPS)
    ),
    Style.PHOTO_LED to StyleSet(
        families = setOf(PlanType.FULLBLEED, PlanType.ARCH),
        motifs = setOf(PlanMotif.QUIET, PlanMotif.RAYS, PlanMotif.TICKET),
        grounds = setOf(PlanGround.TINTED, PlanGround.FADED, PlanGround.WINDOWED),
        typeSets = setOf(TypeSet.KICKER, TypeSet.EDITORIAL)
    )
)

/** The styles in the order that [styleOfMotif] reads them: the first whose motifs hold a motif is that motif's style. */
private val motifStyleOrder = listOf(
    Style.GEOMETRIC,
    Style.ORGANIC,
    Style.BOLD,
    Style.PHOTO_LED,
    Style.EDITORIAL,
    Style.MINIMAL
)

/**
 * The style [motif] belongs to, for a request that asks for no style: the first of geometric, organic, bold, photoLed,
 * editorial and minimal whose motifs hold it. The three candidates of such a request take motifs of three different
 * styles ([motifsOfRound]).
 */
internal fun styleOfMotif(motif: PlanMotif): Style = motifStyleOrder.first { motif in styleSets.getValue(it).motifs }

/** [this] kept to the items of [allowed]; the whole list where [allowed] is null or the filter would leave nothing. */
internal fun <T> List<T>.within(allowed: Set<T>?): List<T> =
    if (allowed == null) this else filter { it in allowed }.ifEmpty { this }

/** Whether the system [spec] lies inside the sets of [style]: its family, motif, ground (when it has one) and type set. */
internal fun SystemSpec.fitsStyle(style: Style): Boolean {
    val set = styleSets.getValue(style)

    return family in set.families && motif in set.motifs && (ground == null || ground in set.grounds) && typeSet in set.typeSets
}
