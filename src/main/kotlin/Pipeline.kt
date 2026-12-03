package io.github.clacy44.creative

import io.github.clacy44.creative.check.brandChecks
import io.github.clacy44.creative.check.legalCheck
import io.github.clacy44.creative.compose.MessageTooLongException
import io.github.clacy44.creative.compose.compose
import io.github.clacy44.creative.generate.ImageGenerator
import io.github.clacy44.creative.generate.heroPrompt
import io.github.clacy44.creative.hero.Hero
import io.github.clacy44.creative.hero.HeroMode
import io.github.clacy44.creative.hero.HeroSource
import io.github.clacy44.creative.hero.generationShape
import io.github.clacy44.creative.hero.resolveHero
import io.github.clacy44.creative.localize.LocalizedMessage
import io.github.clacy44.creative.localize.isEnglish
import io.github.clacy44.creative.localize.localizedMessages
import io.github.clacy44.creative.model.AspectRatio
import io.github.clacy44.creative.model.BrandKit
import io.github.clacy44.creative.model.Brief
import io.github.clacy44.creative.model.Product
import io.github.clacy44.creative.report.CreativeReport
import io.github.clacy44.creative.report.RunReport
import io.github.clacy44.creative.report.writeReport
import io.github.clacy44.creative.storage.Storage
import java.io.ByteArrayOutputStream
import java.time.Instant
import javax.imageio.ImageIO
import kotlin.time.Duration.Companion.nanoseconds
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

// Generation is the slow, rate-limited step, so only a few heroes are resolved at once.
private const val MAX_CONCURRENT_HEROES = 3

/** Everything a run needs besides the brief. [log] receives one plain-text line at a time and may be called from several threads. */
class PipelineConfig(
    val brand: BrandKit,
    val assets: Storage,
    val output: Storage,
    val generator: ImageGenerator,
    val heroMode: HeroMode,
    val log: (String) -> Unit = ::println,
)

private sealed interface HeroOutcome
private class Resolved(val product: Product, val shape: AspectRatio, val hero: Hero) : HeroOutcome
private class Failed(val failure: String) : HeroOutcome

/**
 * Runs stages 2 to 7 of the design for an already validated [brief] and always writes the report before returning it.
 * A legal flag stops the run before anything is generated; a product that fails does not stop the others.
 */
suspend fun runPipeline(brief: Brief, config: PipelineConfig): RunReport {
    val startedAt = Instant.now()
    val startNanos = System.nanoTime()
    val warnings = mutableListOf<String>()
    val failures = mutableListOf<String>()

    // Stage 2: localize.
    val messages = localizedMessages(brief)
    val locale = brief.market.locale
    if (!isEnglish(locale) && locale !in messages) warnings += "no translation for $locale: English only"

    // Stage 3: legal check.
    val flags = legalCheck(messages.mapValues { it.value.text }, config.brand.brand)

    // Stage 4: heroes. A legal flag means nothing is generated or composed.
    val heroes = if (flags.isEmpty()) resolveHeroes(brief, config, failures) else emptyMap()
    val placeholders = heroes.values.count { it.source == HeroSource.PLACEHOLDER }
    if (placeholders > 0) warnings += "$placeholders placeholder image(s) used: no image API key is set"

    // Stages 5 to 7: compose, check, save.
    val creatives = if (flags.isEmpty()) composeCreatives(brief, config, messages, heroes, failures, warnings) else emptyList()

    val sources = heroes.values.map { it.source }
    val report = RunReport(
        campaignId = brief.campaignId,
        generator = config.generator.id,
        heroMode = config.heroMode,
        startedAt = startedAt.toString(),
        durationMs = (System.nanoTime() - startNanos).nanoseconds.inWholeMilliseconds,
        imagesGenerated = sources.count { it == HeroSource.GENERATED_NOW },
        imagesReused = sources.count { it == HeroSource.SUPPLIED || it == HeroSource.GENERATED_EARLIER },
        creatives = creatives,
        legalFlags = flags,
        failures = failures,
        warnings = warnings,
    )
    writeReport(report, config.output)
    return report
}

private suspend fun resolveHeroes(
    brief: Brief,
    config: PipelineConfig,
    failures: MutableList<String>,
): Map<Pair<String, AspectRatio>, Hero> {
    val shapes = brief.aspectRatios.map { generationShape(it, config.heroMode) }.distinct()
    val limit = Semaphore(MAX_CONCURRENT_HEROES)
    // The coroutines share nothing: each returns its outcome and the lists are filled here, after they have all finished.
    val outcomes = coroutineScope {
        brief.products.flatMap { product ->
            shapes.map { shape ->
                async(Dispatchers.IO) { limit.withPermit { resolveOne(product, shape, brief, config) } }
            }
        }.awaitAll()
    }
    failures += outcomes.filterIsInstance<Failed>().map { it.failure }
    return outcomes.filterIsInstance<Resolved>().associate { (it.product.id to it.shape) to it.hero }
}

private suspend fun resolveOne(product: Product, shape: AspectRatio, brief: Brief, config: PipelineConfig): HeroOutcome =
    try {
        val prompt = heroPrompt(product, brief, config.brand.brand, shape)
        val hero = resolveHero(product, shape, prompt, config.assets, config.generator)
        config.log("hero ${product.id} ${shape.label}: ${hero.source}")
        Resolved(product, shape, hero)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        val failure = "product ${product.id} (${shape.label}): ${e.message}"
        config.log(failure)
        Failed(failure)
    }

private fun composeCreatives(
    brief: Brief,
    config: PipelineConfig,
    messages: Map<String, LocalizedMessage>,
    heroes: Map<Pair<String, AspectRatio>, Hero>,
    failures: MutableList<String>,
    warnings: MutableList<String>,
): List<CreativeReport> = buildList {
    for (product in brief.products) {
        for (ratio in brief.aspectRatios) {
            // A product whose hero failed has no entry here; that failure is already recorded.
            val hero = heroes[product.id to generationShape(ratio, config.heroMode)] ?: continue
            // Placeholders are drawn at the ratio's own size, so only a supplied hero can really be too small.
            if (hero.source == HeroSource.SUPPLIED && (hero.image.width < ratio.width || hero.image.height < ratio.height)) {
                warnings += "product ${product.id} ${ratio.label}: the hero image is smaller than the output and was scaled up"
            }
            for ((locale, message) in messages) {
                try {
                    add(createCreative(brief, product, ratio, locale, message, hero, config))
                } catch (e: MessageTooLongException) {
                    val failure = "product ${product.id} ${ratio.label} $locale: ${e.message}"
                    config.log(failure)
                    failures += failure
                }
            }
        }
    }
}

private fun createCreative(
    brief: Brief,
    product: Product,
    ratio: AspectRatio,
    locale: String,
    message: LocalizedMessage,
    hero: Hero,
    config: PipelineConfig,
): CreativeReport {
    val composition = compose(hero.image, ratio, message.text, config.brand)
    val png = ByteArrayOutputStream().also { ImageIO.write(composition.image, "png", it) }.toByteArray()
    val file = "${product.id}/${ratio.folder}/$locale.png"
    config.output.write("${brief.campaignId}/$file", png)
    config.log("creative ${product.id} ${ratio.label} $locale: $file")
    return CreativeReport(
        product = product.id,
        ratio = ratio.label,
        locale = locale,
        file = file,
        heroSource = hero.source,
        messageSource = message.source,
        checks = brandChecks(composition, config.brand),
    )
}
