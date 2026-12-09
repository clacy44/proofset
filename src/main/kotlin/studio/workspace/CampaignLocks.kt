package io.github.clacy44.creative.studio.workspace

/** The lock that serializes changes to one campaign, which is all that most classes need from the workspace. */
interface CampaignLocks {
    /** Runs [block] holding the lock of [campaignId]. Not reentrant: do not take it again while holding it. */
    suspend fun <T> withCampaignLock(campaignId: String, block: suspend () -> T): T
}
