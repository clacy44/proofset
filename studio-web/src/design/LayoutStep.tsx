import { useCallback, useEffect, useId, useMemo, useState } from 'react'
import { listJobs } from '../api/jobs'
import type { BrandView, DesignMode, Format, MadeLayoutView, TemplateInfo } from '../api/types'
import { whenMissing } from '../shared/whenMissing'
import { findActiveJob } from '../jobs/jobView'
import { TemplatePicker } from '../campaign-page/brief/TemplatePicker'
import { Icon } from '../ui'
import { LayoutMaker, type UseAction } from './LayoutMaker'
import { OtherBrands } from './OtherBrands'
import { checkedValue, hasRadio, isMade, tileLabel, writerState, type Lead, type Writer } from './designModel'
import { briefPath } from '../shared/paths'
import {
  designerWords,
  LAYOUT_WORDS,
  layoutPreviewUrl,
  layoutWriterName,
  newDesignsTip,
  reviseOff,
  squarestFormat
} from './layoutModel'
import { useMakerAvailability } from './useMakerAvailability'
import { useMakerResume } from './useMakerResume'
import { useRemoveLayout } from './useRemoveLayout'

export interface LayoutStepCampaign {
  id: string
  /** The campaign's chosen sizes. */
  formats: Format[]
  /** A product of the campaign, whose content the previews show. */
  productId: string | undefined
  locale: string
  /** The studio still names problems in the brief. */
  briefOpen: boolean
  /** The saved campaign's revision: a refusal that named the brief is dropped when it changes. */
  revision?: number
}

/** The line that opens the Design part: who designs, with the spark only for a design a model made, and (while the model designs) what the banner sizes follow. */
export function DesignLead({ mode, lead, banner }: { mode: DesignMode; lead: Lead | undefined; banner?: string }) {
  if (!lead) return null
  return (
    <div className="bf-design-lead" data-mode={mode} data-spark={lead.spark || undefined}>
      {lead.spark ? (
        <span className="bf-design-spark" aria-hidden="true">
          <Icon name="spark" size={16} strokeWidth={2} />
        </span>
      ) : null}
      <span className="bf-design-text">
        <span className="bf-design-title">{lead.title}</span>
        {lead.line ? <span className="bf-design-line">{lead.line}</span> : null}
        {banner ? <span className="bf-design-line">{banner}</span> : null}
      </span>
    </div>
  )
}

/**
 * The one switch under the cards: with the model designing it brings in the standard designs ("Use a standard design"); with a standard
 * design it gives the design back to the model ("Let <provider> design"). It is not drawn where it would do nothing: no switch to the model
 * while the model cannot be used. It is the first stop of the part when there is no card to stop on.
 */
export function DesignSwitch({
  mode,
  state,
  expanded,
  controls,
  first,
  writerName,
  onShow,
  onModel
}: {
  mode: DesignMode
  state: ReturnType<typeof writerState>
  expanded: boolean
  controls: string | undefined
  first: boolean
  /** Who writes the layouts, as the studio's provider list names it. */
  writerName?: string
  onShow: () => void
  onModel: () => void
}) {
  if (mode === 'ai' && state !== 'loading') {
    return (
      <button
        type="button"
        id={first ? 'bf-template-first' : undefined}
        className="linkbtn bf-design-switch"
        aria-expanded={expanded}
        aria-controls={controls}
        onClick={onShow}
      >
        {LAYOUT_WORDS.useStandard}
      </button>
    )
  }
  if (mode === 'standard' && state === 'ready') {
    return (
      <button
        type="button"
        id={first ? 'bf-template-first' : undefined}
        className="linkbtn bf-design-switch"
        onClick={onModel}
      >
        <Icon name="spark" size={14} strokeWidth={2} />
        {designerWords(writerName).letModel}
      </button>
    )
  }
  return null
}

export interface LayoutStepProps {
  templates: TemplateInfo[]
  /** The design the form holds. */
  value: string
  /** Who designs, as the screen shows it: with the model designing no standard card is checked and the standard designs wait behind the switch. */
  mode: DesignMode
  /** Whether the model can be used (the providers, read once by the page). */
  writer: Writer
  /** The person asked for the standard designs while the model designs. */
  showStandard: boolean
  onShowStandard: (on: boolean) => void
  /** "Let <provider> design": the model designs again; the saved design stays as it is. */
  onLetModel: () => void
  /** The design the campaign has saved (not the one being picked): "New designs" names the maker when it is a made one. */
  saved?: TemplateInfo
  brand: BrandView | undefined
  /** A design was chosen: a made one means the model's design is used, a standard one means a standard design. */
  onChoose: (id: string, source: 'made' | 'standard') => void
  /** Absent on the page of a campaign that does not exist yet: no made design is listed and none can be asked for. */
  campaign?: LayoutStepCampaign
  /** A layout was accepted: the list of layouts takes it in at once (and reads again). */
  onAccepted: (template: TemplateInfo) => void
  /** A layout was removed: the list of layouts drops it at once (and reads again). */
  onRemoved: (template: TemplateInfo) => void
}

/** The design choice of the brief: the cards, the tile that asks for new designs, and under them the maker. */
export function LayoutStep({
  templates,
  value,
  mode,
  writer,
  showStandard,
  onShowStandard,
  onLetModel,
  saved,
  brand,
  onChoose,
  campaign,
  onAccepted,
  onRemoved
}: LayoutStepProps) {
  const makerId = useId()
  const groupId = useId()
  const available = useMakerAvailability({
    hasCampaign: campaign !== undefined,
    briefOpen: campaign?.briefOpen ?? false,
    writer
  })
  const state = writerState(writer)
  // The standard designs are always there while a standard design is the choice; with the model designing they wait for the switch.
  const standardShown = mode === 'standard' || showStandard
  const radios = hasRadio(templates, standardShown)
  const [open, setOpen] = useState(false)
  const [mounted, setMounted] = useState(false)
  const [working, setWorking] = useState(false)
  const [focusCard, setFocusCard] = useState<string>()
  const [revise, setRevise] = useState<{ layoutId: string; name: string; n: number }>()

  const card = campaign ? squarestFormat(campaign.formats) : undefined
  const previewFor =
    campaign?.productId && card
      ? (id: string) =>
          layoutPreviewUrl(
            { campaignId: campaign.id, productId: campaign.productId as string, locale: campaign.locale },
            card,
            id,
            240
          )
      : undefined

  // Coming back to a campaign whose layouts are still being made: the maker is mounted (closed), follows the job, and the tile says so.
  const campaignId = campaign?.id
  useEffect(() => {
    if (!campaignId) return
    let alive = true
    whenMissing(listJobs(campaignId), []).then(
      (jobs) => {
        if (alive && findActiveJob(jobs, 'designLayout')) setMounted(true)
      },
      () => undefined
    )
    return () => {
      alive = false
    }
  }, [campaignId])

  // Pressing the tile to open the maker asks for new designs (with no job running a revision left from before is dropped).
  const [fresh, setFresh] = useState(0)
  const toggle = () => {
    setMounted(true)
    if (!open) setFresh((n) => n + 1)
    setOpen((o) => !o)
  }
  const close = useCallback(() => {
    setOpen(false)
    document.getElementById('bf-new-layout')?.focus()
  }, [])
  // A notice or a row of the activity list brings the person back to the designs: the maker opens and shows that job.
  const resumeJobId = useMakerResume('briefDesign', () => {
    setMounted(true)
    setOpen(true)
  })

  // The card of the layout just used takes the focus: it is the thing that changed.
  useEffect(() => {
    if (!focusCard) return
    document.querySelector<HTMLElement>('.bf-tpl[data-template="' + focusCard + '"]')?.focus()
    setFocusCard(undefined)
  }, [focusCard, templates])

  const used = useCallback(
    (l: MadeLayoutView) => {
      onAccepted({ id: l.id, name: l.name, description: l.idea, categories: [], source: 'made' })
      onChoose(l.id, 'made')
      setFocusCard(l.id)
    },
    [onAccepted, onChoose]
  )
  // A design of another brand was taken into this campaign: it joins the made designs and is the chosen one. (No focus move: the person's hand is on the list.)
  const taken = useCallback(
    (l: MadeLayoutView) => {
      onAccepted({
        id: l.id,
        name: l.name,
        description: l.idea,
        categories: [],
        source: 'made',
        ...(l.provider ? { provider: l.provider } : {}),
        ...(l.model ? { model: l.model } : {})
      })
      onChoose(l.id, 'made')
    },
    [onAccepted, onChoose]
  )
  const actions = useMemo<UseAction[]>(() => [{ id: 'use', label: LAYOUT_WORDS.use, run: used }], [used])

  const askRevise = (t: TemplateInfo) => {
    setMounted(true)
    setOpen(true)
    setRevise((r) => ({ layoutId: t.id, name: t.name, n: (r?.n ?? 0) + 1 }))
  }
  const remover = useRemoveLayout((gone) => {
    onRemoved(gone)
    setFocusCard(value === gone.id ? undefined : value)
  })

  const label = tileLabel(saved)
  const note = working ? 'Working\u2026' : available.ready ? undefined : available.reason || undefined
  return (
    <>
      <TemplatePicker
        templates={templates}
        value={checkedValue(mode, value, templates)}
        brand={brand}
        onChange={(id) => onChoose(id, templates.some((t) => t.id === id && isMade(t)) ? 'made' : 'standard')}
        showStandard={standardShown}
        revealed={mode === 'ai' && showStandard}
        groupId={groupId}
        previewFor={previewFor}
        newTile={{
          label,
          disabled: !available.ready && !open,
          note: open ? undefined : note,
          tip: open
            ? undefined
            : available.ready
              ? working || (saved && isMade(saved))
                ? newDesignsTip(available, working, open)
                : undefined
              : available.note,
          open,
          controls: makerId,
          onPress: toggle
        }}
        madeActions={
          campaign
            ? {
                reviseOff: reviseOff(available, working),
                onRevise: askRevise,
                onRemove: remover.ask
              }
            : undefined
        }
      />
      <DesignSwitch
        mode={mode}
        state={state}
        expanded={showStandard}
        controls={radios ? groupId : undefined}
        first={!radios}
        writerName={layoutWriterName(writer.providers)}
        onShow={() => onShowStandard(!showStandard)}
        onModel={onLetModel}
      />
      {campaign ? <OtherBrands campaignId={campaign.id} onTaken={taken} /> : null}
      {mounted && campaign ? (
        <LayoutMaker
          id={makerId}
          campaignId={campaign.id}
          open={open}
          formats={campaign.formats}
          productId={campaign.productId}
          locale={campaign.locale}
          title={label}
          model={available.ready ? available.model : undefined}
          provider={available.ready ? available.provider : undefined}
          canAsk={available.ready}
          reason={available.ready ? undefined : available.reason}
          note={available.ready ? undefined : available.note}
          actions={actions}
          campaignRevision={campaign.revision}
          revise={revise}
          fresh={fresh}
          origin={{ surface: 'briefDesign', path: briefPath(campaign.id, 'design') }}
          resumeJobId={resumeJobId}
          onClose={close}
          onWorking={setWorking}
        />
      ) : null}
      {remover.sheet}
    </>
  )
}
