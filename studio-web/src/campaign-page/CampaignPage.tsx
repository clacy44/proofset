import { useCallback, useEffect, useMemo, useRef, useState, type CSSProperties } from 'react'
import { useLocation, useParams, useSearchParams } from 'react-router'
import { updateCampaign } from '../api/campaigns'
import { isApiError } from '../api/http'
import type { Campaign, InputProblem } from '../api/types'
import { CampaignFrame, useBeforeCreate, useCampaignFrame } from '../app/CampaignFrame'
import { errorText } from '../shared/errors'
import type { SaveResult } from '../app/leaveGuard'
import { Button, EmptyState, PageHeader, Spinner, Splitter, Tabs, useSplitter, useToast } from '../ui'
import {
  approvalsResetWords,
  draftFromCampaign,
  lockForSave,
  saveWords,
  savable,
  toCampaign,
  unsavedProducts,
  type BriefDraft,
  type SaveKind
} from './brief/brief'
import { BriefForm } from './brief/BriefForm'
import { BRIEF_SPLIT, BRIEF_SPLIT_EARLY, BRIEF_WIDTH_EARLY_KEY, BRIEF_WIDTH_KEY } from './brief/briefWidth'
import { CampaignFile } from './file/CampaignFile'
import { CreativesPane } from './creatives/CreativesPane'
import { annotateCells } from './creatives/matrixModel'
import { changedFields, problemsByField } from './brief/problems'
import { settleAction } from './settleBrief'
import { startRequested } from '../jobs/createFlow'
import { useWriter } from '../design/useMakerAvailability'
import { useCatalog } from './useCatalog'
import './campaign-page.css'

type SaveState = { kind: Exclude<SaveKind, 'failed'> } | { kind: 'failed'; message: string }

const SAVE_DELAY_MS = 900

/**
 * What the creatives pane awaits before it starts a production: it saves the form's pending edit (the same save the autosave and
 * the page's own exit run) and answers how that went. The form puts its function here; nothing here is read before it has.
 */
type SettleRef = { current: (() => Promise<SaveResult>) | null }

/** The brief of an existing campaign. Edits are saved a moment after the last keystroke, against the revision the server last sent. */
function BriefColumn({ settle }: { settle: SettleRef }) {
  const { view, matrix, adopt, reload } = useCampaignFrame()
  const catalog = useCatalog()
  const writer = useWriter()
  const toast = useToast()
  const [params, setParams] = useSearchParams()
  const routeState = useLocation().state
  const base = useRef<Campaign>(view.campaign)
  // How many approvals count, as the studio last said: what the frame holds at this render (the page, then each answer to a save).
  const approvedNow = useRef(view.counts.approved)
  approvedNow.current = view.counts.approved
  const [draft, setDraft] = useState<BriefDraft>(() => draftFromCampaign(view.campaign))
  const [save, setSave] = useState<SaveState>({ kind: 'saved' })
  const conflictNow = useRef(false)
  conflictNow.current = save.kind === 'conflict'
  // What the server last said was wrong, with the form's keys of the products it was sent (a product is addressed by position).
  const [server, setServer] = useState<{ issues: InputProblem[]; keys: string[] }>(() => ({
    issues: view.briefIssues,
    keys: draft.products.map((p) => p.key)
  }))
  // Fields edited since the server last answered: what it said about them is out of date until it answers again.
  const [cleared, setCleared] = useState<ReadonlySet<string>>(new Set())
  const clearedNow = useRef(cleared)
  clearedNow.current = cleared
  const [templateChosen, setTemplateChosen] = useState(true)
  const version = useRef(0)
  // The edit the studio last accepted: while it differs from `version`, the studio does not hold what is on the screen.
  const saved = useRef(0)
  // The save that is on its way (it keeps going until it has carried the last edit); a second call joins it.
  const inflight = useRef<Promise<boolean> | null>(null)
  const latest = useRef(draft)
  latest.current = draft

  const placed = useMemo(() => problemsByField(server.issues, server.keys), [server])
  const waitingForName = unsavedProducts(draft).length > 0
  // What the server said about the products as a list is out of date while one of them still waits for its name.
  const problems = useMemo(
    () =>
      Object.fromEntries(
        Object.entries(placed).filter(([key]) => !cleared.has(key) && !(waitingForName && key === 'products'))
      ),
    [placed, cleared, waitingForName]
  )

  // Saves what is on the screen, and every edit made while it is away. Resolves true when the studio holds it all, false when it does
  // not (the form then says why: a problem beside its field, or a line at the top). A call while a save is on its way joins that save.
  const flush = useCallback((): Promise<boolean> => {
    if (inflight.current) return inflight.current
    const run = async (): Promise<boolean> => {
      for (;;) {
        const v = version.current
        const approvedBefore = approvedNow.current
        setSave({ kind: 'saving' })
        // A product being saved for the first time keeps the identifier it has now, whatever is typed into its name after this.
        const locked = lockForSave(latest.current)
        if (locked !== latest.current) {
          latest.current = locked
          setDraft(locked)
        }
        const sent = savable(locked)
        // The mode this save carries (the studio may answer with another: it applies its own rule when a standard design is chosen).
        const sentMode = toCampaign(base.current, sent).designMode
        const keys = sent.products.map((p) => p.key)
        // What was edited before this save left is checked by its answer; what is edited while it is away is not.
        const checked = clearedNow.current
        const answered = () => setCleared((s) => new Set([...s].filter((k) => !checked.has(k))))
        try {
          const next = await updateCampaign(base.current.id, {
            baseRevision: base.current.revision,
            campaign: toCampaign(base.current, sent)
          })
          base.current = next.campaign
          // The studio holds another mode than the one sent, and the person has not changed the mode since: the screen takes the studio's.
          // The version is left alone, so this starts no save of its own.
          if (next.campaign.designMode !== sentMode && latest.current.designMode === sent.designMode) {
            const fixed = { ...latest.current, designMode: next.campaign.designMode }
            latest.current = fixed
            setDraft(fixed)
          }
          // A save that took approvals away says so afterwards, in the studio's own numbers: before and after, both as the studio reported them.
          const reset = approvalsResetWords(approvedBefore, next.counts.approved)
          if (reset) toast.show({ tone: 'info', message: reset })
          setServer({ issues: next.briefIssues, keys })
          answered()
          adopt(next)
          saved.current = v
          if (version.current === v) {
            setCleared(new Set())
            setSave({ kind: 'saved' })
            return true
          }
        } catch (e) {
          if (isApiError(e) && e.code === 'revision_conflict') setSave({ kind: 'conflict' })
          else {
            const issues = isApiError(e) ? (e.details?.issues ?? []) : []
            if (issues.length) {
              setServer({ issues, keys })
              answered()
            }
            // A problem the form can place sits beside its field; only what it cannot place is said at the top.
            setSave({ kind: 'failed', message: issues.length ? '' : errorText(e) })
          }
          return false
        }
      }
    }
    const p = run().finally(() => {
      inflight.current = null
    })
    inflight.current = p
    return p
  }, [adopt, toast])

  // Before the creatives pane starts a production, which reads the brief the studio holds: the pending edit is saved first.
  settle.current = async () => {
    const todo = settleAction({
      edited: version.current !== saved.current,
      saving: inflight.current !== null,
      conflict: conflictNow.current
    })
    if (todo === 'none') return true
    if (todo === 'refuse') return false
    return todo === 'wait' && inflight.current ? inflight.current : flush()
  }

  useEffect(() => {
    if (save.kind !== 'dirty') return
    const t = window.setTimeout(() => void flush(), SAVE_DELAY_MS)
    return () => window.clearTimeout(t)
  }, [draft, save.kind, flush])

  // Leaving the page with an edit still waiting its turn (a link to another screen, say) saves it first.
  const waiting = useRef(false)
  waiting.current = save.kind === 'dirty'
  const flushNow = useRef(flush)
  flushNow.current = flush
  useEffect(
    () => () => {
      if (waiting.current) void flushNow.current()
    },
    []
  )

  const change = (next: BriefDraft) => {
    const edited = changedFields(latest.current, next)
    if (edited.length) setCleared((s) => new Set([...s, ...edited]))
    version.current++
    setDraft(next)
    setSave((s) => (s.kind === 'conflict' ? s : { kind: 'dirty' }))
  }

  const impactOf = useCallback(
    (productId: string) => {
      if (!matrix) return undefined
      const cells = matrix.cells.filter((c) => c.productId === productId && c.exists)
      return { creatives: cells.length, approvals: cells.filter((c) => c.approved).length }
    },
    [matrix]
  )

  const unsaved = unsavedProducts(draft).length
  const focusKey = params.get('focus')
  const focus = useMemo(
    () => (focusKey ? { key: focusKey, lang: params.get('lang') ?? undefined } : undefined),
    [focusKey, params]
  )
  const focusDone = useCallback(
    () =>
      setParams(
        (p) => {
          const n = new URLSearchParams(p)
          n.delete('focus')
          n.delete('lang')
          return n
        },
        // The router state stays: a notice that brought the person here has left an intent for the Design part, which is drawn once its designs are read.
        { replace: true, state: routeState }
      ),
    [setParams, routeState]
  )

  return (
    <div className="cp-brief scroll-thin" id="cp-brief">
      <PageHeader
        level={1}
        title="Creative brief"
        status={
          <span
            className={
              'cp-save cp-save-' +
              (unsaved > 0 && (save.kind === 'saved' || save.kind === 'dirty') ? 'pending' : save.kind)
            }
            role="status"
          >
            {saveWords(save.kind, unsaved)}
          </span>
        }
      />
      {save.kind === 'failed' && save.message ? (
        <p className="hint hint-error" role="alert">
          {save.message}
        </p>
      ) : null}
      {save.kind === 'conflict' ? (
        <p className="hint hint-error" role="alert">
          This campaign was changed somewhere else, so your edits were not saved.{' '}
          <button
            type="button"
            className="linkbtn"
            onClick={() => {
              reload()
              window.location.reload()
            }}
          >
            Load the latest version
          </button>
        </p>
      ) : null}
      {catalog.error ? (
        <EmptyState
          eyebrow="Not available"
          title="The form could not be loaded"
          action={
            <Button variant="primary" onClick={catalog.reload}>
              Try again
            </Button>
          }
        >
          {errorText(catalog.error)}
        </EmptyState>
      ) : catalog.loading ? (
        <div className="frame-wait">
          <Spinner size={22} label="Loading the form" />
        </div>
      ) : (
        <BriefForm
          draft={draft}
          onChange={change}
          mode="edit"
          brands={catalog.brands}
          templates={catalog.templates}
          formats={catalog.formats}
          writer={writer}
          onFormatAdded={catalog.addFormat}
          problems={problems}
          reveal={view.counts.documents > 0 || save.kind === 'failed'}
          campaignId={view.campaign.id}
          campaignRevision={view.campaign.revision}
          savedTemplateId={view.campaign.templateId}
          savedDesignMode={view.campaign.designMode}
          templateChosen={templateChosen}
          onTemplateChosen={() => setTemplateChosen(true)}
          impactOf={impactOf}
          focus={focus}
          onFocusDone={focusDone}
        />
      )}
    </div>
  )
}

type Side = 'creatives' | 'file'

function Workspace() {
  const { view, matrix: plain, reviewOf } = useCampaignFrame()
  const matrix = useMemo(
    () => (plain ? { ...plain, cells: annotateCells(plain.cells, reviewOf) } : undefined),
    [plain, reviewOf]
  )
  const catalog = useCatalog()
  const [tab, setTab] = useState<Side>('creatives')
  // The band's "Create the N creatives", pressed on a page that has no pane, arrives here with a request to start: the pane takes it, so it is shown.
  const { state } = useLocation()
  const asked = startRequested(state)
  useEffect(() => {
    if (asked) setTab('creatives')
  }, [asked])
  // The brief form's own save, for the creatives pane: "Create creatives" starts a production that reads the saved brief.
  const settle = useRef<(() => Promise<SaveResult>) | null>(null)
  // The band's "Create creatives" (on either tab) sends a pending brief edit first, as the pane's own button does.
  useBeforeCreate(() => settle.current?.() ?? Promise.resolve(true))
  const brand = catalog.brands.find((b) => b.id === view.campaign.brandId)
  // While no creative exists the brief is the screen: it opens wider (a width the person dragged is kept, each layout under its own key).
  const split = useSplitter({
    ...(view.counts.documents > 0 ? BRIEF_SPLIT : BRIEF_SPLIT_EARLY),
    storageKey: view.counts.documents > 0 ? BRIEF_WIDTH_KEY : BRIEF_WIDTH_EARLY_KEY
  })
  return (
    <div className="cp" style={{ '--brief-w': split.width + 'px' } as CSSProperties}>
      <BriefColumn key={view.campaign.id} settle={settle} />
      <Splitter
        controller={split}
        label="Resize the brief"
        controls="cp-brief"
        onWheel={(e) => (e.currentTarget.previousElementSibling as HTMLElement | null)?.scrollBy({ top: e.deltaY })}
      />
      <section className="cp-side scroll-thin" aria-label="Creatives and campaign file">
        <Tabs
          label="View"
          value={tab}
          onChange={setTab}
          options={[
            { value: 'creatives', label: 'Creatives', count: view.counts.documents },
            { value: 'file', label: 'Campaign file' }
          ]}
        />
        <div className="cp-side-body">
          {tab === 'creatives' ? (
            <CreativesPane
              view={view}
              matrix={matrix}
              loading={matrix === undefined}
              onBeforeCreate={() => settle.current?.() ?? Promise.resolve(true)}
            />
          ) : (
            <CampaignFile view={view} brand={brand} />
          )}
        </div>
      </section>
    </div>
  )
}

/** A campaign: its creative brief beside its creatives, and the campaign file. */
export function CampaignPage() {
  const { campaignId = '' } = useParams()
  return (
    <CampaignFrame campaignId={campaignId} active="brief">
      <Workspace />
    </CampaignFrame>
  )
}
