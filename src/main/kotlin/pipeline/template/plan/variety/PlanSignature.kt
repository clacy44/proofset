package io.github.clacy44.creative.pipeline.template.plan.variety

import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.format.Format
import io.github.clacy44.creative.pipeline.render.color.BrandTokens
import io.github.clacy44.creative.pipeline.render.text.FontRegistry
import io.github.clacy44.creative.pipeline.template.CreativeContent
import io.github.clacy44.creative.pipeline.template.layout.layoutClassOf
import io.github.clacy44.creative.pipeline.template.plan.AcceptedPlan
import io.github.clacy44.creative.pipeline.template.plan.model.HeadlineAccent
import io.github.clacy44.creative.pipeline.template.plan.model.LayoutPlan
import io.github.clacy44.creative.pipeline.template.plan.model.TypeSet
import io.github.clacy44.creative.pipeline.template.plan.model.planShapes
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.builtFor
import io.github.clacy44.creative.pipeline.template.plan.richness.devicesOf
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/**
 * What a design looks like: the [classes] it writes, one [ClassSignature] each, the
 * [typeSet] of its type and its [headlineAccent]. Two designs are told apart by [distanceOf].
 */
data class PlanSignature(
    val classes: Map<AspectClass, ClassSignature>,
    val typeSet: TypeSet,
    val headlineAccent: HeadlineAccent
)

/**
 * The signature of [plan], with [devices] as the families of the devices seen in each class; a class that is not in
 * [devices] has none. The plan alone says everything but the devices, because a panel may be hidden or kept off the
 * words by the studio, and only the built size shows which are seen.
 */
fun signatureOf(plan: LayoutPlan, devices: Map<AspectClass, Set<DeviceFamily>>): PlanSignature = PlanSignature(
    classes = planShapes.associateWith { classSignatureOf(checkNotNull(plan.layouts[it]), devices[it].orEmpty()) },
    typeSet = plan.typeSet,
    headlineAccent = plan.headlineAccent
)

/**
 * The signature of [accepted] as the studio would show it: the plan's own words, and for the devices the families of
 * those that are seen in the built documents of the sizes of [formats] (the reading the richness measure uses, so that
 * a device nobody sees does not make two designs differ), built with [content], [tokens] and [fonts]. A class has the
 * devices seen in any of its sizes; a class none of [formats] belongs to has none, and so does a size that does not
 * build. Builds on the default dispatcher, one size at a time, and stops between two builds when the caller is
 * cancelled.
 */
suspend fun signatureOf(
    accepted: AcceptedPlan,
    formats: List<Format>,
    content: CreativeContent,
    tokens: BrandTokens,
    fonts: FontRegistry
): PlanSignature = withContext(Dispatchers.Default) {
    signatureOf(accepted.plan, seenFamiliesOf(accepted, formats, content, tokens, fonts))
}

/** The families of the devices seen in the built documents of [formats], by class. */
private fun CoroutineScope.seenFamiliesOf(
    accepted: AcceptedPlan,
    formats: List<Format>,
    content: CreativeContent,
    tokens: BrandTokens,
    fonts: FontRegistry
): Map<AspectClass, Set<DeviceFamily>> = formats
    .mapNotNull { format ->
        ensureActive()

        val shape = layoutClassOf(accepted.template, format).takeIf { it in planShapes } ?: return@mapNotNull null
        val document = builtFor(accepted.template, format, content, tokens, fonts) ?: return@mapNotNull null

        shape to devicesOf(document, accepted.plan, shape).mapNotNull { device -> device.shape?.let(::familyOf) }
    }
    .groupBy({ it.first }, { it.second })
    .mapValues { (_, families) -> families.flatten().toSet() }
