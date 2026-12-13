package io.github.clacy44.creative.pipeline.template.layout

import io.github.clacy44.creative.pipeline.document.CreativeDocument
import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.format.Format
import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.render.Box
import io.github.clacy44.creative.pipeline.render.RenderContext
import io.github.clacy44.creative.pipeline.template.CreativeContent
import io.github.clacy44.creative.pipeline.template.Template
import io.github.clacy44.creative.pipeline.template.exampleFonts
import io.github.clacy44.creative.pipeline.template.galleryBrands
import io.github.clacy44.creative.pipeline.template.layout.seam.subjectBox
import io.github.clacy44.creative.pipeline.template.limitCopy
import io.github.clacy44.creative.pipeline.template.plan.codec.PlanForm
import io.github.clacy44.creative.pipeline.template.plan.codec.PlanResult
import io.github.clacy44.creative.pipeline.template.plan.codec.decodePlan
import io.github.clacy44.creative.pipeline.template.plan.compiler.compilePlan
import io.github.clacy44.creative.pipeline.template.plan.direct.law.DirectionCampaign
import io.github.clacy44.creative.pipeline.template.plan.direct.law.expandDirection
import io.github.clacy44.creative.pipeline.template.plan.direct.referenceDirections
import io.github.clacy44.creative.pipeline.template.plan.fit.strideon
import io.github.clacy44.creative.pipeline.template.plan.model.LayoutPlan
import io.github.clacy44.creative.pipeline.template.plan.model.PlanType
import io.github.clacy44.creative.pipeline.template.plan.proof.ground.wordsGroundProblems
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.heroSubject
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.heroWindowOf
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.plateMeasure
import java.nio.file.Files
import java.nio.file.Path
import java.util.Locale
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.test.assertIs

/** The three saved Strideon designs of a live run. */
internal val liveFinishDesigns = listOf(
    "live-strideon-diagonal-surge",
    "live-strideon-full-trail-poster",
    "live-strideon-crisp-trail-split"
)

/** The four reference directions the finish is held against besides the live designs. */
internal val referenceFinishDesigns = listOf("ref-2-navy", "ref-3-flash", "ref-4-curve", "ref-5-red")

private val strideonBrand = galleryBrands.first { it.id == "strideon" }

/**
 * One size of one design with its first build, the document the judges read of it ([plateAsDrawn]), and what a finish needs to be asked about
 * it.
 */
internal class FinishCase(
    val name: String,
    val template: Template,
    val format: Format,
    val content: CreativeContent,
    val context: RenderContext,
    val first: BuildResult.Built
) {

    val judged: CreativeDocument = plateAsDrawn(template, first.document, content)
    val where: String get() = "$name ${format.id}"
}

private fun familyOf(file: String): PlanType = when (file) {
    "ref-4-curve" -> PlanType.ORBIT
    "ref-2-navy" -> PlanType.FULLBLEED
    else -> PlanType.DIAGONAL
}

/** The saved designs and the reference directions, each compiled to its template. */
internal fun finishTemplates(): List<Pair<String, Template>> {
    val live = liveFinishDesigns.map { name ->
        val stored = Files.readString(Path.of("src/test/resources/layout-live/$name.json"))
        val plan = assertIs<PlanResult.Ok<LayoutPlan>>(decodePlan(stored, PlanForm.STORED)).value

        name to assertIs<PlanResult.Ok<Template>>(compilePlan(plan, name)).value
    }
    val references = referenceFinishDesigns.map { file ->
        val answer = referenceDirections.first { it.file == file }.answer
        val plan = expandDirection(answer.direction, DirectionCampaign(answer.name, answer.idea, familyOf(file))).plan

        file to assertIs<PlanResult.Ok<Template>>(compilePlan(plan, file)).value
    }

    return live + references
}

/** The render context of the Strideon brand, in English. */
internal fun finishContext(): RenderContext = RenderContext(strideonBrand.tokens, exampleFonts, strideonBrand.images, Locale.ENGLISH)

/** The copy of the campaign, or at its limits, with the located product of the photograph. */
internal fun finishContent(limit: Boolean): CreativeContent {
    val content = strideonBrand.content(strideonBrand.productIds.first(), "en").copy(heroSubject = strideon.first().facts.heroSubject())

    return if (limit) limitCopy(content) else content
}

/** Every size of every one of [templates] that lays out, with the copy of the campaign or at its limits. */
internal fun finishCases(templates: List<Pair<String, Template>>, limit: Boolean = false): List<FinishCase> {
    val content = finishContent(limit)
    val context = finishContext()

    return templates.flatMap { (name, template) ->
        builtInFormats().mapNotNull { format ->
            val built = buildDocument(template, format, content, strideonBrand.tokens, exampleFonts) as? BuildResult.Built

            built?.let { FinishCase(name, template, format, content, context, it) }
        }
    }
}

/** The boxes of the products of [case] as the picture rules read them: the product layers and the located subject of the photograph. */
internal fun productsOf(case: FinishCase): List<Box> {
    val document = case.judged
    val cutOuts = document.layers
        .filter { it is Layer.Image && it.slot == "product" && it.visible }
        .map { Box(it.x, it.y, it.width, it.height) }
    val hero = document.layers.filterIsInstance<Layer.Image>().firstOrNull { it.slot == "hero" && it.visible }
    val subject = case.content.heroSubject?.let { located ->
        hero?.let { subjectBox(located, Box(it.x, it.y, it.width, it.height), it.crop) }
    }

    return cutOuts + listOfNotNull(subject)
}

private fun areaOf(a: Box, b: Box): Double {
    val across = min(a.x + a.width, b.x + b.width) - max(a.x, b.x)
    val down = min(a.y + a.height, b.y + b.height) - max(a.y, b.y)

    return if (across > 0.0 && down > 0.0) across * down else 0.0
}

private fun CreativeDocument.plateBox(): Box? = layers.firstOrNull { it.slot == "logo-plate" }?.let { Box(it.x, it.y, it.width, it.height) }

private fun CreativeDocument.plateAt(box: Box): CreativeDocument =
    copy(
        layers = layers.map {
            if (it.slot == "logo-plate") (it as Layer.Shape).copy(x = box.x, y = box.y, width = box.width, height = box.height) else it
        }
    )

/**
 * The judged document of [case] with its plate, and only its plate, moved so that it lies across an edge of the picture's window: of
 * the four places that center the plate on an edge, the one farthest from the located product among those where the plate covers no
 * more of a product than it did and the ground under the words reads as before. Null where there is none.
 */
internal fun plateAcrossWindow(case: FinishCase): CreativeDocument? {
    val document = case.judged
    val plate = document.plateBox() ?: return null
    val shape = layoutClassOf(case.template, case.format)
    val window = heroWindowOf(document, shape, "", layoutArtboardOf(case.template, case.format))?.view ?: return null
    val products = productsOf(case)
    val width = document.artboard.width.toDouble()
    val height = document.artboard.height.toDouble()
    val centered = listOf(
        Box(window.x - plate.width / 2, plate.y, plate.width, plate.height),
        Box(window.x + window.width - plate.width / 2, plate.y, plate.width, plate.height),
        Box(plate.x, window.y - plate.height / 2, plate.width, plate.height),
        Box(plate.x, window.y + window.height - plate.height / 2, plate.width, plate.height)
    ).filter { it.x >= 0.0 && it.y >= 0.0 && it.x + it.width <= width && it.y + it.height <= height }
    val coverNow = products.sumOf { areaOf(plate, it) }
    val groundNow = wordsGroundProblems(document, case.context, shape)
    val trials = centered.map { document.plateAt(it) to it }.filter { (trial, box) ->
        plateMeasure(trial, heroWindowOf(trial, shape, "", layoutArtboardOf(case.template, case.format)), shape, "") != null &&
            products.sumOf { areaOf(box, it) } <= coverNow + 0.5 &&
            wordsGroundProblems(trial, case.context, shape) == groundNow
    }
    val subject = products.firstOrNull() ?: return trials.firstOrNull()?.first

    return trials.maxByOrNull { (_, box) ->
        hypot(box.x + box.width / 2 - (subject.x + subject.width / 2), box.y + box.height / 2 - (subject.y + subject.height / 2))
    }?.first
}

/**
 * The judged document of [case] with its eyebrow moved sideways by the least that lays its box over the located product; null where the
 * eyebrow stands at no height of it.
 */
internal fun eyebrowOverProduct(case: FinishCase): CreativeDocument? {
    val document = case.judged
    val eyebrow = document.layers.filterIsInstance<Layer.Text>().firstOrNull { it.slot == "eyebrow" } ?: return null
    val product = productsOf(case).firstOrNull() ?: return null
    val level = eyebrow.y < product.y + product.height && eyebrow.y + eyebrow.height > product.y

    val dx = when {
        !level -> return null
        eyebrow.x + eyebrow.width <= product.x -> product.x - (eyebrow.x + eyebrow.width) + 1.0
        eyebrow.x >= product.x + product.width -> product.x + product.width - eyebrow.x - 1.0
        else -> return null
    }

    return document.copy(layers = document.layers.map { if (it === eyebrow) eyebrow.copy(x = eyebrow.x + dx) else it })
}

/** The judged document of [case] with its headline turned: level where it was tilted, else turned by 4 degrees. */
internal fun headlineTurned(case: FinishCase): CreativeDocument? {
    val document = case.judged
    val headline = document.layers.filterIsInstance<Layer.Text>().firstOrNull { it.slot == "headline" } ?: return null

    return document.copy(
        layers = document.layers.map {
            if (it === headline) headline.copy(rotation = if (headline.rotation == 0.0) 4.0 else 0.0) else it
        }
    )
}
