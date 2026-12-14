import {
  Fragment,
  useEffect,
  useId,
  useLayoutEffect,
  useRef,
  useState,
  type KeyboardEvent,
  type ReactNode
} from 'react'
import { buttonClass } from './Button'
import { cx } from './cx'
import { ListItem } from './GroupedList'
import { Icon, type IconName } from './icons'
import { MenuRow } from './MenuRow'
import { arrangeItems, nextItem, placeMenu, refocusIndex, typeaheadBuffer, typeaheadIndex } from './menuModel'
import './moremenu.css'

export interface MenuItem {
  label: string
  /** Called when the item is chosen. */
  onSelect: () => void
  /** A line icon before the label. With `checked` the icon slot is the check mark instead. */
  icon?: IconName
  /** "danger" is destructive: red, and shown last after a separator whatever its place in the list. */
  tone?: 'default' | 'danger'
  /** A separator is drawn before this item, the one the destructive group has: for an action that is not one of the items above it. Nothing is drawn before the first item. */
  separatorBefore?: boolean
  /**
   * Makes the item one of a choice (role menuitemradio): true shows a check mark in the icon slot, false keeps the slot
   * empty so the labels line up. The caller flips it in onSelect; the menu closes on choosing.
   */
  checked?: boolean
  /** The item cannot be used now. It stays in the list, and its reason shows under it. */
  disabled?: boolean
  /** Why it cannot be used. */
  reason?: string
  /** A second line under the label, for any item: quiet, in the mono face (a model's name). */
  detail?: string
  /** The label is set in the mono face: for an item whose words are a code or a model's name. */
  mono?: boolean
  /** One quiet word or phrase at the end of the row, for any item ("Default"). */
  note?: string
  /** Choosing the item runs it but leaves the menu open and the focus in it: for a row that shows more rows. */
  keepsOpen?: boolean
  /** The label of a row that stays open and is taken away when this one shows: the focus it had goes here, not to the row at its place. */
  takesFocusFrom?: string
}

/** The old name of MenuItem. */
export type MoreMenuItem = MenuItem

/** What the button looks like: three dots, a small labeled button with a chevron, or a full row of a GroupedList. */
export type MenuTrigger = 'more' | 'button' | 'row'

export interface MenuButtonProps {
  /** The accessible name of the button and of its menu: "More for MigaSol", "Add language". For a button or a row, start it with the words shown. */
  label: string
  /** "more" (default) is the three-dot icon button; "button" a small secondary button with a chevron; "row" a row of a GroupedList (no chevron). */
  trigger?: MenuTrigger
  /** The words shown on a button or a row (a row's title). Not used by "more", which has only its icon. */
  children?: ReactNode
  /** A line icon before the words: on a button, in front of the label; on a row, on its soft tile. */
  icon?: IconName
  items: readonly MenuItem[]
  disabled?: boolean
  /** Which edge of the button the menu lines up with. Default: the end for "more", the start for a button or a row. */
  align?: 'start' | 'end'
  className?: string
  /** Called when the menu opens, by a press or by an arrow key: the moment to ask for items that are not known yet. */
  onOpen?: () => void
}

export interface MoreMenuProps {
  /** The name of the button, which says what the menu is for: "More for MigaSol". */
  label: string
  items: readonly MenuItem[]
  disabled?: boolean
  /** Which edge of the button the menu lines up with. */
  align?: 'start' | 'end'
  className?: string
}

/** A "more" button (three dots) that opens a menu of actions: MenuButton with the "more" trigger. */
export const MoreMenu = (p: MoreMenuProps) => <MenuButton {...p} trigger="more" />

/**
 * A button that opens a menu of actions, the one menu of the product. The trigger is three dots ("more"), a small
 * labeled button ("button") or a row of a GroupedList ("row"); the menu is the same for each. Arrow keys, Home, End and
 * typing a word move through it; Enter or Space chooses; Escape closes and the focus goes back to the button. The menu
 * opens in the top layer, so no row or panel round the button can clip it. Items with `checked` are a choice. The menu is
 * placed again when the number of items changes while it is open, so a list that arrives late stays inside the window.
 */
export function MenuButton({
  label,
  trigger = 'more',
  children,
  icon,
  items,
  disabled,
  align,
  className,
  onOpen
}: MenuButtonProps) {
  const place = align ?? (trigger === 'more' ? 'end' : 'start')
  const [open, setOpen] = useState<'first' | 'last' | null>(null)
  const id = useId()
  const button = useRef<HTMLButtonElement>(null)
  const menu = useRef<HTMLDivElement>(null)
  const rows = useRef<(HTMLButtonElement | null)[]>([])
  const typed = useRef({ word: '', at: 0 })
  /** The row that last had the focus, and the labels the menu showed when it did: where the focus goes if that row is taken away. */
  const focused = useRef(-1)
  const shown = useRef<string[]>([])
  /** Where the button was when the menu opened: a scroll that moves it leaves the menu behind, and closes it. */
  const anchored = useRef<{ top: number; left: number } | null>(null)
  const { all, rules } = arrangeItems(items)
  const labels = all.map((i) => i.label)
  const choices = items.some((i) => i.checked !== undefined)

  const close = (refocus: boolean) => {
    setOpen(null)
    if (refocus) button.current?.focus()
  }

  const show = (where: 'first' | 'last') => {
    if (open === null) onOpen?.()
    setOpen(where)
  }

  // Open in the top layer and put the menu where it belongs; again when the number of items changes while it is open.
  useLayoutEffect(() => {
    const el = menu.current
    const anchor = button.current
    if (!open || !el || !anchor) return
    if (typeof el.showPopover === 'function' && !el.matches(':popover-open')) el.showPopover()
    el.style.maxHeight = ''
    const t = anchor.getBoundingClientRect()
    const m = el.getBoundingClientRect()
    const at = placeMenu(
      { left: t.left, top: t.top, width: t.width, height: t.height },
      m,
      { width: document.documentElement.clientWidth, height: document.documentElement.clientHeight },
      place
    )
    el.style.left = at.left + 'px'
    el.style.top = at.top + 'px'
    el.style.maxHeight = at.maxHeight !== undefined ? at.maxHeight + 'px' : ''
    anchored.current = { top: t.top, left: t.left }
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [open, all.length])

  // The focus goes to the first or last item only when the menu opens, not when its items change.
  useLayoutEffect(() => {
    if (open) rows.current[open === 'last' ? all.length - 1 : 0]?.focus()
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [open])

  // The focus stays in the menu when its items change: a row that had it and is taken away (the "Asking…" row of a list that
  // arrives) hands it to the row with the same label, else the one at its place, so the keys keep working and Escape closes the menu.
  useLayoutEffect(() => {
    const was = shown.current
    shown.current = labels
    const el = menu.current
    if (!open || !el || el.contains(document.activeElement)) return
    const to = refocusIndex(
      was,
      focused.current,
      labels,
      all.map((i) => i.takesFocusFrom)
    )
    if (to !== undefined) rows.current[to]?.focus()
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [open, JSON.stringify(labels)])

  // A press elsewhere, a resize, or a scroll that moves the button closes it: a menu that stays put while its button moves is lost.
  // A scroll that does not move the button leaves it open: the menu's own list moving to show an item (the browser does
  // that before a press on a half-hidden item lands), or some other part of the page that has nothing to do with it.
  useEffect(() => {
    if (!open) return
    const away = (e: PointerEvent) => {
      const target = e.target as Node
      if (!menu.current?.contains(target) && !button.current?.contains(target)) setOpen(null)
    }
    const leave = () => setOpen(null)
    const scrolled = (e: Event) => {
      if (e.target instanceof Node && menu.current?.contains(e.target)) return
      const from = anchored.current
      const now = button.current?.getBoundingClientRect()
      if (!from || !now || Math.abs(now.top - from.top) > 0.5 || Math.abs(now.left - from.left) > 0.5) setOpen(null)
    }
    document.addEventListener('pointerdown', away)
    window.addEventListener('resize', leave)
    window.addEventListener('scroll', scrolled, true)
    return () => {
      document.removeEventListener('pointerdown', away)
      window.removeEventListener('resize', leave)
      window.removeEventListener('scroll', scrolled, true)
    }
  }, [open])

  const choose = (item: MenuItem) => {
    if (item.disabled) return
    if (item.keepsOpen) {
      item.onSelect()
      return
    }
    close(true) // the focus is back on the button before the action runs, so a sheet it opens gives it back here
    item.onSelect()
  }

  const focusRow = (i: number) => rows.current[i]?.focus()

  const onMenuKey = (e: KeyboardEvent<HTMLDivElement>) => {
    const current = rows.current.findIndex((r) => r === document.activeElement)
    if (e.key === 'Escape') {
      e.preventDefault()
      e.stopPropagation()
      close(true)
      return
    }
    if (e.key === 'Tab') {
      close(true)
      return
    }
    const to = nextItem(all.length, current, e.key)
    if (to !== undefined) {
      e.preventDefault()
      focusRow(to)
      return
    }
    // typing a word finds an item (a space is part of a word once one has begun)
    if (e.key.length === 1 && !e.ctrlKey && !e.metaKey && !e.altKey && (e.key !== ' ' || typed.current.word !== '')) {
      const now = Date.now()
      typed.current = { word: typeaheadBuffer(typed.current.word, e.key, now - typed.current.at), at: now }
      const found = typeaheadIndex(
        all.map((i) => i.label),
        current,
        typed.current.word
      )
      if (found !== undefined) focusRow(found)
      e.preventDefault()
    }
  }

  const renderItem = (item: MenuItem, i: number) => (
    <MenuRow
      item={item}
      inChoice={choices}
      reasonId={id + '-r' + i}
      rowRef={(el) => {
        rows.current[i] = el
      }}
      onChoose={() => choose(item)}
    />
  )

  const aria = {
    ref: button,
    type: 'button' as const,
    'aria-label': label,
    'aria-haspopup': 'menu' as const,
    'aria-expanded': open !== null,
    'aria-controls': open ? id : undefined,
    disabled,
    onClick: () => (open ? close(false) : show('first')),
    onKeyDown: (e: KeyboardEvent<HTMLButtonElement>) => {
      if (e.key === 'ArrowDown' || e.key === 'ArrowUp') {
        e.preventDefault()
        show(e.key === 'ArrowUp' ? 'last' : 'first')
      }
    }
  }

  const popup = open ? (
    <div
      ref={menu}
      id={id}
      className="mm-menu"
      role="menu"
      aria-label={label}
      popover="manual"
      data-align={place}
      onKeyDown={onMenuKey}
      onFocus={(e) => {
        const at = rows.current.findIndex((r) => r === (e.target as Node))
        if (at >= 0) focused.current = at
      }}
    >
      {all.map((item, i) => (
        <Fragment key={item.label}>
          {rules.has(i) ? <div className="mm-sep" role="separator" /> : null}
          {renderItem(item, i)}
        </Fragment>
      ))}
    </div>
  ) : null

  if (trigger === 'row') {
    return (
      <ListItem>
        <button {...aria} className={cx('lrow lrow-i mm-row', className)}>
          {icon ? (
            <span className="lrow-lead">
              <span className="lrow-icon">
                <Icon name={icon} />
              </span>
            </span>
          ) : null}
          <span className="lrow-body">
            <span className="lrow-text">
              <span className="lrow-title">{children}</span>
            </span>
          </span>
        </button>
        {popup}
      </ListItem>
    )
  }

  return (
    <span className={cx('mm', className)}>
      {trigger === 'button' ? (
        <button {...aria} className={buttonClass({ variant: 'secondary', size: 'sm' }, 'mm-btn')}>
          {icon ? <Icon name={icon} /> : null}
          {children}
          <Icon name="chev" size={16} className="mm-chev" />
        </button>
      ) : (
        <button {...aria} className="mm-trigger">
          <Icon name="more" size={20} />
        </button>
      )}
      {popup}
    </span>
  )
}
