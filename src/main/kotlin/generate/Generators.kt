package io.github.clacy44.creative.generate

private const val GEMINI_KEY_VARIABLE = "GEMINI_API_KEY"
private const val GEMINI_MODEL_VARIABLE = "GEMINI_IMAGE_MODEL"
private const val OPENAI_KEY_VARIABLE = "OPENAI_API_KEY"
private const val OPENAI_MODEL_VARIABLE = "OPENAI_IMAGE_MODEL"

/** The values of --generator, in the order --help lists them. */
enum class GeneratorName(val flag: String) { GEMINI("gemini"), OPENAI("openai"), PLACEHOLDER("placeholder") }

/**
 * Picks the image generator for a run. [name] is the --generator flag, or null when it was not given, in which
 * case Gemini is used if its key is set in [env], else OpenAI if its key is set, else the placeholder. [env] is a
 * parameter so tests can fake it. Throws [IllegalArgumentException] when a provider is asked for without its key.
 */
fun chooseGenerator(name: GeneratorName?, env: Map<String, String>): ImageGenerator = when (name) {
    GeneratorName.GEMINI -> gemini(env) ?: missingKey(GEMINI_KEY_VARIABLE, name)
    GeneratorName.OPENAI -> openAi(env) ?: missingKey(OPENAI_KEY_VARIABLE, name)
    GeneratorName.PLACEHOLDER -> PlaceholderImageGenerator()
    null -> gemini(env) ?: openAi(env) ?: PlaceholderImageGenerator()
}

private fun missingKey(variable: String, name: GeneratorName): Nothing =
    throw IllegalArgumentException("the $variable environment variable is needed for --generator ${name.flag}")

private fun gemini(env: Map<String, String>): ImageGenerator? {
    val key = nonBlank(env, GEMINI_KEY_VARIABLE) ?: return null
    return geminiImageGenerator(key, nonBlank(env, GEMINI_MODEL_VARIABLE) ?: DEFAULT_GEMINI_IMAGE_MODEL)
}

private fun openAi(env: Map<String, String>): ImageGenerator? {
    val key = nonBlank(env, OPENAI_KEY_VARIABLE) ?: return null
    return openAiImageGenerator(key, nonBlank(env, OPENAI_MODEL_VARIABLE) ?: DEFAULT_OPENAI_IMAGE_MODEL)
}

private fun nonBlank(env: Map<String, String>, name: String): String? = env[name]?.takeIf { it.isNotBlank() }
