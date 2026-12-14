import { useCallback, useEffect, useId, useMemo, useState } from 'react'
import { Link } from 'react-router'
import { listJobs } from '../api/jobs'
import { getCampaign, getCampaignDesign, updateCampaign } from '../api/campaigns'
import type { Campaign, Format, MadeLayoutView } from '../api/types'
import { useCampaignFrame } from '../app/CampaignFrame'
import { whenMissing } from '../shared/whenMissing'
import { Button, Icon, useToast } from '../ui'
import { useKeysVersion } from '../shared/keysVersion'
import { useLoad } from '../shared/useLoad'
import { plural } from '../shared/text'
import { findActiveJob } from '../jobs/jobView'
import type { Production } from '../jobs/Production'
import { byParts, canRevise, designNote, listedOf, nextReasonNote, nextWords, produceDesignOf, sourceOf } from './designModel'
import { LayoutMaker, type UseAction } from './LayoutMaker'
import { MakerDialog } from './MakerDialog'
import { providerName } from '../pictures/generateModel'
import { campaignSheet, LAYOUT_WORDS, makerDialogTitle, reviseOff, rowNewDesignsTip } from './layoutModel'
import { campaignCandidates, forgetTemplates } from './templateCatalog'
import { useMakerAvailability } from './useMakerAvailability'
import { briefPath, campaignPath } from '../shared/paths'
import { useMakerResume } from './useMakerResume'
import './editor-layouts.css'
import './matrix-design.css'

const REDESIGN_ID = 'mx-redesign'

export interface MatrixDesignProps {
  campaign: Campaign
  /** The brief still has problems the studio named: nothing can be asked for until it is finished. */
  briefOpen: boolean
  formats: readonly Format[]
  /** A product of the campaign and a language of its copy: what the previews in the maker show. */
  productId: string | undefined
  locale: string
  /** What the last production did is read from the newest one that ended. While the production card shows that result, the card says it and the row does not say it again. */
  production: Pick<Production, 'finished' | 'lastEnded'>
  /** Drawn only when there is a sentence to say (a campaign with no creatives yet). */
  onlyWithNote?: boolean
}

/**
 * The Design row at the head of the creatives pane: which design the creatives are made from and who made it, what the next production will do about it, and the ways
 * on (a new design, a revision of this one, the designs waiting to be used, the other designs in the brief). When the last production could not
 * make a design and used a standard one, the studio's own sentence says so, once, as a warning.
 */
export function MatrixDesign({ campaign, briefOpen, formats, productId, locale, production, onlyWithNote }: MatrixDesignProps) {
  const frame = useCampaignFrame()
  const toast = useToast()
  const campaignId = campaign.id
  const ended = production.lastEnded?.id
  const keys = useKeysVersion()
  const design = useLoad((signal) => getCampaignDesign(campaignId, { signal }), [campaignId, campaign.revision, campaign.templateId, campaign.designMode, ended, keys])
  const available = useMakerAvailability({ hasCampaign: true, briefOpen })
  const makerId = useId()
  const titleId = useId()
  const [open, setOpen] = useState(false)
  const [mounted, setMounted] = useState(false)
  const [working, setWorking] = useState(false)
  const [revise, setRevise] = useState<{ layoutId: string; name: string; n: number }>()
  // The design the maker is revising now, for the dialog's title.
  const [revisingName, setRevisingName] = useState<string>()

  // Coming back while designs are still being made: the maker is mounted (closed), follows the job, and the button says so.
  useEffect(() => {
    let alive = true
    whenMissing(listJobs(campaignId), []).then(
      (jobs) => {
        if (alive && findActiveJob(jobs, 'designLayout')) setMounted(true)
      },
      () => undefined,
    )
    return () => {
      alive = false
    }
  }, [campaignId])

  const [seen, setSeen] = useState(0)
  useEffect(() => setSeen((n) => n + 1), [open, working])
  const waiting = useLoad(() => campaignCandidates(campaignId), [campaignId, seen])
  const candidates = waiting.data?.items.length ?? 0

  const openMaker = useCallback(() => {
    setMounted(true)
    setOpen(true)
  }, [])
  // "New designs": with no job running the maker asks for new designs, whatever it was set to revise before.
  const [fresh, setFresh] = useState(0)
  const askNew = useCallback(() => {
    if (!working) setRevisingName(undefined)
    setFresh((n) => n + 1)
    openMaker()
  }, [working, openMaker])
  const close = useCallback(() => setOpen(false), [])
  // A notice or a row of the activity list brings the person back to the designs: the maker opens and shows that job.
  const resumeJobId = useMakerResume('matrixDesign', openMaker)

  const actions = useMemo<UseAction[]>(
    () => [
      {
        id: 'campaign',
        label: LAYOUT_WORDS.useForCampaign,
        prepare: async (l: MadeLayoutView) => campaignSheet(l.name, (await getCampaign(campaignId)).counts),
        run: async (l: MadeLayoutView) => {
          const view = await getCampaign(campaignId)
          // The design is the model's now: the mode follows the design the campaign uses.
          const next = await updateCampaign(campaignId, { baseRevision: view.campaign.revision, campaign: { ...view.campaign, templateId: l.id, designMode: 'ai' } })
          forgetTemplates(campaignId)
          frame.adopt(next)
          toast.show({ tone: 'info', message: 'The campaign uses ' + l.name + ' now.' })
        },
      },
    ],
    [campaignId, frame, toast],
  )

  const d = design.data
  const job = production.lastEnded
  // One sentence at most, the studio's own: what the last production did, else why the next one will use a standard design, else a design that is gone.
  const carded = production.finished !== undefined // the production card is showing what it did: nothing here repeats it
  const fell = d && !carded ? designNote(d, produceDesignOf(job?.result) ?? d.lastProduction?.design) : undefined
  const comes = d && !carded && !fell ? nextReasonNote(d) : undefined
  const gone = d && d.current.source === 'missing' ? d.current.problem : undefined
  const note = fell ? { kind: 'fallback', text: fell } : comes ? { kind: 'next', text: comes } : gone ? { kind: 'missing', text: gone } : undefined
  if (onlyWithNote && !note) return null
  if (!d && design.error) return null

  const current = d ? listedOf(d.current) : undefined
  const by = current ? byParts(current) : undefined
  const next = d ? nextWords(d, available.ready ? providerName(available.provider) || undefined : undefined) : undefined
  // Asked for only where it can be: with no key the buttons are not drawn at all (the row says why in the studio's own words); an open brief is said as the tooltip of the button for new designs, which is off then.
  const canUse = available.ready || (!available.ready && available.reason === LAYOUT_WORDS.finishBrief) || working
  const off = !available.ready && !working
  const reason = available.ready ? undefined : available.reason || undefined
  const noRevise = reviseOff(available, working)
  const reviseThis = () => {
    if (!d) return
    setMounted(true)
    setOpen(true)
    setRevisingName(d.current.name)
    setRevise((r) => ({ layoutId: d.current.templateId, name: d.current.name, n: (r?.n ?? 0) + 1 }))
  }

  return (
    <section className="mx-design" aria-label={LAYOUT_WORDS.section} aria-busy={!d || undefined}>
      <div className="mx-design-row">
        <span className="mx-design-label" aria-hidden="true">
          {LAYOUT_WORDS.section}
        </span>
        {d && current && by ? (
          <>
            <span className="mx-design-id">
              <b className="mx-design-name">{d.current.name}</b>
              <span className="ed-design-by">
                {sourceOf(current) === 'model' ? (
                  <span className="ed-design-spark" aria-hidden="true">
                    <Icon name="spark" size={12} strokeWidth={2} />
                  </span>
                ) : null}
                <span>{by.who}</span>
                {by.model ? (
                  <>
                    <span aria-hidden="true">{'\u00b7'}</span>
                    <span className="mono">{by.model}</span>
                  </>
                ) : null}
                {next ? (
                  <>
                    <span aria-hidden="true">{'\u00b7'}</span>
                    <span>{next}</span>
                  </>
                ) : null}
              </span>
            </span>
            <span className="mx-design-actions">
              {canUse ? (
                <Button id={REDESIGN_ID} size="sm" variant="secondary" icon="spark" disabled={off} title={rowNewDesignsTip(available, working, open)} aria-busy={working || undefined} onClick={askNew}>
                  {working && !open ? 'Working\u2026' : LAYOUT_WORDS.tile}
                </Button>
              ) : null}
              {canUse && canRevise(current) ? (
                <Button size="sm" variant="secondary" disabled={noRevise !== undefined} title={noRevise ? noRevise.reason || undefined : LAYOUT_WORDS.reviseThisTitle} onClick={reviseThis}>
                  {LAYOUT_WORDS.reviseThis}
                </Button>
              ) : null}
              {candidates > 0 ? (
                <button type="button" className="linkbtn mx-design-review" onClick={openMaker}>
                  {plural(candidates, 'design')} to review
                </button>
              ) : null}
              <Link className="linkbtn mx-design-other" to={briefPath(campaignId, 'design')}>
                {LAYOUT_WORDS.otherDesigns}
              </Link>
            </span>
          </>
        ) : null}
      </div>
      {note ? (
        <p className="mx-design-note" data-design={note.kind} role="note">
          <Icon name="warn" size={14} />
          <span>{note.text}</span>
        </p>
      ) : null}
      {mounted ? (
        <MakerDialog open={open} titleId={titleId} returnTo={REDESIGN_ID} title={makerDialogTitle(revisingName)} onClose={close} className="mx-maker">
          <LayoutMaker
            id={makerId}
            bare
            campaignId={campaignId}
            open={open}
            formats={formats}
            productId={productId}
            locale={locale}
            model={available.ready ? available.model : undefined}
            provider={available.ready ? available.provider : undefined}
            canAsk={available.ready}
            reason={reason}
            note={available.ready ? undefined : available.note}
            actions={actions}
            campaignRevision={campaign.revision}
            onAccepted={() => forgetTemplates(campaignId)}
            onUsed={close}
            revise={revise}
            fresh={fresh}
            onRevising={setRevisingName}
            origin={{ surface: 'matrixDesign', path: campaignPath(campaignId) }}
            resumeJobId={resumeJobId}
            onClose={close}
            onWorking={setWorking}
          />
        </MakerDialog>
      ) : null}
    </section>
  )
}
