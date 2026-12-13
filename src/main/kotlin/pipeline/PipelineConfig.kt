package io.github.clacy44.creative.pipeline

import io.github.clacy44.creative.pipeline.events.PipelineEvent
import io.github.clacy44.creative.pipeline.format.Format
import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.generate.ImageGenerator
import io.github.clacy44.creative.pipeline.hero.Hero
import io.github.clacy44.creative.pipeline.hero.HeroMode
import io.github.clacy44.creative.pipeline.hero.HeroSubjectLookup
import io.github.clacy44.creative.pipeline.hero.measuredHeroSubjects
import io.github.clacy44.creative.pipeline.model.AspectRatio
import io.github.clacy44.creative.pipeline.model.BrandKit
import io.github.clacy44.creative.pipeline.render.ImageSource
import io.github.clacy44.creative.pipeline.render.color.BrandTokens
import io.github.clacy44.creative.pipeline.render.color.brandTokens
import io.github.clacy44.creative.pipeline.render.text.FontRegistry
import io.github.clacy44.creative.pipeline.render.text.bundledFonts
import io.github.clacy44.creative.pipeline.storage.Storage
import io.github.clacy44.creative.pipeline.template.ContentSource
import io.github.clacy44.creative.pipeline.template.Template
import io.github.clacy44.creative.pipeline.template.defaultContentSource

/**
 * Everything a run needs besides the brief. Everything after [heroMode] is optional, so a caller that wants the plain
 * behavior passes the first five: the brand's own [template], the default set of [formats], [content] from the brand's
 * adCopy, the bundled [fonts], the brand's [tokens], and no pictures beyond the run's own. [images] is asked last,
 * after the run's own heroes and the brand's logos. [heroRef] names the picture a hero layer shows; [events] hears what
 * the run does as it goes and may be called from several threads. [heroSubjects] says where the product is in each hero
 * photograph, so that a creative is drawn as the design's proof measured it; by default a pack shot's is measured from
 * its pixels and nothing is known of a scene.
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
    val heroRef: (productId: String, shape: AspectRatio, hero: Hero) -> String =
        { productId, shape, _ -> "hero/$productId/" + shape.folder },
    val events: (PipelineEvent) -> Unit = {},
    val heroSubjects: HeroSubjectLookup = measuredHeroSubjects
)

/** [this] with [template] as its template and every other field as it is. */
internal fun PipelineConfig.withTemplate(template: Template): PipelineConfig = PipelineConfig(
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
    heroSubjects = heroSubjects
)
