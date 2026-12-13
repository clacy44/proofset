import type { Ref } from 'react'
import { Spinner } from '../ui'
import type { PillView } from './activityModel'
import './activity.css'

export interface ActivityPillProps {
  pill: PillView
  open: boolean
  /** True for a moment after a job ended: one ring of the accent. */
  flash?: boolean
  controls?: string
  onClick: () => void
  buttonRef?: Ref<HTMLButtonElement>
}

/** The indicator in the top bar: the quiet word "Activity", or what runs, or what finished and waits to be seen. */
export function ActivityPill({ pill, open, flash, controls, onClick, buttonRef }: ActivityPillProps) {
  const running = pill.running > 0
  const waiting = pill.ready > 0
  return (
    <button
      type="button"
      ref={buttonRef}
      className="act-pill"
      data-state={pill.state}
      data-tone={pill.tone}
      data-flash={flash ? '' : undefined}
      aria-label={pill.ariaLabel}
      aria-haspopup="dialog"
      aria-expanded={open}
      aria-controls={controls}
      onClick={onClick}
    >
      {running ? <Spinner size={12} label="" /> : null}
      {waiting && !running ? <i className="act-dot" aria-hidden="true" /> : null}
      <span className="act-pill-text">
        {pill.state === 'running' && pill.count !== undefined ? (
          <>
            {pill.lead}
            {' \u00b7 '}
            <span className="mono">{pill.count}</span>
          </>
        ) : (
          pill.text
        )}
      </span>
      {waiting && running ? <i className="act-dot" aria-hidden="true" /> : null}
    </button>
  )
}
