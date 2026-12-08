import { useId, useState, type ReactNode } from 'react'
import { cx } from './cx'
import { ListItem, ListScope } from './GroupedList'
import { Icon, type IconName } from './icons'
import './groupedlist.css'
import './disclosure.css'

export interface DisclosureProps {
  title: ReactNode
  /** A line under the title (row) or beside it (plain): what is inside, in a few words. */
  secondary?: ReactNode
  /** A line icon on a soft tile, before the title (row only). */
  icon?: IconName
  /** The slot before the title (row only). Replaces icon. */
  leading?: ReactNode
  /** A value at the end, before the chevron (row only). */
  trailing?: ReactNode
  /** "row" is a row of a GroupedList; "plain" is a small quiet header on the page. */
  variant?: 'row' | 'plain'
  /** Controlled. Give onOpenChange with it. */
  open?: boolean
  onOpenChange?: (open: boolean) => void
  defaultOpen?: boolean
  /** What opens. It is not reachable by keyboard or screen reader while closed. */
  children: ReactNode
  className?: string
}

/**
 * A header that opens and closes its content: a button with aria-expanded, a chevron that points down when closed and
 * turns to point up when open, and a body (a region named by the header) whose height eases open unless the person has
 * asked for reduced motion. In a GroupedList use the row variant.
 */
export function Disclosure({
  title,
  secondary,
  icon,
  leading,
  trailing,
  variant = 'row',
  open: openProp,
  onOpenChange,
  defaultOpen = false,
  children,
  className
}: DisclosureProps) {
  const [inner, setInner] = useState(defaultOpen)
  const open = openProp ?? inner
  const bodyId = useId()
  const toggle = () => {
    if (openProp === undefined) setInner(!open)
    onOpenChange?.(!open)
  }
  const lead =
    leading ??
    (icon ? (
      <span className="lrow-icon">
        <Icon name={icon} />
      </span>
    ) : null)
  const box = (
    <div className={cx('disc', 'disc-v-' + variant, open && 'is-open', className)}>
      <button
        type="button"
        id={bodyId + '-h'}
        className={cx(variant === 'row' ? 'lrow lrow-i disc-head' : 'disc-plain')}
        aria-expanded={open}
        aria-controls={bodyId}
        onClick={toggle}
      >
        {variant === 'row' ? (
          <>
            {lead ? <span className="lrow-lead">{lead}</span> : null}
            <span className="lrow-body">
              <span className="lrow-text">
                <span className="lrow-title">{title}</span>
                {secondary ? <span className="lrow-note">{secondary}</span> : null}
              </span>
              {trailing ? <span className="lrow-trail">{trailing}</span> : null}
              <Icon name="chev" className="disc-chev" size={16} />
            </span>
          </>
        ) : (
          <>
            <Icon name="chev" className="disc-chev" size={14} />
            <span className="disc-title">{title}</span>
            {secondary ? <span className="disc-secondary">{secondary}</span> : null}
          </>
        )}
      </button>
      <div
        className="disc-fold"
        id={bodyId}
        role="region"
        aria-labelledby={bodyId + '-h'}
        aria-hidden={!open}
        inert={!open}
      >
        <div className="disc-clip">
          <div className="disc-body">
            <ListScope inList={false}>{children}</ListScope>
          </div>
        </div>
      </div>
    </div>
  )
  return variant === 'row' ? <ListItem>{box}</ListItem> : box
}
