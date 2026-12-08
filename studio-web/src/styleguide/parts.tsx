import type { ReactNode } from 'react'
import { cx } from '../ui'

/** ?part=chrome,feedback shows only those parts: handy for a screenshot of one region. */
export function onlyParts(): string[] | undefined {
  if (typeof window === 'undefined') return undefined
  return new URLSearchParams(window.location.search).get('part')?.split(',')
}

export function Part({ id, title, note, children }: { id: string; title: string; note?: string; children: ReactNode }) {
  const only = onlyParts()
  if (only && !only.includes(id)) return null
  return (
    <section className="dev-part" id={id}>
      <h2 className="dev-part-h">
        <span>{title}</span>
        {note ? <em>{note}</em> : null}
      </h2>
      {children}
    </section>
  )
}

export function Row({ label, children, wrap = true }: { label?: string; children: ReactNode; wrap?: boolean }) {
  return (
    <div className={cx('dev-row', !label && 'dev-row-bare')}>
      {label ? <span className="dev-label">{label}</span> : null}
      <div className={cx('dev-items', wrap && 'dev-wrap')}>{children}</div>
    </div>
  )
}
