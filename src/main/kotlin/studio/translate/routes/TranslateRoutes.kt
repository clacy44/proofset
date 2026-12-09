package io.github.clacy44.creative.studio.translate.routes

import io.github.clacy44.creative.pipeline.generate.LayoutCallFacts
import io.github.clacy44.creative.pipeline.localize.BASE_LANGUAGE
import io.github.clacy44.creative.pipeline.localize.isEnglish
import io.github.clacy44.creative.pipeline.translate.CopyField
import io.github.clacy44.creative.pipeline.translate.FieldOutcome
import io.github.clacy44.creative.pipeline.translate.TranslationRequest
import io.github.clacy44.creative.pipeline.translate.TranslationResult
import io.github.clacy44.creative.studio.StudioApp
import io.github.clacy44.creative.studio.api.ApiException
import io.github.clacy44.creative.studio.api.badRequest
import io.github.clacy44.creative.studio.api.receiveBody
import io.github.clacy44.creative.studio.api.requireLocale
import io.github.clacy44.creative.studio.api.requireSlug
import io.github.clacy44.creative.studio.keys.holdsKey
import io.github.clacy44.creative.studio.translate.model.TranslateRequest
import io.github.clacy44.creative.studio.translate.model.TranslateResponse
import io.github.clacy44.creative.studio.translate.model.TranslateUsage
import io.github.clacy44.creative.studio.translate.model.TranslateWords
import io.github.clacy44.creative.studio.translate.model.TranslatedField
import io.ktor.http.HttpStatusCode
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.post
import io.ktor.server.routing.route

/**
 * The most characters of any one text of a translation request: the words of a brief are short, and each one is sent to
 * the provider.
 */
private const val MAX_TEXT = 500

/** The most product names a translation request may carry. */
private const val MAX_NAMES = 20

/**
 * Writing a campaign's words in another language with the model. POST /translations takes the words as the form holds
 * them (saved or not), asks the translator, and answers the fields that passed every check, each field that did not
 * with the reason, the time the call took and the usage counts the provider returned. It changes nothing in the
 * workspace: the person edits and saves the words like any other. Every mistake a request can contain, and a server
 * with no key to ask with, is answered before anything is sent.
 */
fun Route.translateRoutes(app: StudioApp) {
    route("/translations") {
        post {
            val request = call.receiveBody<TranslateRequest>()
            val brandId = requireSlug("brandId", request.brandId)
            val brand = app.brands.requireBrand(brandId)
            val locale = requireLocale(request.targetLocale, "targetLocale")
            if (isEnglish(locale)) {
                throw badRequest("English is the base language of a campaign, so there is nothing to write it from.")
            }

            val source = wordsOf(request.source)
            if (source.isEmpty()) {
                throw badRequest("There are no words in English to write from. Write the headline first.")
            }

            val translator = app.providerService.translatorFor()
            requireFit(app, request)

            val meta = app.brands.readMeta(brandId)
            val tone = listOf(meta?.voice, meta?.tone)
                .mapNotNull { it?.trim()?.takeIf(String::isNotEmpty) }
                .joinToString(". ")
            val names = (listOf(brand.name) + request.productNames)
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .distinctBy { it.lowercase() }
            val asked = TranslationRequest(
                source = source,
                sourceLocale = BASE_LANGUAGE,
                targetLocale = locale,
                region = request.region.trim(),
                audience = request.audience.trim(),
                tone = tone,
                namesToKeep = names,
                wordsToAvoid = (brand.prohibitedWords + brand.prohibitedWordsByLocale[locale].orEmpty()).distinct()
            )

            val answer = answerOf(
                app = app,
                locale = locale,
                provider = translator.id,
                model = translator.model,
                result = translator.translate(asked)
            )
            call.respond(answer)
        }
    }
}

/**
 * The fields of [words] that hold text, as the model is asked for them: the single lines trimmed, the badge as its
 * non-blank lines.
 */
private fun wordsOf(words: TranslateWords): Map<CopyField, List<String>> = buildMap {
    fun one(field: CopyField, text: String) = text
        .trim()
        .takeIf { it.isNotEmpty() }
        ?.let { put(field, listOf(it)) }

    one(CopyField.HEADLINE, words.headline)
    one(CopyField.EYEBROW, words.eyebrow)
    one(CopyField.SUBHEADLINE, words.subheadline)
    one(CopyField.CTA, words.cta)
    one(CopyField.LEGAL, words.legal)
    words.badge
        .map { it.trim() }
        .filter { it.isNotEmpty() }
        .takeIf { it.isNotEmpty() }
        ?.let { put(CopyField.BADGE, it) }
}

/**
 * Refuses a request that is too large, or that holds something that looks like a secret key (it would be sent to the
 * provider): nothing is sent.
 */
private fun requireFit(app: StudioApp, request: TranslateRequest) {
    val words = request.source
    val texts = buildList {
        addAll(listOf(words.headline, words.eyebrow, words.subheadline, words.cta, words.legal))
        addAll(words.badge)
        add(request.region)
        add(request.audience)
        addAll(request.productNames)
    }

    val longest = texts.maxOf { it.length }
    if (longest > MAX_TEXT) {
        throw badRequest("Each text may have at most $MAX_TEXT characters; the longest has $longest.")
    }

    if (words.badge.size > CopyField.BADGE.lines) {
        throw badRequest("A badge may have at most ${CopyField.BADGE.lines} lines; this one has ${words.badge.size}.")
    }
    if (request.productNames.size > MAX_NAMES) {
        val count = request.productNames.size
        throw badRequest("A translation request may name at most $MAX_NAMES products; this one names $count.")
    }
    if (texts.any { holdsKey(it, app.providerService.secretValues()) }) {
        throw badRequest("The words hold something that looks like a secret key, so nothing was sent to the provider.")
    }
}

/**
 * The answer for [result]: the fields and the measured numbers of a written one; for any other, the refusal in the
 * sentence a person may read.
 */
private fun answerOf(
    app: StudioApp,
    locale: String,
    provider: String,
    model: String,
    result: TranslationResult
): TranslateResponse = when (result) {
    is TranslationResult.Written -> TranslateResponse(
        locale = locale,
        provider = provider,
        model = model,
        elapsedMs = result.elapsed.inWholeMilliseconds,
        fields = fieldsOf(app, result),
        usage = usageOf(result.facts)
    )
    is TranslationResult.Declined -> {
        val reason = result.reason?.let { ": " + it.trimEnd('.') } ?: ""
        throw ApiException(
            HttpStatusCode.UnprocessableEntity,
            "translation_declined",
            "Gemini would not write these words" + reason + ". Change the words, or write them yourself."
        )
    }
    is TranslationResult.Unusable -> {
        val sentence = result.sentence.trimEnd('.').replaceFirstChar { it.lowercase() }
        throw ApiException(
            HttpStatusCode.BadGateway,
            "provider_failed",
            "Gemini's answer could not be used: " + sentence + ". Nothing was written; try again."
        )
    }
    is TranslationResult.RateLimited -> throw ApiException(
        HttpStatusCode.TooManyRequests,
        "rate_limited",
        "Gemini is limiting this account right now (HTTP 429). Wait a minute, then try again."
    )
    is TranslationResult.TimedOut -> throw ApiException(
        HttpStatusCode.GatewayTimeout,
        "provider_timeout",
        "Gemini did not answer in ${result.limit.inWholeSeconds} s. Nothing was written; try again."
    )
    is TranslationResult.Failed -> throw ApiException(
        HttpStatusCode.BadGateway,
        "provider_failed",
        result.sentence.trimEnd('.') + ". Nothing was written; try again."
    )
}

/**
 * The outcome of each field, by the API's name for it: a field whose words hold a key is left out like any field that
 * failed a check.
 */
private fun fieldsOf(app: StudioApp, result: TranslationResult.Written): Map<String, TranslatedField> =
    result.fields.entries.associate { (field, outcome) ->
        field.key to when (outcome) {
            is FieldOutcome.Written -> {
                val holdsSecret = outcome.lines.any { holdsKey(it, app.providerService.secretValues()) }
                if (holdsSecret) {
                    TranslatedField(problem = "It held something that looks like a secret key.")
                } else {
                    TranslatedField(lines = outcome.lines)
                }
            }
            is FieldOutcome.Failed -> TranslatedField(problem = outcome.problem)
        }
    }

/** The counts the provider reported, or null when it reported none of them. */
private fun usageOf(facts: LayoutCallFacts): TranslateUsage? {
    val usage = TranslateUsage(
        inputTokens = facts.inputTokens,
        outputTokens = facts.outputTokens,
        thoughtTokens = facts.thoughtTokens,
        totalTokens = facts.totalTokens
    )
    val counts = listOf(usage.inputTokens, usage.outputTokens, usage.thoughtTokens, usage.totalTokens)

    return usage.takeIf { counts.any { count -> count != null } }
}
