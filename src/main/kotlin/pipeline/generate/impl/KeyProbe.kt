package io.github.clacy44.creative.pipeline.generate.impl

import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

// The two model listings that prove a key is accepted without making anything, as read on 2026-12-07 (the pages are the
// authority, not these notes):
//   Gemini models.list, GET /v1beta/models with the pageSize query parameter, the reply holds a "models" array:   https://aistudio.google.com/api-reference/models/list-models
//   OpenAI list models, GET https://api.openai.com/v1/models with an Authorization bearer header, the reply is {"object": "list", "data": [...]}:
//                                                                                                                 https://developers.openai.com/api/reference/resources/models/methods/list
// Not stated by those pages, and so inferred, not read: that the Gemini listing accepts the key in the x-goog-api-key
// header (its page shows the key as a "key" query parameter; this code never puts a key in a URL, and the header is the
// one the studio's own Gemini calls carry), and the shape of either provider's error reply for a key it refuses (the
// code word of a refusal is read from error.details[].reason and error.status for Gemini and from error.code and
// error.type for OpenAI, and left out of the sentence when it is not there).

/** The Gemini model listing, one model to a page: it lists models, makes nothing and costs no generation. */
const val GEMINI_MODELS_URL = "https://generativelanguage.googleapis.com/v1beta/models?pageSize=1"

/** The OpenAI model listing. */
const val OPENAI_MODELS_URL = "https://api.openai.com/v1/models"

/** How long a key check waits for the provider: one try and no more. */
val KEY_CHECK_TIMEOUT: Duration = 10.seconds

/** The largest reply of a key check that is read, in bytes. */
const val MAX_KEY_CHECK_REPLY_BYTES = 256L * 1024

private const val OPENAI_NAME = "OpenAI"

/**
 * Asks Gemini for one model with [apiKey]; the reply says whether the key is accepted. A timeout is thrown, a missing
 * reply is status 0.
 */
suspend fun probeGeminiKey(apiKey: String): HttpReply =
    getJson(GEMINI_MODELS_URL, mapOf("x-goog-api-key" to apiKey), GEMINI, MAX_KEY_CHECK_REPLY_BYTES, KEY_CHECK_TIMEOUT)

/**
 * Asks OpenAI for its models with [apiKey]; the reply says whether the key is accepted. A timeout is thrown, a missing
 * reply is status 0.
 */
suspend fun probeOpenAiKey(apiKey: String): HttpReply =
    getJson(
        OPENAI_MODELS_URL,
        mapOf("Authorization" to "Bearer $apiKey"),
        OPENAI_NAME,
        MAX_KEY_CHECK_REPLY_BYTES,
        KEY_CHECK_TIMEOUT
    )
