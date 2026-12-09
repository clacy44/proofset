package io.github.clacy44.creative.pipeline.hero

import io.github.clacy44.creative.pipeline.events.PipelineEvent
import io.github.clacy44.creative.pipeline.generate.ImageGenerator
import io.github.clacy44.creative.pipeline.generate.ReferenceImage
import io.github.clacy44.creative.pipeline.model.AspectRatio
import io.github.clacy44.creative.pipeline.model.Brand
import io.github.clacy44.creative.pipeline.model.Brief
import io.github.clacy44.creative.pipeline.model.Product
import io.github.clacy44.creative.pipeline.storage.Storage
import kotlin.time.TimeSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

// Generation is the slow, rate-limited step, so only a few heroes are resolved at once.
private const val MAX_CONCURRENT_HEROES = 3

/**
 * Every hero resolved, keyed by product id and generation shape, plus one failure line for each that could not be and
 * the [warnings] a person should know, such as a reference photo that the chosen generator could not use.
 */
class HeroResults(
    val heroes: Map<Pair<String, AspectRatio>, Hero>,
    val failures: List<String>,
    val warnings: List<String>
)

private sealed interface HeroOutcome {
    class Resolved(
        val product: Product,
        val shape: AspectRatio,
        val hero: Hero,
        val referenceUnused: Boolean
    ) : HeroOutcome

    class Failed(val failure: String) : HeroOutcome
}

/**
 * Stage 4 for the whole brief: one hero per product and generation shape, at most three at a time. This is the only
 * place the tool does work in parallel. A hero that fails is returned as a failure line and reported as an event, never
 * thrown, so one product failing does not stop the others. Each hero reports to [events] when it starts, before the
 * asset-library lookup so that its prompt is known whatever the source turns out to be, and again when it is resolved
 * or fails; the callback may be called from several threads. [shapes], when given, is the set of generation shapes to
 * resolve for every product, and replaces the one worked out from the brief's aspectRatios and the hero [mode]; a shape
 * not in it is not looked up and not generated. A product with no reference photograph is generated from [logo], the
 * brand's logo, when there is one and the generator can use a reference: the logo is attached and the prompt asks for
 * it on the packaging. A product with its own photograph, and a generator that takes no reference, are as they were.
 */
suspend fun resolveHeroes(
    brief: Brief,
    brand: Brand,
    mode: HeroMode,
    assets: Storage,
    generator: ImageGenerator,
    events: (PipelineEvent) -> Unit = {},
    shapes: Set<AspectRatio>? = null,
    logo: ReferenceImage? = null
): HeroResults {
    suspend fun resolveOne(product: Product, shape: AspectRatio): HeroOutcome =
        try {
            val hasReference = hasReference(product, assets)
            val withPhoto = hasReference && generator.usesReference
            val withLogo = !hasReference && logo != null && generator.usesReference

            val reference = when {
                withPhoto -> PromptReference.PHOTO
                withLogo -> PromptReference.LOGO
                else -> PromptReference.NONE
            }

            val prompt = heroPrompt(product, brief, brand, shape, reference)
            val startedEvent = PipelineEvent.HeroStarted(
                productId = product.id,
                shape = shape.label,
                generator = generator.id,
                prompt = prompt,
                withReference = reference != PromptReference.NONE
            )
            events(startedEvent)

            val started = TimeSource.Monotonic.markNow()
            val hero = resolveHero(
                product = product,
                shape = shape,
                prompt = prompt,
                assets = assets,
                generator = generator,
                withReference = withPhoto,
                logo = logo.takeIf { withLogo }
            )
            val resolvedEvent = PipelineEvent.HeroResolved(
                productId = product.id,
                shape = shape.label,
                source = hero.source,
                fromReference = hero.fromReference,
                key = hero.key,
                ms = started.elapsedNow().inWholeMilliseconds
            )
            events(resolvedEvent)

            val referenceUnused = hasReference && !generator.usesReference && hero.source != HeroSource.SUPPLIED

            HeroOutcome.Resolved(product, shape, hero, referenceUnused)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val failure = "product ${product.id} (${shape.label}): ${e.message}"
            events(PipelineEvent.HeroFailed(product.id, shape.label, e.message ?: e.toString()))

            HeroOutcome.Failed(failure)
        }

    val derived = brief.aspectRatios
        .map { generationShape(it, mode) }
        .distinct()
    val wanted = shapes?.toList() ?: derived
    val limit = Semaphore(MAX_CONCURRENT_HEROES)

    // The coroutines share nothing: each returns its outcome, and the results are sorted out here once all have
    // finished.
    val outcomes = coroutineScope {
        brief.products.flatMap { product ->
            wanted.map { shape -> async(Dispatchers.IO) { limit.withPermit { resolveOne(product, shape) } } }
        }.awaitAll()
    }

    val heroes = outcomes.filterIsInstance<HeroOutcome.Resolved>().associate { (it.product.id to it.shape) to it.hero }
    val failures = outcomes.filterIsInstance<HeroOutcome.Failed>().map { it.failure }

    // One warning per product, however many shapes it has.
    val warnings = outcomes
        .asSequence()
        .filterIsInstance<HeroOutcome.Resolved>()
        .filter { it.referenceUnused }
        .map { it.product.id }
        .distinct()
        .map { "product $it: the reference photo was not used, as the ${generator.id} generator cannot take one" }
        .toList()

    return HeroResults(heroes, failures, warnings)
}
