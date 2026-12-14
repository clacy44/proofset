import { useRef, useState, type ReactNode } from 'react'
import type { ImageLayer } from '../api/types'
import { isStandIn } from '../assets/kinds'
import { useAssetsById } from '../assets/useAssets'
import { JobProgress } from '../jobs/JobProgress'
import { useEditorEnv } from '../editor/context'
import { Button, Notice } from '../ui'
import { CANNOT_SEPARATE } from '../editor/inspectors/pictureModel'
import { useSeparate } from '../editor/inspectors/useSeparate'
import { PhotoroomSeparateButton, PhotoroomSeparateLine } from './PhotoroomSeparate'
import { ReplaceSheet } from './ReplaceSheet'
import { usePhotoroom } from './usePhotoroom'

/**
 * "Separate product and backdrop" with what can come of it, for a Hero that is one photograph. A photograph the studio cannot cut the product out
 * of says why in the studio's own sentence and offers the ways that work: Photoroom, which is told where the photograph goes before the click, and the
 * product made alone; any other reason is shown as the studio said it.
 * "lead" is what stands above the button.
 */
export function SeparateControls({ layer, lead }: { layer: ImageLayer; lead: ReactNode }) {
  const { busy, why, jobId, separate, separateWithPhotoroom, finished, dismiss } = useSeparate()
  const photoroom = usePhotoroom()
  const { campaign } = useEditorEnv()
  const picture = useAssetsById([layer.asset]).get(layer.asset)
  const standIn = !!picture && isStandIn(picture)
  const [sheet, setSheet] = useState(false)
  const alone = useRef<HTMLElement | null>(null)
  return (
    <>
      {lead}
      <div className="ed-btnrow">
        <Button size="sm" variant="secondary" icon="layers" loading={busy} onClick={separate}>
          Separate product and backdrop
        </Button>
      </div>
      {why?.kind === 'refused' ? (
        <>
          <Notice tone="hold" title={CANNOT_SEPARATE}>
            {why.message}
          </Notice>
          <div className="ed-btnrow">
            <PhotoroomSeparateButton
              state={photoroom.state}
              read={photoroom.read}
              standIn={standIn}
              disabled={busy}
              onClick={separateWithPhotoroom}
            />
            <Button
              size="sm"
              variant="secondary"
              icon="spark"
              onClick={(e) => {
                alone.current = e.currentTarget
                setSheet(true)
              }}
            >
              Generate the product alone
            </Button>
          </div>
          <PhotoroomSeparateLine
            state={photoroom.state}
            read={photoroom.read}
            backdropBy={photoroom.backdropBy}
            briefProblems={campaign.briefIssues.length}
            standIn={standIn}
            onRetry={photoroom.retry}
            className="ed-hint"
          />
          <ProductAloneSheet layer={layer} open={sheet} onClose={() => setSheet(false)} opener={alone.current} />
        </>
      ) : null}
      {jobId ? (
        <JobProgress
          key={jobId}
          jobId={jobId}
          title="Separating the product"
          cancellable={false}
          variant="card"
          onFinished={finished}
          onDismiss={dismiss}
        />
      ) : null}
      {why?.kind === 'failed' ? (
        <>
          <Notice tone="hold" title="Not separated">
            {why.message}
          </Notice>
          {why.stale ? (
            <div className="ed-btnrow">
              <Button size="sm" variant="secondary" onClick={() => window.location.reload()}>
                Reload this creative
              </Button>
            </div>
          ) : null}
        </>
      ) : null}
    </>
  )
}

/**
 * The sheet of the product alone, opened from the photograph's notice when the photograph cannot be separated (it stands in a scene, not on
 * one plain color). Its pictures can only be used for every format: the photograph is not replaced in this size alone, as that would
 * put a product with no backdrop in its place.
 */
export function ProductAloneSheet({
  layer,
  open,
  onClose,
  opener,
  resumeJobId
}: {
  layer: ImageLayer
  open: boolean
  onClose: () => void
  opener: HTMLElement | null | undefined
  /** A job a notice or a row of the activity list took the person back to: the panel follows it, running or ended. */
  resumeJobId?: string
}) {
  return (
    <ReplaceSheet
      open={open}
      onClose={onClose}
      returnFocusTo={() => opener}
      layer={layer}
      purpose="product"
      everyFormat
      everyLabel="Use for every format"
      resumeJobId={resumeJobId}
    />
  )
}
