/** The words of the fonts a person adds, and the small decisions behind them. */
import { FONT_EMPTY, FONT_TOO_LARGE, MAX_FONT_BYTES } from '../api/fonts'
import type { AddedFont, FontChange } from '../api/types'
import { weightWord } from '../brand/model/fonts'

export const FONT_WORDS = {
  reading: 'Reading the fonts\u2026',
  readFailed: 'The fonts could not be read.',
  tryAgain: 'Try again',
  empty: 'No fonts added yet.',
  add: 'Add font',
  cancel: 'Cancel',
  remove: 'Remove',
  missing: 'Its file is gone from the workspace.',
  rights:
    'I confirm that our license for this font allows us to use it in the ads we make and publish with this studio.',
  chooseFile: 'Choose a font file',
  accept: '.ttf,font/ttf',
  studioIntro: "Fonts you add here are offered in every brand kit, beside the studio's own.",
  studioHeading: 'Fonts',
  kitHeading: 'Fonts of this brand kit',
  none: 'None'
} as const

/** A font in words: "Fraunces Bold". */
export const fontTitle = (f: Pick<AddedFont, 'family' | 'weight'>): string => f.family + ' ' + weightWord(f.weight)

/** What a row says after the family: its weight, and for a font whose file is gone, that too. */
export const rowNote = (f: Pick<AddedFont, 'weight' | 'state'>): string =>
  f.state === 'missing' ? weightWord(f.weight) + '. ' + FONT_WORDS.missing : weightWord(f.weight)

/** Why a file cannot be added, said before anything is sent; nothing when it can be tried. */
export const fileProblem = (file: Pick<File, 'size'>): string | undefined =>
  file.size === 0 ? FONT_EMPTY : file.size > MAX_FONT_BYTES ? FONT_TOO_LARGE : undefined

/** The file a person chose and whether they confirmed that their license allows it. */
export interface AddDraft {
  file?: File
  confirmed: boolean
}

export const NO_DRAFT: AddDraft = { confirmed: false }

/** A newly chosen file starts unconfirmed. */
export const choseFile = (file: File): AddDraft => ({ file, confirmed: false })

/** Nothing is sent until a file is chosen and the license is confirmed, and never while another add is running. */
export const canSend = (draft: AddDraft, adding: boolean): boolean =>
  draft.file !== undefined && draft.confirmed && !adding

/** After an add has an answer the confirmation is gone either way: a file that was added is cleared, one that was refused stays chosen. */
export const addAnswered = (draft: AddDraft, added: boolean): AddDraft =>
  added || !draft.file ? NO_DRAFT : { file: draft.file, confirmed: false }

/** The row the focus goes to once a font is removed: the one that takes its place, else the one before it; none when it was the last. */
export const rowAfterRemoval = (rows: readonly Pick<AddedFont, 'id'>[], removedId: string): string | undefined => {
  const at = rows.findIndex((r) => r.id === removedId)
  const rest = rows.filter((r) => r.id !== removedId)
  return at < 0 ? undefined : rest[Math.min(at, rest.length - 1)]?.id
}

/** Names in a sentence: "A", "A and B", "A, B and C". */
const nameList = (names: readonly string[]): string =>
  names.length < 2 ? (names[0] ?? '') : names.slice(0, -1).join(', ') + ' and ' + names[names.length - 1]

/** What an add did to creatives already made, or nothing when no kit's creatives changed (or the studio did not say). */
export const changedSentence = (
  f: Pick<AddedFont, 'family' | 'weight'>,
  changed: readonly FontChange[] | undefined
): string => {
  const kits = changed ?? []
  const creatives = kits.reduce((sum, k) => sum + k.creatives, 0)
  if (kits.length === 0 || creatives === 0) return ''
  const names = nameList(kits.map((k) => k.name))
  return creatives === 1
    ? '1 creative of ' + names + ' now draws in ' + fontTitle(f) + ', so it needs to be reviewed and approved again.'
    : creatives +
        ' creatives of ' +
        names +
        ' now draw in ' +
        fontTitle(f) +
        ', so they need to be reviewed and approved again.'
}

/** The sentences after a font is added: that it is, what it changed, and where to choose it. */
export const addedSentence = (
  f: Pick<AddedFont, 'family' | 'weight'>,
  kit: boolean,
  changed?: readonly FontChange[]
): string =>
  [
    fontTitle(f) + (kit ? ' is added to this brand kit.' : ' is added.'),
    changedSentence(f, changed),
    kit ? 'Choose it under Headlines or Body text.' : ''
  ]
    .filter((s) => s !== '')
    .join(' ')

/** What the remove sheet says: the font goes from the places that offered it. */
export const removeSentence = (kit: boolean): string =>
  kit ? 'This brand kit will no longer offer it.' : 'Brand kits will no longer offer it.'

/** The fonts in the order a person reads them: by family, then by weight. */
export const inOrder = (fonts: readonly AddedFont[]): AddedFont[] =>
  [...fonts].sort((a, b) => a.family.localeCompare(b.family) || a.weight - b.weight)
