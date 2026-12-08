package io.github.clacy44.creative.pipeline

import io.github.clacy44.creative.pipeline.check.CreativeFacts
import io.github.clacy44.creative.pipeline.check.LegalFlag
import io.github.clacy44.creative.pipeline.check.legalCheck
import io.github.clacy44.creative.pipeline.check.reviewCreative
import io.github.clacy44.creative.pipeline.check.worst
import io.github.clacy44.creative.pipeline.document.BadgeLayer
import io.github.clacy44.creative.pipeline.document.CtaLayer
import io.github.clacy44.creative.pipeline.document.LogoVariant
import io.github.clacy44.creative.pipeline.document.TextLayer
import io.github.clacy44.creative.pipeline.document.encodeDocument
import io.github.clacy44.creative.pipeline.document.validateDocument
import io.github.clacy44.creative.pipeline.events.CreativeDone
import io.github.clacy44.creative.pipeline.events.CreativeFailed
import io.github.clacy44.creative.pipeline.events.LegalFlagged
import io.github.clacy44.creative.pipeline.events.PipelineEvent
import io.github.clacy44.creative.pipeline.events.RunWarning
import io.github.clacy44.creative.pipeline.events.Stage
import io.github.clacy44.creative.pipeline.events.StageFinished
import io.github.clacy44.creative.pipeline.events.StageStarted
import io.github.clacy44.creative.pipeline.format.Format
import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.generate.ImageGenerator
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
import io.github.clacy44.creative.pipeline.render.FontRegistry
import io.github.clacy44.creative.pipeline.render.ImageSource
import io.github.clacy44.creative.pipeline.render.RenderContext
import io.github.clacy44.creative.pipeline.render.RenderedDocument
import io.github.clacy44.creative.pipeline.render.bundledFonts
import io.github.clacy44.creative.pipeline.render.color.BrandTokens
import io.github.clacy44.creative.pipeline.render.color.brandTokens
import io.github.clacy44.creative.pipeline.render.renderDocument
import io.github.clacy44.creative.pipeline.report.CreativeReport
import io.github.clacy44.creative.pipeline.report.RunReport
import io.github.clacy44.creative.pipeline.report.writeReport
import io.github.clacy44.creative.pipeline.storage.Storage
import io.github.clacy44.creative.pipeline.template.Built
import io.github.clacy44.creative.pipeline.template.ContentSource
import io.github.clacy44.creative.pipeline.template.CreativeContent
import io.github.clacy44.creative.pipeline.template.Failed
import io.github.clacy44.creative.pipeline.template.LayoutFailure
import io.github.clacy44.creative.pipeline.template.Template
import io.github.clacy44.creative.pipeline.template.buildDocument
import io.github.clacy44.creative.pipeline.template.builtInTemplate
import io.github.clacy44.creative.pipeline.template.builtInTemplateIds
import io.github.clacy44.creative.pipeline.template.defaultContentSource
import io.github.clacy44.creative.pipeline.template.heroShapeForFormat
import io.github.clacy44.creative.pipeline.template.heroShapesNeeded
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.time.Instant
import java.util.Locale
import javax.imageio.ImageIO
import kotlin.time.TimeSource
import kotlin.time.measureTimedValue

/** The template the brand names, or the reason it cannot be used. */
private fun brandTemplate(brand: BrandKit): Template =
    builtInTemplate(brand.brand.template) ?: throw InvalidInputException(
        "brand kit",
        listOf("template \"${brand.brand.template}\" is not a template; use one of ${builtInTemplateIds.joinToString(", ")}"),
    )

/**
 * Everything a run needs besides the brief. Everything after [heroMode] is optional, so a caller that wants the plain behavior passes the first five:
 * the brand's own [template], the default set of [formats], [content] from the brand's adCopy, the bundled [fonts], the brand's
 * [tokens], and no pictures beyond the run's own. [images] is asked last, after the run's own heroes and the brand's logos.
 * [heroRef] names the picture a hero layer shows; [events] hears what the run does as it goes and may be called from several threads.
 */
class PipelineConfig(
    val brand: BrandKit,
    val assets: Storage,
    val output: Storage,
    val generator: ImageGenerator,
    val heroMode: HeroMode,
    val template: Template = brandTemplate(brand),
    val formats: List<Format> = builtInFormats().filter { it.inDefaultSet },
    val content: ContentSource = defaultContentSource(brand.brand),
    val fonts: FontRegistry = bundledFonts(),
    val tokens: BrandTokens = brandTokens(brand),
    val images: ImageSource = ImageSource { null },
    val heroRef: (productId: String, shape: AspectRatio, hero: Hero) -> String = { productId, shape, _ -> "hero/$productId/" + shape.folder },
    val events: (PipelineEvent) -> Unit = {},
)

/**
 * Stages 2 to 4 of a run, done: what [finishRun] needs. Made only by [prepareRun] and held in memory for the length of one run. [heroes] is the hero of
 * each product and generation shape; it is empty when the copy is legally flagged, because nothing is generated then.
 */
class PreparedRun internal constructor(
    internal val brief: Brief,
    internal val config: PipelineConfig,
    internal val startedAt: Instant,
    internal val preparedMs: Long,
    internal val messages: Map<String, LocalizedMessage>,
    internal val contents: Map<String, List<CreativeContent>>,
    internal val flags: List<LegalFlag>,
    internal val failures: List<String>,
    internal val warnings: List<String>,
    internal val heroMs: Long,
    val heroes: Map<Pair<String, AspectRatio>, Hero>,
)

/**
 * Stages 2 to 4 for an already validated [brief]: the copy in every language, the legal check of every string the creatives will carry, and the hero
 * pictures, with the events the run sends for them. A legal flag means nothing is generated; a product whose hero fails does not stop the others.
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
        localizedMessages(brief).also {
            val locale = brief.market.locale
            if (!isEnglish(locale) && it.keys.none { k -> k.equals(locale, ignoreCase = true) }) warnings += "no translation for $locale: " + if (it.size == 1) "English only" else "not produced"
        }
    }

    // Stage 3: legal check, on every string the creatives will carry, in every locale.
    val contents = brief.products.associate { product ->
        product.id to messages.map { (locale, message) -> config.content.content(product, locale, message) }
    }
    val flags = stage(events, Stage.LEGAL_CHECK) {
        contents.values.flatten().flatMap { content -> copyStrings(content).flatMap { legalCheck(mapOf(content.locale to it), config.brand.brand) } }
            .distinct().onEach { events(LegalFlagged(it)) }
    }
    if (flags.isEmpty()) warnings += missingCopyWarnings(contents.values.flatten())

    // Stage 4: heroes. A legal flag means nothing is generated or composed.
    val (heroResults, heroTime) = measureTimedValue {
        stage(events, Stage.RESOLVE_HEROES) {
            if (flags.isEmpty()) {
                // Per-ratio mode generates only the shapes that some chosen format will use with the chosen template.
                val needed = if (config.heroMode == HeroMode.PER_RATIO) heroShapesNeeded(config.template, config.formats, brief.aspectRatios.toSet()) else null
                resolveHeroes(brief, config.brand.brand, config.heroMode, config.assets, config.generator, events, needed, logoReference(config.brand.logo))
            } else {
                HeroResults(emptyMap(), emptyList(), emptyList())
            }
        }
    }
    failures += heroResults.failures
    warnings += heroResults.warnings
    val heroes = heroResults.heroes
    val placeholders = heroes.values.count { it.source == HeroSource.PLACEHOLDER }
    if (placeholders > 0) {
        warnings += "$placeholders placeholder image(s) used: the placeholder generator ran " +
            "(chosen with --generator, or because no image API key is set)"
    }
    return PreparedRun(brief, config, startedAt, runStart.elapsedNow().inWholeMilliseconds, messages, contents, flags, failures, warnings, heroTime.inWholeMilliseconds, heroes)
}

/**
 * Stages 5 to 7 of a [prepared] run, in [template] (the prepared one by default), and the report, which is always written before it is returned. A creative
 * the layout cannot place does not stop the others. Another template is allowed only in [HeroMode.SINGLE], where every format uses the 1:1 hero (the shapes
 * a prepared run holds are those its own template needs); anything else is an IllegalArgumentException and nothing is made. The report's duration is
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
            if (flags.isEmpty()) composeCreatives(brief, config, prepared.messages, prepared.contents, heroes, failures, layoutFailures) else emptyList()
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
        imagesReused = heroes.values.filter { it.source == HeroSource.SUPPLIED || it.source == HeroSource.GENERATED_EARLIER }.mapNotNull { it.key }.distinct().size,
        creatives = creatives,
        legalFlags = flags,
        failures = failures,
        warnings = warnings,
        layoutFailures = layoutFailures,
    )
    warnings.forEach { events(RunWarning(it)) }
    stage(events, Stage.REPORT) { writeReport(report, config.output) }
    return report
}

/** Runs [block] as [stage], telling [events] when it starts and, with the time it took, when it finishes. */
private suspend fun <T> stage(events: (PipelineEvent) -> Unit, stage: Stage, block: suspend () -> T): T {
    events(StageStarted(stage))
    val (value, time) = measureTimedValue { block() }
    events(StageFinished(stage, time.inWholeMilliseconds))
    return value
}

/** [this] with [template] as its template and every other field as it is. */
private fun PipelineConfig.withTemplate(template: Template): PipelineConfig = PipelineConfig(
    brand = brand,
    assets = assets,
    output = output,
    generator = generator,
    heroMode = heroMode,
    template = template,
    formats = formats,
    content = content,
    fonts = fonts,
    tokens = tokens,
    images = images,
    heroRef = heroRef,
    events = events,
)

/** Every string a creative will carry, for the legal check: all of its copy, one badge line at a time. */
private fun copyStrings(content: CreativeContent): List<String> =
    listOfNotNull(content.headline, content.eyebrow, content.subheadline, content.cta, content.legal) + content.badge

// Said once per locale: a locale whose content has neither a call to action nor a legal line was probably left out of adCopy.
private fun missingCopyWarnings(contents: List<CreativeContent>): List<String> =
    contents.groupBy { it.locale }.filterValues { all -> all.all { it.cta == null && it.legal == null } }.keys
        .map { "no call to action or legal line for $it: add adCopy[\"$it\"] to brand.json" }

// The run's own pictures first, so a studio config cannot shadow a hero it has just made; then the brand's logos; then the caller's.
private fun runImages(config: PipelineConfig, heroes: Map<Pair<String, AspectRatio>, Hero>): ImageSource {
    val heroImages = heroes.entries.associate { (key, hero) -> "hero/${key.first}/${key.second.folder}" to hero.image }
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
    layoutFailures: MutableList<LayoutFailure>,
): List<CreativeReport> = buildList {
    val images = runImages(config, heroes)
    for (product in brief.products) {
        // A product whose hero failed has no entry here; that failure is already recorded.
        val available = heroes.keys.filter { it.first == product.id }.map { it.second }.toSet()
        if (available.isEmpty()) continue
        for (format in config.formats) {
            val shape = heroShapeForFormat(config.template, format, available)
            val hero = heroes.getValue(product.id to shape)
            for ((locale, message) in messages) {
                val content = contents.getValue(product.id).single { it.locale == locale }.copy(hero = config.heroRef(product.id, shape, hero))
                val made = makeCreative(brief.campaignId, product, format, locale, message, content, shape, hero, images, config, failures, layoutFailures)
                if (made != null) add(made)
            }
        }
    }
}

private fun makeCreative(
    campaignId: String,
    product: Product,
    format: Format,
    locale: String,
    message: LocalizedMessage,
    content: CreativeContent,
    shape: AspectRatio,
    hero: Hero,
    images: ImageSource,
    config: PipelineConfig,
    failures: MutableList<String>,
    layoutFailures: MutableList<LayoutFailure>,
): CreativeReport? {
    val where = "product ${product.id} ${format.id} $locale"
    fun fail(reason: String): CreativeReport? {
        val failure = "$where: $reason"
        failures += failure
        config.events(CreativeFailed(product.id, format.id, locale, reason))
        return null
    }

    val doc = when (val built = buildDocument(config.template, format, content, config.tokens, config.fonts)) {
        is Built -> built.document
        is Failed -> {
            layoutFailures += built.failure
            return fail(built.failure.reason)
        }
    }
    val problems = validateDocument(doc)
    if (problems.isNotEmpty()) return fail("the document built for it is not valid: ${problems.first()}")

    val ctx = RenderContext(config.tokens, config.fonts, images, Locale.forLanguageTag(locale))
    val rendered = renderDocument(doc, ctx, 1.0)
    val copy = doc.layers.filter { it is TextLayer || it is CtaLayer || it is BadgeLayer }.map { it.id }.toSet()
    val background = renderDocument(doc, ctx, 1.0, copy)
    val ref = content.hero
    val facts = CreativeFacts(
        placeholderAssets = if (ref != null && hero.source == HeroSource.PLACEHOLDER) setOf(ref) else emptySet(),
        generatedAssets = if (ref != null && hero.source != HeroSource.SUPPLIED && hero.source != HeroSource.PLACEHOLDER) setOf(ref) else emptySet(),
        generatedFromReference = if (ref != null && hero.fromReference) setOf(ref) else emptySet(),
    )
    val outcomes = reviewCreative(doc, rendered, background, ctx, config.brand, facts)
    val worst = worst(outcomes)

    val base = "${product.id}/${format.id}/$locale"
    config.output.write("$campaignId/$base.png", pngBytes(rendered))
    config.output.write("$campaignId/$base.json", encodeDocument(doc).toByteArray(Charsets.UTF_8))
    config.events(CreativeDone(product.id, format.id, locale, "$base.png", worst, doc))
    return CreativeReport(
        product = product.id,
        format = format.id,
        size = "${format.width}x${format.height}",
        locale = locale,
        file = "$base.png",
        document = "$base.json",
        template = config.template.id,
        heroShape = shape.label,
        heroSource = hero.source,
        heroFromReference = hero.fromReference,
        messageSource = message.source,
        outcomes = outcomes,
        worst = worst,
    )
}

// A picture with no see-through pixel goes out as RGB: it is smaller and quicker to encode than the same pixels with an alpha channel.
private fun pngBytes(rendered: RenderedDocument): ByteArray {
    val image = rendered.image
    val pixels = image.getRGB(0, 0, image.width, image.height, null, 0, image.width)
    val opaque = pixels.all { it ushr 24 == 0xFF }
    val out = if (opaque) {
        BufferedImage(image.width, image.height, BufferedImage.TYPE_INT_RGB).also { it.setRGB(0, 0, image.width, image.height, pixels, 0, image.width) }
    } else {
        image
    }
    return ByteArrayOutputStream().also { ImageIO.write(out, "png", it) }.toByteArray()
}
