/** A new brand kit: its id, what it needs to be made, and the request that creates it. */
import type { BrandInput, BrandKitMeta, CreateBrandRequest, TemplateInfo } from '../../api/types'
import { isValidId, slugify, uniqueId } from '../../campaigns/list'

/** The id of a kit nobody names: used when the name has no letter or digit a studio id can hold ("日本"). */
export const FALLBACK_KIT_ID = 'brand-kit'

/**
 * The id of a new kit: its name by the studio's own rule for ids (lowercase letters and digits joined by hyphens, at most 64,
 * not a name Windows keeps for a device), made unique among the ids `taken`. The id is never shown to a person.
 */
export function kitIdFor(name: string, taken: ReadonlySet<string>): string {
  let base = slugify(name) || FALLBACK_KIT_ID
  if (!isValidId(base)) base = base + '-kit'
  return uniqueId(base, taken)
}

/**
 * Like `kitIdFor`, but also skips an id that still owns assets: the studio's delete removes a kit's folder and not its logos and
 * pictures, and a failed create can leave a logo behind, so a new kit with such an id would show another kit's pictures as its own.
 * `hasAssets` is asked about each candidate in turn; a candidate it answers true for is taken and the next one is tried.
 */
export async function freeKitId(
  name: string,
  kitIds: ReadonlySet<string>,
  hasAssets: (id: string) => Promise<boolean>
): Promise<string> {
  const taken = new Set(kitIds)
  for (;;) {
    const candidate = kitIdFor(name, taken)
    if (!(await hasAssets(candidate))) return candidate
    taken.add(candidate)
  }
}

/** What is missing before a kit can be made, in the words of the sheet; '' when nothing is. */
export function newKitNeeds(name: string, hasLogo: boolean): string {
  const noName = name.trim() === ''
  return noName && !hasLogo
    ? 'Add a name and choose a logo.'
    : noName
      ? 'Add a name.'
      : !hasLogo
        ? 'Choose a logo.'
        : ''
}

/** The reason a name cannot be used, or undefined: another kit already has it (names are compared as a person reads them: without case or outer spaces). */
export function kitNameProblem(name: string, existing: readonly string[]): string | undefined {
  const n = name.trim().toLowerCase()
  return n !== '' && existing.some((e) => e.trim().toLowerCase() === n)
    ? 'A brand kit with this name already exists.'
    : undefined
}

/** The picture types the asset upload takes (the same as a kit's own logo buttons). */
export const LOGO_TYPES = ['image/png', 'image/jpeg'] as const

/** Why a chosen file cannot be a logo, or undefined. A file the browser gives no type for is judged by its ending. */
export function logoFileProblem(file: { name: string; type: string }): string | undefined {
  const type = file.type || (/\.png$/i.test(file.name) ? 'image/png' : /\.jpe?g$/i.test(file.name) ? 'image/jpeg' : '')
  return (LOGO_TYPES as readonly string[]).includes(type) ? undefined : 'Choose a PNG or JPEG picture.'
}

/**
 * The colours of a kit that has none of its own yet: the product's own ink and paper (theme.css: --ink, --ink-2, --paper), so the
 * kit is neutral until someone chooses colours. The studio can suggest colours from a logo only for a kit that exists, so there is
 * nothing to take from the logo at the moment a kit is made; the Colours group offers "Suggest from logo" afterwards.
 */
export const NEUTRAL_INK = '#191613'
export const NEUTRAL_INK_2 = '#5B554C'
export const NEUTRAL_PAPER = '#F3EEE4'

/** The photo style of a new kit (the studio refuses a kit with none, and has no default of its own). */
export const NEW_KIT_IMAGE_STYLE = 'bright natural light, clean background, premium product photography'

/** The template the studio's own default is: the first of its catalogue (`diagonal` when it lists none, as the studio's brand file does). */
export const firstTemplateId = (templates: readonly Pick<TemplateInfo, 'id'>[]): string =>
  templates[0]?.id ?? 'diagonal'

/**
 * The request that makes a kit from a name and an uploaded logo. Every other field is the least a person has to undo: the first
 * template of the catalogue, the product's ink and paper for colours, the example photo style, and nothing for languages, words,
 * voice and guidelines. The prompt template and the fonts are left out, which is how the studio gives its own defaults (its prompt
 * template, and the font file every kit starts with).
 */
export function newKitRequest(p: {
  id: string
  name: string
  logoAssetId: string
  template: string
}): CreateBrandRequest {
  const name = p.name.trim()
  const brand: Omit<BrandInput, 'promptTemplate'> = {
    name,
    textColor: NEUTRAL_PAPER,
    accentColor: NEUTRAL_INK,
    imageStyle: NEW_KIT_IMAGE_STYLE,
    prohibitedWords: [],
    prohibitedWordsByLocale: {},
    colors: {
      primary: NEUTRAL_INK,
      secondary: NEUTRAL_INK_2,
      surface: NEUTRAL_PAPER,
      ink: NEUTRAL_INK,
      onAccent: NEUTRAL_PAPER
    },
    template: p.template,
    formats: [],
    adCopy: {}
  }
  const meta: BrandKitMeta = {
    id: p.id,
    name,
    revision: 0,
    logoAssets: { primary: p.logoAssetId },
    voice: '',
    tone: '',
    guidelines: '',
    approvedMessaging: [],
    packagingReferences: [],
    referenceImagery: [],
    createdAt: '',
    updatedAt: ''
  }
  return { id: p.id, brand: brand as BrandInput, meta }
}

/** What the sheet says when the kit could not be made and the logo it had uploaded could not be taken away again. */
export const logoLeftMessage = (studio: string): string => studio + ' The uploaded logo could not be removed.'
