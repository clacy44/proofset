package io.github.clacy44.creative.pipeline.template.plan.proof.picture

import io.github.clacy44.creative.pipeline.document.CreativeDocument
import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.format.Format
import io.github.clacy44.creative.pipeline.render.RenderContext
import io.github.clacy44.creative.pipeline.template.CreativeContent
import io.github.clacy44.creative.pipeline.template.Template
import io.github.clacy44.creative.pipeline.template.layout.layoutArtboardOf
import io.github.clacy44.creative.pipeline.template.layout.layoutClassOf
import io.github.clacy44.creative.pipeline.template.plan.model.PictureKind
import io.github.clacy44.creative.pipeline.template.plan.proof.documentProblems

/**
 * The numbers of a sentence that tell an amount: "3.2 px", "40%", and a contrast "2.5 to 1". A contrast is printed with
 * its decimals; a cell range of the twelve-cell grid ("rows 3 to 10", "rows 2 to 1") is whole numbers, so it is no amount.
 */
private val AMOUNT = Regex("""\d+(\.\d+)?(?= ?px| ?%)|\d+\.\d+(?= to 1\b)""")

/**
 * [sentence] with each measured amount in it replaced by "#": one finding is the same finding when its sentence differs
 * only in an amount. The slot, the layer, the side, the row and the size still tell two findings apart.
 */
internal fun sameFinding(sentence: String): String = sentence.replace(AMOUNT, "#")

/**
 * Every finding the judges have for the finished [document] of [template] at [format], each as [sameFinding] names it:
 * what the proof finds in a document alone ([documentProblems], and what it only notes) and, where the size falls in a
 * shape the picture rules measure, what they find of it with the product of [content] as its picture
 * ([finishPictures]). The same sentences the proof and the picture rules write, read from the one document: the finish
 * admits a trial only when its findings are among those of the document it replaces.
 */
internal fun judgedFaults(
    template: Template,
    format: Format,
    content: CreativeContent,
    document: CreativeDocument,
    context: RenderContext
): Set<String> {
    val found = documentProblems(template, format, document, context)
    val sentences = (found.problems + found.noted).toMutableList()
    val shape = layoutClassOf(template, format)

    if (shape in measuredShapes(template)) {
        val where = "${format.name} ${format.width}x${format.height}"
        val window = heroWindowOf(
            document = document,
            shape = shape,
            where = where,
            artboard = layoutArtboardOf(template, format)
        )
        val size = sizeMeasured(template, document, window, shape, where, context.tokens, context.fonts)
        val measured = Measured(
            heroes = heroMeasures(window, finishPictures(content, document)),
            bands = size.bands,
            buttons = size.buttons,
            cuts = size.cuts,
            slivers = size.slivers,
            wordsLines = size.wordsLines,
            wordsGrounds = size.wordsGrounds,
            plates = size.plates,
            riderWords = size.riderWords
        )
        findingsOf(measured).mapTo(sentences) { it.sentence }
    }

    return sentences.mapTo(linkedSetOf()) { sameFinding(it) }
}

/**
 * The pictures the picture rules judge in the finished [document] of one size, as the finish knows them: the one
 * photograph of [content] whose product was located ([CreativeContent.heroSubject]), else the product layer the document
 * draws (a cut-out, whose box is the layer's own), else none, as at design time when a scene has no located product.
 */
internal fun finishPictures(content: CreativeContent, document: CreativeDocument): List<LabeledFacts> {
    val subject = content.heroSubject

    if (subject != null) {
        val kind = if (subject.scene) PictureKind.SCENE else PictureKind.PACK_SHOT
        val facts = PictureFacts(subject.width, subject.height, kind, Frac(subject.x, subject.y, subject.w, subject.h), null)

        return listOf(LabeledFacts("product 1", content.hero ?: PROOF_HERO, facts))
    }

    val product = document.layers.filterIsInstance<Layer.Image>().firstOrNull { it.slot == "product" && it.visible } ?: return emptyList()
    val facts = PictureFacts(1, 1, PictureKind.PRODUCT, Frac(0.0, 0.0, 1.0, 1.0), null)

    return listOf(LabeledFacts("product 1", product.asset, facts))
}
