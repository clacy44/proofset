import { useEffect, useMemo, useState } from 'react'
import { useNavigate } from 'react-router'
import { createCampaign, getCampaign, listCampaigns } from '../api/campaigns'
import { isAbortError, isApiError } from '../api/http'
import type { Campaign } from '../api/types'
import { errorText } from '../shared/errors'
import { libraryTopBar } from '../app/libraryTopBar'
import { AppShell } from '../app/Shell'
import { Button, EmptyState, PageHeader, Spinner, useToast } from '../ui'
import { useLoad } from '../shared/useLoad'
import { designModeOf } from '../design/designModel'
import { useWriter } from '../design/useMakerAvailability'
import { rebase, startingBrandId, startingDraft, toCreateRequest, type BriefDraft, type Start } from './brief/brief'
import { BriefForm } from './brief/BriefForm'
import { campaignIdFor } from '../campaigns/list'
import { changedFields, dropChanged, problemsByField } from './brief/problems'
import { useCatalog } from './useCatalog'
import { campaignPath, CAMPAIGNS_PATH } from '../shared/paths'
import './campaign-page.css'

/** What the studio already holds that a new campaign starts from. */
interface Known {
  ids: string[]
  names: string[]
  /** The brand kits of the campaigns that exist, the most recently changed first. */
  recentBrandIds: string[]
  /** The latest campaign of each brand kit that has one. */
  earlier: Record<string, Campaign>
}

const NOTHING_KNOWN: Known = { ids: [], names: [], recentBrandIds: [], earlier: {} }

/** The guided creative brief for a campaign that does not exist yet. It opens filled in: Create works as it stands. */
export function NewCampaignPage() {
  const navigate = useNavigate()
  const toast = useToast()
  const catalog = useCatalog()
  const writer = useWriter()
  // What a new campaign starts from: the campaigns that exist (their names and identifiers are taken), and the latest of each brand kit in full.
  const known = useLoad(async (signal): Promise<Known> => {
    const [active, archived] = await Promise.all([listCampaigns(false, { signal }), listCampaigns(true, { signal })])
    const recent = [...active].sort((a, b) => b.updatedAt.localeCompare(a.updatedAt))
    const latest = new Map<string, string>()
    for (const c of recent) if (!latest.has(c.brandId)) latest.set(c.brandId, c.id)
    const earlier: Record<string, Campaign> = {}
    await Promise.all(
      [...latest].map(async ([brandId, id]) => {
        try {
          earlier[brandId] = (await getCampaign(id, { signal })).campaign
        } catch (e) {
          if (isAbortError(e)) throw e // one that cannot be read is simply not a start
        }
      })
    )
    return {
      ids: [...active, ...archived].map((c) => c.id),
      names: [...active, ...archived].map((c) => c.name),
      recentBrandIds: recent.map((c) => c.brandId),
      earlier
    }
  }, [])
  // A list that cannot be read is no reason to wait: the form starts from the studio's own values.
  const knownNow = known.data ?? (known.error ? NOTHING_KNOWN : undefined)
  const taken = knownNow?.ids
  const [draft, setDraft] = useState<BriefDraft>()
  /** The values the form started with for the brand kit it has now: what the person has not changed, a new kit's values replace. */
  const [start, setStart] = useState<Start>()
  // Everything the form starts with is a real choice, so nothing waits to be chosen.
  const [templateChosen, setTemplateChosen] = useState(true)
  const [problems, setProblems] = useState<Record<string, string[]>>({})
  // The draft the problems were worded for: a field changed since then is no longer wrong in the way the server said.
  const [problemDraft, setProblemDraft] = useState<BriefDraft>()
  const [reveal, setReveal] = useState(false)
  const [busy, setBusy] = useState(false)

  const startFor = (brandId: string): Start | undefined =>
    knownNow
      ? startingDraft({
          brand: catalog.brands.find((b) => b.id === brandId),
          templateId: catalog.templates[0]?.id ?? '',
          formatIds: catalog.formats.filter((f) => f.inDefaultSet).map((f) => f.id),
          templateIds: catalog.templates.map((t) => t.id),
          knownFormatIds: catalog.formats.map((f) => f.id),
          earlier: knownNow.earlier[brandId],
          takenNames: knownNow.names
        })
      : undefined

  useEffect(() => {
    if (draft || catalog.loading || !knownNow) return
    const first = startFor(
      startingBrandId(
        catalog.brands.map((b) => b.id),
        knownNow.recentBrandIds
      )
    )
    if (!first) return
    setStart(first)
    setDraft(first.draft)
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [draft, catalog.loading, knownNow])

  const id = useMemo(
    () => (draft ? campaignIdFor(draft.brandId, draft.name, new Set(taken ?? [])) : ''),
    [draft, taken]
  )
  const shown = draft ? { ...draft, id } : undefined
  const canCreate = shown !== undefined && shown.name.trim() !== '' && shown.brandId !== '' && !busy

  const needs =
    shown && !busy
      ? shown.name.trim() === '' && shown.brandId === ''
        ? 'Add a name and choose a brand kit.'
        : shown.name.trim() === ''
          ? 'Add a name.'
          : shown.brandId === ''
            ? 'Choose a brand kit.'
            : ''
      : ''

  const create = async () => {
    if (!shown) return
    setBusy(true)
    setProblems({})
    try {
      // Who designs is what the screen showed: the model while it can be used, a standard design while it cannot (or until the person chose otherwise).
      const view = await createCampaign(toCreateRequest({ ...shown, designMode: designModeOf(shown, writer) }))
      toast.show({
        tone: view.briefProblems.length ? 'info' : 'success',
        message: view.briefProblems.length
          ? '"' +
            view.campaign.name +
            '" is saved as a draft. The brief still needs ' +
            view.briefProblems.length +
            ' ' +
            (view.briefProblems.length === 1 ? 'thing' : 'things') +
            '.'
          : '"' + view.campaign.name + '" is created.'
      })
      navigate(campaignPath(view.campaign.id))
    } catch (e) {
      const issues = isApiError(e) ? (e.details?.issues ?? []) : []
      if (issues.length) {
        setProblems(
          problemsByField(
            issues,
            shown.products.map((p) => p.key)
          )
        )
        setProblemDraft(shown)
        setReveal(true)
      }
      toast.show({
        tone: 'error',
        message: issues.length
          ? 'The brief has ' +
            issues.length +
            ' ' +
            (issues.length === 1 ? 'problem' : 'problems') +
            ' to fix. They are shown beside the fields.'
          : errorText(e)
      })
    } finally {
      setBusy(false)
    }
  }

  return (
    <AppShell
      topBar={libraryTopBar('campaigns', navigate, [
        { label: 'Campaigns', href: CAMPAIGNS_PATH, onClick: () => navigate(CAMPAIGNS_PATH) },
        { label: 'New campaign' }
      ])}
    >
      <div className="np-page">
        <div className="np-head">
          <PageHeader
            title="New campaign"
            actions={
              <>
                {needs ? <span className="np-need">{needs}</span> : null}
                <Button variant="primary" size="lg" disabled={!canCreate} loading={busy} onClick={() => void create()}>
                  Create campaign
                </Button>
              </>
            }
          />
        </div>
        <div className="np">
          <div className="np-form scroll-thin">
            {catalog.error ? (
              <EmptyState
                eyebrow="Not available"
                title="The brief form could not be loaded"
                action={
                  <Button variant="primary" onClick={catalog.reload}>
                    Try again
                  </Button>
                }
              >
                {errorText(catalog.error)}
              </EmptyState>
            ) : !shown ? (
              <div className="frame-wait">
                <Spinner size={22} label="Preparing the form" />
              </div>
            ) : (
              <>
                {start?.from ? (
                  <p className="np-from">{'Starts from ' + start.from + '. Change what differs.'}</p>
                ) : null}
                <BriefForm
                  draft={shown}
                  onChange={(changed) => {
                    // A new brand kit brings its own starting values; what the person already changed stays.
                    const next =
                      start && draft && changed.brandId !== draft.brandId ? startFor(changed.brandId) : undefined
                    const d = next && start ? rebase(changed, start.draft, next.draft) : changed
                    if (next) setStart(next)
                    if (Object.keys(problems).length) {
                      setProblems((p) => dropChanged(p, changedFields(problemDraft ?? d, d)))
                      setProblemDraft(d)
                    }
                    setDraft(d)
                  }}
                  mode="new"
                  brands={catalog.brands}
                  templates={catalog.templates}
                  formats={catalog.formats}
                  writer={writer}
                  onFormatAdded={catalog.addFormat}
                  problems={problems}
                  reveal={reveal}
                  templateChosen={templateChosen}
                  onTemplateChosen={() => setTemplateChosen(true)}
                />
              </>
            )}
          </div>
          <div className="np-right">
            <EmptyState title="Your creatives will appear here" frame="dashed">
              Create the campaign and they are made from the brief.
            </EmptyState>
          </div>
        </div>
      </div>
    </AppShell>
  )
}
