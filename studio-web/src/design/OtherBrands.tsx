import { useEffect, useRef, useState } from 'react'
import { listReusableLayouts } from '../api/layouts'
import type { MadeLayoutView, ReusableLayout } from '../api/types'
import { errorText } from '../shared/errors'
import { useLoad } from '../shared/useLoad'
import { Button, Disclosure, Spinner } from '../ui'
import { madeForLine, REUSE_WORDS, takeHere, writtenBy, type TakeOutcome } from './reuseModel'
import { forgetCandidates, forgetTemplates } from './templateCatalog'
import './other-brands.css'

/** What one row is doing: nothing, the studio is proving the design against this campaign, or the studio's answer that it was not taken. */
export type RowState = { kind: 'idle' } | { kind: 'checking' } | Exclude<TakeOutcome, { kind: 'taken' }>

/** The line after a design was taken: that it is this brand's now, and the studio's sentence when it removed another design for room. */
export interface Taken {
  line: string
  removal?: string
}

export type ReuseList =
  { kind: 'loading' } | { kind: 'failed'; message: string } | { kind: 'ready'; items: readonly ReusableLayout[] }

export interface OtherBrandsListProps {
  list: ReuseList
  /** The row the person pressed, and what became of it. */
  rows: Readonly<Record<string, RowState>>
  taken: Taken | undefined
  onUse: (l: ReusableLayout) => void
  onRetry: () => void
}

/** One design of another brand: its name, its idea in a line, whose it was and who wrote it, and the button that takes it here. */
export function ReuseRow({
  item,
  state,
  locked,
  onUse
}: {
  item: ReusableLayout
  state: RowState
  locked: boolean
  onUse: () => void
}) {
  const checking = state.kind === 'checking'
  const by = writtenBy(item)
  return (
    <li className="ob-row" data-layout={item.id} data-state={state.kind}>
      <div className="ob-text">
        <b className="ob-name">{item.name}</b>
        {item.idea ? (
          <span className="ob-idea" title={item.idea}>
            {item.idea}
          </span>
        ) : null}
        <span className="ob-facts">{madeForLine(item) + (by ? ' \u00b7 ' + by : '')}</span>
      </div>
      <Button
        size="sm"
        variant="secondary"
        disabled={checking || locked}
        aria-busy={checking || undefined}
        onClick={onUse}
      >
        {checking ? REUSE_WORDS.checking : REUSE_WORDS.use}
      </Button>
      {state.kind === 'refused' ? (
        <div className="ob-problem" role="alert">
          <span>{state.lead}</span>
          <ul>
            {state.problems.map((p, i) => (
              <li key={i}>{p}</li>
            ))}
          </ul>
        </div>
      ) : null}
      {state.kind === 'said' ? (
        <p className="hint hint-error ob-said" role="alert">
          {state.message}
        </p>
      ) : null}
    </li>
  )
}

/** The inside of the list: the line about the design just taken, and then the designs, or why there are none. */
export function OtherBrandsList({ list, rows, taken, onUse, onRetry }: OtherBrandsListProps) {
  const checking = Object.values(rows).some((r) => r.kind === 'checking')
  return (
    <div className="ob">
      {taken ? (
        <div className="ob-taken" role="status">
          <span>{taken.line}</span>
          {taken.removal ? <span className="ob-removed">{taken.removal}</span> : null}
        </div>
      ) : null}
      {list.kind === 'loading' ? (
        <p className="ob-wait" role="status">
          <Spinner size={14} label="" />
          {REUSE_WORDS.reading}
        </p>
      ) : list.kind === 'failed' ? (
        <div className="ob-failed">
          <p className="hint hint-error" role="alert">
            {list.message}
          </p>
          <button type="button" className="linkbtn" onClick={onRetry}>
            Try again
          </button>
        </div>
      ) : list.items.length === 0 ? (
        <p className="hint ob-empty">{REUSE_WORDS.empty}</p>
      ) : (
        <ul className="ob-list">
          {list.items.map((item) => (
            <ReuseRow
              key={item.id}
              item={item}
              state={rows[item.id] ?? { kind: 'idle' }}
              locked={checking}
              onUse={() => onUse(item)}
            />
          ))}
        </ul>
      )}
    </div>
  )
}

export interface OtherBrandsProps {
  campaignId: string
  /** The studio made the design this campaign's own (201): the page takes it in as a made design and chooses it. */
  onTaken: (layout: MadeLayoutView) => void
}

/**
 * "From other brands": a quiet control under the cards that opens the accepted designs of the other brands. The list is read when it is
 * opened (not before) and each design is taken here with "Use here": the studio proves it against this campaign's words, fonts, languages
 * and sizes, so the button waits. Only a 201 is a success; a refusal stays on its row and changes nothing else.
 */
export function OtherBrands({ campaignId, onTaken }: OtherBrandsProps) {
  const [open, setOpen] = useState(false)
  const [rows, setRows] = useState<Record<string, RowState>>({})
  const [taken, setTaken] = useState<Taken | undefined>(undefined)
  const running = useRef(false)
  const back = useRef<string | undefined>(undefined)
  const box = useRef<HTMLDivElement>(null)
  const loaded = useLoad(
    async (signal) => (open ? listReusableLayouts(campaignId, { signal }) : undefined),
    [open, campaignId]
  )
  const list: ReuseList = loaded.error
    ? { kind: 'failed', message: errorText(loaded.error) }
    : loaded.data
      ? { kind: 'ready', items: loaded.data.items }
      : { kind: 'loading' }

  // The button that was pressed was disabled while the studio checked, which drops the focus: it takes it back when the answer is in.
  useEffect(() => {
    const id = back.current
    if (!id || Object.values(rows).some((r) => r.kind === 'checking')) return
    back.current = undefined
    box.current?.querySelector<HTMLElement>('[data-layout="' + id + '"] button')?.focus()
  }, [rows])

  const use = async (l: ReusableLayout) => {
    if (running.current) return
    running.current = true
    setTaken(undefined)
    setRows({ [l.id]: { kind: 'checking' } })
    const outcome = await takeHere(campaignId, l)
    running.current = false
    back.current = l.id
    if (outcome.kind === 'taken') {
      // The same as a design that was accepted: the shared lists are read again, and the page takes the design in and chooses it.
      forgetTemplates()
      forgetCandidates(campaignId)
      setRows({})
      setTaken({ line: outcome.line, ...(outcome.removal ? { removal: outcome.removal } : {}) })
      onTaken(outcome.layout)
    } else {
      setRows({ [l.id]: outcome })
    }
  }

  return (
    <div className="ob-box" ref={box}>
      <Disclosure
        variant="plain"
        title={REUSE_WORDS.open}
        open={open}
        onOpenChange={(o) => {
          setOpen(o)
          if (!o) {
            setRows({})
            setTaken(undefined)
          }
        }}
      >
        <OtherBrandsList list={list} rows={rows} taken={taken} onUse={(l) => void use(l)} onRetry={loaded.reload} />
      </Disclosure>
    </div>
  )
}
