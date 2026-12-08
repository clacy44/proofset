import type { ReactNode } from 'react'
import { cx } from './cx'
import './panel.css'

export interface PanelProps {
  /** A section header above the panel: 13 px, semibold, in the secondary colour. */
  title?: string
  /** A control at the right of the header. */
  action?: ReactNode
  /** A sentence under the panel. */
  footnote?: ReactNode
  /** none: the panel holds ListRows edge to edge; normal: the panel pads its content. */
  padding?: 'normal' | 'none'
  children?: ReactNode
  className?: string
}

/** A grouped panel on the warm ground: rounded, almost borderless. Rows go inside it, never another box. */
export function Panel({ title, action, footnote, padding = 'normal', children, className }: PanelProps) {
  return (
    <section className={cx('panel-group', className)}>
      {title || action ? (
        <header className="panel-head">
          {title ? <h2>{title}</h2> : <span />}
          {action}
        </header>
      ) : null}
      <div className={cx('panel', padding === 'none' && 'panel-flush')}>{children}</div>
      {footnote ? <p className="panel-foot">{footnote}</p> : null}
    </section>
  )
}
