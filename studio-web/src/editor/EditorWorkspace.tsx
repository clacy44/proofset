import { useCallback, useEffect, useMemo, useRef, useState } from 'react'
import { useSearchParams } from 'react-router'
import type { CreativeRef } from '../api/http'
import type { BrandView, CampaignView, DocumentView, FontFamilyInfo, Matrix } from '../api/types'
import { Notice, useToast } from '../ui'
import { EditorEnvProvider, useEditorEnv, useSessionState, type EditorEnv } from './context'
import { AssetPicker } from '../assets/AssetPicker'
import { EditorGenerate } from '../pictures/EditorGenerate'
import type { Purpose } from '../pictures/generateModel'
import type { Asset } from '../api/types'
import { addImage, addPreset } from './session/commands'
import { requestDesign } from './panel/revealDesign'
import { useEditorResume } from './resume/useEditorResume'
import { useProductionRefresh } from './resume/useProductionRefresh'
import { enterCrop } from './canvas/crop/crop'
import type { PlaceRequest, Tool } from './canvas/gestures'
import { ShortcutsSheet } from './keys/ShortcutsSheet'
import { RightPanel } from './panel/RightPanel'
import { LayersPanel } from './layers/LayersPanel'
import { PointerStatus } from './canvas/PointerStatus'
import { EditorSession, type SessionNotice } from './session/session'
import { useSafeArea } from './canvas/safeArea'
import { useShortcuts } from './keys/shortcuts'
import { SpriteStore } from './canvas/sprites/sprites'
import { Stage } from './canvas/Stage'
import { StageFooter } from './bars/StageFooter'
import { StageHeader } from './bars/StageHeader'
import { Toolbar } from './tools/Toolbar'
import { useSettledScale } from './canvas/useSettledScale'
import { useSpriteSync } from './canvas/sprites/useSpriteSync'
import { useViewportController } from './canvas/useViewport'
import { revealViewport } from './canvas/viewport'
import { layerById } from './layers/ops/basics'
import './editor.css'

export interface WorkspaceProps {
  creative: CreativeRef
  view: DocumentView
  campaign: CampaignView
  brand: BrandView | undefined
  fonts: FontFamilyInfo[]
  matrix: Matrix | undefined
}

/** The content field of the selected layer: the text box of a text layer, the label of a button, the first line of a badge. */
const CONTENT_FIELD = '[data-content-field]'

/** Opens a session and the sprite store for one creative and gives them to the editor; closes them when it is left. */
export function EditorWorkspace(props: WorkspaceProps) {
  const { creative, view, campaign, brand, fonts, matrix } = props
  const [core, setCore] = useState<{ session: EditorSession; sprites: SpriteStore; pointer: PointerStatus } | null>(
    null
  )

  useEffect(() => {
    const session = new EditorSession(creative, view)
    const sprites = new SpriteStore({
      campaignId: creative.campaignId,
      locale: creative.locale,
      onMetrics: (m) => session.setMetrics(m)
    })
    setCore({ session, sprites, pointer: new PointerStatus() })
    const warn = (e: BeforeUnloadEvent) => {
      if (session.hasUnsaved) {
        e.preventDefault()
        e.returnValue = ''
      }
    }
    window.addEventListener('beforeunload', warn)
    return () => {
      window.removeEventListener('beforeunload', warn)
      session.stop()
      sprites.dispose()
      setCore(null)
    }
    // The creative and its first document identify a session.
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [view])

  const format = useMemo(() => matrix?.formats.find((f) => f.id === creative.formatId), [matrix, creative.formatId])
  const env: EditorEnv | null = useMemo(
    () =>
      core
        ? {
            ref: creative,
            session: core.session,
            sprites: core.sprites,
            pointer: core.pointer,
            campaign,
            brand,
            fonts,
            matrix,
            format
          }
        : null,
    [core, creative, campaign, brand, fonts, matrix, format]
  )
  if (!env) return null
  return (
    <EditorEnvProvider value={env}>
      <Workspace />
    </EditorEnvProvider>
  )
}

/** How long a notice of tone info stays on screen as a toast: its sentences are longer than the app's usual ones. */
const INFO_TOAST_MS = 6500

/**
 * What the session has to say. A note (tone info: "Design changed. Undo history cleared.") is told by the app's toast, which fades
 * by itself, and is cleared from the session at once. An error stays, as a compact notice over the top of the stage that holds
 * only what it says, with its list of problems and a way to dismiss it: it is no bar across the stage, and it never fades.
 */
function NoticeBanner() {
  const { session } = useEditorEnv()
  const notice = useSessionState((s) => s.notice)
  const toast = useToast()
  const told = useRef<SessionNotice | null>(null)
  useEffect(() => {
    if (!notice || notice.tone !== 'info' || told.current === notice) return
    told.current = notice
    toast.show({ tone: 'info', message: notice.text, durationMs: INFO_TOAST_MS })
    session.setNotice(null)
  }, [notice, session, toast])
  if (!notice || notice.tone !== 'error') return null
  return (
    <div className="ed-notice">
      <Notice
        tone="hold"
        action={
          <button type="button" className="linkbtn ed-notice-x" onClick={() => session.setNotice(null)}>
            Dismiss
          </button>
        }
      >
        {notice.text}
        {notice.problems && notice.problems.length > 1 ? (
          <ul className="ed-problems">
            {notice.problems.map((p, i) => (
              <li key={i}>{p}</li>
            ))}
          </ul>
        ) : null}
      </Notice>
    </div>
  )
}

function Workspace() {
  const { ref, session } = useEditorEnv()
  const art = useSessionState((s) => s.doc.artboard)
  const artSize = useMemo(() => ({ width: art.width, height: art.height }), [art.width, art.height])
  const vpc = useViewportController(artSize, ref.productId + '/' + ref.formatId + '/' + ref.locale)
  const [tool, setTool] = useState<Tool>('select')
  const [space, setSpace] = useState(false)
  const [safeArea, setSafeArea] = useSafeArea()
  const [picking, setPicking] = useState(false)
  const [keys, setKeys] = useState(false)
  /** The picture generator in add mode: what it opens on, the control that opened it, and a count so each opening starts fresh. */
  const [gen, setGen] = useState<{
    purpose: Purpose
    opener: HTMLElement | null
    opened: number
    open: boolean
    jobId?: string
  }>()
  const generate = useCallback(
    (purpose: Purpose, opener: HTMLElement | null, jobId?: string) =>
      setGen((g) => ({ purpose, opener, opened: (g?.opened ?? 0) + 1, open: true, jobId })),
    []
  )
  // A notice or a row of the activity list brings the person back to a job started here: the sheet or the maker opens on it.
  useEditorResume({ generate })
  // A production of this campaign may have rebuilt this creative while the person worked: the editor takes the studio's copy when nothing is pending.
  useProductionRefresh(session, ref.campaignId)
  const scale = useSettledScale(vpc.vp.zoom, vpc.size.width > 0)
  useSpriteSync(scale)
  const openImage = useCallback(() => setPicking(true), [])
  const openKeys = useCallback(() => setKeys(true), [])
  const crop = useCallback(() => void enterCrop(session), [session])
  useShortcuts({ session, vpc, setTool, setSpace, onImage: openImage, onCrop: crop, onShortcuts: openKeys })
  const [params] = useSearchParams()
  const { campaign, brand } = useEditorEnv()

  /**
   * Puts the keyboard in the content field of the selected text, button or badge (the inspector draws it a frame after the
   * selection): the caret at the end of what is there, or all of it selected for a layer that was just made.
   */
  const focusContent = useCallback((mode: 'end' | 'all' = 'end') => {
    requestDesign()
    requestAnimationFrame(() =>
      requestAnimationFrame(() => {
        const el = document.querySelector<HTMLInputElement | HTMLTextAreaElement>(CONTENT_FIELD)
        if (!el) return
        el.focus()
        if (mode === 'all') el.select()
        else el.setSelectionRange(el.value.length, el.value.length)
      })
    )
  }, [])

  // Arriving from the review screen with ?layer=<id> lands on that layer, and on its content field when it has one.
  const wanted = params.get('layer')
  useEffect(() => {
    const layer = wanted ? session.doc.layers.find((l) => l.id === wanted) : undefined
    if (!wanted || !layer) return
    session.select([wanted])
    if (layer.type === 'text' || layer.type === 'cta' || layer.type === 'badge') focusContent('end')
  }, [wanted, session, focusContent])

  // Brings a layer into view: the view moves only when the layer is not already well inside the stage.
  const reveal = useCallback(
    (layerId: string) => {
      const l = layerById(session.doc, layerId)
      if (!l || vpc.size.width === 0) return
      const next = revealViewport(vpc.current(), vpc.size, l)
      if (next !== vpc.current()) vpc.set(next)
      requestAnimationFrame(() =>
        document
          .querySelector('.ed-row[data-selected="true"], .ed-row[aria-selected="true"]')
          ?.scrollIntoView({ block: 'nearest' })
      )
    },
    [session, vpc]
  )

  const place = useCallback(
    (t: Tool, where: PlaceRequest) => {
      const id = addPreset(
        session,
        t === 'text' ? 'text:body' : t === 'rect' ? 'shape:rect' : 'shape:ellipse',
        where,
        brand?.tokens
      )
      setTool('select')
      if (id && t === 'text') focusContent('all')
    },
    [session, focusContent, brand]
  )

  const picked = (asset: Asset) => {
    setPicking(false)
    addImage(session, asset)
  }

  return (
    <div className="ed">
      <Toolbar tool={tool} onTool={setTool} onImage={openImage} onGenerate={generate} onShortcuts={openKeys} />
      <LayersPanel />
      <section className="ed-panel ed-center" aria-label="Canvas">
        <StageHeader />
        <div className="ed-stagewrap">
          <Stage
            vpc={vpc}
            tool={tool}
            spaceHeld={space}
            safeArea={safeArea}
            focusContent={focusContent}
            onPlace={place}
            scale={scale ?? 1}
          />
          <NoticeBanner />
        </div>
        <StageFooter vpc={vpc} safeArea={safeArea} onSafeArea={setSafeArea} />
      </section>
      <RightPanel reveal={reveal} />
      <AssetPicker
        open={picking}
        title="Add a picture"
        brandId={campaign.campaign.brandId}
        kinds={['packshot', 'cutout', 'hero', 'lifestyle', 'background', 'logo', 'icon', 'decor']}
        uploadKind="lifestyle"
        campaignId={ref.campaignId}
        productId={ref.productId}
        onPick={picked}
        onClose={() => setPicking(false)}
      />
      {gen ? (
        <EditorGenerate
          key={gen.opened}
          mode={{ kind: 'add', purpose: gen.purpose }}
          open={gen.open}
          opener={gen.opener}
          resumeJobId={gen.jobId}
          onClose={() => setGen((g) => (g ? { ...g, open: false } : g))}
        />
      ) : null}
      <ShortcutsSheet open={keys} onClose={() => setKeys(false)} />
    </div>
  )
}
