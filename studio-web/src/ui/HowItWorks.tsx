import { useState } from 'react'
import { cx } from './cx'
import { Icon } from './icons'
import { browserStore } from './browserStore'
import './howitworks.css'

export interface HowItWorksStep {
  label: string
  /** One short line. */
  text: string
}

/** The five parts of a campaign, one line each, for someone who has not seen the product before. */
export const HOW_IT_WORKS_STEPS: readonly HowItWorksStep[] = [
  { label: 'Brief', text: 'Say what you are promoting, to whom, and where it will run.' },
  { label: 'Assets', text: 'Add your images and logos, and choose a product picture and a backdrop for each product.' },
  { label: 'Design', text: 'The app lays out every product, size and language for you.' },
  { label: 'Review', text: 'Each creative is checked against the brand rules, then approved.' },
  { label: 'Export', text: 'Download the approved creatives as one ZIP.' }
]

/** Where the "dismissed" choice is remembered unless the caller picks another key. */
export const HOW_IT_WORKS_KEY = 'proofset.how-it-works.dismissed'

/** True when the person closed this strip before. Never throws: a blocked or missing store means "not dismissed". */
export function wasDismissed(store: Pick<Storage, 'getItem'> | undefined, key: string): boolean {
  try {
    return store?.getItem(key) === '1'
  } catch {
    return false
  }
}

export interface HowItWorksProps {
  steps?: readonly HowItWorksStep[]
  /** Remembers the dismissal under this key. */
  storageKey?: string
  /** Takes over the dismissed state (and skips the storage) when given. */
  dismissed?: boolean
  onDismiss?: () => void
  className?: string
}

/** A compact, dismissible strip that says in five lines what the product does. */
export function HowItWorks({
  steps = HOW_IT_WORKS_STEPS,
  storageKey = HOW_IT_WORKS_KEY,
  dismissed,
  onDismiss,
  className
}: HowItWorksProps) {
  const [gone, setGone] = useState(() => wasDismissed(browserStore(), storageKey))
  const hidden = dismissed ?? gone
  if (hidden) return null
  const close = () => {
    setGone(true)
    try {
      browserStore()?.setItem(storageKey, '1')
    } catch {
      /* a blocked store only means it comes back next visit */
    }
    onDismiss?.()
  }
  return (
    <section className={cx('how', className)} aria-label="How it works">
      <div className="how-h">
        <h2>How it works</h2>
        <button type="button" className="how-x" onClick={close} aria-label="Dismiss how it works">
          <Icon name="x" size={14} />
        </button>
      </div>
      <ol className="how-steps">
        {steps.map((s, i) => (
          <li key={s.label}>
            <b>
              <span className="how-n" aria-hidden="true">
                {i + 1}
              </span>
              {s.label}
            </b>
            <span>{s.text}</span>
          </li>
        ))}
      </ol>
    </section>
  )
}
