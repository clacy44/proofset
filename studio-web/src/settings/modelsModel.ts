/*
 * The words and the states of the Models part of the Settings dialog, as pure functions. Every sentence a person reads in the part that the
 * studio did not write is here, so each can be tested and none is scattered over the components.
 *
 * What a person chooses goes up to the section as a draft, one choice for each setting that was touched, and to the studio in one request
 * (modelsFlow.ts). Nothing here reads, keeps or prints a key: the studio never sends one.
 */
import type { ModelSettingView } from '../api/models'
import type { MenuItem } from '../ui'
import { SETTINGS_WORDS } from './settingsModel'
import { foldModels } from './modelFold'
import type { NameKind } from './looksLike'

export const MODELS_WORDS = {
  heading: 'Models',
  intro:
    'Which models Proofset asks, and how long they think. A change is used from the next request; work that has already started finishes with what it started with.',
  designsName: 'Designs',
  writerLabel: 'Written by',
  writerOptions: { gemini: 'Gemini', openai: 'OpenAI' },
  writerHelp:
    'Who writes and looks at designs, in the design maker and in a production. When both keys are set, the design maker can also choose for one request.',
  lookLabel: 'Look at each design',
  lookOptions: { on: 'On', record: 'Record only', off: 'Off' },
  lookHelp:
    'After a design passes the checks, the model that wrote it looks at pictures of it. On asks once for a mended design when it sees a fault, Record only notes what it saw, and Off sends no look.',
  languageLabel: 'Language model',
  geminiLanguageHelp:
    'Writes and looks at designs when Gemini writes them, finds the product in a photograph for those designs, and writes every translation.',
  openaiLanguageHelp: 'Writes and looks at designs when OpenAI writes them. Translations always use Gemini.',
  thinkingLabel: 'Thinking effort',
  thinkingOptions: { low: 'Low', medium: 'Medium', high: 'High', xhigh: 'Extra high' },
  geminiThinkingHelp:
    'How long Gemini thinks before it writes a design, sent as its thinking level. Higher is slower and uses more tokens. Looks, product finding and translations always think low.',
  openaiThinkingHelp:
    'How long OpenAI reasons before it writes a design, sent as its reasoning effort. Higher is slower and uses more tokens. Looks always reason low.',
  pictureLabel: 'Picture model',
  geminiPictureHelp: 'Makes every picture Proofset asks Gemini for.',
  openaiPictureHelp: 'Makes every picture Proofset asks OpenAI for.',
  chooseModel: 'Choose a model',
  theDefault: 'the default',
  defaultMark: 'Default',
  refresh: 'Refresh',
  listFailed: 'The models could not be listed.',
  notListed: (provider: string) => `Not in ${provider}'s list`,
  defaultNotListed: (provider: string) => `Default, not in ${provider}'s list`,
  asking: (provider: string) => `Asking ${provider} for its models\u2026`,
  notAsked: (provider: string) => `${provider}'s models are listed when you open this list.`,
  listed: (provider: string, count: number) =>
    count === 1 ? `${provider} lists 1 model that fits here.` : `${provider} lists ${count} models that fit here.`,
  listedFolded: (provider: string, total: number, matched: number, kind: NameKind) => {
    const noun = kind === 'picture' ? 'picture' : 'language'
    const lists = provider + ' lists ' + (total === 1 ? '1 model.' : total + ' models.')
    if (matched === 0)
      return total === 1 ? `${lists} It does not look like a ${noun} model.` : `${lists} None look like ${noun} models.`
    return matched === 1 ? `${lists} 1 looks like a ${noun} model.` : `${lists} ${matched} look like ${noun} models.`
  },
  allModels: (total: number) => `All ${total} models`,
  onlyFitting: (fitting: number) => (fitting === 1 ? 'Only the 1 that fits' : `Only the ${fitting} that fit`),
  listedNone: (provider: string) => `${provider} lists no model that fits here.`,
  noKey: (provider: string) => `Save a ${provider} key in Provider keys to list ${provider}'s models.`,
  useDefault: 'Use default',
  resetPending: 'Goes back to the default when you save.',
  save: 'Save',
  saving: 'Saving\u2026',
  saved: 'Saved. Used from the next request.',
  notSaved: 'The models were not saved.',
  readFailed: 'The settings could not be read.'
} as const

/** The three wells of the part, in order: what is shared, then each provider's own. The settings are named in the order the studio lists them. */
export type WellId = 'designs' | 'gemini' | 'openai'

export interface Well {
  id: WellId
  /** The well's name: the heading of its card. */
  name: string
  /** The settings it holds, by their names in the settings file. */
  settings: readonly string[]
}

export const WELLS: readonly Well[] = [
  { id: 'designs', name: MODELS_WORDS.designsName, settings: ['LAYOUT_PROVIDER', 'GEMINI_LAYOUT_LOOK'] },
  { id: 'gemini', name: 'Gemini', settings: ['GEMINI_LAYOUT_MODEL', 'GEMINI_LAYOUT_THINKING', 'GEMINI_IMAGE_MODEL'] },
  { id: 'openai', name: 'OpenAI', settings: ['OPENAI_LAYOUT_MODEL', 'OPENAI_LAYOUT_THINKING', 'OPENAI_IMAGE_MODEL'] }
]

/** What a setting is: who writes designs, whether a look is made, a language model's name, a thinking effort or a picture model's name. */
export type SettingKind = 'writer' | 'look' | 'language' | 'thinking' | 'picture'

/** The kind of a setting, from its name; undefined for a name this part does not show. */
export function kindOf(view: Pick<ModelSettingView, 'setting'>): SettingKind | undefined {
  const name = view.setting
  if (name === 'LAYOUT_PROVIDER') return 'writer'
  if (name.endsWith('_LAYOUT_LOOK')) return 'look'
  if (name.endsWith('_LAYOUT_MODEL')) return 'language'
  if (name.endsWith('_LAYOUT_THINKING')) return 'thinking'
  if (name.endsWith('_IMAGE_MODEL')) return 'picture'
  return undefined
}

/** What kind of model a setting's name is chosen for; undefined for a setting that is not a model name. */
export function nameKindOf(view: Pick<ModelSettingView, 'setting'>): NameKind | undefined {
  const kind = kindOf(view)
  return kind === 'picture' || kind === 'language' ? kind : undefined
}

/** True for a setting whose value is a model's name, chosen from the provider's list; the others are chosen among words. */
export const isModelName = (view: Pick<ModelSettingView, 'setting'>): boolean => {
  const kind = kindOf(view)
  return kind === 'language' || kind === 'picture'
}

const LABELS: Record<SettingKind, string> = {
  writer: MODELS_WORDS.writerLabel,
  look: MODELS_WORDS.lookLabel,
  language: MODELS_WORDS.languageLabel,
  thinking: MODELS_WORDS.thinkingLabel,
  picture: MODELS_WORDS.pictureLabel
}

/** The label of a setting: what it is called above its control. */
export const labelOf = (view: Pick<ModelSettingView, 'setting'>): string => {
  const kind = kindOf(view)
  return kind ? LABELS[kind] : view.setting
}

/** The line under a setting's control: what it is for, in the words of its provider. */
export function helpOf(view: Pick<ModelSettingView, 'setting' | 'provider'>): string {
  const gemini = view.provider !== 'openai'
  switch (kindOf(view)) {
    case 'writer':
      return MODELS_WORDS.writerHelp
    case 'look':
      return MODELS_WORDS.lookHelp
    case 'language':
      return gemini ? MODELS_WORDS.geminiLanguageHelp : MODELS_WORDS.openaiLanguageHelp
    case 'thinking':
      return gemini ? MODELS_WORDS.geminiThinkingHelp : MODELS_WORDS.openaiThinkingHelp
    case 'picture':
      return gemini ? MODELS_WORDS.geminiPictureHelp : MODELS_WORDS.openaiPictureHelp
    default:
      return ''
  }
}

const CHOICE_WORDS: Record<string, string> = {
  ...MODELS_WORDS.writerOptions,
  ...MODELS_WORDS.lookOptions,
  ...MODELS_WORDS.thinkingOptions
}

/** What an option is called: its word as a person says it ("xhigh" is "Extra high"); a word the page does not know is shown as it is. */
export const choiceLabel = (word: string): string => CHOICE_WORDS[word] ?? word

/** What a person has changed and not saved yet: a model name or a chosen word for each touched setting, or null to go back to the default. */
export type Drafts = Readonly<Record<string, string | null>>

/** What a model setting's button shows. */
export interface ShownModel {
  name: string
  /** The name is the default, which the button marks. */
  isDefault: boolean
}

/** The name chosen, else the one in use, else the default; "Choose a model" when the studio holds a name it cannot use. */
export function shownModel(view: ModelSettingView, drafts: Drafts): ShownModel {
  const name =
    view.setting in drafts
      ? (drafts[view.setting] ?? view.default)
      : (view.effective ?? (view.problem ? undefined : view.default))
  return name === undefined
    ? { name: MODELS_WORDS.chooseModel, isDefault: false }
    : { name, isDefault: name === view.default }
}

/** The accessible name of a model setting's button: its label, the name shown, and "the default" when it is. */
export const pickLabel = (label: string, shown: ShownModel): string =>
  label + ': ' + shown.name + (shown.isDefault ? ', ' + MODELS_WORDS.theDefault : '')

/** The word a choice shows as chosen: what was chosen, else what is in effect; the default when a reset is waiting; undefined when no word is in effect. */
export function shownChoice(view: ModelSettingView, drafts: Drafts): string | undefined {
  if (!(view.setting in drafts)) return view.effective
  return drafts[view.setting] ?? view.default
}

/** A reset is waiting for Save: the setting is kept in the settings file and Use default was pressed. */
export function resetPending(view: ModelSettingView, drafts: Drafts): boolean {
  if (view.source !== 'file' || !(view.setting in drafts)) return false
  return drafts[view.setting] === null
}

/** Use default is offered for a setting kept in the settings file that can be changed here, until the reset is waiting for Save. */
export const useDefaultOffered = (view: ModelSettingView, drafts: Drafts): boolean =>
  view.editable && view.source === 'file' && !resetPending(view, drafts)

/**
 * The change one draft makes, as the studio takes it: the chosen name or word, null to go back to the default, or undefined for no change.
 * Going back to the default is a change only when the settings file holds the setting. A choice equal to what is in effect is no
 * change; a setting the studio reports a problem about is always written again.
 */
function changeOf(view: ModelSettingView, draft: string | null): string | null | undefined {
  if (draft === null) return view.source === 'file' ? null : undefined
  if (view.problem) return draft
  return draft === view.effective ? undefined : draft
}

/** What a well's Save sends: each touched, editable setting of the well with its change; empty when there is nothing to save. */
export function changesOf(settings: readonly ModelSettingView[], drafts: Drafts): Record<string, string | null> {
  const out: Record<string, string | null> = {}
  for (const view of settings) {
    if (!view.editable || !(view.setting in drafts)) continue
    const change = changeOf(view, drafts[view.setting] ?? null)
    if (change !== undefined) out[view.setting] = change
  }
  return out
}

/** The drafts with one setting's new choice (or null for the default); a choice that changes nothing leaves the setting untouched, so it is not kept. */
export function withDraft(drafts: Drafts, view: ModelSettingView, value: string | null): Drafts {
  const rest = withoutDrafts(drafts, [view.setting])
  return changeOf(view, value) === undefined ? rest : { ...rest, [view.setting]: value }
}

/** The drafts without those of the settings that were saved. */
export function withoutDrafts(drafts: Drafts, settings: readonly string[]): Drafts {
  return Object.fromEntries(Object.entries(drafts).filter(([name]) => !settings.includes(name)))
}

/** The sentence under a setting's control about where it stands: the environment sets it (and wins), or what the studio read is not usable. */
export function fieldNote(view: ModelSettingView): { text: string; warn: boolean } | undefined {
  if (view.source === 'environment') return { text: environmentLine(view), warn: false }
  if (view.problem) return { text: view.problem, warn: true }
  return undefined
}

export const environmentLine = (view: Pick<ModelSettingView, 'setting'>): string =>
  'Set by the environment variable ' +
  view.setting +
  ', which Proofset reads before its settings file. Change the variable and restart Proofset to change it.'

/** Where a well is in what the person asked for. What was typed is not part of it. */
export type ModelsPhase =
  | { kind: 'idle' }
  | { kind: 'saving' }
  | { kind: 'saved' }
  /** The studio refused or could not do it. `setting` names the field a 400 is about; `reached` is false when no sentence came from the studio. */
  | { kind: 'failed'; message: string; setting?: string; reached: boolean }

export const MODELS_IDLE: ModelsPhase = { kind: 'idle' }

/** A request is running: Save and the lists wait. */
export const modelsBusy = (phase: ModelsPhase): boolean => phase.kind === 'saving'

/** The sentence under a field for a refusal that is about that field (a 400 that names it): the studio's own words. */
export const fieldFailure = (phase: ModelsPhase, setting: string): string | undefined =>
  phase.kind === 'failed' && phase.setting === setting ? phase.message : undefined

/**
 * The notice under a well's buttons for a failure that is not about one field: the studio's sentence alone, once. Only when the studio
 * gave no sentence (it could not be reached) does the page say what was not done, then what it knows.
 */
export function failureNotice(phase: ModelsPhase): string | undefined {
  if (phase.kind !== 'failed' || phase.setting !== undefined) return undefined
  return phase.reached ? phase.message : MODELS_WORDS.notSaved + ' ' + SETTINGS_WORDS.unreached
}

/** The line a well reads out as it changes: what is happening or was done to the save. Undefined when there is nothing to say. */
export function liveLine(phase: ModelsPhase): string | undefined {
  if (phase.kind === 'saving') return MODELS_WORDS.saving
  if (phase.kind === 'saved') return MODELS_WORDS.saved
  return undefined
}

/** The settings of a well, in the well's order, from the studio's list; a name the studio did not list is left out. */
export const settingsOf = (well: Well, list: readonly ModelSettingView[]): ModelSettingView[] =>
  well.settings.flatMap((name) => list.find((s) => s.setting === name) ?? [])

/** Where the list of one model setting is: not asked for, being asked for, read, or not read. */
export type ModelListState =
  | { kind: 'idle' }
  | { kind: 'asking' }
  | { kind: 'listed'; models: string[]; sentence?: string }
  /** `canRetry` is false when asking again cannot help: there is no key to ask with, or the studio cannot list. */
  | { kind: 'failed'; sentence: string; canRetry: boolean }

export const LIST_IDLE: ModelListState = { kind: 'idle' }

/**
 * The items of a model setting's menu: the default, the name in use when it is not the default, the name chosen and not saved yet when it
 * is neither (in every state of the list, so the checked row never goes missing), then, after one separator, the names the provider
 * lists (without those). While the list is being asked for, a last item says so. Once a list has been read, a name it does not hold
 * says so in its note. `choose` gets a name, or null for the default.
 *
 * The names the provider lists are folded to the ones that look like the setting's kind (looksLike.ts), and a last row, "All N models",
 * shows every name when it is chosen: the likely names first, then the rest in the order listed, under a first row, "Only the N that
 * fit", that folds the list again. The menu stays open both ways, and the focus goes to the row that took the place of the one pressed. The default, the name in use and the
 * name chosen are shown at the top whatever they look like. When no listed name looks like the kind, every name is shown.
 */
export function modelItems(
  view: ModelSettingView,
  drafts: Drafts,
  list: ModelListState,
  provider: string,
  choose: (name: string | null) => void,
  expanded = false,
  expand: () => void = () => undefined,
  collapse: () => void = () => undefined
): MenuItem[] {
  const names = list.kind === 'listed' ? list.models : []
  const fold = foldModels(names, nameKindOf(view))
  const visible = expanded ? [...fold.shown, ...fold.rest] : fold.shown
  const inUse = view.effective !== undefined && view.effective !== view.default ? view.effective : undefined
  const chosen = view.setting in drafts ? (drafts[view.setting] ?? view.default) : view.effective
  const missing = (name: string) => list.kind === 'listed' && !names.includes(name)
  const item = (name: string, pick: string | null, note: string | undefined): MenuItem => ({
    label: name,
    mono: true,
    checked: name === chosen,
    ...(note ? { note } : {}),
    onSelect: () => choose(pick)
  })
  const items = [
    item(view.default, null, missing(view.default) ? MODELS_WORDS.defaultNotListed(provider) : MODELS_WORDS.defaultMark)
  ]
  if (inUse) items.push(item(inUse, inUse, missing(inUse) ? MODELS_WORDS.notListed(provider) : undefined))
  const drafted =
    chosen !== undefined && chosen !== view.default && chosen !== inUse && !visible.includes(chosen)
      ? chosen
      : undefined
  if (drafted) items.push(item(drafted, drafted, missing(drafted) ? MODELS_WORDS.notListed(provider) : undefined))
  if (expanded && fold.rest.length > 0)
    items.push({
      label: MODELS_WORDS.onlyFitting(fold.shown.length),
      keepsOpen: true,
      separatorBefore: true,
      takesFocusFrom: MODELS_WORDS.allModels(names.length),
      onSelect: collapse
    })
  visible
    .filter((name) => name !== view.default && name !== inUse)
    .forEach((name, i) => items.push({ ...item(name, name, undefined), ...(i === 0 ? { separatorBefore: true } : {}) }))
  if (!expanded && fold.rest.length > 0)
    items.push({
      label: MODELS_WORDS.allModels(names.length),
      keepsOpen: true,
      separatorBefore: true,
      takesFocusFrom: MODELS_WORDS.onlyFitting(fold.shown.length),
      onSelect: expand
    })
  if (list.kind === 'asking')
    items.push({
      label: MODELS_WORDS.asking(provider),
      disabled: true,
      separatorBefore: true,
      onSelect: () => undefined
    })
  return items
}

/**
 * Whether the studio is asked for the list now: when the menu opens and nothing was asked yet, or when Refresh is pressed. Never while
 * it is being asked, and never for a setting with no key to ask with.
 */
export const shouldAsk = (view: ModelSettingView, list: ModelListState, refresh: boolean): boolean =>
  view.listable === true && list.kind !== 'asking' && (refresh || list.kind === 'idle')

/** The line under a model setting about its list, and whether Refresh is offered beside it; undefined when the setting cannot be changed here. */
export interface ListLine {
  text: string
  /** The studio could not list the models: the line is in the warning tone. */
  warn: boolean
  /** The studio is being asked: the line has a spinner. */
  asking: boolean
  refresh: boolean
}

/** The sentence about a read list: how many names there are, and how many of them look like the setting's kind when not all do. */
function listedText(
  view: ModelSettingView,
  models: readonly string[],
  sentence: string | undefined,
  provider: string
): string {
  if (models.length === 0) return sentence ?? MODELS_WORDS.listedNone(provider)
  const kind = nameKindOf(view)
  const fold = foldModels(models, kind)
  if (!kind || (fold.rest.length === 0 && fold.matched === models.length))
    return MODELS_WORDS.listed(provider, models.length)
  return MODELS_WORDS.listedFolded(provider, models.length, fold.matched, kind)
}

/** What the line under a model setting says about its list, by where the list is. Undefined for a setting that is locked or set by the environment. */
export function listLine(view: ModelSettingView, list: ModelListState, provider: string): ListLine | undefined {
  if (!view.editable) return undefined
  const line = (text: string, refresh: boolean, over: Partial<ListLine> = {}): ListLine => ({
    text,
    warn: false,
    asking: false,
    refresh,
    ...over
  })
  if (!view.listable) return line(MODELS_WORDS.noKey(provider), false)
  switch (list.kind) {
    case 'asking':
      return line(MODELS_WORDS.asking(provider), false, { asking: true })
    case 'listed':
      return line(listedText(view, list.models, list.sentence, provider), true)
    case 'failed':
      return line(list.sentence, list.canRetry, { warn: true })
    default:
      return line(MODELS_WORDS.notAsked(provider), true)
  }
}
