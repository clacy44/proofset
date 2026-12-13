import { useLayoutEffect, useMemo, useRef, useState } from 'react'
import type { Layer } from '../../api/types'
import { errorText } from '../../shared/errors'
import { Link } from 'react-router'
import { Button, buttonClass, GroupedList, ListRow, useToast } from '../../ui'
import { useEditorEnv, useSessionState } from '../context'
import { EditorIcon, type EditorIconName } from '../icons'
import { layerRows, type LayerRow } from './ops/rows'
import { reorderLayers, type StackOp } from './ops/order'
import { effectiveStates, type EffectiveState, patchLayers } from './ops/basics'
import { layerLabel, renameTo } from './layerName'
import { requestLayouts } from '../panel/revealDesign'
import { actionOf, KIND_WORD, notShownName, restoreReport } from './notShown'
import { useLayerReorder, type DragView } from './useLayerReorder'

export function iconFor(l: Layer): EditorIconName {
  switch (l.type) {
    case 'text':
      return 'alignLeft'
    case 'shape':
      return l.shape === 'ellipse' ? 'ellipse' : 'rect'
    case 'image':
      return 'front'
    case 'logo':
      return 'logo'
    case 'cta':
      return 'cta'
    case 'badge':
      return 'badge'
    case 'group':
      return 'group'
  }
}

/** The shown name of the group a drag would join, or null. */
const intoName = (layers: readonly Layer[], id: string): string | null => {
  const g = layers.find((l) => l.id === id)
  return g ? layerLabel(g, layers) : null
}

/** The card that follows the pointer: the pressed row's own content (nothing in it answers), with a count when several travel. Over a group it rings itself and names the group it would join. */
function LayerCard({
  view,
  row,
  state,
  refused,
  into,
  cardRef,
  layers
}: {
  view: DragView
  row: LayerRow | undefined
  state: EffectiveState | undefined
  refused: boolean
  into: string | null
  cardRef: React.RefObject<HTMLDivElement | null>
  /** Every layer of the creative, which the parts of a device are counted in. */
  layers: readonly Layer[]
}) {
  if (!row) return null
  const l = row.layer
  const { card } = view
  return (
    <div
      ref={cardRef}
      className="ed-drag-card"
      aria-hidden="true"
      data-count={card.count > 1 || undefined}
      data-refused={refused || undefined}
      data-into={!!into || undefined}
      style={{ width: card.width, height: card.height }}
    >
      <div
        className="ed-row"
        data-card
        data-selected
        data-depth={0}
        data-hidden={!(state?.visible ?? true) || undefined}
        data-locked={(state?.locked ?? false) || undefined}
      >
        <span className="ed-row-grip">
          <EditorIcon name="grip" size={16} />
        </span>
        {l.type === 'group' ? (
          <span className="ed-row-fold">
            <EditorIcon name="chevRight" size={14} className="ed-turn" />
          </span>
        ) : null}
        <span className="ed-row-icon">
          <EditorIcon name={iconFor(l)} size={16} />
        </span>
        <span className="ed-row-name">
          {layerLabel(l, layers)}
          {l.type === 'group' && row.memberCount !== undefined ? <small>{row.memberCount}</small> : null}
        </span>
        {into ? (
          <span className="ed-drag-into">Into {into}</span>
        ) : (
          <>
            <span className="ed-row-btn" data-on={!l.visible || undefined}>
              <EditorIcon name={l.visible ? 'eyeOn' : 'eyeOff'} size={16} />
            </span>
            <span className="ed-row-btn" data-on={l.locked || undefined}>
              <EditorIcon name={l.locked ? 'lockOn' : 'unlock'} size={16} />
            </span>
          </>
        )}
      </div>
      {card.count > 1 ? <span className="ed-drag-count">{card.count}</span> : null}
    </div>
  )
}

/** The layers of the creative, top of the stack first: select, rename, hide, lock, reorder by dragging, groups. */
export function LayersPanel() {
  const { session, ref } = useEditorEnv()
  const toast = useToast()
  const doc = useSessionState((s) => s.doc)
  const notShown = useSessionState((s) => s.notShown)
  const selection = useSessionState((s) => s.selection)
  const [collapsed, setCollapsed] = useState<ReadonlySet<string>>(new Set())
  const [renaming, setRenaming] = useState<string | null>(null)
  const [busy, setBusy] = useState<string | null>(null)
  const list = useRef<HTMLUListElement>(null)
  const card = useRef<HTMLDivElement>(null)
  const refocus = useRef<string | null>(null)
  const [moved, setMoved] = useState('')
  const rows = useMemo(() => layerRows(doc, collapsed), [doc, collapsed])
  const eff = useMemo(() => effectiveStates(doc), [doc])
  const sel = useMemo(() => new Set(selection), [selection])
  const reorder = useLayerReorder({
    list,
    card,
    doc,
    rows,
    collapsed,
    setCollapsed,
    selection,
    session,
    announce: setMoved
  })
  const { view } = reorder
  const plan = view?.plan
  // The card outlives its row when the layer drops into a closed group (the row is no longer listed): it sinks into the group's row.
  const dropped = view ? doc.layers.find((l) => l.id === view.pressedId) : undefined
  const cardRow = view
    ? (rows.find((r) => r.layer.id === view.pressedId) ??
      (dropped ? ({ layer: dropped, depth: 0, index: 0 } satisfies LayerRow) : undefined))
    : undefined
  const flowing = view?.phase === 'drag' // while a drop settles the rows are already where they go, and a cancelled one glides back: no offsets, no gap
  const into = view?.phase === 'drag' && plan?.kind === 'into' && plan.ring ? intoName(doc.layers, plan.ring) : null

  const present = useMemo(() => new Set(doc.layers.map((l) => l.slot).filter((s): s is string => !!s)), [doc.layers])
  // The studio says which slots have no layer and why (DocumentView.notShown); a slot whose layer is back in the document (an undo) is not listed.
  const hidden = useMemo(() => notShown.filter((n) => !present.has(n.slot)), [notShown, present])

  const select = (row: LayerRow, e: React.MouseEvent) => {
    if (reorder.consumeClick()) return
    const id = row.layer.id
    if (e.shiftKey || e.ctrlKey || e.metaKey) session.select([id], 'toggle')
    else session.select([id])
    session.enterGroup(row.layer.groupId ?? null)
  }

  const toggle = (id: string, key: 'visible' | 'locked') => {
    const l = doc.layers.find((x) => x.id === id)
    if (!l) return
    session.apply((d) => patchLayers(d, [id], () => ({ [key]: !l[key] }) as Partial<Layer>))
  }

  const commitName = (id: string, typed: string) => {
    setRenaming(null)
    const layer = doc.layers.find((l) => l.id === id)
    // The field starts from the shown name: a commit that leaves it alone writes nothing (renameTo says so).
    const name = layer ? renameTo(layer, typed, doc.layers) : undefined
    if (name === undefined) return
    session.apply((d) => patchLayers(d, [id], () => ({ name })))
  }

  // ---- reorder from the keyboard: Alt+Up and Alt+Down on the handle of a row move that layer one step
  const moveRow = (id: string, op: StackOp) => {
    const before = layerRows(doc, collapsed).findIndex((r) => r.layer.id === id)
    const after = layerRows(reorderLayers(doc, [id], op), collapsed).findIndex((r) => r.layer.id === id)
    if (after === before) return
    refocus.current = id // the row is moved in the page, which drops the focus: it is put back below
    session.apply((d) => reorderLayers(d, [id], op))
    const moved = doc.layers.find((l) => l.id === id)
    const name = moved ? layerLabel(moved, doc.layers) : ''
    setMoved(name + ', ' + (after + 1) + ' of ' + rows.length)
  }
  // The row of the layer just selected (one just added, one chosen on the canvas) is brought into view, inside the list only.
  useLayoutEffect(() => {
    const ul = list.current
    const id = selection.length === 1 ? selection[0] : undefined
    const row = id ? ul?.querySelector<HTMLElement>('[data-row-id="' + id + '"]') : null
    if (!ul || !row) return
    const top = row.offsetTop // the list is the rows' offset parent
    if (top < ul.scrollTop) ul.scrollTop = top
    else if (top + row.offsetHeight > ul.scrollTop + ul.clientHeight)
      ul.scrollTop = top + row.offsetHeight - ul.clientHeight
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [selection])
  useLayoutEffect(() => {
    if (!refocus.current) return
    list.current?.querySelector<HTMLElement>('[data-row-id="' + refocus.current + '"] .ed-row-grip')?.focus()
    refocus.current = null
  })

  const restore = async (slot: string) => {
    setBusy(slot)
    try {
      const view = await session.rebuild({ restoreSlots: [slot] })
      const report = restoreReport(
        slot,
        view.restored?.find((r) => r.slot === slot)
      )
      toast.show(
        report.shown ? { tone: 'success', message: report.message } : { tone: 'info', message: report.message }
      )
    } catch (e) {
      toast.show({ tone: 'error', message: errorText(e) })
    } finally {
      setBusy(null)
    }
  }

  return (
    <section className="ed-panel ed-layers" aria-label="Layers">
      <header className="ed-panel-head">
        <h2>Layers</h2>
        <span className="ed-count">{doc.layers.filter((l) => l.type !== 'group').length}</span>
      </header>
      <ul
        ref={list}
        className="ed-layer-list scroll-thin"
        role="listbox"
        aria-multiselectable="true"
        aria-label="Layers, top of the stack first"
        data-drag={view?.phase}
      >
        {rows.map((row) => {
          const l = row.layer
          const s = eff.get(l.id)
          const hidden = !(s?.visible ?? true)
          const locked = s?.locked ?? false
          const isGroupRow = l.type === 'group'
          // A cancelled drag keeps every lifted row out of sight until the others have glided back to their places (a row shown at once would lie under them).
          const lifted = !!view && (view.phase === 'commit' ? view.pressedId === l.id : view.lifted.has(l.id))
          const reveal = view?.phase === 'commit' && view.lifted.has(l.id) && view.pressedId !== l.id
          const shift = flowing && !lifted ? plan?.offsets.get(l.id) : undefined
          return (
            <li
              key={l.id}
              className="ed-row"
              role="option"
              aria-selected={sel.has(l.id)}
              data-row-id={l.id}
              data-depth={row.depth}
              data-selected={sel.has(l.id) || undefined}
              data-hidden={hidden || undefined}
              data-locked={locked || undefined}
              data-lifted={lifted || undefined}
              data-reveal={reveal || undefined}
              data-ring={(view?.phase === 'drag' && plan?.ring === l.id) || undefined}
              style={shift ? { transform: 'translateY(' + shift + 'px)' } : undefined}
              onPointerDown={(e) => reorder.press(row, e)}
              onClick={(e) => select(row, e)}
              onDoubleClick={() => setRenaming(l.id)}
            >
              <button
                type="button"
                className="ed-row-grip"
                aria-label={'Reorder ' + layerLabel(l, doc.layers)}
                aria-keyshortcuts="Alt+ArrowUp Alt+ArrowDown"
                title="Drag to reorder"
                onKeyDown={(e) => {
                  if (!e.altKey || e.ctrlKey || e.metaKey || (e.key !== 'ArrowUp' && e.key !== 'ArrowDown')) return
                  e.preventDefault()
                  moveRow(l.id, e.key === 'ArrowUp' ? 'forward' : 'backward')
                }}
              >
                <EditorIcon name="grip" size={16} />
              </button>
              {isGroupRow ? (
                <button
                  type="button"
                  className="ed-row-fold"
                  aria-label={collapsed.has(l.id) ? 'Expand group' : 'Collapse group'}
                  aria-expanded={!collapsed.has(l.id)}
                  onClick={(e) => {
                    e.stopPropagation()
                    setCollapsed((c) => {
                      const n = new Set(c)
                      if (n.has(l.id)) n.delete(l.id)
                      else n.add(l.id)
                      return n
                    })
                  }}
                >
                  <EditorIcon name="chevRight" size={14} className={collapsed.has(l.id) ? undefined : 'ed-turn'} />
                </button>
              ) : null}
              <span className="ed-row-icon">
                <EditorIcon name={iconFor(l)} size={16} />
              </span>
              {renaming === l.id ? (
                <input
                  className="ed-row-name-input"
                  autoFocus
                  defaultValue={layerLabel(l, doc.layers)}
                  aria-label="Layer name"
                  onClick={(e) => e.stopPropagation()}
                  onBlur={(e) => commitName(l.id, e.currentTarget.value)}
                  onKeyDown={(e) => {
                    if (e.key === 'Enter') commitName(l.id, e.currentTarget.value)
                    if (e.key === 'Escape') setRenaming(null)
                    e.stopPropagation()
                  }}
                />
              ) : (
                <span className="ed-row-name" title={layerLabel(l, doc.layers)}>
                  {layerLabel(l, doc.layers)}
                  {isGroupRow && row.memberCount !== undefined ? <small>{row.memberCount}</small> : null}
                </span>
              )}
              <button
                type="button"
                className="ed-row-btn"
                aria-label={l.visible ? 'Hide ' + layerLabel(l, doc.layers) : 'Show ' + layerLabel(l, doc.layers)}
                aria-pressed={!l.visible}
                data-on={!l.visible || undefined}
                onClick={(e) => {
                  e.stopPropagation()
                  toggle(l.id, 'visible')
                }}
              >
                <EditorIcon name={l.visible ? 'eyeOn' : 'eyeOff'} size={16} />
              </button>
              <button
                type="button"
                className="ed-row-btn"
                aria-label={l.locked ? 'Unlock ' + layerLabel(l, doc.layers) : 'Lock ' + layerLabel(l, doc.layers)}
                aria-pressed={l.locked}
                data-on={l.locked || undefined}
                onClick={(e) => {
                  e.stopPropagation()
                  toggle(l.id, 'locked')
                }}
              >
                <EditorIcon name={l.locked ? 'lockOn' : 'unlock'} size={16} />
              </button>
            </li>
          )
        })}
        {plan?.gap && view?.phase !== 'cancel' ? (
          <li
            className="ed-gap"
            role="presentation"
            aria-hidden="true"
            data-depth={plan.gap.depth}
            style={
              {
                '--gap-y': plan.gap.top + 'px',
                '--gap-h': plan.gap.height + 'px',
                '--gap-depth': plan.gap.depth
              } as React.CSSProperties
            }
          />
        ) : null}
      </ul>
      {view ? (
        <LayerCard
          view={view}
          row={cardRow}
          state={eff.get(view.pressedId)}
          refused={view.plan.kind === 'refused'}
          into={into}
          cardRef={card}
          layers={doc.layers}
        />
      ) : null}
      <span className="sr-only" role="status">
        {moved}
      </span>
      {hidden.length > 0 ? (
        <div className="ed-leftout">
          <GroupedList header="Not shown" className="ed-notshown">
            {hidden.map((n) => {
              const action = actionOf(n, ref)
              return (
                <ListRow
                  key={n.slot}
                  title={notShownName(n.slot, n.reason)}
                  secondary={KIND_WORD[n.kind]}
                  trailing={
                    action.kind === 'restore' ? (
                      <Button
                        size="sm"
                        variant="secondary"
                        loading={busy === n.slot}
                        onClick={() => void restore(n.slot)}
                      >
                        {action.label}
                      </Button>
                    ) : action.kind === 'layouts' ? (
                      <Button size="sm" variant="secondary" onClick={requestLayouts}>
                        {action.label}
                      </Button>
                    ) : (
                      <Link className={buttonClass({ variant: 'secondary', size: 'sm' })} to={action.href}>
                        {action.label}
                      </Link>
                    )
                  }
                />
              )
            })}
          </GroupedList>
        </div>
      ) : null}
    </section>
  )
}
