import { useRef, useState } from 'react'
import { urls } from '../api/http'
import type { Asset } from '../api/types'
import { Button, cx, MoreMenu, StatusBadge } from '../ui'
import { candidateLine, shapeLabel } from './generateModel'
import { CandidatePicture } from './preview/CandidatePicture'
import { PreviewFocus } from './preview/PreviewFocus'

export type Decision = 'here' | 'every' | 'reject'

export function Candidate({
  asset,
  fresh,
  busy,
  locked,
  everyLabel,
  hereLabel,
  onHere,
  onEvery,
  onReject,
  onAgain
}: {
  asset: Asset
  fresh: boolean
  busy: Decision | undefined
  /** Another candidate is being accepted: this one waits, so one press makes one change. */
  locked: boolean
  everyLabel: string
  hereLabel: string
  onHere?: () => void
  onEvery?: () => void
  onReject: () => void
  onAgain: () => void
}) {
  const p = asset.provenance
  const stand = p.placeholder
  const made = candidateLine(asset)
  const [larger, setLarger] = useState(false)
  const opener = useRef<HTMLElement | null>(null)
  return (
    <article
      className={cx('gp-cand', fresh && 'fresh')}
      data-asset={asset.id}
      data-placeholder={stand || undefined}
      aria-busy={busy !== undefined || undefined}
    >
      <div className="gp-cand-img">
        <CandidatePicture
          asset={asset}
          onLarger={(button) => {
            opener.current = button
            setLarger(true)
          }}
        />
        {fresh ? <span className="gp-new">New</span> : null}
        <a
          className="gp-full"
          href={urls.assetOriginal(asset.id)}
          target="_blank"
          rel="noreferrer"
          aria-label={'Open ' + asset.name + ' at full size'}
        >
          Full size
        </a>
      </div>
      <div className="gp-cand-meta">
        <b>
          {shapeLabel(p.shape)}
          {p.shape ? ' ' : ''}
          <span className="mono">{asset.file.width + ' \u00d7 ' + asset.file.height}</span>
        </b>
        {made ? <small>{made}</small> : null}
        {stand ? <StatusBadge status="warning" label="Stand-in" /> : null}
      </div>
      <div className={cx('gp-cand-act', onHere && !onEvery && 'gp-cand-act-one')}>
        {onHere ? (
          <Button
            size="sm"
            variant={onEvery ? 'secondary' : 'primary'}
            loading={busy === 'here'}
            disabled={busy !== undefined || locked}
            onClick={onHere}
          >
            {hereLabel}
          </Button>
        ) : null}
        {onEvery ? (
          <Button
            size="sm"
            variant={onHere ? 'secondary' : 'primary'}
            loading={busy === 'every'}
            disabled={busy !== undefined || locked}
            onClick={onEvery}
          >
            {everyLabel}
          </Button>
        ) : null}
        <MoreMenu
          label={'More for this picture'}
          className="gp-cand-more"
          disabled={busy !== undefined || locked}
          items={[
            { label: 'Start from this', icon: 'regen', onSelect: onAgain },
            { label: 'Reject', tone: 'danger', onSelect: onReject }
          ]}
        />
      </div>
      {larger ? (
        <PreviewFocus
          asset={asset}
          opener={opener.current}
          onClose={() => setLarger(false)}
          here={onHere ? { label: hereLabel, run: onHere } : undefined}
          every={onEvery ? { label: everyLabel, run: onEvery } : undefined}
          disabled={busy !== undefined || locked}
        />
      ) : null}
    </article>
  )
}

/** The picture the layer shows now, first among the candidates: a label and its size, and nothing to press. */
export function CurrentTile({ asset }: { asset: Asset }) {
  return (
    <article className="gp-current" data-current={asset.id}>
      <div className="gp-cand-img">
        <CandidatePicture asset={asset} current />
      </div>
      <div className="gp-cand-meta">
        <b>
          Current <span className="mono">{asset.file.width + ' \u00d7 ' + asset.file.height}</span>
        </b>
      </div>
    </article>
  )
}
