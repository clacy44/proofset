import { listCampaignTemplates } from '../api/catalogues'
import { listLayouts } from '../api/layouts'
import type { LayoutList, TemplateInfo } from '../api/types'
import { useLoad, type Loaded } from '../shared/useLoad'

/*
 * The designs a campaign can choose (GET /api/templates with its campaignId: the standard designs that come with the studio (twelve today),
 * then the accepted designs made for its brand). The editor opens its list every time nothing is selected, so it asks once per
 * campaign and shares the answer; the brief always asks afresh. Whoever accepts a design calls forgetTemplates, so the
 * next reader asks again.
 */

const held = new Map<string, Promise<TemplateInfo[]>>()

/** The list for a campaign, asked for once and shared until forgetTemplates. */
export function campaignTemplates(campaignId: string): Promise<TemplateInfo[]> {
  let p = held.get(campaignId)
  if (!p) {
    p = listCampaignTemplates(campaignId).catch((e: unknown) => {
      held.delete(campaignId)
      throw e
    })
    held.set(campaignId, p)
  }
  return p
}

/** Drops the shared list of one campaign (or of all): the next reader asks again. */
export function forgetTemplates(campaignId?: string): void {
  if (campaignId === undefined) held.clear()
  else held.delete(campaignId)
}

const heldCandidates = new Map<string, Promise<LayoutList>>()

/**
 * The designs made for a campaign that wait to be used or rejected (what "n designs to review" counts), asked for once and shared until
 * forgetCandidates. Whoever makes, accepts or rejects a design calls forgetCandidates, so the next reader asks again.
 */
export function campaignCandidates(campaignId: string): Promise<LayoutList> {
  let p = heldCandidates.get(campaignId)
  if (!p) {
    p = listLayouts({ campaignId, status: 'candidate' }).catch((e: unknown) => {
      heldCandidates.delete(campaignId)
      throw e
    })
    heldCandidates.set(campaignId, p)
  }
  return p
}

/** Drops the shared candidates of one campaign (or of all): the next reader asks again. */
export function forgetCandidates(campaignId?: string): void {
  if (campaignId === undefined) heldCandidates.clear()
  else heldCandidates.delete(campaignId)
}

/** What the brief of an existing campaign chooses from (nothing is asked without a campaign); `reload` reads it again after a design was accepted. */
export function useCampaignTemplates(campaignId: string | undefined): Loaded<TemplateInfo[] | undefined> {
  return useLoad(
    async (signal) => (campaignId === undefined ? undefined : listCampaignTemplates(campaignId, { signal })),
    [campaignId]
  )
}
