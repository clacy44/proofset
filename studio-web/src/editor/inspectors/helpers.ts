import type { Layer } from '../../api/types'
import type { Commit } from './types'

/**
 * A small wrapper for inspectors: change(patch) is one undo entry; change(patch, key) joins the run of changes with
 * that key (a scrub, a slider, typing), which becomes one entry when the user pauses or leaves the field.
 */
export function changer<L extends Layer>(commit: Commit<L>) {
  return (patch: Partial<L>, run?: boolean | string): void => {
    if (!run) commit(patch)
    else commit(patch, { coalesce: typeof run === 'string' ? run : Object.keys(patch).join('+') })
  }
}

