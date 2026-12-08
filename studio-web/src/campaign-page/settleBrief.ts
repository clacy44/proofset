/*
 * Whether the brief form has an edit that the studio does not hold yet, and what to do about it before something that reads
 * the saved brief (the production that "Create creatives" starts) is asked for. Pure: the form passes what it knows.
 */

export interface BriefSaveFacts {
  /** The person has edited the brief since the last save that the studio accepted (a save that was refused counts as not saved). */
  edited: boolean
  /** A save is on its way now: it carries every edit made until it ends. */
  saving: boolean
  /** The studio holds a newer revision of the campaign than the form started from: a save cannot succeed until the page is reloaded. */
  conflict: boolean
}

/**
 * 'none': nothing is pending, go on. 'wait': a save is on its way, wait for its answer. 'save': save now, then go on.
 * 'refuse': the edit cannot be saved (the form already says why): do not go on.
 */
export function settleAction(f: BriefSaveFacts): 'none' | 'wait' | 'save' | 'refuse' {
  if (f.conflict) return 'refuse'
  if (f.saving) return 'wait'
  return f.edited ? 'save' : 'none'
}
