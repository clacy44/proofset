import type { ReactNode } from 'react'
import { cx } from './cx'
import { Icon, type IconName } from './icons'
import './notice.css'

export interface NoticeProps {
  /** hold: a vermilion box that stops the way ahead; note: a quiet ruled box. */
  tone?: 'hold' | 'note'
  title?: string
  icon?: IconName
  children?: ReactNode
  /** The way past it: a Button. */
  action?: ReactNode
  className?: string
}

/** A short message in a box beside a form or a list: "Export is on hold: 1 creative to fix". */
export function Notice({ tone = 'note', title, icon, children, action, className }: NoticeProps) {
  const mark = icon ?? (tone === 'hold' ? 'warn' : 'spark')
  return (
    <div className={cx('notice', 'notice-' + tone, className)} role={tone === 'hold' ? 'alert' : 'note'}>
      <Icon name={mark} size={tone === 'hold' ? 22 : 16} />
      <div className="notice-body">
        {title ? <b>{title}</b> : null}
        {children ? <span>{children}</span> : null}
      </div>
      {action}
    </div>
  )
}
