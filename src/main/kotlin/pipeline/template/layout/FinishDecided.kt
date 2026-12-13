package io.github.clacy44.creative.pipeline.template.layout

import io.github.clacy44.creative.pipeline.document.CreativeDocument
import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.format.Format
import io.github.clacy44.creative.pipeline.render.Box
import io.github.clacy44.creative.pipeline.render.RenderContext
import io.github.clacy44.creative.pipeline.render.measureLayer
import io.github.clacy44.creative.pipeline.render.turnedAbout
import io.github.clacy44.creative.pipeline.template.CreativeContent
import io.github.clacy44.creative.pipeline.template.Template
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.heroWindowOf
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.judgedFaults
import kotlin.math.abs
import kotlin.math.min

/** px: how far a layer may stand outside the safe area and still be inside it: the rounding of a placed layer. */
private const val SAFE_TOLERANCE = 1.0

/**
 * [first], the build of a directed [template] with the finish the studio draws: its plate as drawn ([plateAsDrawn], the document the
 * judges read) and, in this order, each of the trials below that the judges admit. The words are polished ([BuildOptions.polishWords]:
 * the legal line [FOLLOW_GAP_FLOOR_PX] under the button, a subheadline not ending on one word) where [needsPolish] says so; where the
 * plate is lopsided ([isLopsided]) the logo is seated inward by what its plate lacks ([BuildOptions.plateRoom]); where words stand
 * nearer the plate than their gap ([isNearWords]) the words keep that gap ([BuildOptions.plateGap]), and where the plate's padding next to words is under its least ([lacksLeastAtWords]) they keep off it by that least padding
 * ([BuildOptions.leastGap]). A trial replaces the document it
 * stands for only when it moved what its sentence names and [finishRefusal] finds nothing in it that the judged document does not have;
 * else the document before it stands, so no size pays for a finish. [build] makes a whole build of the size with the [BuildOptions] it
 * is given. What was kept is told in the origin of the result: the plate's sentences in the origin's plateNote and the polish's in its
 * polishNote, each written only where its fact holds against the judged document. [refused] hears the kind of each trial that was not
 * admitted ("polish", "room", "gap") and the word that refused it. A size that is not built, or a template that is not directed, is
 * returned as it is.
 */
internal fun finishDecided(
    template: Template,
    first: BuildResult,
    options: BuildOptions,
    content: CreativeContent,
    format: Format,
    context: RenderContext,
    build: (BuildOptions) -> BuildResult,
    refused: (String, String) -> Unit = { _, _ -> }
): BuildResult {
    val unfinished = (first as? BuildResult.Built)?.document ?: return first

    if (!template.directed)
        return first

    val judged = plateAsDrawn(template, unfinished, content)
    val reference by lazy { judgedFaults(template, format, content, judged, context) }
    val drawn = { asked: BuildOptions -> (build(asked) as? BuildResult.Built)?.document?.let { plateAsDrawn(template, it, content) } }
    val admits = { kind: String, replaced: CreativeDocument, trial: CreativeDocument?, moved: Boolean ->
        val word =
            if (trial == null || !moved) "moved nothing"
            else finishRefusal(template, judged, reference, replaced, trial, content, format, context)

        if (word != null && trial != null)
            refused(kind, word)

        word == null
    }
    var kept = judged
    var asked = options
    val plateNotes = mutableListOf<String>()
    var polishKept = false

    if (!options.polishWords && needsPolish(kept, context)) {
        val polished = options.polished()
        val trial = drawn(polished)

        if (admits("polish", kept, trial, trial != null && polishMoved(kept, trial, context))) {
            kept = checkNotNull(trial)
            asked = polished
            polishKept = true
        }
    }

    if (isLopsided(kept) || lacksLeastAtEdge(kept)) {
        val seat = asked.withPlate(room = true, gap = false)
        val room = if (sharesEdgeWithWords(kept)) seat.keepingAcross() else seat
        val trial = drawn(room)

        if (admits("room", kept, trial, trial != null && logoBoxOf(trial).differsFrom(logoBoxOf(kept)))) {
            kept = checkNotNull(trial)
            asked = room
            plateNotes += PLATE_ROOM_NOTE
        }
    }

    val near = isNearWords(kept)

    if (near || lacksLeastAtWords(kept)) {
        val gapAsked = asked.withPlate(room = asked.plateRoom, gap = true)
        val trial = drawn(if (near) gapAsked else gapAsked.withLeastGap())

        if (admits("gap", kept, trial, trial != null && wordsMoved(kept, trial) && !logoBoxOf(trial).differsFrom(logoBoxOf(kept)))) {
            kept = checkNotNull(trial)
            plateNotes += PLATE_GAP_NOTE
        }
    }

    val polishNotes = if (!polishKept) {
        emptyList()
    } else {
        listOfNotNull(
            POLISH_LEGAL_NOTE.takeIf { legalLower(judged, kept) },
            POLISH_BUTTON_NOTE.takeIf { buttonHigher(judged, kept) },
            POLISH_SUB_NOTE.takeIf { subEndsOnOneWord(judged, context) && !subEndsOnOneWord(kept, context) }
        )
    }

    val toldPlate = plateNotes.filter { note ->
        when (note) {
            PLATE_ROOM_NOTE -> logoBoxOf(kept).differsFrom(logoBoxOf(judged))
            else -> wordsMoved(judged, kept)
        }
    }
    val origin = kept.origin

    val noted = if (origin == null || (toldPlate.isEmpty() && polishNotes.isEmpty())) {
        kept
    } else {
        kept.copy(
            origin = origin.copy(
                plateNote = (listOfNotNull(origin.plateNote) + toldPlate).joinToString(" ").takeIf { it.isNotEmpty() },
                polishNote = polishNotes.joinToString(" ").takeIf { it.isNotEmpty() }
            )
        )
    }

    return if (noted == unfinished) first else BuildResult.Built(noted)
}

/**
 * The first way [trial] may not replace [replaced], the document it was made to improve, as a word; null where it may. [judged] is the document the judges read ([plateAsDrawn] of the
 * first build) and [reference] its findings ([judgedFaults]). The words, in order: "no origin"; "words, legal gap, left out, squeezed, pictures or layers" (a line smaller or taller,
 * the legal line nearer the button than [FOLLOW_GAP_FLOOR_PX] or, where it already stood nearer, than it stood, a slot newly left out or squeezed, a picture that changed, the layers not the same); "a turned line"; "a subheadline that ends on one word";
 * "the plate nearer the button" (the plate stands nearer the button than the words' gap from a plate and nearer than it did in [replaced]); "product cover" (a layer over the picture covers more of a product than it does in [judged], [coverGrew]); "outside the safe area"; and "a finding the judged build does not have: "
 * with the first finding of [trial] that [judged] lacks.
 */
internal fun finishRefusal(
    template: Template,
    judged: CreativeDocument,
    reference: Set<String>,
    replaced: CreativeDocument,
    trial: CreativeDocument,
    content: CreativeContent,
    format: Format,
    context: RenderContext
): String? {
    val before = replaced.origin ?: return "no origin"
    val after = trial.origin ?: return "no origin"
    val sizes = trial.sizes()
    val words = replaced.sizes().all { (slot, was) ->
        sizes[slot]?.let { it.first >= was.first - SAME && it.second <= was.second + PLATE_TOLERANCE } == true
    }
    val legal = trial.legalGap()?.let { it >= min(replaced.legalGap() ?: it, FOLLOW_GAP_FLOOR_PX) - SAME } ?: true
    val sound = words &&
        legal &&
        before.dropped.map { it.slot }.containsAll(after.dropped.map { it.slot }) &&
        before.squeezed.map { it.slot }.containsAll(after.squeezed.map { it.slot }) &&
        replaced.layers.filterIsInstance<Layer.Image>() == trial.layers.filterIsInstance<Layer.Image>() &&
        replaced.layers.map { it.id } == trial.layers.map { it.id }

    if (!sound)
        return "words, legal gap, left out, squeezed, pictures or layers"

    val turned = trial.layers.filter { it is Layer.Text || it is Layer.Cta }.any { layer ->
        replaced.layers.firstOrNull { it.id == layer.id }?.let { abs(it.rotation - layer.rotation) > SAME } == true
    }

    if (turned)
        return "a turned line"

    if (!subEndsOnOneWord(replaced, context) && subEndsOnOneWord(trial, context))
        return "a subheadline that ends on one word"

    if (plateBroughtToButton(replaced, trial))
        return "the plate nearer the button"

    if (coverGrew(judged, trial, content, format, template))
        return "product cover"

    if (!trial.outsideSafe(context).all { it in replaced.outsideSafe(context) })
        return "outside the safe area"

    val found = judgedFaults(template, format, content, trial, context) - reference

    return found.firstOrNull()?.let { "a finding the judged build does not have: $it" }
}

/**
 * Whether [trial] has a layer over the picture's window that covers more of a product than the same layer does in [judged]: the layers
 * the picture rules read as lying over the picture ([heroWindowOf]), by their ids, against the products of [judged] ([productBoxes]),
 * by more than [PLATE_TOLERANCE]. A layer that [judged] does not have over the picture covers 0 there.
 */
internal fun coverGrew(
    judged: CreativeDocument,
    trial: CreativeDocument,
    content: CreativeContent,
    format: Format,
    template: Template
): Boolean {
    val products = productBoxes(judged, content)

    if (products.isEmpty())
        return false

    val was = coverOf(template, format, judged, products)

    return coverOf(template, format, trial, products).any { (key, area) -> area > (was[key] ?: 0.0) + PLATE_TOLERANCE }
}

/**
 * How much of each product of [products] each layer over the picture of [document] covers, in px squared, by the layer's id and the product's
 * place in the list.
 */
private fun coverOf(template: Template, format: Format, document: CreativeDocument, products: List<Box>): Map<Pair<String, Int>, Double> {
    val window = heroWindowOf(document, layoutClassOf(template, format), "", layoutArtboardOf(template, format)) ?: return emptyMap()

    return buildMap {
        for (layer in window.over)
            products.forEachIndexed { at, product -> put(layer.id to at, overlapArea(layer.boxed(), product)) }
    }
}

/** Whether [this] box stands anywhere but where [other] does, by more than [SAME] in x or y; a missing box differs from a box. */
private fun Box?.differsFrom(other: Box?): Boolean =
    if (this == null || other == null) this != other else abs(x - other.x) > SAME || abs(y - other.y) > SAME

/** Whether some line of words or the button of [now] has a box that differs from that of the same layer of [was] by more than [SAME]. */
private fun wordsMoved(was: CreativeDocument, now: CreativeDocument): Boolean = now.layers.filter { it.slot in wordSlots }.any { layer ->
    val before = was.layers.firstOrNull { it.id == layer.id }?.boxed() ?: return@any true
    val box = layer.boxed()

    abs(box.x - before.x) > SAME || abs(box.y - before.y) > SAME ||
        abs(box.width - before.width) > SAME || abs(box.height - before.height) > SAME
}

private fun CreativeDocument.legalY(): Double? = layers.firstOrNull { it.slot == "legal" }?.y

private fun CreativeDocument.buttonY(): Double? = layers.firstOrNull { it is Layer.Cta }?.y

/**
 * Whether the legal line of [now] stands lower than that of [was] by more than [PLATE_TOLERANCE] and stands further under the button: a column of words that moved as
 * one leaves the gap as it was.
 */
private fun legalLower(was: CreativeDocument, now: CreativeDocument): Boolean =
    (now.legalY() ?: 0.0) - (was.legalY() ?: 0.0) > PLATE_TOLERANCE && now.legalGrewFrom(was)

/** Whether the button of [now] stands higher than that of [was] by more than [PLATE_TOLERANCE] and the legal line stands further under it. */
private fun buttonHigher(was: CreativeDocument, now: CreativeDocument): Boolean =
    (was.buttonY() ?: 0.0) - (now.buttonY() ?: 0.0) > PLATE_TOLERANCE && now.legalGrewFrom(was)

/** Whether the legal line of [this] stands further under the button than that of [was] by more than [PLATE_TOLERANCE]. */
private fun CreativeDocument.legalGrewFrom(was: CreativeDocument): Boolean =
    (legalOffset() ?: 0.0) - (was.legalOffset() ?: 0.0) > PLATE_TOLERANCE

/** Whether the subheadline of [document] ends on a single word. */
private fun subEndsOnOneWord(document: CreativeDocument, context: RenderContext): Boolean {
    val sub = document.layers.filterIsInstance<Layer.Text>().firstOrNull { it.slot == "subheadline" } ?: return false

    return endsOnOneWord(sub, measureLayer(sub, context).text?.lineWidths.orEmpty(), context)
}

/**
 * Whether the polish moved what its sentences name: the legal line lower, the button higher, or a subheadline that ended on one
 * word before the polish and does not after it.
 */
private fun polishMoved(was: CreativeDocument, now: CreativeDocument, context: RenderContext): Boolean =
    legalLower(was, now) || buttonHigher(was, now) || (subEndsOnOneWord(was, context) && !subEndsOnOneWord(now, context))

/** The size and the height of each text and button of [this], by slot. */
private fun CreativeDocument.sizes(): Map<String, Pair<Double, Double>> = layers.mapNotNull { layer ->
    when (layer) {
        is Layer.Text -> layer.slot?.let { it to (layer.fontSize to layer.height) }
        is Layer.Cta -> layer.slot?.let { it to (layer.fontSize to layer.height) }
        else -> null
    }
}.toMap()

/** How far the legal line's top stands below the button's foot (negative where it stands over it), or null where there is no such pair. */
private fun CreativeDocument.legalOffset(): Double? {
    val button = layers.firstOrNull { it is Layer.Cta } ?: return null
    val legal = layers.firstOrNull { it.slot == "legal" } ?: return null

    return legal.y - (button.y + button.height)
}

/** How far the legal line stands under the button, or null where there is no such pair or the legal line stands over the button. */
private fun CreativeDocument.legalGap(): Double? = legalOffset()?.takeIf { it >= -PLATE_TOLERANCE }

/** The ids of the text, button, logo and badge of [this] whose drawn extent lies outside the safe area. */
private fun CreativeDocument.outsideSafe(context: RenderContext): Set<String> {
    val safe = artboard.safeArea

    return layers.filter { it.visible && (it is Layer.Text || it is Layer.Cta || it is Layer.Logo || it is Layer.Badge) }.filter { layer ->
        val ink = when (layer) {
            is Layer.Text -> turnedAbout(measureLayer(layer, context).bounds, layer)
            is Layer.Cta -> measureLayer(layer, context).bounds
            else -> layer.boxed()
        }

        ink.x < safe.left - SAFE_TOLERANCE || ink.y < safe.top - SAFE_TOLERANCE ||
            ink.x + ink.width > artboard.width - safe.right + SAFE_TOLERANCE ||
                ink.y + ink.height > artboard.height - safe.bottom + SAFE_TOLERANCE
    }.map { it.id }.toSet()
}
