import { createContext, useContext, useId, type CSSProperties, type MouseEvent, type ReactNode } from 'react'
import { UNSAFE_DataRouterContext, useLinkClickHandler } from 'react-router'
import { cx } from './cx'
import { Icon, type IconName } from './icons'
import { Panel } from './Panel'
import './groupedlist.css'

const InList = createContext(false)

export interface GroupedListProps {
  /** A small label above the group, in sentence case. */
  header?: string
  /** A sentence under the group. */
  footer?: ReactNode
  /** Names the list for assistive technology when there is no header. */
  label?: string
  /** The rows. */
  children: ReactNode
  className?: string
}

/**
 * The settings-list look: one rounded group, one hairline between rows, an optional small header above and a footer
 * below. Put ListRows (and Disclosures) in it, and nothing else: one job to a row, no box inside a box.
 */
export function GroupedList({ header, footer, label, children, className }: GroupedListProps) {
  return (
    <Panel title={header} footnote={footer} padding="none" className={cx('glist', className)}>
      <div role="list" aria-label={header ?? label}>
        <InList.Provider value>{children}</InList.Provider>
      </div>
    </Panel>
  )
}

/** Sets whether rows below are items of a list: a Disclosure body is not one, unless it holds its own GroupedList. */
export function ListScope({ inList, children }: { inList: boolean; children: ReactNode }) {
  return <InList.Provider value={inList}>{children}</InList.Provider>
}

/** The list item that holds a row inside a GroupedList (and a plain block outside one). */
export function ListItem({ children }: { children: ReactNode }) {
  const inList = useContext(InList)
  return (
    <div className="lrow-item" role={inList ? 'listitem' : undefined}>
      {children}
    </div>
  )
}

export interface RowSwatchProps {
  /** Any CSS colour, from a brand kit: it is the one place a literal colour is allowed, because it is the data. */
  color: string
  /** Names the colour for assistive technology; leave out when the row's title already does. */
  label?: string
}

/** A round colour chip for the leading slot of a row. */
export function RowSwatch({ color, label }: RowSwatchProps) {
  return (
    <span
      className="lrow-swatch"
      style={{ '--swatch': color } as CSSProperties}
      role={label ? 'img' : undefined}
      aria-label={label}
      aria-hidden={label ? undefined : true}
    />
  )
}

/** A path inside the application (a route, a query or a hash), as opposed to an address of another site or a mail link. */
const isInApp = (href: string): boolean => !/^([a-z][a-z0-9+.-]*:|\/\/)/i.test(href)

interface RowLinkProps {
  href: string
  className: string
  describedBy?: string
  /** An explicit handler: it wins, and the click is not left to the router. */
  onClick?: () => void
  children: ReactNode
}

const plainClick = (e: MouseEvent<HTMLAnchorElement>) =>
  !(e.defaultPrevented || e.button !== 0 || e.metaKey || e.ctrlKey || e.shiftKey || e.altKey)

/** The anchor of a link row. With a data router above it, a plain click is a move inside the app, so the leave guard sees it. */
function RowLink({ href, className, describedBy, onClick, children }: RowLinkProps) {
  const routed = useContext(UNSAFE_DataRouterContext) !== null && !onClick && isInApp(href)
  if (routed) {
    return (
      <RoutedRowLink href={href} className={className} describedBy={describedBy}>
        {children}
      </RoutedRowLink>
    )
  }
  return (
    <a
      className={className}
      href={href}
      aria-describedby={describedBy}
      onClick={
        onClick
          ? (e) => {
              if (!plainClick(e)) return
              e.preventDefault()
              onClick()
            }
          : undefined
      }
    >
      {children}
    </a>
  )
}

/** Its own component, so the router's hook is called only where there is a router (the context does not change while it is mounted). */
function RoutedRowLink({ href, className, describedBy, children }: RowLinkProps) {
  const go = useLinkClickHandler<HTMLAnchorElement>(href)
  return (
    <a
      className={className}
      href={href}
      aria-describedby={describedBy}
      onClick={(e) => {
        if (e.defaultPrevented) return // a click that something else already took; modifier keys and other buttons are the router's to leave alone
        go(e)
      }}
    >
      {children}
    </a>
  )
}

export interface ListRowProps {
  title: ReactNode
  /** A line under the title: a count, a state, what a row does. */
  secondary?: ReactNode
  /** The old name of secondary. */
  detail?: ReactNode
  /** The slot before the text: a swatch, a thumbnail, any small mark. Replaces icon and thumb. */
  leading?: ReactNode
  /** A line icon on a soft tile, as the leading slot. */
  icon?: IconName
  /** A thumbnail (40 px square) as the leading slot. */
  thumb?: ReactNode
  /** The slot at the end: value text, a badge, a switch, a button. A row that is a button or a link takes no switch or button here. */
  trailing?: ReactNode
  /** The chevron of a row that goes somewhere. Shown by default on a button or a link, never on a danger row. */
  chevron?: boolean
  /** Makes the row a link. With a router above, a plain click moves inside the app (the leave guard sees it) and a modified click opens the address the browser's way; an address of another site loads as usual. */
  href?: string
  /** Makes the row a button (with an href as well: this handler wins over the router's, and a modified click still opens the href). */
  onClick?: () => void
  /** "danger" is a destructive row: red text, and it belongs last in its group. */
  tone?: 'default' | 'danger'
  /** The row cannot be used now. It stays focusable so its reason can be read. */
  disabled?: boolean
  /** Why it cannot be used, in place of the secondary line. */
  disabledReason?: ReactNode
  className?: string
}

/**
 * One row of a GroupedList: an optional leading slot, a title, an optional secondary line, an optional trailing slot
 * and an optional chevron. It is static, or a button (onClick), or a link (href). At least 48 px tall.
 */
export function ListRow({
  title,
  secondary,
  detail,
  leading,
  icon,
  thumb,
  trailing,
  chevron,
  href,
  onClick,
  tone = 'default',
  disabled,
  disabledReason,
  className
}: ListRowProps) {
  const noteId = useId()
  const kind = href || onClick ? (disabled ? 'dead' : href ? 'link' : 'button') : 'static'
  const interactive = kind !== 'static'
  const note = disabled && disabledReason ? disabledReason : (secondary ?? detail)
  const lead =
    leading ??
    (thumb ? (
      <span className="lrow-thumb">{thumb}</span>
    ) : icon ? (
      <span className="lrow-icon">
        <Icon name={icon} />
      </span>
    ) : null)
  const showChevron = chevron ?? (interactive && tone !== 'danger')
  const value =
    typeof trailing === 'string' || typeof trailing === 'number' ? (
      <span className="lrow-value" title={String(trailing)}>
        {trailing}
      </span>
    ) : (
      trailing
    )
  const cls = cx('lrow', interactive && 'lrow-i', tone === 'danger' && 'lrow-danger', disabled && 'lrow-off', className)
  const body = (
    <>
      {lead ? <span className="lrow-lead">{lead}</span> : null}
      <span className="lrow-body">
        <span className="lrow-text">
          <span className="lrow-title">{title}</span>
          {note ? (
            <span className="lrow-note" id={noteId}>
              {note}
            </span>
          ) : null}
        </span>
        {value ? <span className="lrow-trail">{value}</span> : null}
        {showChevron ? <Icon name="chev" className="lrow-chev" size={16} /> : null}
      </span>
    </>
  )
  const described = note ? noteId : undefined
  let row: ReactNode
  if (kind === 'link') {
    row = (
      <RowLink className={cls} href={href!} describedBy={described} onClick={onClick}>
        {body}
      </RowLink>
    )
  } else if (kind === 'button' || kind === 'dead') {
    row = (
      <button
        type="button"
        className={cls}
        aria-disabled={kind === 'dead' || undefined}
        aria-describedby={described}
        onClick={kind === 'button' ? onClick : undefined}
      >
        {body}
      </button>
    )
  } else {
    row = (
      <div className={cls} aria-describedby={described} aria-disabled={disabled || undefined}>
        {body}
      </div>
    )
  }
  return <ListItem>{row}</ListItem>
}
