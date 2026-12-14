package io.github.clacy44.creative.studio.workspace.seed

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** How far the step that finishes an example campaign has come with it. */
@Serializable
internal enum class ExampleState {
    /**
     * The campaign has its pictures and its standard design; its made design and its creatives are still to come. A
     * campaign whose creatives job the studio refused to start stays here, so that the next start tries the job again.
     */
    @SerialName("pending") PENDING,

    /**
     * The campaign's made design has been tried, whatever came of it (it was saved and given to the campaign, or it was
     * refused and the campaign stays on its standard design); its creatives job is still to start. A later start never
     * tries the design again and only starts the job. A record written before this state existed has none, and reads as
     * before.
     */
    @SerialName("designed") DESIGNED,

    /**
     * The step is done with the campaign: its creatives job was started or was found already running, a person has taken
     * the campaign over, or the campaign is gone. A design that could not be used does not keep a campaign pending.
     */
    @SerialName("started") STARTED,
}
