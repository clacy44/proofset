import { cx } from './cx'
import { Icon } from './icons'
import type { MenuItem } from './MoreMenu'

export interface MenuRowProps {
  item: MenuItem
  /** Some item of the menu is one of a choice, so an item that is not one keeps an empty slot and the labels line up. */
  inChoice: boolean
  /** The id of the reason under a disabled item, which the item is described by. */
  reasonId: string
  /** Gives the menu the button of the row, to move the focus to it. */
  rowRef: (el: HTMLButtonElement | null) => void
  onChoose: () => void
}

/** One item of a menu: its icon or check mark, its label (in the mono face when asked), a quiet detail, the reason it is off, and a note at the end. */
export function MenuRow({ item, inChoice, reasonId, rowRef, onChoose }: MenuRowProps) {
  const choice = item.checked !== undefined
  return (
    <button
      ref={rowRef}
      type="button"
      role={choice ? 'menuitemradio' : 'menuitem'}
      aria-checked={choice ? item.checked : undefined}
      tabIndex={-1}
      className={cx(
        'mm-item',
        item.tone === 'danger' && 'mm-danger',
        item.disabled && 'mm-off',
        choice && item.checked && 'mm-on'
      )}
      aria-disabled={item.disabled || undefined}
      aria-describedby={item.disabled && item.reason ? reasonId : undefined}
      onClick={onChoose}
    >
      {choice ? (
        <span className="mm-icon mm-check" aria-hidden="true">
          {item.checked ? <Icon name="check" size={18} strokeWidth={2.2} /> : null}
        </span>
      ) : item.icon ? (
        <Icon name={item.icon} size={18} className="mm-icon" />
      ) : inChoice ? (
        <span className="mm-icon mm-check" aria-hidden="true" />
      ) : null}
      <span className="mm-text">
        <span className={cx('mm-label', item.mono && 'mm-mono')}>{item.label}</span>
        {item.detail ? <span className="mm-detail">{item.detail}</span> : null}
        {item.disabled && item.reason ? (
          <span className="mm-reason" id={reasonId}>
            {item.reason}
          </span>
        ) : null}
      </span>
      {item.note ? <span className="mm-note">{item.note}</span> : null}
    </button>
  )
}
