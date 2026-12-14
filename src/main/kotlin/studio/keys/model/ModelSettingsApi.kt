package io.github.clacy44.creative.studio.keys.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * One model setting as the studio reads it now. There is no field that holds a key or a part of one. [provider] is the
 * provider whose card holds the setting (absent for the two that serve both); [choices] are the words it takes (absent
 * for a model name); [default] is what it means when nothing is set; [value] is what the settings file or the environment
 * holds, as the studio reads it, present only when it is an allowed value that holds no key; [effective] is what the
 * studio would use now, with the same rule; [problem] says, without quoting it, why a value that is set cannot be shown
 * or used; [listable] is true when the studio can ask the provider for its list of models for this setting.
 */
@Serializable
data class ModelSettingView(
    val setting: String,
    val provider: String? = null,
    val choices: List<String>? = null,
    val default: String,
    val value: String? = null,
    val effective: String? = null,
    val source: KeySource,
    val editable: Boolean,
    val problem: String? = null,
    val listable: Boolean = false
)

/** GET /api/settings/models: the eight settings in a fixed order, and why none can be changed here, when that is so. */
@Serializable
data class ModelSettingsView(
    val settings: List<ModelSettingView>,
    val lockedReason: String? = null
)

/** The body of PUT /api/settings/models: each setting to change and its new value, or null to go back to its default. */
@Serializable
class SaveModelSettingsRequest(val changes: Map<String, String?>) {
    override fun toString() = "SaveModelSettingsRequest(changes=[hidden])"
}

/**
 * The body of POST /api/settings/models/choices: the model [setting] whose list is asked for, and whether to ask the
 * provider again now ([refresh]) instead of using a list kept a short while ago.
 */
@Serializable
class ModelChoicesRequest(
    val setting: String,
    val refresh: Boolean = false
)

/** Whether the provider listed its models, or did not answer in a way that lists them. */
@Serializable
enum class ModelListOutcome {
    @SerialName("listed") LISTED,
    @SerialName("unanswered") UNANSWERED,
}

/**
 * The models of the provider that fit [setting], as the provider writes their names, sorted; empty when it did not
 * answer. [sentence] says why there are no more, when that is so. No field holds a key.
 */
@Serializable
data class ModelChoicesView(
    val setting: String,
    val provider: String,
    val outcome: ModelListOutcome,
    val models: List<String> = emptyList(),
    val sentence: String? = null
)
