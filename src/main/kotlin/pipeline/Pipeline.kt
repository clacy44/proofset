package io.github.clacy44.creative.pipeline

import io.github.clacy44.creative.pipeline.check.CreativeFacts
import io.github.clacy44.creative.pipeline.check.legalCheck
import io.github.clacy44.creative.pipeline.check.reviewCreative
import io.github.clacy44.creative.pipeline.check.worst
import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.document.encodeDocument
import io.github.clacy44.creative.pipeline.document.style.LogoVariant
import io.github.clacy44.creative.pipeline.document.validateDocument
import io.github.clacy44.creative.pipeline.events.PipelineEvent
import io.github.clacy44.creative.pipeline.events.Stage
import io.github.clacy44.creative.pipeline.format.Format
import io.github.clacy44.creative.pipeline.hero.Hero
import io.github.clacy44.creative.pipeline.hero.HeroMode
import io.github.clacy44.creative.pipeline.hero.HeroResults
import io.github.clacy44.creative.pipeline.hero.HeroSource
import io.github.clacy44.creative.pipeline.hero.logoReference
import io.github.clacy44.creative.pipeline.hero.resolveHeroes
import io.github.clacy44.creative.pipeline.localize.LocalizedMessage
import io.github.clacy44.creative.pipeline.localize.isEnglish
import io.github.clacy44.creative.pipeline.localize.localizedMessages
import io.github.clacy44.creative.pipeline.model.AspectRatio
import io.github.clacy44.creative.pipeline.model.BrandKit
import io.github.clacy44.creative.pipeline.model.Brief
import io.github.clacy44.creative.pipeline.model.InvalidInputException
import io.github.clacy44.creative.pipeline.model.Product
import io.github.clacy44.creative.pipeline.render.ImageSource
import io.github.clacy44.creative.pipeline.render.RenderContext
import io.github.clacy44.creative.pipeline.render.RenderedDocument
import io.github.clacy44.creative.pipeline.render.renderDocument
import io.github.clacy44.creative.pipeline.report.CreativeReport
import io.github.clacy44.creative.pipeline.report.RunReport
import io.github.clacy44.creative.pipeline.report.writeReport
import io.github.clacy44.creative.pipeline.template.CreativeContent
import io.github.clacy44.creative.pipeline.template.HeroSubject
import io.github.clacy44.creative.pipeline.template.Template
import io.github.clacy44.creative.pipeline.template.builtInTemplate
import io.github.clacy44.creative.pipeline.template.builtInTemplateIds
import io.github.clacy44.creative.pipeline.template.heroShapeForFormat
import io.github.clacy44.creative.pipeline.template.heroShapesNeeded
import io.github.clacy44.creative.pipeline.template.layout.BuildResult
import io.github.clacy44.creative.pipeline.template.layout.LayoutFailure
import io.github.clacy44.creative.pipeline.template.layout.buildDocumentFinished
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.time.Instant
import java.util.Locale
import javax.imageio.ImageIO
import kotlin.time.TimeSource
import kotlin.time.measureTimedValue

/** The template the brand names, or the reason it cannot be used. */
internal fun brandTemplate(brand: BrandKit): Template {
    val template = builtInTemplate(brand.brand.template)

    if (template != null)
        return template

    val known = builtInTemplateIds.joinToString(", ")
    throw InvalidInputException("brand kit", listOf("template \"${brand.brand.template}\" is not a template; use one of $known"))
}

/**
 * Stages 2 to 4 for an already validated [brief]: the copy in every language, the legal check of every string the
 * creatives will carry, and the hero pictures, with the events the run sends for them. A legal flag means nothing is
 * generated; a product whose hero fails does not stop the others.
 */
suspend fun prepareRun(brief: Brief, config: PipelineConfig): PreparedRun {
    val startedAt = Instant.now()
    val runStart = TimeSource.Monotonic.markNow()

    val events = config.events
    val warnings = mutableListOf<String>()
    val failures = mutableListOf<String>()

    config.fonts.registerBrandFont(config.brand) // the kit's own font file, for a brand.json that names no typography

    // Stage 2: localize.
    val messages = stage(events, Stage.LOCALIZE) {
        localizedMessages(brief).also { localized ->
            val locale = brief.market.locale
            val untranslated = !isEnglish(locale) && localized.keys.none { it.equals(locale, ignoreCase = true) }

            if (untranslated) {
                val produced = if (localized.size == 1) "English only" else "not produced"
                warnings += "no translation for $locale: $produced"
            }
        }
    }

    // Stage 3: legal check, on every string the creatives will carry, in every locale.
    val contents = brief.products.associate { product ->
        product.id to messages.map { (locale, message) -> config.content.content(product, locale, message) }
    }
    val flags = stage(events, Stage.LEGAL_CHECK) {
        val found = contents.values
            .flatten()
            .flatMap { content ->
                copyStrings(content).flatMap { legalCheck(mapOf(content.locale to it), config.brand.brand) }
            }

        found
            .distinct()
            .onEach { events(PipelineEvent.LegalFlagged(it)) }
    }

    if (flags.isEmpty())
        warnings += missingCopyWarnings(contents.values.flatten())

    // Stage 4: heroes. A legal flag means nothing is generated or composed.
    val (heroResults, heroTime) = measureTimedValue {
        stage(events, Stage.RESOLVE_HEROES) {
            if (flags.isEmpty()) {
                // Per-ratio mode generates only the shapes that some chosen format will use with the chosen template.
                val perRatio = config.heroMode == HeroMode.PER_RATIO
                val aspects = brief.aspectRatios.toSet()
                val needed = if (perRatio) heroShapesNeeded(config.template, config.formats, aspects) else null

                resolveHeroes(
                    brief = brief,
                    brand = config.brand.brand,
                    mode = config.heroMode,
                    assets = config.assets,
                    generator = config.generator,
                    events = events,
                    shapes = needed,
                    logo = logoReference(config.brand.logo)
                )
            } else
                HeroResults(heroes = emptyMap(), failures = emptyList(), warnings = emptyList())
        }
    }

    failures += heroResults.failures
    warnings += heroResults.warnings
    val heroes = heroResults.heroes
    val placeholders = heroes.values.count { it.source == HeroSource.PLACEHOLDER }

    if (placeholders > 0)
        warnings += "$placeholders placeholder image(s) used: the placeholder generator ran (chosen for the run, or because no image API key is set)"

    return PreparedRun(
        brief = brief,
        config = config,
        startedAt = startedAt,
        preparedMs = runStart.elapsedNow().inWholeMilliseconds,
        messages = messages,
        contents = contents,
        flags = flags,
        failures = failures,
        warnings = warnings,
        heroMs = heroTime.inWholeMilliseconds,
        heroes = heroes
    )
}

/**
 * Stages 5 to 7 of a [prepared] run, in [template] (the prepared one by default), and the report, which is always
 * written before it is returned. A creative the layout cannot place does not stop the others. Another template is
 * allowed only in [HeroMode.SINGLE], where every format uses the 1:1 hero (the shapes a prepared run holds are those
 * its own template needs); anything else is an IllegalArgumentException and nothing is made. The report's duration is
 * the run's own work, [prepareRun] and this call, not the time between them.
 */
suspend fun finishRun(prepared: PreparedRun, template: Template = prepared.config.template): RunReport {
    require(template.id == prepared.config.template.id || prepared.config.heroMode == HeroMode.SINGLE) {
        "a prepared run is finished in another template only in single-hero mode, where every format uses the 1:1 hero"
    }

    val finishStart = TimeSource.Monotonic.markNow()
    val config = prepared.config.withTemplate(template)
    val brief = prepared.brief
    val events = config.events

    val warnings = prepared.warnings.toMutableList()
    val failures = prepared.failures.toMutableList()
    val layoutFailures = mutableListOf<LayoutFailure>()

    val heroes = prepared.heroes
    val flags = prepared.flags

    // Stages 5 to 7: lay out, render, review, save.
    val (creatives, composeTime) = measureTimedValue {
        stage(events, Stage.COMPOSE_AND_CHECK) {
            if (flags.isEmpty())
                composeCreatives(
                    brief = brief,
                    config = config,
                    messages = prepared.messages,
                    contents = prepared.contents,
                    heroes = heroes,
                    failures = failures,
                    layoutFailures = layoutFailures
                )
            else
                emptyList()
        }
    }

    val sources = heroes.values.map { it.source }
    val report = RunReport(
        campaignId = brief.campaignId,
        generator = config.generator.id,
        heroMode = config.heroMode,
        template = config.template.id,
        formats = config.formats.map { it.id },
        startedAt = prepared.startedAt.toString(),
        durationMs = prepared.preparedMs + finishStart.elapsedNow().inWholeMilliseconds,
        heroMs = prepared.heroMs,
        composeMs = composeTime.inWholeMilliseconds,
        imagesGenerated = sources.count { it == HeroSource.GENERATED_NOW },
        // One supplied or earlier file used for several shapes is one file, so count distinct files, not lookups.
        imagesReused = heroes.values
            .filter { it.source == HeroSource.SUPPLIED || it.source == HeroSource.GENERATED_EARLIER }
            .mapNotNull { it.key }
            .distinct()
            .size,
        creatives = creatives,
        legalFlags = flags,
        failures = failures,
        warnings = warnings,
        layoutFailures = layoutFailures
    )
    warnings.forEach { events(PipelineEvent.RunWarning(it)) }
    stage(events, Stage.REPORT) { writeReport(report, config.output) }

    return report
}

/** Runs [block] as [stage], telling [events] when it starts and, with the time it took, when it finishes. */
private suspend fun <T> stage(events: (PipelineEvent) -> Unit, stage: Stage, block: suspend () -> T): T {
    events(PipelineEvent.StageStarted(stage))
    val (value, time) = measureTimedValue { block() }
    events(PipelineEvent.StageFinished(stage, time.inWholeMilliseconds))

    return value
}

/** Every string a creative will carry, for the legal check: all of its copy, one badge line at a time. */
private fun copyStrings(content: CreativeContent): List<String> =
    listOfNotNull(content.headline, content.eyebrow, content.subheadline, content.cta, content.legal) + content.badge

// Said once per locale: a locale whose content has neither a call to action nor a legal line was probably left out of
// adCopy.
private fun missingCopyWarnings(contents: List<CreativeContent>): List<String> =
    contents
        .groupBy { it.locale }
        .filterValues { all -> all.all { it.cta == null && it.legal == null } }
        .keys
        .map { "no call to action or legal line for $it: add adCopy[\"$it\"] to brand.json" }

// The run's own pictures first, so a studio config cannot shadow a hero it has just made; then the brand's logos; then
// the caller's.
private fun runImages(config: PipelineConfig, heroes: Map<Pair<String, AspectRatio>, Hero>): ImageSource {
    val heroImages = heroes.entries.associate { (key, hero) ->
        val (productId, shape) = key
        "hero/$productId/${shape.folder}" to hero.image
    }
    val logos = buildMap {
        put("logo/${LogoVariant.PRIMARY.name.lowercase()}", config.brand.logo)
        config.brand.logos.forEach { (variant, image) -> put("logo/${variant.name.lowercase()}", image) }
    }

    return ImageSource { ref -> heroImages[ref] ?: logos[ref] ?: config.images.image(ref) }
}

private fun composeCreatives(
    brief: Brief,
    config: PipelineConfig,
    messages: Map<String, LocalizedMessage>,
    contents: Map<String, List<CreativeContent>>,
    heroes: Map<Pair<String, AspectRatio>, Hero>,
    failures: MutableList<String>,
    layoutFailures: MutableList<LayoutFailure>
): List<CreativeReport> = buildList {
    val images = runImages(config, heroes)
    val subjects = mutableMapOf<Hero, HeroSubject?>()

    for (product in brief.products) {
        // A product whose hero failed has no entry here; that failure is already recorded.
        val available = heroes.keys
            .filter { (productId, _) -> productId == product.id }
            .map { (_, shape) -> shape }
            .toSet()

        if (available.isEmpty())
            continue

        for (format in config.formats) {
            val shape = heroShapeForFormat(config.template, format, available)
            val hero = heroes.getValue(product.id to shape)

            for ((locale, message) in messages) {
                val localized = contents.getValue(product.id).single { it.locale == locale }
                val subject = subjects.getOrPut(hero) {
                    if (hero.source == HeroSource.PLACEHOLDER)
                        null
                    else
                        config.heroSubjects.subjectOf(hero)
                }
                val content = localized.copy(hero = config.heroRef(product.id, shape, hero), heroSubject = subject)
                val job = CreativeJob(
                    campaignId = brief.campaignId,
                    product = product,
                    format = format,
                    locale = locale,
                    message = message,
                    content = content,
                    shape = shape,
                    hero = hero,
                    images = images,
                    config = config
                )

                val made = makeCreative(job)
                made.layoutFailure?.let { layoutFailures += it }
                made.failure?.let { failures += it }
                made.report?.let { add(it) }
            }
        }
    }
}

/** What [makeCreative] needs to make the one creative of a product, format and locale. */
private class CreativeJob(
    val campaignId: String,
    val product: Product,
    val format: Format,
    val locale: String,
    val message: LocalizedMessage,
    val content: CreativeContent,
    val shape: AspectRatio,
    val hero: Hero,
    val images: ImageSource,
    val config: PipelineConfig
)

/**
 * What [makeCreative] found: the [report] of the creative made, or the [failure] sentence and, for a layout, its
 * [layoutFailure].
 */
private class MadeCreative(
    val report: CreativeReport? = null,
    val failure: String? = null,
    val layoutFailure: LayoutFailure? = null
)

private fun makeCreative(job: CreativeJob): MadeCreative {
    val config = job.config
    val product = job.product
    val format = job.format
    val locale = job.locale
    val content = job.content
    val hero = job.hero
    val where = "product ${product.id} ${format.id} $locale"

    fun fail(reason: String, layoutFailure: LayoutFailure? = null): MadeCreative {
        val failed = PipelineEvent.CreativeFailed(
            productId = product.id,
            formatId = format.id,
            locale = locale,
            reason = reason
        )
        config.events(failed)

        return MadeCreative(failure = "$where: $reason", layoutFailure = layoutFailure)
    }

    val built = buildDocumentFinished(
        template = config.template,
        format = format,
        content = content,
        tokens = config.tokens,
        fonts = config.fonts
    )

    val document = when (built) {
        is BuildResult.Built -> built.document
        is BuildResult.Failed -> {
            return fail(built.failure.reason, built.failure)
        }
    }

    val problems = validateDocument(document)

    if (problems.isNotEmpty())
        return fail("the document built for it is not valid: ${problems.first()}")

    val renderContext = RenderContext(
        tokens = config.tokens,
        fonts = config.fonts,
        images = job.images,
        locale = Locale.forLanguageTag(locale)
    )
    val rendered = renderDocument(document = document, renderContext = renderContext, scale = 1.0)
    val copy = document.layers
        .filter { it is Layer.Text || it is Layer.Cta || it is Layer.Badge }
        .map { it.id }
        .toSet()
    val background = renderDocument(
        document = document,
        renderContext = renderContext,
        scale = 1.0,
        hide = copy
    )

    val ref = content.hero
    val placeholderHero = hero.source == HeroSource.PLACEHOLDER
    val generatedHero = hero.source != HeroSource.SUPPLIED && hero.source != HeroSource.PLACEHOLDER
    val facts = CreativeFacts(
        placeholderAssets = if (ref != null && placeholderHero) setOf(ref) else emptySet(),
        generatedAssets = if (ref != null && generatedHero) setOf(ref) else emptySet(),
        generatedFromReference = if (ref != null && hero.fromReference) setOf(ref) else emptySet()
    )
    val outcomes = reviewCreative(
        document = document,
        rendered = rendered,
        background = background,
        renderContext = renderContext,
        brand = config.brand,
        facts = facts
    )
    val worst = worst(outcomes)

    val base = "${product.id}/${format.id}/$locale"
    config.output.write("${job.campaignId}/$base.png", pngBytes(rendered))
    config.output.write("${job.campaignId}/$base.json", encodeDocument(document).toByteArray(Charsets.UTF_8))
    val done = PipelineEvent.CreativeDone(
        productId = product.id,
        formatId = format.id,
        locale = locale,
        file = "$base.png",
        worst = worst,
        document = document
    )
    config.events(done)

    val report = CreativeReport(
        product = product.id,
        format = format.id,
        size = "${format.width}x${format.height}",
        locale = locale,
        file = "$base.png",
        document = "$base.json",
        template = config.template.id,
        heroShape = job.shape.label,
        heroSource = hero.source,
        heroFromReference = hero.fromReference,
        messageSource = job.message.source,
        outcomes = outcomes,
        worst = worst
    )

    return MadeCreative(report = report)
}

// A picture with no see-through pixel goes out as RGB: it is smaller and quicker to encode than the same pixels with an
// alpha channel.
private fun pngBytes(rendered: RenderedDocument): ByteArray {
    val image = rendered.image
    val pixels = image.getRGB(0, 0, image.width, image.height, null, 0, image.width)
    val opaque = pixels.all { it ushr 24 == 0xFF }

    val out = if (opaque) {
        BufferedImage(image.width, image.height, BufferedImage.TYPE_INT_RGB).also {
            it.setRGB(0, 0, image.width, image.height, pixels, 0, image.width)
        }
    } else {
        image
    }

    return ByteArrayOutputStream().also { ImageIO.write(out, "png", it) }.toByteArray()
}
