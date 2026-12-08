/*
 * Places in the editor that belong to other parts of the studio. Each renders nothing until that part supplies it.
 *
 *  - GenerateSlot: the image inspector's "Generate" action (contract H.1), supplied by the pictures screen. It is given
 *    the selected image layer and a commit function, and shows the generation controls for that layer.
 *  - ReviewSlot: the creative's review outcomes (contract I.4, "Review in the editor"), supplied by the review screen.
 *    Clicking an outcome that names a layer should call selectLayer(layerId), which selects the layer and brings it
 *    into view. A review screen can also open the editor with ?layer=<id> to land on a layer.
 */
import type { ImageLayer } from '../../api/types'
import { EditorGenerate } from '../../pictures/EditorGenerate'
import { EditorReview, type ReviewFlag } from '../../review/EditorReview'
import type { Commit } from '../inspectors/types'

export interface GenerateSlotProps {
  layer: ImageLayer
  commit: Commit<ImageLayer>
}

export function GenerateSlot(props: GenerateSlotProps) {
  return <EditorGenerate mode={{ kind: 'replace', layer: props.layer, commit: props.commit }} />
}

export interface ReviewSlotProps {
  /** Selects a layer by id and brings it into view. */
  selectLayer: (layerId: string) => void
  /** Told what the panel knows of the review (its state and a count), for a label on the editor's "Review" tab. */
  onFlag?: (flag: ReviewFlag) => void
}

export function ReviewSlot(props: ReviewSlotProps) {
  return <EditorReview {...props} />
}
