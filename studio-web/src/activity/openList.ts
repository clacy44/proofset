/*
 * "Show all" on the notices opens the list that hangs from the indicator. The two are far apart in the tree, so the ask goes through a
 * window event, as the editor's panels do (editor/panel/revealDesign.ts).
 */
export const OPEN_ACTIVITY_LIST = 'studio:open-activity-list'

export const requestActivityList = (): void => {
  window.dispatchEvent(new Event(OPEN_ACTIVITY_LIST))
}

/** Calls `fn` whenever the list is asked for; returns the call that stops listening. */
export function onActivityListRequested(fn: () => void): () => void {
  window.addEventListener(OPEN_ACTIVITY_LIST, fn)
  return () => window.removeEventListener(OPEN_ACTIVITY_LIST, fn)
}
