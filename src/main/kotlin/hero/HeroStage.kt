package io.github.clacy44.creative.hero

import io.github.clacy44.creative.generate.ImageGenerator
import io.github.clacy44.creative.model.AspectRatio
import io.github.clacy44.creative.model.Brand
import io.github.clacy44.creative.model.Brief
import io.github.clacy44.creative.model.Product
import io.github.clacy44.creative.storage.Storage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

// Generation is the slow, rate-limited step, so only a few heroes are resolved at once.
private const val MAX_CONCURRENT_HEROES = 3

/** Every hero resolved, keyed by product id and generation shape, plus one failure line for each that could not be. */
class HeroResults(val heroes: Map<Pair<String, AspectRatio>, Hero>, val failures: List<String>)

private sealed interface HeroOutcome
private class Resolved(val product: Product, val shape: AspectRatio, val hero: Hero) : HeroOutcome
private class Failed(val failure: String) : HeroOutcome

/**
 * Stage 4 for the whole brief: one hero per product and generation shape, at most three at a time. This is the only
 * place the tool does work in parallel. A hero that fails is logged and returned as a failure line, never thrown,
 * so one product failing does not stop the others.
 */
suspend fun resolveHeroes(
    brief: Brief,
    brand: Brand,
    mode: HeroMode,
    assets: Storage,
    generator: ImageGenerator,
    log: (String) -> Unit,
): HeroResults {
    suspend fun resolveOne(product: Product, shape: AspectRatio): HeroOutcome =
        try {
            val prompt = heroPrompt(product, brief, brand, shape)
            val hero = resolveHero(product, shape, prompt, assets, generator)
            log("hero ${product.id} ${shape.label}: ${hero.source}")
            Resolved(product, shape, hero)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val failure = "product ${product.id} (${shape.label}): ${e.message}"
            log(failure)
            Failed(failure)
        }

    val shapes = brief.aspectRatios.map { generationShape(it, mode) }.distinct()
    val limit = Semaphore(MAX_CONCURRENT_HEROES)
    // The coroutines share nothing: each returns its outcome, and the results are sorted out here once all have finished.
    val outcomes = coroutineScope {
        brief.products.flatMap { product ->
            shapes.map { shape -> async(Dispatchers.IO) { limit.withPermit { resolveOne(product, shape) } } }
        }.awaitAll()
    }
    val heroes = outcomes.filterIsInstance<Resolved>().associate { (it.product.id to it.shape) to it.hero }
    return HeroResults(heroes, outcomes.filterIsInstance<Failed>().map { it.failure })
}
