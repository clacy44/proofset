import { useEffect, useRef } from 'react'
import type { Format } from '../api/types'
import { languageName } from '../shared/languages'
import { StateBadge } from '../shared/StateBadge'
import { Spinner } from '../ui'
import { renderSrc } from '../campaign-page/creatives/render'
import { Dot } from './ReviewParts'
import { stateKeyOf, type ReviewRow } from './reviewModel'

/** One creative of the list, on one line: its picture, its size and language, why it is in its state (a few words) and the state. */
interface RowProps {
  row: ReviewRow
  format: Format | undefined
  campaignId: string
  selected: boolean
  /** The few words of why; empty when the rows share the reason and the page says it once above the list. */
  reason: string
  /** The campaign has more than one language: only then does a row say which one it is (the detail always does). */
  showLanguage: boolean
  onSelect: (key: string) => void
}

export function Row({ row, format, campaignId, selected, reason, showLanguage, onSelect }: RowProps) {
  const { cell } = row
  const state = stateKeyOf(row.state)
  const ref = useRef<HTMLButtonElement>(null)
  useEffect(() => {
    if (selected) ref.current?.scrollIntoView({ block: 'nearest' })
    // Only when the choice changes, not on every list update.
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [selected, cell.key])
  return (
    <li>
      <button
        ref={ref}
        type="button"
        className="rv-row"
        data-key={cell.key}
        data-state={row.state}
        aria-current={selected ? 'true' : undefined}
        onClick={() => onSelect(cell.key)}
      >
        <span className="rv-thumb">
          <img
            src={renderSrc(
              { campaignId, productId: cell.productId, formatId: cell.formatId, locale: cell.locale },
              0.25,
              cell.revision
            )}
            alt=""
            loading="lazy"
            decoding="async"
          />
        </span>
        <span className="rv-row-title">
          <b>{format?.name ?? cell.formatId}</b>
          {showLanguage ? (
            <>
              <Dot />
              <span>{languageName(cell.locale)}</span>
            </>
          ) : null}
        </span>
        {reason ? <span className="rv-reason">{reason}</span> : null}
        {state ? <StateBadge state={state} /> : <Spinner size={14} label="Reading the review" />}
      </button>
    </li>
  )
}
