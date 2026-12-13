package io.github.clacy44.creative.pipeline.hero

import io.github.clacy44.creative.pipeline.template.HeroSubject
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.heroSubject
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.measurePicture

/**
 * Where the product is in a run's hero photograph, so that the layout is built with the product's place known, as the
 * design's proof measured it. A run is handed one; null says that nothing is known, and the document is then built as it
 * always was.
 */
fun interface HeroSubjectLookup {
    /** The subject of [hero]'s photograph, or null when the product's place is not known. Never asked of a placeholder. */
    fun subjectOf(hero: Hero): HeroSubject?
}

/**
 * The lookup of a run with no studio: a pack shot's subject is measured from its pixels ([measurePicture]), and a scene
 * has none, because nothing here can locate the product in it.
 */
val measuredHeroSubjects = HeroSubjectLookup { hero -> measurePicture(hero.image).heroSubject() }
