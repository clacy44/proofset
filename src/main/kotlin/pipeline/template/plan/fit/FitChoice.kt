package io.github.clacy44.creative.pipeline.template.plan.fit

import io.github.clacy44.creative.pipeline.template.plan.model.PictureFocus

/**
 * The pair `fit` chose: [size] is the least, over the windows and pictures it was asked about, of the share of the
 * artboard the product is drawn at.
 */
internal class FitChoice(
    val focus: PictureFocus,
    val zoom: Int,
    val size: Double
)
