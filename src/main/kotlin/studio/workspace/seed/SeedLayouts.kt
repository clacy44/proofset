package io.github.clacy44.creative.studio.workspace.seed

import io.github.clacy44.creative.pipeline.template.plan.codec.PlanForm
import io.github.clacy44.creative.pipeline.template.plan.codec.PlanResult
import io.github.clacy44.creative.studio.StudioApp
import io.github.clacy44.creative.studio.api.ApiException
import io.github.clacy44.creative.studio.campaign.model.Campaign
import io.github.clacy44.creative.studio.campaign.model.DesignMode
import io.github.clacy44.creative.studio.design.layout.gateLayout
import io.github.clacy44.creative.studio.design.model.LayoutProvenance
import io.github.clacy44.creative.studio.design.model.LayoutSource
import io.github.clacy44.creative.studio.design.model.LayoutStatus
import io.github.clacy44.creative.studio.design.store.isMadeLayoutId
import io.github.clacy44.creative.studio.serverLog
import io.github.clacy44.creative.studio.workspace.nowIso
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * True when [campaign] is still as the first start made it: on a standard design, not changed and not archived. Only such
 * a campaign is given its made design; one a person has changed is left as it is.
 */
internal fun isUntouched(campaign: Campaign): Boolean =
    campaign.revision == 0L && !campaign.archived && campaign.designMode == DesignMode.STANDARD && !isMadeLayoutId(campaign.templateId)

/**
 * True when [campaign] is as [designExample] left it: given [layout] as its design with the model's design mode on, not
 * changed since (its revision is the one the step wrote) and not archived.
 */
internal fun isPointedAtExample(campaign: Campaign, layout: ExampleLayout): Boolean =
    campaign.revision == 1L && !campaign.archived && campaign.designMode == DesignMode.AI && campaign.templateId == layout.id

/**
 * The design a model made for the example [campaign] ([layout]): checked and proved again on this machine with the same
 * proof a design the model makes now gets, saved as an accepted design, and made the campaign's design with the model's
 * design mode on. A design that does not pass, or that cannot be proved or saved for any other reason, leaves the campaign
 * on its standard design, and the log says so in one sentence; it is not tried again.
 *
 * Returns the revision the campaign has after the step: 1 when it was given the design, [campaign]'s own when the design was
 * refused, and null when a person has changed the campaign meanwhile, which is then left as it is.
 */
internal suspend fun designExample(app: StudioApp, campaign: Campaign, layout: ExampleLayout): Long? {
    val problem = try {
        saveExampleLayout(app, campaign, layout)
    } catch (e: CancellationException) {
        throw e
    } catch (e: ApiException) {
        e.message ?: "the campaign cannot be used"
    } catch (e: Exception) {
        "the design could not be proved or stored (${e.javaClass.simpleName})"
    }

    if (problem == null)
        return pointAtExample(app, campaign.id, layout)

    logRefused(campaign, problem)

    return campaign.revision
}

private fun logRefused(campaign: Campaign, problem: String) = serverLog.warn(
    "The design made for the example campaign {} could not be used, so it stays on its standard design: {}",
    campaign.name,
    problem
)

/**
 * Gates, proves and saves [layout] as an accepted design of [campaign]; the sentence that says why not, or null when it
 * was saved.
 */
private suspend fun saveExampleLayout(app: StudioApp, campaign: Campaign, layout: ExampleLayout): String? {
    val accepted = when (val gated = gateLayout(layout.plan.toString(), layout.id, emptyList(), PlanForm.STORED)) {
        is PlanResult.Refused -> return gated.problems.first()
        is PlanResult.Ok -> gated.value
    }

    val proof = app.layoutLibrary.prove(accepted, app.layoutContexts.layoutContext(campaign.id))

    if (!proof.passed)
        return proof.problems.first()

    val provenance = LayoutProvenance(
        provider = layout.provider,
        model = layout.model,
        promptVersion = layout.promptVersion,
        campaignId = campaign.id,
        brandId = campaign.brandId,
        direction = layout.direction,
        attempts = 0,
        createdAt = nowIso(),
        style = layout.style,
        density = layout.density,
        path = layout.path,
        cast = layout.cast,
        castReason = layout.castReason
    )
    val saved = app.layoutLibrary.saveCandidate(
        id = layout.id,
        accepted = accepted,
        proof = proof,
        source = LayoutSource.MODEL,
        provenance = provenance,
        status = LayoutStatus.ACCEPTED
    )

    return if (saved == null) "the design could not be stored" else null
}

/**
 * Makes [layout] the design of the campaign [campaignId], under its lock, unless a person has changed the campaign meanwhile;
 * the revision it has then, or null when it was left as it is.
 */
private suspend fun pointAtExample(app: StudioApp, campaignId: String, layout: ExampleLayout): Long? =
    app.workspace.withCampaignLock(campaignId) {
        withContext(Dispatchers.IO) {
            app.campaigns.read(campaignId)?.takeIf(::isUntouched)?.let { current ->
                val pointed = current.copy(
                    templateId = layout.id,
                    designMode = DesignMode.AI,
                    designDirection = layout.direction,
                    revision = current.revision + 1,
                    updatedAt = nowIso()
                )

                app.campaigns.write(pointed)
                pointed.revision
            }
        }
    }
