import type { Layer } from '../../api/types'

export interface CommitOptions {
  /**
   * A name for a run of changes that belong together (typing in one field, dragging one slider): they become one
   * undo entry once the user pauses for 600 ms or leaves the field.
   */
  coalesce?: string
}

/** Applies a change to the selected layer. Every inspector changes the document through this and nothing else. */
export type Commit<L extends Layer = Layer> = (patch: Partial<L>, options?: CommitOptions) => void

/**
 * What every inspector takes: the selected layer and a commit function. An inspector reads what else it needs
 * (the brand, the fonts, the campaign) from useEditorEnv().
 */
export interface InspectorProps<L extends Layer = Layer> {
  layer: L
  commit: Commit<L>
}
