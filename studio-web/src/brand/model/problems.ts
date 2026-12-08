/** What saving a brand kit does to approvals, and which field a refused save is shown on. */
import type { BrandInput, BrandSaveCheck, BrandSaveImpact, InputProblem } from '../../api/types'
import { plural } from '../../shared/text'
import type { ColorRole } from './colors'

/** What a save would take away from the campaigns that use the kit, when it takes approvals: the numbers the sheet states. */
export interface ApprovalImpact {
  /** Approved creatives that would need approving again. */
  approved: number
  /** The campaigns that hold them, with their counts; those with none are left out. */
  campaigns: BrandSaveImpact[]
}

/** The impact of a save on approvals, from the server's answer; null when the save takes none away (it just saves). */
export function approvalImpact(check: BrandSaveCheck): ApprovalImpact | null {
  if (!check.resets) return null
  const campaigns = check.campaigns.filter((c) => c.approved > 0)
  const approved = campaigns.reduce((n, c) => n + c.approved, 0)
  return approved > 0 ? { approved, campaigns } : null
}

/** The sentence of the sheet that asks before approvals are taken away. */
export const impactSentence = (i: ApprovalImpact): string =>
  plural(i.approved, 'approved creative') +
  ' in ' +
  plural(i.campaigns.length, 'campaign') +
  ' will need approving again.'

/** The sentence of the toast after a save that took approvals away. */
export const savedImpactSentence = (i: ApprovalImpact): string =>
  plural(i.approved, 'approved creative') + (i.approved === 1 ? ' needs' : ' need') + ' approving again.'

/** Problems of the form, by the place they are shown under. */
export interface FormProblems {
  /** Keyed 'name', 'imageStyle', 'color:<role>', 'font:display', 'font:text', 'cta:<locale>', 'legal:<locale>', 'words:<locale|all>', 'logos'. */
  byKey: Record<string, string>
  /** What belongs to no field of this page: the server's own sentence, first letter capitalised. */
  other: string[]
}

export const NO_PROBLEMS: FormProblems = { byKey: {}, other: [] }

const COLOR_FIELDS: Record<string, ColorRole> = {
  textColor: 'text',
  accentColor: 'accent',
  'colors.primary': 'primary',
  'colors.secondary': 'secondary',
  'colors.surface': 'surface',
  'colors.ink': 'ink',
  'colors.onAccent': 'onAccent'
}

const sentence = (s: string): string => (s ? s.charAt(0).toUpperCase() + s.slice(1) : s)

/** The place a problem is shown under: the field it names, when this page has one (a language's field needs its language). */
function placeOf(p: InputProblem): string | null {
  const locale = p.key ?? ''
  switch (p.field) {
    case 'name':
      return 'name'
    case 'imageStyle':
      return 'imageStyle'
    case 'adCopy.cta':
      return locale ? 'cta:' + locale : null
    case 'adCopy.legal':
      return locale ? 'legal:' + locale : null
    case 'prohibitedWords':
      return 'words:all'
    case 'prohibitedWordsByLocale':
      return locale ? 'words:' + locale : null
    case 'typography.display':
      return 'font:display'
    case 'typography.text':
      return 'font:text'
    case 'logoAssets':
      return 'logos'
    default: {
      const role = COLOR_FIELDS[p.field]
      return role ? 'color:' + role : null
    }
  }
}

/** The page's own words for a (field, kind) pair it knows; undefined for any other pair. */
function pageWords(p: InputProblem): string | undefined {
  const { field, kind } = p
  if (field === 'name' && kind === 'blank') return 'Enter a name.'
  if (field === 'imageStyle' && kind === 'blank') return 'Describe the photo style.'
  if (field === 'adCopy.cta' && kind === 'blank') return 'Enter button text.'
  if (field === 'adCopy.legal' && kind === 'blank') return 'Enter a legal line.'
  if ((field === 'prohibitedWords' || field === 'prohibitedWordsByLocale') && kind === 'blank')
    return 'Remove the empty word.'
  if ((field === 'typography.display' || field === 'typography.text') && kind === 'unknown')
    return 'Choose a font from the list.'
  if (field === 'logoAssets' && (kind === 'blank' || kind === 'unknown')) return 'Choose a logo.'
  if (field in COLOR_FIELDS && kind === 'invalid') return 'Use a code like #E0A030.'
  return undefined
}

/**
 * Where a problem is shown, and in which words. The field and the kind decide: a pair the page has words for gets them;
 * any other kind on a field the page has is still shown under that field, in the server's own sentence. Null when the
 * page has no field for it.
 */
export function placeProblem(p: InputProblem): { key: string; text: string } | null {
  const key = placeOf(p)
  return key ? { key, text: pageWords(p) ?? sentence(p.message) } : null
}

/** The problems a refused save came with, placed under their fields. The first problem for a field is the one shown. */
export function formProblems(issues: readonly InputProblem[]): FormProblems {
  const byKey: Record<string, string> = {}
  const other: string[] = []
  for (const p of issues) {
    const at = placeProblem(p)
    if (at) byKey[at.key] ??= at.text
    else other.push(sentence(p.message))
  }
  return { byKey, other }
}

/** The language a problem key belongs to ('all' for the words every language avoids), or undefined for a field that is no language's (name, colours, fonts, logos). */
export function problemPage(key: string): string | undefined {
  const [kind, id] = key.split(':')
  return (kind === 'cta' || kind === 'legal' || kind === 'words') && id ? id : undefined
}

/** What the form checks itself before any request: a kit needs a name and a photo style. */
export function clientProblems(brand: BrandInput): Record<string, string> {
  const out: Record<string, string> = {}
  if (!brand.name.trim()) out.name = 'Enter a name.'
  if (!brand.imageStyle.trim()) out.imageStyle = 'Describe the photo style.'
  return out
}
