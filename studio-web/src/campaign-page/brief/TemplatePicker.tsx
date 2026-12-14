import { Fragment, useEffect, useLayoutEffect, useRef, useState, type KeyboardEvent, type RefObject } from 'react'
import type { BrandView, Format, TemplateInfo } from '../../api/types'
import { arrowTarget, canRevise, foldWords, isMade, madeBy, madeFirst } from '../../design/designModel'
import { LAYOUT_WORDS } from '../../design/layoutModel'
import { useFold } from '../../design/useFold'
import { cx, Icon, MoreMenu } from '../../ui'
import { Glyph } from './Glyph'

/**
 * A standard design: the server's own drawing of it on this campaign's content (no spark: nobody made it for this brand) when the page
 * has an address for one, and the glyph, the small drawing of the idea, when there is none (a campaign with nothing saved) or the drawing cannot be loaded.
 */
function StandardPicture({ id, url, brand }: { id: string; url: string | undefined; brand: BrandView | undefined }) {
  const [failedUrl, setFailedUrl] = useState<string>()
  if (!url || failedUrl === url) return <Glyph id={id} brand={brand} />
  return (
    <span className="bf-tpl-pic" data-standard="">
      <img src={url} alt="" loading="lazy" draggable={false} onError={() => setFailedUrl(url)} />
    </span>
  )
}

/** A made design: the server's own picture of it on this campaign's content, and a small spark that says who made it. Never a stand-in drawing. */
function MadePicture({ url, by }: { url: string | undefined; by: string }) {
  const [failed, setFailed] = useState(false)
  return (
    <span className="bf-tpl-pic" data-failed={failed || undefined}>
      {url && !failed ? (
        <img src={url} alt="" loading="lazy" draggable={false} onError={() => setFailed(true)} />
      ) : (
        <small>No preview</small>
      )}
      <span className="bf-tpl-spark" role="img" aria-label={by} title={by}>
        <Icon name="spark" size={12} strokeWidth={2} />
      </span>
    </span>
  )
}

/** The trailing tile ("Design now", or "New designs" when the campaign has a made design): asks for designs to be written. Disabled with its reason when it cannot be asked for. */
export interface NewLayoutTile {
  /** Its name: the caller says which of the two it is. */
  label: string
  disabled: boolean
  /** Under the name, in a few words: why it is disabled, or that it is working. */
  note?: string
  /** The studio's own sentence about it, as the tooltip. */
  tip?: string
  open: boolean
  controls: string
  onPress: () => void
}

/**
 * What a made design's card can do besides being chosen: be revised (a line says what should change) and be removed (behind a sheet).
 * A standard design has neither. Both live in the card's "more" menu, Remove last and in red, so that a routine
 * press on the card, or on Revise, cannot reach it.
 */
export interface MadeCardActions {
  /** Why Revise cannot be used now: what the tile says when it is disabled; undefined when it can be used. */
  reviseOff?: { reason: string; note?: string }
  onRevise: (template: TemplateInfo) => void
  onRemove: (template: TemplateInfo) => void
}

export interface TemplatePickerProps {
  templates: TemplateInfo[]
  value: string
  brand: BrandView | undefined
  onChange: (id: string) => void
  /** The address of the server's drawing of a design on this campaign, made or standard (none where there is no campaign). */
  previewFor?: (templateId: string) => string | undefined
  /** Adds the tile that asks for designs after the cards. */
  newTile?: NewLayoutTile
  /** Gives each made design's card a menu with Revise and Remove. */
  madeActions?: MadeCardActions
  /** Draws the standard designs (default). False while the model designs and the person has not asked for them: made designs only. */
  showStandard?: boolean
  /** The standard designs were just brought in by a press: their cards fade in. */
  revealed?: boolean
  /** The id of the group of cards: what the control that shows the standard designs points at. */
  groupId?: string
}

/** How many columns the grid has now (the cards have a least width, so it follows the width of the brief); 3 until it is measured. */
function useColumns(ref: RefObject<HTMLElement | null>, fallback = 3): number {
  const [columns, setColumns] = useState(fallback)
  useLayoutEffect(() => {
    const el = ref.current
    if (!el) return
    const read = () => {
      const tracks = getComputedStyle(el)
        .gridTemplateColumns.split(' ')
        .filter((w) => parseFloat(w) > 0).length
      if (tracks > 0) setColumns(tracks)
    }
    read()
    const watch = new ResizeObserver(read)
    watch.observe(el)
    return () => watch.disconnect()
  }, [ref])
  return columns
}

/**
 * The design choice: made designs first, then (under a caption, only when both kinds are drawn) the standard ones. One card per
 * design, with a drawing and its name (the sentence about it is the card's tooltip), and the tile that asks for new designs.
 *
 * Twelve standard designs would fill the screen, so they are drawn in two rows and the rest wait behind "Show all 12 standard designs" (the
 * chosen design is never one of the hidden: it opens the list). The arrow keys move the focus from card to card, and past the last card
 * drawn they open the rest. The made designs are always all drawn.
 */
export function TemplatePicker({
  templates,
  value,
  brand,
  onChange,
  previewFor,
  newTile,
  madeActions,
  showStandard = true,
  revealed = false,
  groupId
}: TemplatePickerProps) {
  const grid = useRef<HTMLDivElement>(null)
  const columns = useColumns(grid)
  const [focusNext, setFocusNext] = useState<string>()
  const listed = madeFirst(templates).filter((t) => isMade(t) || showStandard)
  const standard = listed.filter((t) => !isMade(t))
  const folded = useFold(standard, columns, value)
  const ordered = [...listed.filter(isMade), ...folded.shown]
  const firstStandard = ordered.findIndex((t) => !isMade(t))
  const both = firstStandard > 0

  // A card the keyboard went to after the rest were drawn.
  useEffect(() => {
    if (!focusNext) return
    grid.current?.querySelector<HTMLElement>('.bf-tpl[data-template="' + focusNext + '"]')?.focus()
    setFocusNext(undefined)
  }, [focusNext, folded.open])

  const onKeyDown = (e: KeyboardEvent<HTMLDivElement>) => {
    const from = e.target as HTMLElement
    if (from.getAttribute('role') !== 'radio' || e.altKey || e.ctrlKey || e.metaKey || e.shiftKey) return
    const cards = [...e.currentTarget.querySelectorAll<HTMLElement>('[role="radio"]')]
    const at = cards.indexOf(from)
    const to = arrowTarget(cards.length, at, e.key)
    if (to === undefined || at < 0) return
    e.preventDefault()
    // Forward past the last card drawn, or End: the hidden designs are drawn first and the focus goes to the one the key means.
    if (
      !folded.open &&
      standard.length > folded.shown.length &&
      ((to === at && (e.key === 'ArrowRight' || e.key === 'ArrowDown')) || e.key === 'End')
    ) {
      folded.expand()
      setFocusNext(e.key === 'End' ? standard[standard.length - 1]?.id : standard[folded.shown.length]?.id)
      return
    }
    cards[to]?.focus()
  }

  return (
    <div className="bf-templates" ref={grid}>
      {ordered.length > 0 ? (
        <div id={groupId} className="bf-tpl-group" role="radiogroup" aria-label="Design" onKeyDown={onKeyDown}>
          {ordered.map((t, i) => (
            <Fragment key={t.id}>
              {both && i === firstStandard ? (
                <span className="bf-tpl-cap" aria-hidden="true" data-reveal={revealed ? '' : undefined}>
                  {LAYOUT_WORDS.standardDesigns}
                </span>
              ) : null}
              <div
                className="bf-tpl-cell"
                role="presentation"
                data-menu={isMade(t) && madeActions ? '' : undefined}
                data-std={isMade(t) ? undefined : ''}
                data-reveal={!isMade(t) && revealed ? '' : undefined}
              >
                <button
                  id={i === 0 ? 'bf-template-first' : undefined}
                  type="button"
                  role="radio"
                  aria-checked={t.id === value}
                  className={cx('bf-tpl', t.id === value && 'on')}
                  data-template={t.id}
                  data-source={t.source}
                  title={t.description}
                  onClick={() => onChange(t.id)}
                >
                  {isMade(t) ? (
                    <MadePicture url={previewFor?.(t.id)} by={madeBy(t)} />
                  ) : (
                    <StandardPicture id={t.id} url={previewFor?.(t.id)} brand={brand} />
                  )}
                  <b>{t.name}</b>
                </button>
                {isMade(t) && madeActions ? (
                  <MoreMenu
                    className="bf-tpl-more"
                    label={'More for ' + t.name}
                    items={[
                      ...(canRevise(t)
                        ? [
                            {
                              label: LAYOUT_WORDS.revise,
                              onSelect: () => madeActions.onRevise(t),
                              disabled: madeActions.reviseOff !== undefined,
                              reason: madeActions.reviseOff?.reason
                            }
                          ]
                        : []),
                      { label: LAYOUT_WORDS.remove, tone: 'danger' as const, onSelect: () => madeActions.onRemove(t) }
                    ]}
                  />
                ) : null}
              </div>
            </Fragment>
          ))}
        </div>
      ) : null}
      {folded.foldable && folded.canFold ? (
        <button
          type="button"
          className="linkbtn bf-tpl-fold"
          aria-expanded={folded.open}
          aria-controls={groupId}
          onClick={folded.toggle}
        >
          {foldWords(standard.length, folded.open)}
        </button>
      ) : null}
      {newTile ? (
        <button
          type="button"
          id="bf-new-layout"
          className={cx('bf-tpl', 'bf-new', newTile.open && 'open')}
          disabled={newTile.disabled}
          aria-expanded={newTile.disabled ? undefined : newTile.open}
          aria-controls={newTile.disabled ? undefined : newTile.controls}
          title={newTile.tip}
          onClick={newTile.onPress}
        >
          <Icon name="spark" size={20} />
          <b>{newTile.label}</b>
          {newTile.note ? <small>{newTile.note}</small> : null}
        </button>
      ) : null}
    </div>
  )
}

export interface SizePickerProps {
  formats: Format[]
  value: string[]
  onChange: (ids: string[]) => void
}

const GROUPS: { id: Format['group']; label: string }[] = [
  { id: 'social', label: 'Social' },
  { id: 'display', label: 'Display ads' },
  { id: 'web', label: 'Web' },
  { id: 'email', label: 'Email' },
  { id: 'custom', label: 'Custom' }
]

/** The sizes to make, grouped by where they are used. */
export function SizePicker({ formats, value, onChange }: SizePickerProps) {
  const chosen = new Set(value)
  const toggle = (id: string) =>
    onChange(formats.map((f) => f.id).filter((x) => (x === id ? !chosen.has(id) : chosen.has(x))))
  return (
    <div className="bf-sizes">
      {GROUPS.map((g) => {
        const list = formats.filter((f) => f.group === g.id)
        if (list.length === 0) return null
        const all = list.every((f) => chosen.has(f.id))
        return (
          <fieldset key={g.id}>
            <legend>
              {g.label}
              <button
                type="button"
                className="linkbtn"
                onClick={() =>
                  onChange(
                    formats.map((f) => f.id).filter((x) => (list.some((f) => f.id === x) ? !all : chosen.has(x)))
                  )
                }
              >
                {all ? 'Clear' : 'Select all'}
              </button>
            </legend>
            {list.map((f) => (
              <label key={f.id} className="bf-size">
                <input
                  id={f.id === formats[0]?.id ? 'bf-size-first' : undefined}
                  type="checkbox"
                  checked={chosen.has(f.id)}
                  onChange={() => toggle(f.id)}
                />
                <span>{f.name}</span>
                <small className="mono">
                  {f.width} &times; {f.height}
                </small>
              </label>
            ))}
          </fieldset>
        )
      })}
    </div>
  )
}
