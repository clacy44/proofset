package io.github.clacy44.creative.studio.api

import io.github.clacy44.creative.pipeline.model.ProblemKind
import io.github.clacy44.creative.pipeline.document.layerIdPattern
import io.github.clacy44.creative.pipeline.model.isWindowsDeviceName
import io.github.clacy44.creative.pipeline.model.slugPattern
import io.ktor.server.application.ApplicationCall
import java.util.concurrent.ConcurrentHashMap

// G.3: identifiers are checked here, before any use; a failure is a 400 that names the parameter.
private val localePattern = Regex("[A-Za-z]{2,3}(-[A-Za-z0-9]{2,8}){0,2}")
private val prefixedIdPatterns = ConcurrentHashMap<String, Regex>()

/** The scales a picture or a sprite may be drawn at. */
internal val renderScales = listOf(0.25, 0.5, 1.0, 2.0)

/**
 * The sentence for a parameter that is not valid; the one wording of it, for [reject] and for callers that attach a
 * field to it.
 */
fun parameterProblem(name: String, value: String?): String =
    "The \"$name\" parameter is not valid" + if (value.isNullOrEmpty()) " (it is missing)." else "."

private fun reject(name: String, value: String?): Nothing = throw badRequest(parameterProblem(name, value))

/**
 * Why [requireSlug] would refuse [value], or null when it would not: INVALID for a wrong shape, RESERVED for a device
 * name.
 */
fun slugProblem(value: String?): ProblemKind? = when {
    value == null || value.length > 64 || !slugPattern.matches(value) -> ProblemKind.INVALID
    isWindowsDeviceName(value) -> ProblemKind.RESERVED
    else -> null
}

/** True when [requireLocale] would accept [value]. */
fun isLocaleTag(value: String?): Boolean = value != null && localePattern.matches(value)

/** True when [requirePrefixedId] would accept [value]. */
fun isPrefixedId(value: String?, prefix: String): Boolean =
    value != null && prefixedIdPatterns.getOrPut(prefix) { Regex("${prefix}_[a-z0-9]{12}") }.matches(value)

/**
 * Brand, campaign, product and format ids: lowercase words joined by hyphens, at most 64, and not a Windows device
 * name.
 */
fun requireSlug(name: String, value: String?): String {
    if (value == null || slugProblem(value) != null)
        reject(name, value)

    return value
}

/** Asset, job, export and run ids: the prefix for the kind, an underscore and twelve lowercase letters or digits. */
fun requirePrefixedId(name: String, value: String?, prefix: String): String {
    if (value == null || !isPrefixedId(value, prefix))
        reject(name, value)

    return value
}

fun requireAssetId(value: String?, name: String = "assetId") = requirePrefixedId(name, value, "ast")
fun requireJobId(value: String?, name: String = "jobId") = requirePrefixedId(name, value, "job")
fun requireExportId(value: String?, name: String = "exportId") = requirePrefixedId(name, value, "exp")
fun requireRunId(value: String?, name: String = "runId") = requirePrefixedId(name, value, "run")

/** A locale such as en or es-MX. */
fun requireLocale(value: String?, name: String = "locale"): String {
    if (value == null || !isLocaleTag(value))
        reject(name, value)

    return value
}

fun requireLayerId(value: String?, name: String = "layerId"): String {
    if (value == null || !layerIdPattern.matches(value))
        reject(name, value)

    return value
}

/** The render scale of a query: one of 0.25, 0.5, 1 or 2; absent means 1. */
fun requireScale(value: String?, name: String = "scale"): Double {
    if (value == null)
        return 1.0

    return value.toDoubleOrNull()?.takeIf { it in renderScales } ?: reject(name, value)
}

/** A path parameter read and validated in one step, for example `call.slug("campaignId")`. */
fun ApplicationCall.slug(name: String): String = requireSlug(name, parameters[name])
fun ApplicationCall.assetId(name: String = "assetId"): String = requireAssetId(parameters[name], name)
fun ApplicationCall.locale(name: String = "locale"): String = requireLocale(parameters[name], name)
