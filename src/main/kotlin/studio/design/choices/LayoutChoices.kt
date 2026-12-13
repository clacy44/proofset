package io.github.clacy44.creative.studio.design.choices

import io.github.clacy44.creative.pipeline.template.plan.direct.model.Density
import io.github.clacy44.creative.pipeline.template.plan.direct.model.Style
import io.github.clacy44.creative.pipeline.template.plan.direct.rules.densitiesOf
import io.github.clacy44.creative.pipeline.template.plan.direct.rules.directionWord
import io.github.clacy44.creative.studio.design.model.DesignStyleEntry
import io.github.clacy44.creative.studio.design.model.DesignUnavailable
import io.github.clacy44.creative.studio.design.model.LayoutChoicesAnswer

/**
 * What GET /api/layouts/choices answers: each style, in the order the dialog lists them, with the densities it allows
 * and the sentence for each it does not. It is built from the rule that answers the 400 for such a pair ([whyNot]).
 */
internal fun layoutChoices(): LayoutChoicesAnswer = LayoutChoicesAnswer(
    styles = Style.entries.map { style ->
        DesignStyleEntry(
            word = style.directionWord(),
            densities = densitiesOf(style).map { it.directionWord() },
            unavailable = Density.entries.mapNotNull { density ->
                whyNot(style, density)?.let { DesignUnavailable(density.directionWord(), it) }
            }
        )
    },
    densities = Density.entries.map { it.directionWord() }
)
