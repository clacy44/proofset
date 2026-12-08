package io.github.clacy44.creative.pipeline.template.plan.prompt

import io.github.clacy44.creative.pipeline.format.Format
import io.github.clacy44.creative.pipeline.render.color.BrandTokens
import io.github.clacy44.creative.pipeline.template.plan.compiler.number
import io.github.clacy44.creative.pipeline.template.plan.concept.PlanConcept

/** A product the campaign is for. */
class PlanProduct(
    val name: String,
    val description: String
)

/** What the worked example of a request is, which decides the sentence that is printed over it. */
enum class ExampleKind {
    /** The plan that shows the format only: the family has no design to show. */
    FORMAT_ONLY,

    /** The studio's plain built-in design of the family, as a plan. */
    BUILT_IN_DESIGN,

    /** The family's finished worked plan (a file under /layouts/worked). */
    FINISHED_DESIGN,

    /** The plan of a studio design system (a file under /layouts/systems): the candidate's target look. */
    SYSTEM_DESIGN,
}

/**
 * What the model is told about one campaign. Nothing here is a studio type: the caller fills it from its own campaign
 * and brand. [direction] is a person's wish for the composition, [voice] is how the brand speaks, [guidelines] are the
 * brand's own rules for its advertising and [objective] is what the campaign is for, all free text; each is left out of
 * the text when it is null or blank. [revises] is the plan of a layout the person wants changed, as the studio stored
 * it: with it the text holds that plan and the direction, asks for one complete new plan, and has no concept or worked
 * example (a candidate that keeps what a layout has is not asked to be another family). [concept] is what this
 * candidate is asked to make, [others] are the concepts of the other candidates of the request, [number] and [of] say
 * which candidate this is, [example] is the worked example as compact text ([exampleKind] says what it is: the plan
 * that shows the format only, the family's built-in design, or the family's finished worked plan), [pictures] are the
 * facts about each product's photograph, and [badge] holds the campaign's badge words in the language of its market.
 */
class PlanBrief(
    val brandName: String,
    val voice: String?,
    val tokens: BrandTokens,
    val message: String,
    val cta: String?,
    val eyebrow: String?,
    val legalRequired: Boolean,
    val products: List<PlanProduct>,
    val audience: String,
    val region: String,
    val languages: List<String>,
    val formats: List<Format>,
    val concept: PlanConcept? = null,
    val direction: String? = null,
    val guidelines: String? = null,
    val objective: String? = null,
    val revises: String? = null,
    val others: List<PlanConcept> = emptyList(),
    val number: Int = 1,
    val of: Int = 1,
    val example: String? = null,
    val exampleKind: ExampleKind = ExampleKind.FORMAT_ONLY,
    val pictures: List<PlanPictureNote> = emptyList(),
    val badge: List<String> = emptyList()
)

/**
 * What the model is told of the photograph of one product. [product] counts from 1. [attached] is the number of the
 * picture that goes with the text (null when none does), [width] and [height] are the photograph's size in pixels (null
 * when the product has no photograph yet), and [facts] are the sentences that say what the studio measured in it,
 * written by the picture rules. [overLimit] is true for a product that has a photograph that the studio neither sends
 * nor measures, because the request already holds as many photographs as it takes.
 */
class PlanPictureNote(
    val product: Int,
    val attached: Int?,
    val width: Int?,
    val height: Int?,
    val facts: List<String> = emptyList(),
    val overLimit: Boolean = false
)

/** The most photographs that go with a request: the first products that have one. */
const val MAX_PROMPT_PICTURES = 3
