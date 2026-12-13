import type { ReactNode } from 'react'
import { Button } from './Button'
import { cx } from './cx'
import type { IconName } from './icons'
import { StageLine, type StepInfo } from './Stages'
import './guide.css'

export interface GuideAction {
  label: string
  icon?: IconName
  disabled?: boolean
  onClick: () => void
}

export interface GuideBandProps {
  /** Where this sits in the path: "Step 4 of 5". Read aloud; the stages show it too. */
  step?: string
  /** The one sentence: what to do next. Leave out to show only the stages. */
  title?: string
  /** The reason: "A creative that is to fix cannot be approved yet." */
  why?: string
  /** The one button: the only vermilion button on the screen. */
  action?: GuideAction
  /** The path is complete: the label reads "Done" instead of "Next". */
  done?: boolean
  /** The word before the title when it is not "Next": "Now" on the screen the step belongs to. */
  kicker?: string
  /** The left of the strip: the breadcrumb and campaign switcher. */
  lead?: ReactNode
  /** The five stages with their state; they sit between the lead and the next step. */
  steps?: readonly StepInfo[]
  onStep?: (key: string) => void
  className?: string
}

/**
 * One calm row in a rounded panel: where you are, the five stages with their state, and the next thing to do
 * with its one vermilion button.
 */
export function GuideBand({ step, title, why, action, done, kicker, lead, steps, onStep, className }: GuideBandProps) {
  const hasSteps = !!steps && steps.length > 0
  return (
    <div
      className={cx('guide', done && 'done', hasSteps && 'guide-steps', className)}
      role="region"
      aria-label={step ? 'What to do next, ' + step.toLowerCase() : 'What to do next'}
    >
      {lead ? <div className="g-lead">{lead}</div> : null}
      {hasSteps ? <StageLine steps={steps} onStep={onStep} /> : null}
      {title ? (
        <div className="g-next" title={hasSteps ? why : undefined}>
          <div className="g-text">
            <span className="g-t" title={(done ? 'Done: ' : (kicker ?? 'Next') + ': ') + title}>
              <span className="g-k">{done ? 'Done:' : (kicker ?? 'Next') + ':'}</span> {title}
            </span>
            {why ? <span className="g-why">{why}</span> : null}
          </div>
          {action ? (
            <Button
              variant="attention"
              size="sm"
              iconAfter={action.icon ?? 'arrow'}
              disabled={action.disabled}
              onClick={action.onClick}
            >
              {action.label}
            </Button>
          ) : null}
        </div>
      ) : null}
    </div>
  )
}
