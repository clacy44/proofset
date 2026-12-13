package io.github.clacy44.creative.pipeline.check

import io.github.clacy44.creative.pipeline.check.document.CheckInput
import io.github.clacy44.creative.pipeline.check.document.documentChecks
import io.github.clacy44.creative.pipeline.check.document.label
import io.github.clacy44.creative.pipeline.check.document.strokeMovedSentences
import io.github.clacy44.creative.pipeline.document.CreativeDocument
import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.model.BrandKit
import io.github.clacy44.creative.pipeline.render.RenderContext
import io.github.clacy44.creative.pipeline.render.RenderedDocument
import io.github.clacy44.creative.pipeline.render.renderDocument
import java.awt.geom.Rectangle2D
import java.awt.image.BufferedImage

/**
 * What the run knows about a creative's pictures and words that the document alone does not say. Image references are
 * the strings in image layers' [Layer.Image.asset]; layer ids are the document's.
 */
data class CreativeFacts(
    val placeholderAssets: Set<String> = emptySet(), // image refs that are placeholder output
    val generatedAssets: Set<String> = emptySet(),
    val generatedFromReference: Set<String> = emptySet(),
    // layer ids whose text a model wrote and no person has confirmed; the studio sets it from the campaign
    // (studio/review/MachineWords.kt)
    val machineTranslated: Set<String> = emptySet()
)

/**
 * Every check on one creative, in a fixed order. [rendered] is the document drawn as it will ship and
 * [background] the same document with every text, call-to-action and badge layer hidden, which is what the copy sits
 * on. A check that passes reports PASS, once for the whole creative, so a reviewer can see why it passed; a check that
 * finds problems reports each. The checks that only apply to some creatives (machine translation, a generated picture)
 * report nothing when they do not apply.
 */
fun reviewCreative(
    document: CreativeDocument,
    rendered: RenderedDocument,
    background: RenderedDocument,
    renderContext: RenderContext,
    brand: BrandKit,
    facts: CreativeFacts
): List<CheckOutcome> {
    val input = CheckInput(document, rendered, background, renderContext)
    val checks = documentChecks(input).groupBy { it.check }
    fun of(check: String) = checks[check].orEmpty()

    return buildList {
        addAll(legalOutcomes(input, brand))
        addAll(of("required_content"))
        addAll(of("missing_image"))
        addAll(placeholderOutcomes(input, facts))
        addAll(of("missing_glyphs"))
        addAll(of("text_overflow"))
        addAll(of("copy_spacing"))
        addAll(of("safe_area"))
        addAll(of("product_safe_area"))

        val pixels = brandChecks(
            image = rendered.image,
            logoBox = logoBox(input),
            brand = brand,
            logo = logoImage(input, brand),
            ground = groundUnderLogo(input, rendered, renderContext)
        )
        addAll(logoPresent(input, pixels))
        addAll(of("text_contrast"))
        addAll(of("logo_min_size"))
        addAll(of("logo_readable"))

        val accentAdvice = "Add the brand's accent color to the design, for example on the button."
        addAll(pixels.filter { it.name == "brand_color_used" }.map { it.toOutcome(Status.WARNING, accentAdvice) })
        addAll(of("font_fallback"))
        addAll(of("image_resolution"))
        addAll(of("layout_dropped"))
        addAll(of("text_squeezed"))
        addAll(finishedLayout(input))
        withholdUntrueFinish(input)
        addAll(machineTranslation(input, facts))
        addAll(generatedPicture(input, facts))
    }
}

private fun CheckResult.toOutcome(failure: Status, advice: String, layerId: String? = null): CheckOutcome {
    val sentence = detail.replaceFirstChar { it.uppercase() }

    return CheckOutcome(
        check = name,
        status = if (passed) Status.PASS else failure,
        message = if (passed) "$sentence." else "$sentence: $advice",
        layerId = layerId,
        measured = measured,
        limit = limit
    )
}

private fun layerText(layer: Layer): String? = when (layer) {
    is Layer.Text -> layer.text
    is Layer.Cta -> layer.text
    is Layer.Badge -> layer.lines.joinToString(" ")
    else -> null
}

private fun legalOutcomes(input: CheckInput, brand: BrandKit): List<CheckOutcome> {
    val locale = input.document.origin?.locale ?: input.renderContext.locale.toLanguageTag()

    return input.copyLayers.flatMap { layer ->
        val text = layerText(layer) ?: return@flatMap emptyList()

        legalCheck(mapOf(locale to text), brand.brand).map { flag ->
            CheckOutcome(
                check = "legal_prohibited_word",
                status = Status.BLOCKING,
                message = "${label(layer)} contains the prohibited word \"${flag.word}\": reword it.",
                layerId = layer.id,
                measured = flag.word
            )
        }
    }.ifEmpty { listOf(CheckOutcome("legal_prohibited_word", Status.PASS, "No prohibited word appears in the copy.")) }
}

private fun placeholderOutcomes(input: CheckInput, facts: CreativeFacts): List<CheckOutcome> =
    input.shown
        .filterIsInstance<Layer.Image>()
        .filter { it.asset in facts.placeholderAssets }
        .map { layer ->
            val name = if (layer.slot == "hero") "The hero" else label(layer)
            CheckOutcome(
                check = "placeholder_image",
                status = Status.BLOCKING,
                message = "$name is a stand-in: replace it before approving.",
                layerId = layer.id
            )
        }
        .ifEmpty { listOf(CheckOutcome("placeholder_image", Status.PASS, "No stand-in pictures.")) }

private fun logoBox(input: CheckInput): Rectangle2D? {
    val logo = input.shown.filterIsInstance<Layer.Logo>().firstOrNull() ?: return null
    val drawn = input.metrics(logo)?.bounds ?: return null

    return Rectangle2D.Double(drawn.x, drawn.y, drawn.width, drawn.height)
}

/**
 * The document drawn at the scale of [rendered] without its first visible logo layer: what the logo is really drawn on
 * (the page, a panel or its plate), which logo_present expects its edges to blend with. Null when the document shows no
 * logo.
 */
private fun groundUnderLogo(
    input: CheckInput,
    rendered: RenderedDocument,
    renderContext: RenderContext
): BufferedImage? {
    val logo = input.shown.filterIsInstance<Layer.Logo>().firstOrNull() ?: return null
    val scale = rendered.image.width.toDouble() / input.document.artboard.width
    val withoutLogo = renderDocument(
        document = input.document,
        renderContext = renderContext,
        scale = scale,
        hide = setOf(logo.id)
    )

    return withoutLogo.image
}

/**
 * The kit's picture of the logo variant the first visible logo layer shows, which is what the pixel comparison expects
 * to find; the primary logo for a layer with a file of its own.
 */
private fun logoImage(input: CheckInput, brand: BrandKit): BufferedImage {
    val logo = input.shown.filterIsInstance<Layer.Logo>().firstOrNull() ?: return brand.logo

    return if (logo.asset == null) brand.logos[logo.variant] ?: brand.logo else brand.logo
}

/**
 * logo_present from the pixel comparison; not checked when the logo is turned or see-through, because the comparison
 * would be wrong.
 */
private fun logoPresent(input: CheckInput, pixels: List<CheckResult>): List<CheckOutcome> {
    val firstLogo = input.shown.filterIsInstance<Layer.Logo>().firstOrNull()
    val logo = firstLogo ?: return listOf(
        CheckOutcome(
            "logo_present",
            Status.NOT_CHECKED,
            "There is no visible logo to compare; see required_content."
        )
    )

    if (logo.rotation != 0.0 || input.effectiveOpacity(logo) < 1.0)
        return listOf(
            CheckOutcome(
                check = "logo_present",
                status = Status.NOT_CHECKED,
                message = "The logo is turned or see-through, so its pixels are not compared with the brand's logo: a person should look.",
                layerId = logo.id
            )
        )

    val result = pixels.single { it.name == "logo_present" }

    return listOf(
        result.toOutcome(
            Status.BLOCKING,
            "something covers or alters the logo: move the copy away from it or restore it.",
            logo.id
        )
    )
}

private fun machineTranslation(input: CheckInput, facts: CreativeFacts): List<CheckOutcome> {
    // The studio marks the words a model wrote until a person confirms or edits them, and names those layers in
    // [CreativeFacts.machineTranslated]. Without one this reports nothing: a PASS here would claim a check that cannot
    // fail.
    return input.shown.filter { it.id in facts.machineTranslated }.map {
        CheckOutcome(
            check = "machine_translated",
            status = Status.INFO,
            message = "${label(it)} was machine-translated: have someone who reads the language check it.",
            layerId = it.id
        )
    }
}

private fun generatedPicture(input: CheckInput, facts: CreativeFacts): List<CheckOutcome> {
    val generated = input.shown.filterIsInstance<Layer.Image>().filter { it.asset in facts.generatedAssets }

    return generated.flatMap { layer ->
        buildList {
            if (layer.asset in facts.generatedFromReference) {
                add(
                    CheckOutcome(
                        check = "product_fidelity",
                        status = Status.NOT_CHECKED,
                        message = "${label(layer)} was generated from a reference photo, and nothing compares the pack with the photo: a person must look.",
                        layerId = layer.id
                    )
                )
            }

            add(
                CheckOutcome(
                    check = "generated_lettering",
                    status = Status.NOT_CHECKED,
                    message = "${label(layer)} is a generated picture: lettering inside it is not checked, so look for stray or misspelled words.",
                    layerId = layer.id
                )
            )
        }
    }
}

/**
 * What the finishing build changed in the layout, in one sentence a person reads: the plate's and the polish's sentences that the document's origin carries. It reports nothing when the
 * origin carries neither, and never a pass, as no check stands behind it.
 */
private fun finishedLayout(input: CheckInput): List<CheckOutcome> {
    val origin = input.document.origin ?: return emptyList()
    val sentences = listOfNotNull(origin.plateNote, origin.polishNote) + strokeMovedSentences(input.document)

    if (sentences.isEmpty())
        return emptyList()

    return listOf(
        CheckOutcome(
            check = "layout_finished",
            status = Status.INFO,
            message = sentences.joinToString(" "),
            layerId = null
        )
    )
}

/** The slots the finishing build's plate sentences speak of: the logo and the plate under it. */
internal val plateSlots = setOf("logo", "logo-plate")

/** The slots the finishing build's polish sentences speak of: the legal line, the button and the subheadline. */
private val polishSlots = setOf("legal", "cta", "subheadline")

/** The properties of a layer that say where it stands and how large it is. */
internal val placement = setOf("x", "y", "width", "height")

/** Whether a person moved or resized a layer of [slots] by hand, or deleted one: what the finishing build placed there differs from what the document holds. */
internal fun CreativeDocument.placedByHand(slots: Set<String>): Boolean =
    slots.any { it in removedSlots } || layers.any { it.slot in slots && it.overrides.any { name -> name in placement } }

/**
 * Keeps the "layout_finished" outcome true of the document: the origin tells what the finishing build did, and a person's own edit or a rebuild that carries it over leaves that sentence
 * behind. The plate's sentences are told only while the logo and its plate stand as the build placed them, and the polish's only while the legal line, the button and the subheadline do. Where a
 * sentence is withheld nothing is told in its place.
 */
private fun MutableList<CheckOutcome>.withholdUntrueFinish(input: CheckInput) {
    val document = input.document
    val origin = document.origin ?: return
    val told = origin.copy(
        plateNote = toldPlateNote(document),
        polishNote = origin.polishNote.takeUnless { document.placedByHand(polishSlots) }
    )

    removeAll { it.check == "layout_finished" }
    addAll(finishedLayout(CheckInput(document.copy(origin = told), input.rendered, input.background, input.renderContext)))
}
