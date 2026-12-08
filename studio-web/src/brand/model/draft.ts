/** What counts as a change to a brand kit, and what a kit's use by campaigns allows. */
import type { BrandInput, BrandKitMeta, BrandView, CampaignSummary } from '../../api/types'
import { plural } from '../../shared/text'
import { normalizeHex, withColor, type ColorRole } from './colors'

export interface BrandDraft {
  brand: BrandInput
  meta: BrandKitMeta
}

/**
 * One field for voice and tone: a kit that still holds a tone has it joined to the voice (on its own line), and the tone
 * is empty from then on. A tone the voice already says is not repeated.
 */
export function foldVoice(voice: string, tone: string): string {
  const v = voice.trim()
  const t = tone.trim()
  if (!t) return voice
  if (!v) return t
  return v.toLowerCase().includes(t.toLowerCase()) ? voice : v + '\n' + t
}

/**
 * The draft of a kit to edit. The kit's `instance` and `sealRevision` are the studio's own: they are left out here, so
 * no save ever sends them. The tone is folded into the voice (see foldVoice). Everything else the kit holds, the
 * packaging photos and reference imagery included, stays in the draft, so a save sends it back as it was loaded.
 */
export const draftOf = (v: BrandView): BrandDraft => {
  const { instance: _instance, sealRevision: _seal, ...meta } = structuredClone(v.meta)
  return { brand: structuredClone(v.brand), meta: { ...meta, voice: foldVoice(meta.voice, meta.tone), tone: '' } }
}

/** Whether the form differs from what the server last sent. Key order does not matter. */
export function isDirty(a: BrandDraft, b: BrandDraft): boolean {
  return stable(a) !== stable(b)
}

function stable(v: unknown): string {
  return JSON.stringify(v, (_k, val: unknown) =>
    val && typeof val === 'object' && !Array.isArray(val)
      ? Object.fromEntries(Object.entries(val).sort(([x], [y]) => x.localeCompare(y)))
      : val
  )
}

/** Campaigns, live or archived, that use a brand kit. */
export const campaignsUsing = (list: readonly CampaignSummary[], brandId: string): CampaignSummary[] =>
  list.filter((c) => c.brandId === brandId)

/** The sentence of the sheet that says a kit cannot be deleted: how many campaigns use it, and which. An archived one is marked, since the Campaigns page does not list it among the live ones. */
export const inUseSentence = (
  kitName: string,
  campaigns: readonly Pick<CampaignSummary, 'name' | 'archived'>[]
): string =>
  kitName +
  ' is used by ' +
  plural(campaigns.length, 'campaign') +
  ': ' +
  campaigns.map((c) => c.name + (c.archived ? ' (archived)' : '')).join(', ') +
  '.'

/** The rule behind that sentence, as the sheet states it. */
export const IN_USE_RULE = 'A brand kit that campaigns use cannot be deleted.'

/** The id of the kit that opens after `deleted` is gone: the one after it in the list, else the one before it; undefined when it was the only kit. */
export function nextKitAfter(ids: readonly string[], deleted: string): string | undefined {
  const at = ids.indexOf(deleted)
  const rest = ids.filter((i) => i !== deleted)
  if (rest.length === 0) return undefined
  return at < 0 ? rest[0] : (rest[at] ?? rest[rest.length - 1])
}

export function usedByText(n: number): string {
  return n === 0 ? 'Not used by any campaign yet' : n === 1 ? 'Used by 1 campaign' : 'Used by ' + n + ' campaigns'
}

/** The five colors of a suggestion mapped to the roles a person chose; roles left empty stay as they are. */
export function applySuggestion(
  brand: BrandInput,
  colors: readonly string[],
  roles: readonly (ColorRole | '')[]
): BrandInput {
  let next = brand
  colors.forEach((c, i) => {
    const role = roles[i]
    if (role) next = withColor(next, role, normalizeHex(c))
  })
  return next
}
