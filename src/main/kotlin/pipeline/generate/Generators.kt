package io.github.clacy44.creative.pipeline.generate

import io.github.clacy44.creative.pipeline.generate.gemini.DEFAULT_GEMINI_IMAGE_MODEL
import io.github.clacy44.creative.pipeline.generate.gemini.geminiImageGenerator
import io.github.clacy44.creative.pipeline.generate.openai.DEFAULT_OPENAI_IMAGE_MODEL
import io.github.clacy44.creative.pipeline.generate.openai.openAiImageGenerator
import io.github.clacy44.creative.pipeline.generate.placeholder.PlaceholderImageGenerator

/** The setting that holds the Gemini API key. */
const val GEMINI_KEY_SETTING = "GEMINI_API_KEY"

/** The setting that names the Gemini image model. */
const val GEMINI_IMAGE_MODEL_SETTING = "GEMINI_IMAGE_MODEL"

/** The setting that holds the OpenAI API key. */
const val OPENAI_KEY_SETTING = "OPENAI_API_KEY"

/** The setting that names the OpenAI image model. */
const val OPENAI_IMAGE_MODEL_SETTING = "OPENAI_IMAGE_MODEL"

/** The image generators a run can use; [flag] is the name the studio's API and pages give each one. */
enum class GeneratorName(val flag: String) { GEMINI("gemini"), OPENAI("openai"), PLACEHOLDER("placeholder") }

/**
 * Picks the image generator for a run. [name] is the generator the person chose, or null when none was chosen, in which
 * case Gemini is used if its key is set in [env], else OpenAI if its key is set, else the placeholder. [env] is a
 * parameter so tests can fake it. Throws [IllegalArgumentException] when a provider is asked for without its key.
 */
fun chooseGenerator(name: GeneratorName?, env: Map<String, String>): ImageGenerator = when (name) {
    GeneratorName.GEMINI -> gemini(env) ?: missingKey(GEMINI_KEY_SETTING, name)
    GeneratorName.OPENAI -> openAi(env) ?: missingKey(OPENAI_KEY_SETTING, name)
    GeneratorName.PLACEHOLDER -> PlaceholderImageGenerator()
    null -> gemini(env) ?: openAi(env) ?: PlaceholderImageGenerator()
}

private fun missingKey(variable: String, name: GeneratorName): Nothing =
    throw IllegalArgumentException(
        "$variable is needed for the ${name.flag} generator: set it in the environment or in a .env file"
    )

private fun gemini(env: Map<String, String>): ImageGenerator? {
    val key = nonBlank(env, GEMINI_KEY_SETTING) ?: return null
    return geminiImageGenerator(key, nonBlank(env, GEMINI_IMAGE_MODEL_SETTING) ?: DEFAULT_GEMINI_IMAGE_MODEL)
}

private fun openAi(env: Map<String, String>): ImageGenerator? {
    val key = nonBlank(env, OPENAI_KEY_SETTING) ?: return null
    return openAiImageGenerator(key, nonBlank(env, OPENAI_IMAGE_MODEL_SETTING) ?: DEFAULT_OPENAI_IMAGE_MODEL)
}

private fun nonBlank(env: Map<String, String>, name: String): String? = env[name]?.takeIf { it.isNotBlank() }
