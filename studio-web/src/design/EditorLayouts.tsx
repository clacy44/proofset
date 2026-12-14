import { useCallback, useEffect, useId, useMemo, useState, type ReactNode } from 'react'
import { listJobs } from '../api/jobs'
import { getCampaign, updateCampaign } from '../api/campaigns'
import { urls } from '../api/http'
import type { MadeLayoutView, TemplateInfo } from '../api/types'
import { useCampaignFrame } from '../app/CampaignFrame'
import { whenMissing } from '../shared/whenMissing'
import { editorPath } from '../shared/paths'
import { Button } from '../ui'
import { findActiveJob } from '../jobs/jobView'
import { useEditorEnv } from '../editor/context'
import type { EditorSession } from '../editor/session/session'
import { useLoad } from '../shared/useLoad'
import { LayoutMaker, type MakerCreative, type UseAction } from './LayoutMaker'
import { MakerDialog } from './MakerDialog'
import { layoutProblem } from './layoutProblem'
import {
  campaignSheet,
  campaignUsedNotice,
  LAYOUT_WORDS,
  makerDialogTitle,
  newDesignsTip,
  previewScale,
  reviseOff,
  type MakerAvailability
} from './layoutModel'
import { campaignCandidates } from './templateCatalog'
import { useMakerAvailability } from './useMakerAvailability'
import { useRemoveLayout } from './useRemoveLayout'
import { useDesignResume } from './designResume'
import './editor-layouts.css'

/**
 * Gives one creative another design: what it has pending is sent first, the server builds the creative again from the design, and the
 * undo history is cleared (the old history belongs to the old design). The one place that does it: choosing a card of the list and
 * "Use here" in the maker both call this, so both end the same way, with the same notice.
 */
export async function switchCreativeLayout(session: EditorSession, templateId: string): Promise<void> {
  await session.rebuild(
    { templateId },
    { clearHistory: true, notice: { tone: 'info', text: LAYOUT_WORDS.layoutChanged } }
  )
}

const NEW_LAYOUT_ID = 'ed-new-layout'

export interface EditorLayoutsInput {
  /** The campaign's designs as the list shows them (the current one's name is read from here). */
  templates: readonly TemplateInfo[]
  /** The design this creative has now. */
  currentId: string
  /** The lists of designs must be read again (a design was accepted or removed, or the creative's design changed). */
  onChanged: () => void
}

export interface EditorLayouts {
  available: MakerAvailability
  /** The "New designs" button, with its reason when it is off. */
  button: ReactNode
  /** The studio's reason, in a line under the header; null when designs can be asked for. */
  why: ReactNode
  /** The maker in its dialog, and the sheet that asks before a layout is removed. */
  dialog: ReactNode
  /** Opens the maker with this design to revise. */
  revise: (t: TemplateInfo) => void
  /** Why a design cannot be revised now (the studio's reason, else that designs are being made); undefined when it can be. */
  reviseOff: { reason: string } | undefined
  /** Asks before removing this design. */
  remove: (t: TemplateInfo) => void
  /** How many designs wait to be used or rejected (0 until that is known). */
  candidates: number
  /** Opens the maker on those designs. */
  review: () => void
}

/**
 * The design maker of the editor: a "New designs" button for the inspector's Design section, and the same maker the brief has in a dialog.
 * Candidates are drawn on this creative first (then the campaign's other sizes), a "Current" card stands first for comparison, and each
 * candidate can be used here (this creative only) or for the campaign (behind a sheet with the studio's own numbers). The maker stays
 * mounted while the dialog is closed, so designs being made are still followed, and the button says so.
 */
export function useEditorLayouts({ templates, currentId, onChanged }: EditorLayoutsInput): EditorLayouts {
  const { ref, session, campaign, matrix, format } = useEditorEnv()
  const frame = useCampaignFrame()
  const available = useMakerAvailability({ hasCampaign: true, briefOpen: campaign.briefIssues.length > 0 })
  const makerId = useId()
  const titleId = useId()
  const [open, setOpen] = useState(false)
  const [mounted, setMounted] = useState(false)
  const [working, setWorking] = useState(false)
  const [revise, setRevise] = useState<{ layoutId: string; name: string; n: number }>()
  // The design the maker is revising now (it can be left for new designs inside the dialog), for the dialog's title.
  const [revisingName, setRevisingName] = useState<string>()
  // A design was removed: once the list has been read again, the focus goes where the person can go on (the card that was open, else the button that asks for a new one).
  const [removed, setRemoved] = useState<string>()
  const remover = useRemoveLayout((gone) => {
    setRemoved(gone.id)
    onChanged()
  })
  useEffect(() => {
    if (!removed || templates.some((t) => t.id === removed)) return
    setRemoved(undefined)
    // The current design's card is a disabled button (it is the one already chosen), which cannot hold the focus; the next best place is the button for new designs, then any card that can be chosen.
    const target = [
      document.querySelector('.ed-layout[data-current]'),
      document.getElementById(NEW_LAYOUT_ID),
      document.querySelector('.ed-layout:not(:disabled)')
    ].find((el): el is HTMLButtonElement => el instanceof HTMLButtonElement && !el.disabled)
    target?.focus()
  }, [removed, templates])

  // Coming back while designs are still being made: the maker is mounted (closed), follows the job, and the button says so.
  const campaignId = ref.campaignId
  useEffect(() => {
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
  // A notice or a row of the activity list brings the person back to the designs of this creative: the maker opens and shows that job.
  const resumeJobId = useDesignResume(openMaker)

  // The designs that wait to be used or rejected: read again whenever the maker opens or closes and whenever a job starts or stops (the maker
  // forgets the shared answer itself each time it saves, accepts or rejects one), so the count in the section is never older than the dialog.
  const [seen, setSeen] = useState(0)
  useEffect(() => setSeen((n) => n + 1), [open, working])
  const waiting = useLoad(() => campaignCandidates(campaignId), [campaignId, seen])

  // No name rather than an id: the card says nothing until the list of designs is read.
  const layoutName = templates.find((t) => t.id === currentId)?.name ?? ''
  const creative = useMemo<MakerCreative>(
    () => ({ format, layoutName, currentUrl: format ? urls.renderPng(ref, previewScale(format, 360)) : '' }),
    [format, layoutName, ref]
  )

  /** Nothing is accepted unless what the editor has pending is saved: the same rule a design change applies. */
  const saved = useCallback(async () => {
    await session.flush()
    const save = session.getState().save
    if (save.status !== 'saved') throw new Error('Fix the save problem first: ' + (save.reason ?? ''))
  }, [session])

  const actions = useMemo<UseAction[]>(
    () => [
      {
        id: 'here',
        label: LAYOUT_WORDS.useHere,
        run: async (l: MadeLayoutView) => {
          await switchCreativeLayout(session, l.id)
          onChanged()
        }
      },
      {
        id: 'campaign',
        label: LAYOUT_WORDS.useForCampaign,
        // The sheet carries the studio's numbers as they are now, read when it opens.
        prepare: async (l: MadeLayoutView) => campaignSheet(l.name, (await getCampaign(ref.campaignId)).counts),
        run: async (l: MadeLayoutView) => {
          const view = await getCampaign(ref.campaignId)
          const next = await updateCampaign(ref.campaignId, {
            baseRevision: view.campaign.revision,
            campaign: { ...view.campaign, templateId: l.id, designMode: 'ai' }
          })
          frame.adopt(next)
          // The server laid out again every creative that follows the campaign; this one is read again. One that was given a design of its own keeps it.
          const rebuilt = await session.rebuild({}, { clearHistory: true }).catch((e: unknown) => {
            // The campaign is saved with the design and this creative could not follow: say both, the first so it is not missed.
            onChanged()
            throw new Error('The campaign uses ' + l.name + ' now. ' + layoutProblem(e))
          })
          session.setNotice({
            tone: 'info',
            text: campaignUsedNotice(l.name, rebuilt.document.origin?.templateId === l.id)
          })
          onChanged()
        }
      }
    ],
    [session, ref.campaignId, frame, onChanged]
  )

  const reviseThis = useCallback((t: TemplateInfo) => {
    setMounted(true)
    setOpen(true)
    setRevisingName(t.name)
    setRevise((r) => ({ layoutId: t.id, name: t.name, n: (r?.n ?? 0) + 1 }))
  }, [])

  const reason = available.ready ? undefined : available.reason
  const off = !available.ready && !working
  const button = (
    <Button
      id={NEW_LAYOUT_ID}
      size="sm"
      variant="secondary"
      icon="spark"
      disabled={off}
      title={newDesignsTip(available, working, open)}
      aria-expanded={off ? undefined : open}
      aria-busy={working || undefined}
      onClick={askNew}
    >
      {working && !open ? 'Working\u2026' : LAYOUT_WORDS.tile}
    </Button>
  )
  // A line of words, not a paragraph: the right panel holds none (the reason is the studio's own few words, "Needs a Gemini key").
  const why = off && reason ? <span className="ed-layout-why">{reason}</span> : null

  const dialog = (
    <>
      {mounted ? (
        <MakerDialog
          open={open}
          titleId={titleId}
          returnTo={NEW_LAYOUT_ID}
          title={makerDialogTitle(revisingName)}
          onClose={close}
        >
          <LayoutMaker
            id={makerId}
            bare
            campaignId={ref.campaignId}
            open={open}
            formats={matrix?.formats ?? []}
            productId={ref.productId}
            locale={ref.locale}
            model={available.ready ? available.model : undefined}
            provider={available.ready ? available.provider : undefined}
            canAsk={available.ready}
            reason={reason}
            note={available.ready ? undefined : available.note}
            actions={actions}
            beforeAccept={saved}
            campaignRevision={campaign.campaign.revision}
            onAccepted={onChanged}
            onUsed={close}
            creative={creative}
            revise={revise}
            fresh={fresh}
            onRevising={setRevisingName}
            onClose={close}
            onWorking={setWorking}
            origin={{ surface: 'editorDesign', path: editorPath(ref.campaignId, ref) }}
            resumeJobId={resumeJobId}
          />
        </MakerDialog>
      ) : null}
      {remover.sheet}
    </>
  )
  return {
    available,
    button,
    why,
    dialog,
    revise: reviseThis,
    reviseOff: reviseOff(available, working),
    remove: remover.ask,
    candidates: waiting.data?.items.length ?? 0,
    review: openMaker
  }
}
