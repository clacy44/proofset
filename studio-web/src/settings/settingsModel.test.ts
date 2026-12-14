import { describe, expect, it } from 'vitest'
import {
  canSave,
  changeOffered,
  checkOffered,
  checkTone,
  environmentLine,
  environmentUnusable,
  environmentUnusableLine,
  failureNotice,
  fieldError,
  fieldShown,
  fileAlsoLine,
  IDLE,
  isBusy,
  liveLine,
  removeSheet,
  sectionKind,
  SETTINGS_WORDS,
  shownCheck,
  statusBadge,
  statusWord,
  storageWords,
  usageLine,
  withView,
  type Phase
} from './settingsModel'
import {
  ACCEPTED,
  fromEnvironment,
  fromEnvironmentUnusable,
  GEMINI,
  OPENAI,
  PHOTOROOM,
  REFUSED,
  saved
} from './testing'

describe('what the dialog says about a key', () => {
  it('words the status from where the key stands, never from whether it works', () => {
    expect(statusWord(GEMINI)).toBe('Not set up')
    expect(statusWord(saved(GEMINI))).toBe('Key saved')
    expect(statusWord({ ...saved(GEMINI), usable: false })).toBe('Key cannot be used')
    expect(statusWord(fromEnvironment(OPENAI))).toBe('Set outside Proofset')
    expect(statusWord({ ...GEMINI, editable: false, lockedReason: 'x' })).toBe('Cannot be changed here')
    for (const v of [GEMINI, saved(GEMINI), fromEnvironment(GEMINI)])
      expect(statusWord(v).toLowerCase()).not.toContain('work')
  })

  it('gives each status its own badge', () => {
    expect(
      [
        GEMINI,
        saved(GEMINI),
        { ...saved(GEMINI), usable: false },
        fromEnvironment(GEMINI),
        { ...GEMINI, editable: false }
      ].map(statusBadge)
    ).toEqual(['draft', 'approved', 'blocked', 'inReview', 'archived'])
  })

  it('says where each key goes, in one sentence at the top of the keys', () => {
    expect(SETTINGS_WORDS.intro).toBe(
      "Proofset sends each key only to its own provider: Gemini and OpenAI when it makes designs, pictures and translations, Photoroom when you ask it to cut a product out. A key you save is kept in Proofset's settings file on this computer and is never shown again, not even in part."
    )
  })

  it('says what each key is used for', () => {
    expect(usageLine('gemini')).toBe('Designs, translations and pictures made with Gemini use this key.')
    expect(usageLine('openai')).toBe(
      'Pictures made with OpenAI, designs when OpenAI writes them, and the list of OpenAI models in Settings use this key.'
    )
    expect(usageLine('photoroom')).toBe(
      'Cut-outs made with Photoroom use this key; each uses one image of the Photoroom account, and Check uses none.'
    )
  })

  it('names the variable of a key that comes from the environment, and a file that also holds one', () => {
    expect(environmentLine(fromEnvironment(OPENAI))).toBe(
      'Set by the environment variable OPENAI_API_KEY. Proofset reads it before its settings file, so to change this key, change that variable and restart Proofset.'
    )
    expect(fileAlsoLine(OPENAI)).toBe(
      'The settings file also holds an OpenAI key, which is not used while the variable is set.'
    )
    expect(fileAlsoLine(PHOTOROOM)).toBe(
      'The settings file also holds a Photoroom key, which is not used while the variable is set.'
    )
  })

  it('names the variable of an environment key that cannot be used, and only for that key', () => {
    expect(environmentUnusableLine(fromEnvironmentUnusable(OPENAI))).toBe(
      'The environment variable OPENAI_API_KEY holds a character a key cannot have. Correct the variable and restart Proofset.'
    )
    expect(environmentUnusable(fromEnvironmentUnusable(GEMINI))).toBe(true)
    expect(environmentUnusable(fromEnvironment(GEMINI))).toBe(false)
    // a key of the settings file that cannot be used has its own sentence, and an empty one has none
    expect(environmentUnusable({ ...saved(GEMINI), usable: false })).toBe(false)
    expect(environmentUnusable(GEMINI)).toBe(false)
    expect(sectionKind(fromEnvironmentUnusable(GEMINI))).toBe('environment')
  })

  it('offers only what each kind of section can do', () => {
    const kinds = {
      empty: GEMINI,
      saved: saved(GEMINI),
      unusable: { ...saved(GEMINI), usable: false },
      environment: fromEnvironment(GEMINI),
      locked: { ...GEMINI, editable: false, lockedReason: 'The studio was started without a settings file.' }
    }
    for (const [kind, view] of Object.entries(kinds)) expect(sectionKind(view)).toBe(kind)
    // the field: open for no key and for a key that cannot be used; for a saved key only after Replace; never for the others
    expect(Object.values(kinds).map((v) => fieldShown(sectionKind(v), false))).toEqual([
      true,
      false,
      true,
      false,
      false
    ])
    expect(fieldShown('saved', true)).toBe(true)
    // Check: a key that is set and can be sent. Replace and Remove: a key of the settings file only.
    expect(Object.values(kinds).map(checkOffered)).toEqual([false, true, false, true, false])
    expect(Object.values(kinds).map((v) => changeOffered(sectionKind(v)))).toEqual([false, true, true, false, false])
  })

  it('shows an environment section no field, no Save and no Remove', () => {
    const kind = sectionKind(fromEnvironment(GEMINI, true))
    expect(fieldShown(kind, false)).toBe(false)
    expect(fieldShown(kind, true)).toBe(false)
    expect(changeOffered(kind)).toBe(false)
  })

  it('words the removal sheet for each provider, and names the jobs that keep their key', () => {
    expect(removeSheet(GEMINI)).toEqual({
      title: 'Remove the Gemini key?',
      body: 'Designs, translations and pictures made with Gemini stop until a key is added again. Jobs that are running now finish with the key they started with.',
      confirm: 'Remove key',
      keep: 'Keep it'
    })
    expect(removeSheet(OPENAI).body).toBe(
      'Pictures made with OpenAI, designs when OpenAI writes them, and the list of OpenAI models stop until a key is added again. Jobs that are running now finish with the key they started with.'
    )
    expect(removeSheet(PHOTOROOM).body).toBe(
      'Cut-outs with Photoroom stop until a key is added again. A separation that has not sent its photograph yet stops, and nothing is sent.'
    )
    expect(removeSheet(PHOTOROOM).body).not.toContain('finish with the key')
    expect(removeSheet(PHOTOROOM).title).toBe('Remove the Photoroom key?')
  })
})

describe('where a request stands', () => {
  const v = saved(GEMINI, 4)
  const phases: [Phase, string | undefined][] = [
    [IDLE, undefined],
    [{ kind: 'saving' }, 'Saving\u2026'],
    [{ kind: 'saved' }, 'Saved.'],
    [{ kind: 'checking' }, 'Asking Gemini whether it accepts the key\u2026'],
    [{ kind: 'checked', result: ACCEPTED(v) }, ACCEPTED(v).sentence],
    [{ kind: 'notChecked' }, 'Saved, not checked: this studio cannot check keys.'],
    [{ kind: 'removing' }, undefined],
    [{ kind: 'removed' }, 'Removed.'],
    [{ kind: 'failed', action: 'save', message: 'm', field: false, reached: true }, undefined]
  ]

  it('says one line for each phase, in the words of the design', () => {
    for (const [phase, line] of phases) expect(liveLine(v, phase)).toBe(line)
  })

  it('shows the answer of a check only for the key it checked', () => {
    const old = { kind: 'checked', result: REFUSED(saved(GEMINI, 3)) } as const
    expect(shownCheck(v, old)).toBeUndefined()
    expect(liveLine(v, old)).toBeUndefined()
    expect(shownCheck(v, { kind: 'checked', result: ACCEPTED(v) })?.version).toBe(4)
  })

  it('tones a check by its outcome, and lets the buttons wait while a request runs', () => {
    expect(['accepted', 'refused', 'unanswered'].map((o) => checkTone(o as 'accepted'))).toEqual([
      'ok',
      'block',
      'warn'
    ])
    expect(phases.map(([p]) => isBusy(p))).toEqual([false, true, false, true, false, false, true, false, false])
    expect(canSave(true, IDLE)).toBe(true)
    expect(canSave(false, IDLE)).toBe(false)
    expect(canSave(true, { kind: 'saving' })).toBe(false)
  })

  it('puts a refusal of the key itself under the field and any other refusal in a notice, with what was not done', () => {
    const field: Phase = {
      kind: 'failed',
      action: 'save',
      message: 'A key is 20 to 512 characters long, but this one has 3.',
      field: true,
      reached: true
    }
    expect(fieldError(field)).toBe('A key is 20 to 512 characters long, but this one has 3.')
    expect(failureNotice(field)).toBeUndefined()
    const save: Phase = {
      kind: 'failed',
      action: 'save',
      message: 'The key could not be saved: x. Nothing was changed.',
      field: false,
      reached: true
    }
    expect(fieldError(save)).toBeUndefined()
    // the studio's sentence alone, once: no lead of the page in front of it
    expect(failureNotice(save)).toBe('The key could not be saved: x. Nothing was changed.')
    expect(
      failureNotice({
        kind: 'failed',
        action: 'remove',
        message: 'The key could not be removed: y.',
        field: false,
        reached: true
      })
    ).toBe('The key could not be removed: y.')
    expect(failureNotice({ kind: 'failed', action: 'check', message: 'Check m', field: false, reached: true })).toBe(
      'Check m'
    )
    // no sentence from the studio: the page says what was not done, then what it knows
    const gone = { field: false, reached: false, message: 'client text' } as const
    expect(failureNotice({ kind: 'failed', action: 'save', ...gone })).toBe(
      'The key was not saved. Proofset could not be reached.'
    )
    expect(failureNotice({ kind: 'failed', action: 'remove', ...gone })).toBe(
      'The key was not removed. Proofset could not be reached.'
    )
    expect(failureNotice({ kind: 'failed', action: 'check', ...gone })).toBe('client text')
  })

  it("replaces the entry of one provider in the studio's list and leaves the other", () => {
    const list = { keys: [GEMINI, OPENAI] }
    expect(withView(list, saved(OPENAI)).keys).toEqual([GEMINI, saved(OPENAI)])
  })

  it('keeps the answers about two providers whichever of them is merged first', () => {
    const list = { keys: [GEMINI, OPENAI] }
    const a = saved(GEMINI, 7)
    const b = saved(OPENAI, 9)
    expect(withView(withView(list, a), b).keys).toEqual([a, b])
    expect(withView(withView(list, b), a).keys).toEqual([a, b])
  })
})

describe('where the work is saved', () => {
  it('says where the work is, that keys are kept apart, and that it is set at the start', () => {
    expect(storageWords({ mode: 'local', location: null })).toBe(
      "Your work is saved on this computer. Keys are kept apart from it, in Proofset's settings file. Where your work is saved is set when Proofset starts and cannot be changed here."
    )
    expect(storageWords({ mode: 's3', location: 's3://bucket/prefix/' })).toBe(
      "Your work is saved in Amazon S3: bucket/prefix. Keys are never sent there: they stay in Proofset's settings file on this computer. Where your work is saved is set when Proofset starts and cannot be changed here."
    )
  })

  it('says nothing when the studio did not say', () => {
    expect(storageWords(undefined)).toBeUndefined()
    expect(storageWords({ mode: 's3', location: 'nonsense' })).toBeUndefined()
  })
})
