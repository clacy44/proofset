import type { ReactNode } from 'react'
import { cx } from './cx'
import './breadcrumb.css'

export interface BreadcrumbItem {
  label: string
  /** A link target. Leave out on the last item (where you are). */
  href?: string
  onClick?: () => void
  /** Replaces the label with your own element (the campaign switcher). */
  node?: ReactNode
}

export interface BreadcrumbProps {
  items: readonly BreadcrumbItem[]
  className?: string
}

/** "Campaigns / Golden Mornings": where you are, with a way back up. The last item is the current page. */
export function Breadcrumb({ items, className }: BreadcrumbProps) {
  return (
    <nav className={cx('crumbs', className)} aria-label="Breadcrumb">
      <ol>
        {items.map((it, i) => {
          const last = i === items.length - 1
          return (
            <li key={i}>
              {it.node ??
                (last || (!it.href && !it.onClick) ? (
                  <span className="crumbs-here" aria-current={last ? 'page' : undefined}>
                    {it.label}
                  </span>
                ) : (
                  <a
                    href={it.href ?? '#'}
                    onClick={(e) => {
                      if (it.onClick) {
                        e.preventDefault()
                        it.onClick()
                      }
                    }}
                  >
                    {it.label}
                  </a>
                ))}
              {last ? null : (
                <span className="crumbs-sep" aria-hidden="true">
                  /
                </span>
              )}
            </li>
          )
        })}
      </ol>
    </nav>
  )
}
