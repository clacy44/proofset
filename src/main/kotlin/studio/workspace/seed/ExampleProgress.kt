package io.github.clacy44.creative.studio.workspace.seed

import io.github.clacy44.creative.studio.workspace.Workspace
import java.nio.file.Path
import kotlinx.serialization.Serializable

private const val PROGRESS_FILE = "seed-examples.json"

/**
 * workspace/seed-examples.json: which example campaigns the first start left to be finished after the studio is up (the
 * design a model made for each, and its creatives), and how far each has come. It is written before the marker, so a
 * workspace seeded by an earlier version, which has none, has nothing to finish.
 */
@Serializable
internal data class ExampleProgress(val campaigns: Map<String, ExampleState>)

/** The file of the progress record of [ws]. */
internal fun exampleProgressFile(ws: Workspace): Path = ws.resolve(PROGRESS_FILE)

/** The progress record of [ws], or null when the workspace has none. */
internal fun readExampleProgress(ws: Workspace): ExampleProgress? = ws.readJson<ExampleProgress>(exampleProgressFile(ws))

/** Writes the record with every campaign of [campaignIds] pending; nothing is written for none. */
internal fun writeExampleProgress(ws: Workspace, campaignIds: Collection<String>) {
    if (campaignIds.isEmpty())
        return

    ws.writeJsonAtomic(exampleProgressFile(ws), ExampleProgress(campaignIds.associateWith { ExampleState.PENDING }))
}

/** Records that the step is done with [campaignId]. */
internal fun markExampleStarted(ws: Workspace, campaignId: String) = markExample(ws, campaignId, ExampleState.STARTED)

/** Records that the made design of [campaignId] has been tried, so that no later start tries it again. */
internal fun markExampleDesigned(ws: Workspace, campaignId: String) = markExample(ws, campaignId, ExampleState.DESIGNED)

private fun markExample(ws: Workspace, campaignId: String, state: ExampleState) {
    val current = readExampleProgress(ws) ?: return

    ws.writeJsonAtomic(exampleProgressFile(ws), ExampleProgress(current.campaigns + (campaignId to state)))
}
