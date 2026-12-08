import type { ReactNode } from 'react'
import { cx } from './cx'
import './heading.css'

export interface SectionHeadingProps {
  /** 1-based position of the section. Shown only for numeral "arabic", where the order matters. */
  index: number
  /** arabic: a small step number before the title (the parts of a form); roman: no number (a card on a page). */
  numeral?: 'arabic' | 'roman'
  title: string
  /** A note after the title: "2 of 2 with a hero". */
  meta?: ReactNode
  /** A control at the right edge, such as a quiet link. */
  action?: ReactNode
  level?: 2 | 3
  className?: string
}

/** A plain heading for a part of a form or a card, in sentence case. */
export function SectionHeading({
  index,
  numeral = 'arabic',
  title,
  meta,
  action,
  level = 2,
  className
}: SectionHeadingProps) {
  const Tag = level === 2 ? 'h2' : 'h3'
  return (
    <Tag className={cx('sechead', className)}>
      {numeral === 'arabic' ? (
        <b className="sechead-n" aria-hidden="true">
          {index}
        </b>
      ) : null}
      <span className="sechead-t">{title}</span>
      {meta ? <em>{meta}</em> : null}
      {action ? <span className="sechead-action">{action}</span> : null}
    </Tag>
  )
}

export interface SluglineProps {
  /** Short phrases shown as one quiet line: "Asset library", "12 of 40 assets". */
  items: readonly string[]
  className?: string
}

/** A quiet line of context above a title (kept for older screens; PageHeader needs none). */
export function Slugline({ items, className }: SluglineProps) {
  return <div className={cx('slugline', className)}>{items.join(' \u00b7 ')}</div>
}

export interface PageHeaderProps {
  /** What the screen is: "Campaigns", "Creative review". Bricolage Grotesque, upright. */
  title: ReactNode
  /** One sentence saying what the screen is for. */
  description?: ReactNode
  /** The screen's one main action, and any others, at the right. */
  actions?: ReactNode
  /** A status next to the title (a StatusBadge). */
  status?: ReactNode
  level?: 1 | 2
  className?: string
}

/** How every screen opens: a plain title, one sentence on what the screen is for, and its main action. */
export function PageHeader({ title, description, actions, status, level = 1, className }: PageHeaderProps) {
  const Tag = level === 1 ? 'h1' : 'h2'
  return (
    <header className={cx('pagehdr', className)}>
      <div className="pagehdr-text">
        <div className="pagehdr-row">
          <Tag>{title}</Tag>
          {status}
        </div>
        {description ? <p>{description}</p> : null}
      </div>
      {actions ? <div className="pagehdr-actions">{actions}</div> : null}
    </header>
  )
}
