import { useEffect, useState } from 'react'
import { errorFromResponse, isAbortError, urls } from '../../api/http'
import type { TemplateInfo } from '../../api/types'
import { errorText } from '../../shared/errors'
import { Button, Dialog, Icon, MoreMenu, Spinner, useToast } from '../../ui'
import { useLoad } from '../../shared/useLoad'
import { byParts, canRevise, familyName, foldWords, isBanner, isMade, madeBy, sourceOf } from '../../design/designModel'
import { switchCreativeLayout, useEditorLayouts } from '../../design/EditorLayouts'
import { LAYOUT_WORDS } from '../../design/layoutModel'
import { layoutProblem } from '../../design/layoutProblem'
import { useFold } from '../../design/useFold'
import { campaignTemplates, forgetTemplates } from '../../design/templateCatalog'
import { useEditorEnv, useSessionState } from '../context'
import { LAYOUTS_ANCHOR } from '../panel/revealDesign'
import { sameValue } from '../layers/ops/basics'
import { Section } from './controls'
import { canReapply, LAID_OUT_AGAIN, laidOutWords } from './reapplyDesign'
import { plural } from '../../shared/text'

// ---------------------------------------------------------------- the list of designs

/**
 * The designs of a campaign (the twelve standard designs that come with the studio, and the accepted designs made for its brand) are the same
 * for the whole visit, so the list is asked for once per campaign and shared (src/design/templateCatalog.ts). This inspector
 * opens every time nothing is selected, and asking each time left a request cancelled whenever a layer was chosen at once.
 */
const templateList = (campaignId: string): Promise<TemplateInfo[]> => campaignTemplates(campaignId)

/** Drops the shared list, so the next reading asks again: called once a design was accepted. */
const forgetTemplateList = (campaignId?: string): void => forgetTemplates(campaignId)

// ---------------------------------------------------------------- the previews of the designs

type Preview = { state: 'ok'; url: string } | { state: 'failed'; reason: string }

const previews = new Map<string, { at: number; value: Preview }>()
const PREVIEW_TTL_MS = 60_000

/** One design drawn by the server, small (GET preview.png at 0.25); a design that does not fit says why. */
async function loadPreview(url: string, signal: AbortSignal): Promise<Preview> {
  const hit = previews.get(url)
  if (hit && Date.now() - hit.at < PREVIEW_TTL_MS) return hit.value
  const res = await fetch(url, { signal })
  let value: Preview
  if (res.ok) value = { state: 'ok', url: URL.createObjectURL(await res.blob()) }
  else {
    // The studio's reason when it sent one (the layout failure, else its message); an answer that is not the studio's envelope keeps the plain sentence.
    const problem = await errorFromResponse(res)
    value = { state: 'failed', reason: problem.envelope ? layoutProblem(problem) : 'This design could not be drawn.' }
  }
  if (hit?.value.state === 'ok') URL.revokeObjectURL(hit.value.url)
  previews.set(url, { at: Date.now(), value })
  return value
}

interface MadeMenu {
  /** Revise cannot be used now (the studio's reason, when it gave one, else none); undefined when it can. */
  reviseOff: { reason: string } | undefined
  /** A standard design has nothing to revise: its menu holds Remove only, or none at all. */
  revisable: boolean
  onRevise: () => void
  onRemove: () => void
}

function LayoutCard({
  template,
  url,
  current,
  onChoose,
  menu
}: {
  template: TemplateInfo
  url: string
  current: boolean
  onChoose: () => void
  menu?: MadeMenu
}) {
  const [preview, setPreview] = useState<Preview | null>(null)
  useEffect(() => {
    const ctl = new AbortController()
    setPreview(null)
    loadPreview(url, ctl.signal).then(
      (p) => !ctl.signal.aborted && setPreview(p),
      (e: unknown) =>
        !ctl.signal.aborted &&
        !isAbortError(e) &&
        setPreview({ state: 'failed', reason: 'The studio could not be reached.' })
    )
    return () => ctl.abort()
  }, [url])
  const failed = preview?.state === 'failed'
  const card = (
    <button
      type="button"
      className="ed-layout"
      data-template={template.id}
      data-current={current || undefined}
      aria-pressed={current}
      disabled={current || failed}
      title={template.description}
      onClick={onChoose}
    >
      <span className="ed-layout-pic">
        {preview?.state === 'ok' ? <img src={preview.url} alt={template.name} draggable={false} /> : null}
        {preview === null ? <Spinner size={16} label="Drawing the design" /> : null}
        {failed ? <span className="ed-layout-fail">Does not fit</span> : null}
      </span>
      <span className="ed-layout-name">
        <span className="ed-layout-title">
          {template.name}
          {isMade(template) ? (
            <span className="ed-layout-spark" role="img" aria-label={madeBy(template)} title={madeBy(template)}>
              <Icon name="spark" size={12} strokeWidth={2} />
            </span>
          ) : null}
        </span>
        {current ? <small>Current</small> : null}
      </span>
      {failed ? <span className="ed-layout-reason">{preview.reason}</span> : null}
    </button>
  )
  // A made design also has a menu (Revise, Remove) on the corner of its card; the standard designs have none.
  if (!menu) return card
  return (
    <div className="ed-layout-cell">
      {card}
      <MoreMenu
        className="ed-layout-more"
        label={'More for ' + template.name}
        items={[
          ...(menu.revisable
            ? [
                {
                  label: LAYOUT_WORDS.revise,
                  onSelect: menu.onRevise,
                  disabled: menu.reviseOff !== undefined,
                  reason: menu.reviseOff?.reason || undefined
                }
              ]
            : []),
          { label: LAYOUT_WORDS.remove, tone: 'danger' as const, onSelect: menu.onRemove }
        ]}
      />
    </div>
  )
}

// ---------------------------------------------------------------- the inspector

/** What is open at the right when nothing is selected: the design. (The size is in the size control above the stage and the safe area is a switch below it.) */
export function ArtboardInspector() {
  const { ref, session, campaign, format } = useEditorEnv()
  const toast = useToast()
  const doc = useSessionState((s) => s.doc)
  const [busy, setBusy] = useState(false)
  const [problem, setProblem] = useState<string | null>(null)
  const [chosen, setChosen] = useState<TemplateInfo | null>(null)
  const [switching, setSwitching] = useState(false)
  const [switchProblem, setSwitchProblem] = useState<string | null>(null)
  const templates = useLoad(() => templateList(ref.campaignId), [ref.campaignId])
  const currentTemplate = doc.origin?.templateId ?? campaign.campaign.templateId
  const current = templates.data?.find((t) => t.id === currentTemplate)
  const made = (templates.data ?? []).filter(isMade)
  const standard = (templates.data ?? []).filter((t) => !isMade(t))
  // Twelve standard designs fill the panel: two rows are drawn, the rest wait behind a control, and this creative's own design is never hidden.
  const standardFold = useFold(standard, 2, currentTemplate)
  const layouts = useEditorLayouts({
    templates: templates.data ?? [],
    currentId: currentTemplate,
    // A design was accepted or removed, or this creative's design changed: the list is read again, everywhere.
    onChanged: () => {
      forgetTemplateList(ref.campaignId)
      templates.reload()
    }
  })

  const readapt = async () => {
    setBusy(true)
    setProblem(null)
    try {
      await session.flush()
      const before = session.doc
      await session.rebuild({})
      // Said after the studio answered, and only what happened: a creative nobody edited comes back as it was.
      toast.show({
        tone: 'info',
        message: laidOutWords(
          sameValue(before.layers, session.doc.layers) && sameValue(before.artboard, session.doc.artboard)
        )
      })
    } catch (e) {
      setProblem(layoutProblem(e))
    } finally {
      setBusy(false)
    }
  }

  const switchTo = async () => {
    if (!chosen) return
    setSwitching(true)
    setSwitchProblem(null)
    try {
      await switchCreativeLayout(session, chosen.id)
      setChosen(null)
    } catch (e) {
      setSwitchProblem(layoutProblem(e))
    } finally {
      setSwitching(false)
    }
  }

  const by = current ? byParts(current) : { who: '' }
  // A made design's wide and strip sizes follow the standard design it is built on, so a banner creative says which.
  const banner =
    current && isMade(current) && format && isBanner(format) ? familyName(current, templates.data ?? []) : undefined
  const card = (t: TemplateInfo) => (
    <LayoutCard
      key={t.id}
      template={t}
      current={t.id === currentTemplate}
      url={urls.preview(ref.campaignId, {
        productId: ref.productId,
        formatId: ref.formatId,
        locale: ref.locale,
        templateId: t.id,
        scale: 0.25
      })}
      onChoose={() => {
        setSwitchProblem(null)
        setChosen(t)
      }}
      menu={
        isMade(t)
          ? {
              reviseOff: layouts.available.ready ? undefined : { reason: layouts.available.reason },
              revisable: canRevise(t),
              onRevise: () => layouts.revise(t),
              onRemove: () => layouts.remove(t)
            }
          : undefined
      }
    />
  )

  return (
    <>
      <header className="ed-insp-head">
        <span className="ed-insp-type">Artboard</span>
        <h2>{format?.name ?? 'Creative'}</h2>
      </header>
      <div {...{ [LAYOUTS_ANCHOR]: '' }}>
        <Section title={LAYOUT_WORDS.section} meta={layouts.button}>
          {layouts.why}
          {current ? (
            <div className="ed-design-now" data-source={sourceOf(current)}>
              <span className="ed-design-name">{current.name}</span>
              <span className="ed-design-by">
                {isMade(current) ? (
                  <span className="ed-design-spark" role="img" aria-label={madeBy(current)} title={madeBy(current)}>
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
              </span>
              {banner ? <span className="ed-design-family">{LAYOUT_WORDS.sizeFollows + ' ' + banner}</span> : null}
              {doc.origin?.templateOverridden ? (
                <span className="ed-design-own">{LAYOUT_WORDS.thisCreativeOnly}</span>
              ) : null}
            </div>
          ) : null}
          {current && canRevise(current) ? (
            <div className="ed-btnrow">
              <Button
                size="sm"
                variant="secondary"
                aria-label="Revise this design"
                disabled={!layouts.available.ready}
                title={layouts.available.ready ? undefined : layouts.available.reason || undefined}
                onClick={() => layouts.revise(current)}
              >
                {LAYOUT_WORDS.revise}
              </Button>
            </div>
          ) : null}
          {layouts.candidates > 0 ? (
            <button type="button" className="linkbtn ed-design-review" onClick={layouts.review}>
              {plural(layouts.candidates, 'design')} to review
            </button>
          ) : null}
          {templates.error ? <span className="hint hint-error">{errorText(templates.error)}</span> : null}
          {made.length > 0 ? <h4 className="ed-design-cap">{LAYOUT_WORDS.designs}</h4> : null}
          {made.length > 0 ? <div className="ed-layouts ed-layouts-made">{made.map(card)}</div> : null}
          {made.length > 0 && standard.length > 0 ? (
            <h4 className="ed-design-cap">{LAYOUT_WORDS.standardDesigns}</h4>
          ) : null}
          {standard.length > 0 ? <div className="ed-layouts ed-layouts-std">{standardFold.shown.map(card)}</div> : null}
          {standardFold.foldable && standardFold.canFold ? (
            <button
              type="button"
              className="linkbtn ed-design-fold"
              aria-expanded={standardFold.open}
              onClick={standardFold.toggle}
            >
              {foldWords(standard.length, standardFold.open)}
            </button>
          ) : null}
          {canReapply(doc) ? (
            <div className="ed-reapply">
              <button
                type="button"
                className="linkbtn ed-reapply-link"
                title={LAID_OUT_AGAIN.full}
                disabled={busy}
                aria-busy={busy || undefined}
                onClick={() => void readapt()}
              >
                {busy ? <Spinner size={14} label="Fitting this size to the design" /> : <Icon name="regen" size={14} />}
                {LAID_OUT_AGAIN.link}
              </button>
              <p className="ed-reapply-note">{LAID_OUT_AGAIN.explain}</p>
              {problem ? (
                <span className="hint hint-error" role="alert">
                  {problem}
                </span>
              ) : null}
            </div>
          ) : null}
        </Section>
      </div>
      <Dialog
        open={chosen !== null}
        title={chosen ? 'Use ' + chosen.name + ' here?' : ''}
        confirmLabel="Use this design"
        busy={switching}
        consequences={[
          { label: 'Kept: your words, badge lines and chosen picture' },
          { label: 'Follows the new design: positions, sizes and styling' },
          { label: 'Layers you added stay; the undo history is cleared' }
        ]}
        onConfirm={() => void switchTo()}
        onCancel={() => setChosen(null)}
      >
        {chosen ? chosen.description : ''}
        {switchProblem ? <b className="ed-dialog-problem">{switchProblem}</b> : null}
      </Dialog>
      {layouts.dialog}
    </>
  )
}
