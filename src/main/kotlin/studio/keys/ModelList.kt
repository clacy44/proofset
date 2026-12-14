package io.github.clacy44.creative.studio.keys

import io.github.clacy44.creative.pipeline.generate.KeyReply
import io.github.clacy44.creative.pipeline.generate.ListedModel
import io.github.clacy44.creative.pipeline.generate.ModelListing
import io.github.clacy44.creative.pipeline.generate.gemini.listGeminiModels
import io.github.clacy44.creative.pipeline.generate.openai.listOpenAiModels

/** The generation method the Gemini listing names for the models that answer the studio's calls. */
private const val GENERATE_CONTENT = "generateContent"

/**
 * The real lister: one listing request to the provider of [key], with the key [value]. Photoroom has no models to choose
 * from and no model setting names it, so it is never asked and its listing is empty.
 */
suspend fun listProviderModels(key: ProviderKey, value: String): ModelListing = when (key) {
    ProviderKey.GEMINI -> listGeminiModels(value)
    ProviderKey.OPENAI -> listOpenAiModels(value)
    ProviderKey.PHOTOROOM -> ModelListing(KeyReply(0))
}

/**
 * True when [model] fits this setting, going only by what the provider's reply says of it. A Gemini model must name the
 * generation method the studio's calls use, and a Gemini language model must not say it cannot think, because the
 * studio always sends a thinking level to it; a model whose reply leaves thinking out is kept. Nothing in either reply
 * tells a picture model from a text model, and OpenAI's names no use at all, so nothing else narrows the lists. A
 * setting that is not a model name fits no model.
 */
fun ModelSetting.fits(model: ListedModel): Boolean {
    val generates = model.actions?.contains(GENERATE_CONTENT) == true

    return when (this) {
        ModelSetting.GEMINI_LANGUAGE -> generates && model.thinking != false
        ModelSetting.GEMINI_PICTURE -> generates
        ModelSetting.OPENAI_LANGUAGE, ModelSetting.OPENAI_PICTURE -> true
        ModelSetting.WRITER, ModelSetting.LOOK, ModelSetting.GEMINI_THINKING, ModelSetting.OPENAI_THINKING -> false
    }
}

/**
 * The names of the [models] that fit this setting and that a save would accept (the rule of [changeProblem], so no name
 * is offered that would be refused, and none that is a held key or a piece of one in [secrets]), without duplicates, in
 * plain string order.
 */
fun ModelSetting.choicesFrom(models: List<ListedModel>, secrets: Collection<String>): List<String> =
    models.filter { fits(it) }.map { it.name }.filter { changeProblem(it, secrets) == null }.distinct().sorted()
