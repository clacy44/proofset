import { useId } from 'react'
import { cx } from './cx'
import { Icon } from './icons'
import './stages.css'

/** Where a step of the path stands. */
export type StepState = 'done' | 'current' | 'todo' | 'locked'

export interface StepInfo {
  key: string
  /** "Brief", "Assets", "Design", "Review", "Export". */
  label: string
  state: StepState
  /** The state in a few words, at most about 14 characters: "2/2 pictures", "1 blocking". It is never cut off. */
  text: string
  /** The longer wording, for the tooltip and the spoken name: "1 to fix, 1 warning". Defaults to the text. */
  detail?: string
  /** The step is finished. A finished step keeps its check even while it is the screen you are on. Defaults to state "done". */
  done?: boolean
  /** The step the next-step button points at: the only stage drawn in vermilion. */
  next?: boolean
  /** The text needs attention. */
  attention?: boolean
  /** The text is a warning that is not an error ("1 stand-in"): drawn in amber, with no check. */
  warn?: boolean
  /** Why a locked step is not available yet ("Finish the brief first"). It shows beside the stage on hover and on keyboard focus. */
  reason?: string
}

/** What a stage says in one line: "Review \u00b7 1 to fix". Used for its tooltip and its spoken name. */
export function stepTabLabel(step: Pick<StepInfo, 'label' | 'text'> & { detail?: string }): string {
  const text = (step.detail ?? step.text).trim()
  return text ? step.label + ' \u00b7 ' + text : step.label
}

/** The state of a step in a word, for people who cannot see its mark. */
export function stepStateWord(state: StepState): string {
  switch (state) {
    case 'done':
      return 'done'
    case 'current':
      return 'you are here'
    case 'locked':
      return 'not available yet'
    case 'todo':
      return 'to do'
  }
}

export interface StageLineProps {
  steps: readonly StepInfo[]
  onStep?: (key: string) => void
  className?: string
}

/**
 * The five stages of a campaign as dots on a thin line, each with its state in words. The stage you are on is set in
 * ink at weight 600, a finished stage keeps its green check, and vermilion marks only the stage the next step points at.
 */
export function StageLine({ steps, onStep, className }: StageLineProps) {
  const uid = useId()
  return (
    <nav className={cx('stages', className)} aria-label="Campaign steps">
      <ol>
        {steps.map((s, i) => {
          const locked = s.state === 'locked'
          const tip = locked && s.reason ? uid + '-' + s.key : undefined
          const done = s.done ?? s.state === 'done'
          return (
            <li
              key={s.key}
              className={cx(
                'stage',
                done && 'done',
                s.state === 'current' && 'on',
                locked && 'lock',
                s.next && 'next',
                s.attention && 'hot',
                s.warn && 'warn'
              )}
            >
              <button
                type="button"
                aria-current={s.state === 'current' ? 'step' : undefined}
                aria-label={stepTabLabel(s) + ', ' + stepStateWord(s.state)}
                aria-disabled={locked || undefined}
                aria-describedby={tip}
                title={locked ? undefined : stepTabLabel(s)}
                onClick={locked ? undefined : () => onStep?.(s.key)}
              >
                <span className="stage-dot" aria-hidden="true">
                  {done ? (
                    <Icon name="check" size={12} strokeWidth={2.6} />
                  ) : locked ? (
                    <Icon name="lock" size={11} strokeWidth={2} />
                  ) : (
                    i + 1
                  )}
                </span>
                <span className="stage-tx">
                  <b>{s.label}</b>
                  <small>{s.text}</small>
                </span>
              </button>
              {tip ? (
                <span id={tip} role="tooltip" className="stage-tip">
                  {s.reason}
                </span>
              ) : null}
              {i < steps.length - 1 ? <i className="stage-line" aria-hidden="true" /> : null}
            </li>
          )
        })}
      </ol>
    </nav>
  )
}
