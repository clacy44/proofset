package io.github.clacy44.creative.studio.activity

import io.github.clacy44.creative.studio.activity.model.JobOrigin
import io.github.clacy44.creative.studio.activity.model.JobSurface

private const val MAX_PATH_LENGTH = 512
private val pathPattern = Regex("/campaigns/[A-Za-z0-9._~/?=&-]*")
private val originLayerPattern = Regex("[A-Za-z0-9_.:-]{1,100}")
private val purposes = setOf("hero", "product", "background")
private val wells = setOf("product", "backdrop")
private val surfacesWithPurpose = setOf(JobSurface.PICTURES_SHEET, JobSurface.EDITOR_REPLACE, JobSurface.EDITOR_ADD)

/**
 * The sentence that says why [origin] cannot be kept for a job of the campaign [campaignId], or null when it can: the
 * path stays inside that campaign's own pages and holds no percent sign at all (the page builds these paths from plain
 * ids and never encodes them, so an encoded dot segment or an encoded separator is refused, like any other path that is
 * not a place of the studio), and each of layerId, purpose and well is present exactly when the surface uses it and holds
 * one of its known values.
 */
fun originProblem(origin: JobOrigin, campaignId: String): String? = pathProblem(origin.path, campaignId)
    ?: layerProblem(origin)
    ?: purposeProblem(origin)
    ?: wellProblem(origin)

private fun pathProblem(path: String, campaignId: String): String? {
    val own = "/campaigns/$campaignId"

    return when {
        path.length !in 1..MAX_PATH_LENGTH -> "The origin's \"path\" must be 1 to $MAX_PATH_LENGTH characters."
        '%' in path -> "The origin's \"path\" must not hold a percent sign."
        !pathPattern.matches(path) -> "The origin's \"path\" must be an address inside the studio that starts with /campaigns/."
        "//" in path || ".." in path -> "The origin's \"path\" must not hold \"//\" or \"..\"."
        path != own && !path.startsWith("$own/") && !path.startsWith("$own?") ->
            "The origin's \"path\" must be an address of the campaign the job belongs to."
        else -> null
    }
}

private fun layerProblem(origin: JobOrigin): String? {
    val layerId = origin.layerId
    val needed = origin.surface == JobSurface.EDITOR_REPLACE

    return when {
        needed && layerId == null -> "The origin of a replaced picture needs a \"layerId\"."
        !needed && layerId != null -> "Only the origin of a replaced picture has a \"layerId\"."
        layerId != null && !originLayerPattern.matches(layerId) -> "The origin's \"layerId\" is not valid."
        else -> null
    }
}

private fun purposeProblem(origin: JobOrigin): String? {
    val purpose = origin.purpose
    val needed = origin.surface in surfacesWithPurpose

    return when {
        needed && purpose == null -> "The origin of a picture sheet needs a \"purpose\"."
        !needed && purpose != null -> "Only the origin of a picture sheet has a \"purpose\"."
        purpose != null && purpose !in purposes -> "The origin's \"purpose\" must be hero, product or background."
        else -> null
    }
}

private fun wellProblem(origin: JobOrigin): String? {
    val well = origin.well
    val needed = origin.surface == JobSurface.PICTURES_SHEET

    return when {
        needed && well == null -> "The origin of the product pictures sheet needs a \"well\"."
        !needed && well != null -> "Only the origin of the product pictures sheet has a \"well\"."
        well != null && well !in wells -> "The origin's \"well\" must be product or backdrop."
        else -> null
    }
}
