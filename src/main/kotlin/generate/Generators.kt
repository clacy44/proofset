package io.github.clacy44.creative.generate

private const val GEMINI_KEY_VARIABLE = "GEMINI_API_KEY"
private const val GEMINI_MODEL_VARIABLE = "GEMINI_IMAGE_MODEL"

/**
 * Picks the image generator for a run. [name] is the --generator flag, or null when it was not given, in which
 * case Gemini is used if [env] holds a key and the placeholder otherwise. [env] is a parameter so tests can fake it.
 * Throws [IllegalArgumentException] when Gemini is asked for without a key.
 */
fun chooseGenerator(name: String?, env: Map<String, String>): ImageGenerator {
    val apiKey = nonBlank(env, GEMINI_KEY_VARIABLE)
    val model = nonBlank(env, GEMINI_MODEL_VARIABLE) ?: DEFAULT_GEMINI_IMAGE_MODEL
    return when (name) {
        "placeholder" -> PlaceholderImageGenerator()
        "gemini" -> geminiImageGenerator(
            requireNotNull(apiKey) { "the $GEMINI_KEY_VARIABLE environment variable is needed for --generator gemini" },
            model,
        )
        null -> if (apiKey == null) PlaceholderImageGenerator() else geminiImageGenerator(apiKey, model)
        else -> throw IllegalArgumentException("unknown generator \"$name\"")
    }
}

private fun nonBlank(env: Map<String, String>, name: String): String? = env[name]?.takeIf { it.isNotBlank() }
