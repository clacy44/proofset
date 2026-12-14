import { useEffect, useLayoutEffect, useMemo, useRef, useState, type ReactNode } from 'react'
import { useNavigate, useSearchParams } from 'react-router'
import { checkBrandSave, updateBrand } from '../api/brands'
import { listFonts } from '../api/catalogs'
import { listCampaigns } from '../api/campaigns'
import { isApiError } from '../api/http'
import type { BrandSaveCheck, BrandView, UpdateBrandRequest } from '../api/types'
import { errorText } from '../shared/errors'
import { BASE_LANGUAGE, languageName } from '../shared/languages'
import type { SaveResult } from '../app/leaveGuard'
import { useLeaveGuard } from '../app/useLeaveGuard'
import { useFontsVersion } from '../shared/fontsVersion'
import { useLoad } from '../shared/useLoad'
import { Button, ConfirmSheet, Field, Notice, PageHeader, Panel, SaveBar, TextArea, TokenField, useToast } from '../ui'
import {
  approvalImpact,
  clientProblems,
  formProblems,
  impactSentence,
  NO_PROBLEMS,
  problemPage,
  savedImpactSentence,
  type ApprovalImpact,
  type FormProblems
} from './model/problems'
import { brandLanguages, copyOf, withLanguage, withoutLanguage } from './model/languages'
import { campaignsUsing, draftOf, isDirty, usedByText, type BrandDraft } from './model/draft'
import { ColorsPanel } from './Colors'
import { DeleteBrandKit } from './DeleteBrandKit'
import { FontsGroup, FONT_SLOTS, isFontSlot, type FontSlot } from './Fonts'
import { LanguagesGroup } from './Languages'
import { Logos } from './Logos'
import { plural } from '../shared/text'
import { campaignPath } from '../shared/paths'

/** The sheet that asks before a save takes approvals away: what it asks, and what happens to the answer. */
interface Asking {
  impact: ApprovalImpact
  busy: boolean
  answer: (go: boolean) => void
}

/** Where the keyboard focus and the view go once a row has opened: the row's header, the first field in it, or the words every language avoids. */
type Reveal = { kind: 'header' | 'field'; title: string } | { kind: 'all' }

const mainEl = () => document.querySelector<HTMLElement>('main.main')

/** The row (a disclosure of the kit page) with this title. */
const rowTitled = (title: string) =>
  [...document.querySelectorAll<HTMLElement>('.bk .disc')].find(
    (d) => d.querySelector('.disc-head .lrow-title')?.textContent === title
  )

/** The list with an item put in or taken out; the same list when there is nothing to change. */
function toggled<T>(list: readonly T[], item: T, on: boolean): readonly T[] {
  if (on) return list.includes(item) ? list : [...list, item]
  return list.filter((x) => x !== item)
}

/** One kit being edited: the page with its rows that open in place, the save bar, the guard on leaving, and the sheets that ask first. */
export function BrandEditor({
  view,
  switcher,
  onSaved,
  onDeleted
}: {
  view: BrandView
  switcher?: (unsaved: boolean) => ReactNode
  onSaved: (v: BrandView) => void
  onDeleted: (id: string) => void
}) {
  const toast = useToast()
  const navigate = useNavigate()
  const [params, setParams] = useSearchParams()
  const [saved, setSaved] = useState<BrandDraft>(() => draftOf(view))
  const [draft, setDraft] = useState<BrandDraft>(() => draftOf(view))
  const [revision, setRevision] = useState(view.meta.revision)
  const [seal, setSeal] = useState(view.meta.sealRevision ?? view.meta.revision)
  const [problems, setProblems] = useState<FormProblems>(NO_PROBLEMS)
  const [conflict, setConflict] = useState(false)
  const [busy, setBusy] = useState(false)
  /** A logo is still uploading: the draft is clean until it lands, so the menu treats it as a change that is on its way. */
  const [uploading, setUploading] = useState(false)
  /** A font is still being added to this kit: counted the same way, apart from the logos so that one ending does not clear the other. */
  const [addingFont, setAddingFont] = useState(false)
  const [asking, setAsking] = useState<Asking | null>(null)
  const [removing, setRemoving] = useState<string | null>(null)
  /** The language rows and the font rows that are open: they open in place, and stay as they are while the kit is edited. */
  const [openLanguages, setOpenLanguages] = useState<readonly string[]>([])
  const [openFonts, setOpenFonts] = useState<readonly FontSlot[]>([])
  const reveal = useRef<Reveal | null>(null)
  const [leaveImpact, setLeaveImpact] = useState<ApprovalImpact | null | undefined>(undefined)
  /** The studio deleted this kit: its edits are of no use, so leaving the page is not stopped by them. */
  const [gone, setGone] = useState(false)
  /** A refused save has named a field: the focus goes to it once it is on the screen. */
  const focusProblem = useRef(false)
  const noticeBox = useRef<HTMLDivElement>(null)
  const fontsVersion = useFontsVersion()
  const fonts = useLoad((signal) => listFonts({ signal, brandId: view.id }), [view.id, fontsVersion])
  const live = useLoad((signal) => listCampaigns(false, { signal }), [])
  const arch = useLoad((signal) => listCampaigns(true, { signal }), [])
  const users = useMemo(
    () => campaignsUsing([...(live.data ?? []), ...(arch.data ?? [])], view.id),
    [live.data, arch.data, view.id]
  )
  const dirty = !gone && isDirty(saved, draft)
  const b = draft.brand
  const typography = b.typography ?? { display: view.display, text: view.text }
  const checked = clientProblems(b)
  const shown: Record<string, string> = { ...problems.byKey, ...checked }

  const change = (next: BrandDraft) => {
    focusProblem.current = false
    setDraft(next)
    if (problems !== NO_PROBLEMS) setProblems(NO_PROBLEMS)
  }
  const set = (p: Partial<BrandDraft['brand']>) => change({ ...draft, brand: { ...b, ...p } })
  const setMeta = (p: Partial<BrandDraft['meta']>) => change({ ...draft, meta: { ...draft.meta, ...p } })
  const setBrand = (brand: BrandDraft['brand']) => change({ ...draft, brand })

  // ---------------------------------------------------------------- which rows are open

  const languages = brandLanguages(b)
  const asked = params.get('language')
  const slot = params.get('font')

  // An old address (?language=es-MX, ?language=all, ?font=headlines) was a page of its own: it now opens the kit page with that
  // row open (the words of every language are a field of the page), and the address is made plain.
  useEffect(() => {
    if (!asked && !slot) return
    if (asked === 'all') reveal.current = { kind: 'all' }
    else if (asked && languages.includes(asked)) {
      setOpenLanguages((o) => toggled(o, asked, true))
      reveal.current = { kind: 'header', title: languageName(asked) }
    }
    if (isFontSlot(slot)) {
      setOpenFonts((o) => toggled(o, slot, true))
      reveal.current = { kind: 'header', title: FONT_SLOTS.find((x) => x.slot === slot)!.label }
    }
    setParams({}, { replace: true })
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [asked, slot])

  // Another kit starts at the top, as every new screen does.
  useLayoutEffect(() => {
    const main = mainEl()
    if (main) main.scrollTop = 0
  }, [])

  // What asked to be shown (an old address, a language just added) is brought into view, with the focus on it.
  useEffect(() => {
    const r = reveal.current
    if (!r) return
    reveal.current = null
    if (r.kind === 'all') {
      const field = document.querySelector<HTMLElement>('.bk .bk-all input')
      field?.scrollIntoView({ block: 'center' })
      field?.focus({ preventScroll: true })
      return
    }
    const row = rowTitled(r.title)
    const target =
      r.kind === 'field'
        ? row?.querySelector<HTMLElement>('.disc-body input')
        : row?.querySelector<HTMLElement>('.disc-head')
    target?.focus({ preventScroll: true })
    ;(r.kind === 'field' ? target : row)?.scrollIntoView({ block: r.kind === 'field' ? 'center' : 'start' })
  })

  const addLanguage = (tag: string) => {
    setBrand(withLanguage(b, tag))
    setOpenLanguages((o) => toggled(o, tag, true))
    reveal.current = { kind: 'field', title: languageName(tag) }
  }

  // ---------------------------------------------------------------- saving

  const body = (): UpdateBrandRequest => ({ baseRevision: revision, brand: draft.brand, meta: draft.meta })

  /** Puts the person on the field a refused save is about: the rows that hold a refused field open, and the focus follows once they are. */
  const showProblems = (p: FormProblems) => {
    for (const key of Object.keys(p.byKey)) {
      const language = problemPage(key)
      if (language && language !== 'all') setOpenLanguages((o) => toggled(o, language, true))
      const font = FONT_SLOTS.find((x) => 'font:' + x.key === key)
      if (font) setOpenFonts((o) => toggled(o, font.slot, true))
    }
    focusProblem.current = true
  }
  // The row a refused save names may still be opening: the focus goes to the field once it is there.
  useEffect(() => {
    if (!focusProblem.current) return
    const t = window.setTimeout(() => {
      const first = document.querySelector<HTMLElement>(
        '.bk [aria-invalid="true"], .bk .bk-bad > button, .bk .bk-all-bad input'
      )
      if (!first) return
      // A row that is open holds the field its message is under: the focus goes there, not to the header the row's own line is on.
      const inRow =
        first.matches('.bk-bad > button') && first.getAttribute('aria-expanded') === 'true'
          ? first.parentElement?.querySelector<HTMLElement>('[aria-invalid="true"]')
          : null
      const el = inRow ?? first
      focusProblem.current = false
      el.scrollIntoView({ block: 'center' })
      el.focus({ preventScroll: true })
    }, 60)
    return () => window.clearTimeout(t)
  }, [problems])

  /** Asks the question of the sheet and waits for the answer. */
  const ask = (impact: ApprovalImpact) =>
    new Promise<boolean>((resolve) => {
      setAsking({
        impact,
        busy: false,
        answer: (go) => {
          if (go) setAsking((a) => (a ? { ...a, busy: true } : a))
          else setAsking(null)
          resolve(go)
        }
      })
    })

  /**
   * Saves. The server is asked first what this exact save would do: when it takes approvals away from campaigns, the sheet
   * asks, with the server's numbers; when it takes none, it saves at once. `seen` is the impact a sheet the person already
   * answered showed (the leave guard's), so the same question is not asked twice. `checked` is the server's answer to a check
   * already made for this exact save, so it is not asked for again.
   */
  const requestSave = async (seen?: ApprovalImpact | null, checked?: BrandSaveCheck): Promise<SaveResult> => {
    if (Object.keys(clientProblems(draft.brand)).length > 0) return false
    setBusy(true)
    setConflict(false)
    setProblems(NO_PROBLEMS)
    let impact: ApprovalImpact | null = null
    try {
      const request = body()
      impact = approvalImpact(checked ?? (await checkBrandSave(view.id, request)))
      if (impact && !(seen && seen.approved === impact.approved)) {
        if (!(await ask(impact))) return 'cancelled'
      }
      const next = await updateBrand(view.id, request)
      const d = draftOf(next)
      setSaved(d)
      setDraft(d)
      setRevision(next.meta.revision)
      const sealed = next.meta.sealRevision ?? next.meta.revision
      setSeal(sealed)
      onSaved(next)
      toast.show({
        tone: 'success',
        message: impact && sealed !== seal ? 'Brand kit saved. ' + savedImpactSentence(impact) : 'Brand kit saved.'
      })
      return true
    } catch (e) {
      if (isApiError(e) && e.code === 'revision_conflict') {
        setConflict(true)
        toast.show({ tone: 'error', message: 'Not saved. This brand kit was changed somewhere else.' })
      } else if (isApiError(e) && e.status === 422) {
        const p = formProblems(e.details?.issues ?? [])
        setProblems(p)
        showProblems(p)
        const n = Object.keys(p.byKey).length + p.other.length
        toast.show({ tone: 'error', message: n > 0 ? 'Not saved: ' + plural(n, 'thing') + ' to fix.' : errorText(e) })
      } else toast.show({ tone: 'error', message: 'Not saved. ' + errorText(e) })
      return false
    } finally {
      setBusy(false)
      setAsking(null)
    }
  }

  // A notice at the top of the page is brought into view when a save puts one there: the bar that was pressed is at the foot.
  useEffect(() => {
    if (conflict || problems.other.length > 0)
      noticeBox.current?.scrollIntoView({ block: 'center', behavior: 'smooth' })
  }, [conflict, problems])

  const discard = () => {
    setDraft(saved)
    setProblems(NO_PROBLEMS)
    setConflict(false)
  }

  // The page leaves once the kit's edits no longer count (the guard has seen the draft is clean).
  useEffect(() => {
    if (gone) onDeleted(view.id)
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [gone])

  // ---------------------------------------------------------------- leaving

  const guard = useLeaveGuard({
    dirty,
    onSave: async () => {
      // The check the guard's sheet shows may still be running: wait for the server's answer once, and use it for the save,
      // so one question is asked (by the reset sheet, only when the person has not been shown the numbers) and one check made.
      if (leaveImpact !== undefined) return requestSave(leaveImpact)
      let checked: BrandSaveCheck | undefined
      try {
        checked = await checkBrandSave(view.id, body())
      } catch {
        return requestSave(null)
      }
      return requestSave(undefined, checked)
    },
    onDiscard: discard,
    message: leaveImpact ? 'Saving resets approvals: ' + impactSentence(leaveImpact) : undefined
  })
  // While the guard asks, the server says whether saving would take approvals away, so its sheet can say so before Save is pressed.
  useEffect(() => {
    if (!guard.blocked) {
      setLeaveImpact(undefined)
      return
    }
    let current = true
    checkBrandSave(view.id, body())
      .then((c) => current && setLeaveImpact(approvalImpact(c)))
      .catch(() => current && setLeaveImpact(null))
    return () => {
      current = false
    }
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [guard.blocked])

  // ---------------------------------------------------------------- the pages

  const kitName = saved.brand.name || 'Brand kit'
  const buttonText = copyOf(b, BASE_LANGUAGE, 'cta')

  const removeSheet = (
    <ConfirmSheet
      open={removing !== null}
      title={'Remove ' + languageName(removing ?? '') + '?'}
      consequences={
        removing
          ? [
              ...(copyOf(b, removing, 'cta')
                ? [{ label: 'Button text', detail: '\u201c' + copyOf(b, removing, 'cta') + '\u201d' }]
                : []),
              ...(copyOf(b, removing, 'legal') ? [{ label: 'Legal line', detail: copyOf(b, removing, 'legal') }] : []),
              ...((b.prohibitedWordsByLocale[removing] ?? []).length > 0
                ? [{ label: 'Words to avoid', detail: plural(b.prohibitedWordsByLocale[removing]!.length, 'word') }]
                : [])
            ]
          : []
      }
      safe={{ label: 'Keep it', onClick: () => setRemoving(null) }}
      danger={{
        label: 'Remove language',
        onClick: () => {
          if (removing) {
            setBrand(withoutLanguage(b, removing))
            setOpenLanguages((o) => toggled(o, removing, false))
          }
          setRemoving(null)
        }
      }}
    >
      {removing &&
      !copyOf(b, removing, 'cta') &&
      !copyOf(b, removing, 'legal') &&
      (b.prohibitedWordsByLocale[removing] ?? []).length === 0
        ? 'Nothing is set for it yet.'
        : 'These leave the kit when you save.'}
    </ConfirmSheet>
  )

  const resetSheet = (
    <ConfirmSheet
      open={asking !== null}
      title="Reset approvals?"
      consequences={asking?.impact.campaigns.map((c) => ({ label: c.campaignName, detail: c.approved + ' approved' }))}
      safe={{ label: 'Cancel', onClick: () => asking?.answer(false) }}
      danger={{ label: 'Save and reset', onClick: () => asking?.answer(true), busy: asking?.busy }}
      busy={asking?.busy}
    >
      {asking ? impactSentence(asking.impact) + ' Their reviews go out of date too.' : null}
    </ConfirmSheet>
  )

  const usedBy = (
    <>
      {usedByText(users.length)}
      {users.length > 0 ? ': ' : ''}
      {users.slice(0, 4).map((c, i) => (
        <span key={c.id}>
          {i > 0 ? ', ' : ''}
          <button type="button" className="linkbtn" onClick={() => navigate(campaignPath(c.id))}>
            {c.name}
          </button>
        </span>
      ))}
      {users.length > 4 ? ' and ' + (users.length - 4) + ' more' : ''}
    </>
  )

  const notices = (
    <div ref={noticeBox} className="bk-notices">
      {conflict ? (
        <Notice
          tone="hold"
          title="This brand kit was changed somewhere else"
          action={<Button onClick={() => window.location.reload()}>Load the latest version</Button>}
        >
          Your edits were not saved.
        </Notice>
      ) : null}
      {problems.other.length > 0 ? (
        <Notice tone="hold" title="Not saved">
          {problems.other.join(' ')}
        </Notice>
      ) : null}
    </div>
  )

  const content = (
    <>
      <PageHeader title="Brand kit" description={usedBy} status={switcher?.(dirty || uploading || addingFont)} />
      {notices}
      <div className="bk-cols">
        <div className="bk-col">
          <Panel title="Name and logos">
            <div className="bk-stack">
              <Field label="Name" value={b.name} error={shown.name} onChange={(e) => set({ name: e.target.value })} />
              <Logos
                draft={draft}
                brandId={view.id}
                problem={shown.logos}
                onChange={change}
                onBusyChange={setUploading}
              />
            </div>
          </Panel>
          <ColorsPanel view={view} draft={draft} problems={{ byKey: shown, other: [] }} onChange={change} />
        </div>
        <div className="bk-col">
          <FontsGroup
            typography={typography}
            name={b.name}
            buttonText={buttonText}
            fonts={fonts}
            brandId={view.id}
            onBusyChange={setAddingFont}
            problems={shown}
            open={openFonts}
            onToggle={(f, o) => setOpenFonts((list) => toggled(list, f, o))}
            onChange={(t) => set({ typography: t })}
          />
          <Panel title="Voice and photography">
            <div className="bk-stack">
              <TextArea
                label="Photo style"
                rows={2}
                value={b.imageStyle}
                error={shown.imageStyle}
                onChange={(e) => set({ imageStyle: e.target.value })}
                placeholder="Warm morning light, a homely table, natural product photography"
              />
              <TextArea
                label="Voice and tone"
                rows={2}
                value={draft.meta.voice}
                onChange={(e) => setMeta({ voice: e.target.value })}
                placeholder="Warm, plain and a little playful"
              />
              <TextArea
                label="Guidelines"
                optional
                rows={3}
                value={draft.meta.guidelines}
                onChange={(e) => setMeta({ guidelines: e.target.value })}
              />
              <TokenField
                label="Approved lines"
                values={draft.meta.approvedMessaging}
                onChange={(next) => setMeta({ approvedMessaging: next })}
                splitOnComma={false}
                placeholder="Type a line, then Enter"
              />
            </div>
          </Panel>
          <LanguagesGroup
            brand={b}
            problems={shown}
            open={openLanguages}
            onToggle={(l, o) => setOpenLanguages((list) => toggled(list, l, o))}
            onChange={setBrand}
            onRemove={setRemoving}
            onAdd={addLanguage}
          />
        </div>
      </div>
      <DeleteBrandKit id={view.id} name={kitName} onDeleted={() => setGone(true)} />
    </>
  )

  return (
    <div className="bk">
      {content}
      <SaveBar
        dirty={dirty}
        onSave={() => void requestSave()}
        onDiscard={discard}
        saving={busy && asking === null}
        saveDisabled={Object.keys(checked).length > 0}
        message={Object.values(checked)[0] ?? 'Unsaved changes'}
      />
      {guard.sheet}
      {resetSheet}
      {removeSheet}
    </div>
  )
}
