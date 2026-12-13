package io.github.clacy44.creative.studio.design.layout

import io.github.clacy44.creative.pipeline.template.plan.model.LayoutPlan
import io.github.clacy44.creative.studio.api.badRequest
import io.github.clacy44.creative.studio.api.notFound
import io.github.clacy44.creative.studio.design.BRIEF_HOLDS_KEY_SENTENCE
import io.github.clacy44.creative.studio.design.library.unreadable
import io.github.clacy44.creative.studio.design.model.GenerateLayoutsRequest
import io.github.clacy44.creative.studio.design.store.LayoutLookup
import io.github.clacy44.creative.studio.design.store.LayoutStore
import io.github.clacy44.creative.studio.design.store.isMadeLayoutId
import io.github.clacy44.creative.studio.keys.SecretSource
import io.github.clacy44.creative.studio.keys.holdsKey

/** What a request for layouts is checked against before a job is queued: the stored layouts and the configured secrets. */
internal class RequestChecks(
    private val layouts: LayoutStore,
    private val secretSource: SecretSource
) {

    /** The direction as it will be sent (trimmed; null when blank), after the request's own mistakes are refused. */
    fun checkRequest(request: GenerateLayoutsRequest, count: Int): String? {
        if (count !in 1..MAX_LAYOUT_COUNT)
            throw badRequest("The \"count\" must be 1 to $MAX_LAYOUT_COUNT, but is $count.")

        val direction = request.direction?.trim()?.takeIf { it.isNotEmpty() }

        if (direction != null) {
            // The direction is kept in the job and in every layout made from it, and is sent to the provider: no key
            // goes into it. The rule is the gate's own (holdsKey), so a hyphenated phrase with no digit is a direction.
            when (directionFault(direction, secretSource.secretValues())) {
                DirectionFault.TOO_LONG -> throw badRequest(
                    "The \"direction\" must be at most $MAX_DIRECTION_LENGTH characters, but has ${direction.length}."
                )
                DirectionFault.NOT_ONE_LINE -> throw badRequest("The \"direction\" must be one line of plain text.")
                DirectionFault.HOLDS_KEY -> throw badRequest(
                    "The \"direction\" holds something that looks like a secret key."
                )
                null -> {}
            }
        }

        request.fromLayoutId?.let { id ->
            if (!isMadeLayoutId(id))
                throw badRequest("The \"fromLayoutId\" is not the id of a made layout.")

            if (layouts.lookup(id) == LayoutLookup.Missing)
                throw noLayout(id)
        }

        return direction
    }

    private fun noLayout(id: String) = notFound("There is no layout \"$id\".")

    /**
     * The plan of the layout [id] to revise, of any status, for a campaign of [brandId]: another brand's is none, and a
     * file that cannot be read is the 422 every route gives.
     */
    fun revisionSource(id: String, brandId: String): LayoutPlan = when (val found = layouts.lookup(id)) {
        LayoutLookup.Missing -> throw noLayout(id)
        is LayoutLookup.Unreadable -> {
            val ofOtherBrand = found.layout != null && found.layout.provenance.brandId != brandId

            throw if (ofOtherBrand) noLayout(id) else unreadable(found)
        }
        is LayoutLookup.Found -> when {
            found.layout.provenance.brandId != brandId -> throw noLayout(id)
            // The plan goes to the model in the request, and a design stored before the present key was configured may
            // hold it: the brief's own refusal.
            holdsKey(found.layout.plan.toString(), secretSource.secretValues()) -> throw badRequest(BRIEF_HOLDS_KEY_SENTENCE)
            else -> found.accepted.plan
        }
    }
}
