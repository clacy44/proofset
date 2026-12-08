import type { ReactNode } from 'react'
import { cx } from './cx'
import './empty.css'

export interface EmptyStateProps {
  /** A small mono label above the title: "Not available", "Nothing here yet". */
  eyebrow?: string
  title: string
  /** One or two sentences: why it is empty and what to do. */
  children?: ReactNode
  /** The way out: a Button or two. */
  action?: ReactNode
  /** dashed: a ruled box on the table; plain: no box, for a list that has nothing in it. */
  frame?: 'dashed' | 'plain'
  className?: string
}

/** What a screen says when it has nothing to show: honest, specific, with the next step beside it. */
export function EmptyState({ eyebrow, title, children, action, frame = 'dashed', className }: EmptyStateProps) {
  return (
    <section className={cx('empty', frame === 'dashed' && 'empty-dashed', className)}>
      <span className="empty-art" aria-hidden="true">
        <i />
        <i />
      </span>
      {eyebrow ? <span className="empty-eyebrow">{eyebrow}</span> : null}
      <h3>{title}</h3>
      {children ? <p>{children}</p> : null}
      {action ? <div className="empty-action">{action}</div> : null}
    </section>
  )
}
