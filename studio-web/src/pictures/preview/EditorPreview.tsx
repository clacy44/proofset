import { useMemo, type ReactNode } from 'react'
import { useEditorEnv } from '../../editor/context'
import { PicturePreviewProvider } from './PreviewContext'
import { editorSetup, type PreviewRole } from './previewModel'

export interface EditorPreviewProps {
  /** The layer "Use in this creative" puts the picture on. */
  layerId: string
  role: PreviewRole
  /** The picture the layer shows now, when it is of the sheet's kind. */
  current: string | undefined
  hereOffered: boolean
  everyOffered: boolean
  /** False where the sheet cannot show its pictures in the layout (a picture added as a new layer): the children stand alone. */
  enabled?: boolean
  children: ReactNode
}

/** Lets the pictures of an editor sheet be seen in the creative being edited, as it is now (unsaved edits too), and in its other sizes. */
export function EditorPreview({ enabled = true, children, ...facts }: EditorPreviewProps) {
  const { ref, session, campaign, format, matrix } = useEditorEnv()
  const document = session.doc
  const revision = campaign.campaign.revision
  const media = campaign.campaign.media[ref.productId]
  const { layerId, role, current, hereOffered, everyOffered } = facts
  const setup = useMemo(
    () =>
      editorSetup({
        ref,
        revision,
        document,
        layerId,
        role,
        format,
        matrix,
        current,
        hereOffered,
        everyOffered,
        media
      }),
    [ref, revision, document, layerId, role, format, matrix, current, hereOffered, everyOffered, media]
  )
  return enabled ? <PicturePreviewProvider setup={setup}>{children}</PicturePreviewProvider> : <>{children}</>
}
