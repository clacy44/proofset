package io.github.clacy44.creative

import io.github.clacy44.creative.check.brandChecks
import io.github.clacy44.creative.check.legalCheck
import io.github.clacy44.creative.compose.MessageTooLongException
import io.github.clacy44.creative.compose.compose
import io.github.clacy44.creative.generate.ImageGenerator
import io.github.clacy44.creative.hero.Hero
import io.github.clacy44.creative.hero.HeroMode
import io.github.clacy44.creative.hero.HeroResults
import io.github.clacy44.creative.hero.HeroSource
import io.github.clacy44.creative.hero.generationShape
import io.github.clacy44.creative.hero.resolveHeroes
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
import kotlin.time.TimeSource
import kotlin.time.measureTimedValue

/** Everything a run needs besides the brief. [log] gets one plain-text line at a time, possibly from several threads. */
class PipelineConfig(
    val brand: BrandKit,
    val assets: Storage,
    val output: Storage,
    val generator: ImageGenerator,
    val heroMode: HeroMode,
    val log: (String) -> Unit = ::println,
)

/**
 * Runs stages 2 to 7 of the design for an already validated [brief] and always writes the report before returning it.
 * A legal flag stops the run before anything is generated; a product that fails does not stop the others.
 */
suspend fun runPipeline(brief: Brief, config: PipelineConfig): RunReport {
    val startedAt = Instant.now()
    val runStart = TimeSource.Monotonic.markNow()
    val warnings = mutableListOf<String>()
    val failures = mutableListOf<String>()

    // Stage 2: localize.
    val messages = localizedMessages(brief)
    val locale = brief.market.locale
    if (!isEnglish(locale) && locale !in messages) warnings += "no translation for $locale: English only"

    // Stage 3: legal check.
    val flags = legalCheck(messages.mapValues { it.value.text }, config.brand.brand)

    // Stage 4: heroes. A legal flag means nothing is generated or composed.
    val (heroResults, heroTime) = measureTimedValue {
        if (flags.isEmpty()) {
            resolveHeroes(brief, config.brand.brand, config.heroMode, config.assets, config.generator, config.log)
        } else {
            HeroResults(emptyMap(), emptyList())
        }
    }
    failures += heroResults.failures
    val heroes = heroResults.heroes
    val placeholders = heroes.values.count { it.source == HeroSource.PLACEHOLDER }
    if (placeholders > 0) warnings += "$placeholders placeholder image(s) used: no image API key is set"

    // Stages 5 to 7: compose, check, save.
    val (creatives, composeTime) = measureTimedValue {
        if (flags.isEmpty()) composeCreatives(brief, config, messages, heroes, failures, warnings) else emptyList()
    }

    val sources = heroes.values.map { it.source }
    val report = RunReport(
        campaignId = brief.campaignId,
        generator = config.generator.id,
        heroMode = config.heroMode,
        startedAt = startedAt.toString(),
        durationMs = runStart.elapsedNow().inWholeMilliseconds,
        heroMs = heroTime.inWholeMilliseconds,
        composeMs = composeTime.inWholeMilliseconds,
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
