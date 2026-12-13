import { useEffect, useMemo, useState, type ReactNode } from 'react'
import { Link } from 'react-router'
import { createFormat } from '../../api/catalogs'
import type { BrandView, DesignMode, Format, TemplateInfo } from '../../api/types'
import { errorText } from '../../shared/errors'
import {
  Button,
  ConfirmSheet,
  cx,
  Disclosure,
  Field,
  FormDialog,
  GroupedList,
  ListRow,
  TextArea,
  useToast
} from '../../ui'
import {
  bannerLine,
  designLead,
  designModeOf,
  designWords,
  shownModeOf,
  writerNote,
  writerState,
  type Writer
} from '../../design/designModel'
import { DesignLead, LayoutStep } from '../../design/LayoutStep'
import { LAYOUT_WORDS, layoutWriterName } from '../../design/layoutModel'
import { useCampaignTemplates } from '../../design/templateCatalog'
import { BASE_LANGUAGE } from '../../shared/languages'
import {
  addLanguage,
  applyProducts,
  avoidedWords,
  canSave,
  chooseMarket,
  formLocales,
  newProduct,
  partStates,
  PART_ORDER,
  removeLanguage,
  type BriefDraft,
  type PartKey,
  type ProductDraft
} from './brief'
import { FIELD_IDS, focusTarget, type FocusRequest } from './briefFocus'
import { partSummary } from './briefSummary'
import { CopyFields } from './CopyFields'
import { LanguagesField } from './LanguagesField'
import { MarketField } from './MarketField'
import { ProductCard } from './ProductCard'
import { partOfKey } from './problems'
import { SizePicker } from './TemplatePicker'
import './brief.css'

export interface BriefFormProps {
  draft: BriefDraft
  onChange: (next: BriefDraft) => void
  mode: 'new' | 'edit'
  brands: BrandView[]
  templates: TemplateInfo[]
  formats: Format[]
  /** Whether the model can be used for designs (the studio's providers, read once by the page). */
  writer: Writer
  /** A custom size was created on the server: the catalog must include it. */
  onFormatAdded: (f: Format) => void
  /** The problems in words, by field key (problemsByField). Shown beside their fields once a field was left or a reveal was asked for. */
  problems: Record<string, string[]>
  /** Show every problem now: a campaign that has creatives, or a create the person just tried. */
  reveal?: boolean
  campaignId?: string
  /** The saved campaign's revision and layout (a campaign that exists): a layout refusal that named the brief is dropped when it changes, and a layout removed from under an unsaved choice puts the choice back to the saved one. */
  campaignRevision?: number
  savedTemplateId?: string
  /** Who designs the saved campaign: a removed design that was chosen but not saved puts this back with the saved design. */
  savedDesignMode?: DesignMode
  /** Whether a template has been chosen on purpose (a new brief starts with the first one picked but not "done"). */
  templateChosen: boolean
  onTemplateChosen: () => void
  /** What removing a saved product takes with it; undefined while that is not known. */
  impactOf?: (productId: string) => { creatives: number; approvals: number } | undefined
  /** A ?focus request from the address; the form acts on it and then calls onFocusDone. */
  focus?: FocusRequest
  onFocusDone?: () => void
}

const TITLES: Record<PartKey, string> = {
  campaign: 'Campaign',
  brand: 'Brand kit',
  products: 'Products',
  copy: 'Copy',
  template: 'Design and sizes'
}

interface PartRowProps {
  part: PartKey
  summary: { text: string; empty: boolean }
  problem: boolean
  /** Advice rather than a problem: an amber dot (a red one for a problem wins). */
  warn?: boolean
  open: boolean
  onOpenChange: (open: boolean) => void
  children: ReactNode
}

/** One part of the brief: a row that opens. Its title, a one-line summary, a chevron, a red dot when it holds a problem and an amber one for advice. */
function PartRow({ part, summary, problem, warn, open, onOpenChange, children }: PartRowProps) {
  return (
    <Disclosure
      className={cx('bf-part', 'bf-part-' + part)}
      title={
        <span className="bf-ttl">
          {problem ? (
            <span className="bf-dot" role="img" aria-label="Needs attention" />
          ) : warn ? (
            <span className="bf-dot bf-dot-warn" role="img" aria-label="Words to avoid" />
          ) : null}
          {TITLES[part]}
        </span>
      }
      trailing={
        <span className="lrow-value" title={summary.text}>
          {summary.text}
        </span>
      }
      open={open}
      onOpenChange={onOpenChange}
    >
      <div className="bf-body">{children}</div>
    </Disclosure>
  )
}

function Swatches({ brand }: { brand: BrandView }) {
  return (
    <span className="bf-sw" aria-hidden="true">
      {[brand.tokens.surface, brand.tokens.primary, brand.tokens.accent].filter(Boolean).map((c, i) => (
        <i key={i} style={{ background: c }} />
      ))}
    </span>
  )
}

/** The guided creative brief: five parts, each a row that opens, with the problems beside their fields. */
export function BriefForm({
  draft,
  onChange,
  mode,
  brands,
  templates: catalogTemplates,
  formats,
  writer,
  onFormatAdded,
  problems,
  reveal = false,
  campaignId,
  campaignRevision,
  savedTemplateId,
  savedDesignMode,
  templateChosen,
  onTemplateChosen,
  impactOf,
  focus,
  onFocusDone
}: BriefFormProps) {
  const toast = useToast()
  const brand = brands.find((b) => b.id === draft.brandId)
  // The layouts of a campaign that exists are asked for with the campaign: its brand's accepted made layouts are among them, so the list is
  // that answer and nothing else (nothing is drawn in its place while it loads, and a failed read says so). The page of a new campaign
  // has no campaign to ask with: the standard designs that come with the studio.
  const scoped = useCampaignTemplates(campaignId)
  const templates = campaignId === undefined ? catalogTemplates : (scoped.data ?? [])
  // Who designs: the mode the draft holds (a new brief holds none until the person chooses: the model while it can be used), as the screen shows it.
  const writerNow = writerState(writer)
  const designMode = shownModeOf(
    designModeOf(draft, writer),
    writerNow,
    templates.find((t) => t.id === draft.templateId)
  )
  const [showStandard, setShowStandard] = useState(false)
  const parts = useMemo(
    () => partStates(draft, templateChosen || mode === 'edit' || designMode === 'ai' || templates.length === 0),
    [draft, templateChosen, mode, designMode, templates.length]
  )
  const isNew = mode === 'new'
  const [asked, setAsked] = useState(false)
  const [touched, setTouched] = useState<ReadonlySet<string>>(new Set())
  const showAll = reveal || asked
  const shown = useMemo(
    () => Object.fromEntries(Object.entries(problems).filter(([key]) => showAll || touched.has(key))),
    [problems, showAll, touched]
  )
  const touch = (key: string) => setTouched((s) => (s.has(key) ? s : new Set(s).add(key)))
  const shownKeys = Object.keys(shown).join('|')
  const partsWithProblems = useMemo(() => new Set(Object.keys(shown).map(partOfKey)), [shown])

  const [open, setOpen] = useState<Set<PartKey>>(
    () =>
      new Set<PartKey>(
        isNew ? ['campaign'] : ['copy', ...[...new Set(Object.keys(reveal ? problems : {}).map(partOfKey))]]
      )
  )
  const setPart = (k: PartKey, on: boolean) =>
    setOpen((s) => {
      const n = new Set(s)
      if (on) n.add(k)
      else n.delete(k)
      return n
    })
  // A part that holds a problem to show opens by itself, so the message is never hidden.
  useEffect(() => {
    const need = [...partsWithProblems]
    if (need.length) setOpen((s) => (need.every((p) => s.has(p)) ? s : new Set([...s, ...need])))
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [shownKeys])

  const [lang, setLang] = useState(BASE_LANGUAGE)
  // A new brief opens filled in, with the name selected: typing replaces it.
  useEffect(() => {
    if (isNew) (document.getElementById(FIELD_IDS.name) as HTMLInputElement | null)?.select()
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [])
  const [sizing, setSizing] = useState(false)
  const [size, setSize] = useState({ name: '', width: '1080', height: '1080' })
  const [sizeError, setSizeError] = useState<string>()
  const [busy, setBusy] = useState(false)
  const [removing, setRemoving] = useState<ProductDraft>()
  const [added, setAdded] = useState<string>()
  const [landing, setLanding] = useState<string>()

  // ?focus=: open the part, choose the language, then put the focus in the field once it is on the screen.
  const productKeys = draft.products.map((p) => p.key)
  const locales = formLocales(draft)
  useEffect(() => {
    if (!focus) return
    const target = focusTarget(focus, { locales, productKeys, problemKeys: Object.keys(problems) })
    if (focus.key === 'problem') setAsked(true)
    if (focus.key === 'design') setShowStandard(true)
    if (target) {
      setPart(target.part, true)
      if (target.locale) setLang(target.locale)
      setLanding(target.elementId)
    }
    onFocusDone?.()
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [focus?.key, focus?.lang])
  useEffect(() => {
    if (!landing) return
    const el = document.getElementById(landing)
    // The designs of a campaign that exists are still being read: the Design part has nothing to stop on yet. Look again when they arrive.
    if (!el && campaignId !== undefined && scoped.data === undefined && !scoped.error) return
    setLanding(undefined)
    if (!el) return
    el.focus({ preventScroll: true })
    el.scrollIntoView({ block: 'center' })
    // The part may still be opening: look again once it has finished. This must outlive the effect: clearing `landing` above runs its cleanup at once.
    window.setTimeout(() => {
      if (el.isConnected && document.activeElement === el) el.scrollIntoView({ block: 'center' }) // not if the person has moved on
    }, 280)
  }, [landing, scoped.data, scoped.error])

  const set = (p: Partial<BriefDraft>) => onChange({ ...draft, ...p })
  const template = templates.find((t) => t.id === draft.templateId)
  // The copy uses words the brand kit prohibits: advice, so the part is marked and its line says so, and nothing is blocked.
  const avoided = useMemo(() => avoidedWords(draft, brand?.brand), [draft, brand])
  const summaryOf = (part: PartKey) =>
    part === 'copy' && avoided.length > 0
      ? { text: 'Words to avoid', empty: false }
      : partSummary(part, draft, {
          brandName: brand?.brand.name,
          templateName: designWords(designMode, template, layoutWriterName(writer.providers))
        })

  const addSize = async () => {
    const width = Number(size.width)
    const height = Number(size.height)
    if (!size.name.trim()) return setSizeError('Give the size a name.')
    if (
      !Number.isInteger(width) ||
      !Number.isInteger(height) ||
      width < 16 ||
      height < 16 ||
      width > 8192 ||
      height > 8192
    )
      return setSizeError('Width and height must be whole pixels between 16 and 8192.')
    setBusy(true)
    setSizeError(undefined)
    try {
      const f = await createFormat({ name: size.name.trim(), width, height })
      onFormatAdded(f)
      set({ formatIds: [...draft.formatIds, f.id] })
      setSizing(false)
      setSize({ name: '', width: '1080', height: '1080' })
      toast.show({ tone: 'success', message: f.name + ' added to the sizes.' })
    } catch (e) {
      setSizeError(errorText(e))
    } finally {
      setBusy(false)
    }
  }

  const removeNow = (p: ProductDraft) => {
    onChange(
      applyProducts(
        draft,
        draft.products.filter((x) => x.key !== p.key)
      )
    )
    touch('products')
  }
  // A product the server holds goes through a sheet that says what goes with it; one it never saw just goes.
  const askRemove = (p: ProductDraft) => (isNew || !p.idLocked ? removeNow(p) : setRemoving(p))
  const impact = removing ? impactOf?.(removing.id) : undefined

  const productsNote = shown.products?.[0]

  return (
    <>
      <div className="bf">
        {isNew ? (
          <div className="bf-meter" role="img" aria-label={parts.filter((p) => p.done).length + ' of 5 parts done'}>
            {PART_ORDER.map((k, i) => (
              <span key={k} className={cx(parts[i]?.done && 'on')} title={TITLES[k]} />
            ))}
            <small>{parts.filter((p) => p.done).length} of 5 parts done</small>
          </div>
        ) : null}
        <GroupedList label="Creative brief" className="bf-list">
          <PartRow
            part="campaign"
            summary={summaryOf('campaign')}
            problem={partsWithProblems.has('campaign')}
            open={open.has('campaign')}
            onOpenChange={(on) => setPart('campaign', on)}
          >
            {shown.general?.map((p) => (
              <p key={p} className="hint hint-error" role="alert">
                {p}
              </p>
            ))}
            <Field
              id={FIELD_IDS.name}
              label="Campaign name"
              value={draft.name}
              onChange={(e) => set({ name: e.target.value })}
              onBlur={() => touch('name')}
              error={shown.name?.[0] ?? shown.campaignId?.[0]}
              placeholder="Spring launch"
              autoFocus={isNew}
            />
            <TextArea
              id="bf-objective"
              label="Objective"
              optional
              rows={2}
              value={draft.objective}
              onChange={(e) => set({ objective: e.target.value })}
              placeholder="Make our new range the first one people reach for"
            />
            <MarketField
              id={FIELD_IDS.market}
              value={draft.region}
              error={shown.region?.[0] ?? shown.locale?.[0]}
              onType={(text) => set({ region: text })}
              onChoose={(text, from) => onChange(chooseMarket(draft, text, from))}
            />
            <LanguagesField
              draft={draft}
              onAdd={(tag) => onChange(addLanguage(draft, tag))}
              onRemove={(tag) => onChange(removeLanguage(draft, tag))}
            />
            <TextArea
              id={FIELD_IDS.audience}
              label="Audience"
              rows={2}
              value={draft.audience}
              onChange={(e) => set({ audience: e.target.value })}
              onBlur={() => touch('audience')}
              error={shown.audience?.[0]}
              placeholder="Adults 25 to 45 who like a quick, good breakfast"
            />
          </PartRow>

          {isNew ? (
            <PartRow
              part="brand"
              summary={summaryOf('brand')}
              problem={partsWithProblems.has('brand')}
              open={open.has('brand')}
              onOpenChange={(on) => setPart('brand', on)}
            >
              {brands.length === 0 ? (
                <p className="hint">
                  No brand kit exists yet. <Link to="/brands">Open brand kits</Link>
                </p>
              ) : (
                <div className={cx('field', shown.brandId && 'field-error')}>
                  <label className="lbl" htmlFor={FIELD_IDS.brand}>
                    <span>Brand kit</span>
                  </label>
                  <select
                    id={FIELD_IDS.brand}
                    className="in"
                    value={draft.brandId}
                    onChange={(e) => set({ brandId: e.target.value })}
                    onBlur={() => touch('brandId')}
                  >
                    <option value="" disabled>
                      Choose a brand kit
                    </option>
                    {brands.map((b) => (
                      <option key={b.id} value={b.id}>
                        {b.brand.name}
                      </option>
                    ))}
                  </select>
                  {shown.brandId ? <p className="hint hint-error">{shown.brandId[0]}</p> : null}
                </div>
              )}
              {brand ? (
                <p className="bf-kit">
                  <Swatches brand={brand} />
                  <span>{brand.brand.name}</span>
                </p>
              ) : null}
            </PartRow>
          ) : (
            <ListRow
              className="bf-brandrow"
              leading={brand ? <Swatches brand={brand} /> : undefined}
              title={brand?.brand.name ?? 'Brand kit'}
              secondary={brand ? 'Brand kit' : 'This brand kit no longer exists.'}
              trailing={brand ? 'Open' : undefined}
              href={brand ? '/brands/' + encodeURIComponent(brand.id) : undefined}
            />
          )}

          <PartRow
            part="products"
            summary={summaryOf('products')}
            problem={partsWithProblems.has('products')}
            open={open.has('products')}
            onOpenChange={(on) => setPart('products', on)}
          >
            {productsNote ? (
              <p className="hint hint-error" role="alert">
                {productsNote}
              </p>
            ) : (
              <p className="hint">At least two products</p>
            )}
            <div className="bf-products">
              {draft.products.map((p, i) => (
                <ProductCard
                  key={p.key}
                  product={p}
                  index={i}
                  media={draft.media[p.id]}
                  brandId={draft.brandId}
                  campaignId={campaignId}
                  needsName={!isNew && !canSave(p)}
                  saved={!isNew && p.idLocked}
                  autoFocus={p.key === added}
                  problems={shown}
                  onChange={(next) =>
                    onChange(
                      applyProducts(
                        draft,
                        draft.products.map((x) => (x.key === p.key ? next : x))
                      )
                    )
                  }
                  onMedia={(m) => set({ media: { ...draft.media, [p.id]: m } })}
                  onRemove={() => askRemove(p)}
                  onTouch={touch}
                />
              ))}
            </div>
            <div>
              <Button
                id={FIELD_IDS.addProduct}
                icon="plus"
                onClick={() => {
                  const fresh = newProduct(draft.products, brand?.brand.name)
                  setAdded(fresh.key)
                  touch('products')
                  onChange(applyProducts(draft, [...draft.products, fresh]))
                }}
              >
                Add a product
              </Button>
            </div>
          </PartRow>

          <PartRow
            part="copy"
            summary={summaryOf('copy')}
            problem={partsWithProblems.has('copy')}
            warn={avoided.length > 0}
            open={open.has('copy')}
            onOpenChange={(on) => setPart('copy', on)}
          >
            <CopyFields
              draft={draft}
              brand={brand}
              problems={shown}
              onChange={onChange}
              locale={lang}
              onLocale={setLang}
              onTouch={touch}
              writer={writer}
            />
          </PartRow>

          <PartRow
            part="template"
            summary={summaryOf('template')}
            problem={partsWithProblems.has('template')}
            open={open.has('template')}
            onOpenChange={(on) => setPart('template', on)}
          >
            {campaignId !== undefined && scoped.data === undefined ? (
              scoped.error ? (
                <div className="bf-tpl-failed">
                  <p className="hint hint-error" role="alert">
                    {errorText(scoped.error)}
                  </p>
                  <Button variant="secondary" size="sm" onClick={() => scoped.reload()}>
                    Try again
                  </Button>
                </div>
              ) : null
            ) : templates.length > 0 ? (
              <>
                <DesignLead
                  mode={designMode}
                  lead={designLead(
                    designMode,
                    template,
                    writerNow,
                    writerNote(writer),
                    layoutWriterName(writer.providers)
                  )}
                  banner={
                    designMode === 'ai'
                      ? bannerLine(
                          draft.formatIds
                            .map((id) => formats.find((f) => f.id === id))
                            .filter((f): f is Format => f !== undefined),
                          template,
                          templates
                        )
                      : undefined
                  }
                />
                {designMode === 'ai' && writerNow !== 'loading' && writerNow !== 'none' ? (
                  <Field
                    id={FIELD_IDS.designDirection}
                    label={LAYOUT_WORDS.direction}
                    optional
                    value={draft.designDirection}
                    onChange={(e) => set({ designDirection: e.target.value })}
                    onBlur={() => touch('designDirection')}
                    error={shown.designDirection?.[0]}
                    placeholder={LAYOUT_WORDS.directionHint}
                  />
                ) : null}
                <LayoutStep
                  templates={templates}
                  value={draft.templateId}
                  mode={designMode}
                  writer={writer}
                  showStandard={showStandard}
                  onShowStandard={setShowStandard}
                  onLetModel={() => {
                    set({ designMode: 'ai' })
                    setShowStandard(false)
                  }}
                  saved={templates.find((t) => t.id === savedTemplateId)}
                  brand={brand}
                  onChoose={(id, source) => {
                    // The mode follows the design that is chosen: a made design is the model's, a standard one is a standard design.
                    set({ templateId: id, designMode: source === 'made' ? 'ai' : 'standard' })
                    onTemplateChosen()
                  }}
                  campaign={
                    campaignId
                      ? {
                          id: campaignId,
                          formats: draft.formatIds
                            .map((id) => formats.find((f) => f.id === id))
                            .filter((f): f is Format => f !== undefined),
                          productId: draft.products.find((p) => p.idLocked && p.id)?.id,
                          locale: locales[0] ?? BASE_LANGUAGE,
                          briefOpen: Object.keys(problems).length > 0,
                          revision: campaignRevision
                        }
                      : undefined
                  }
                  onAccepted={(t) => {
                    scoped.set([...templates.filter((x) => x.id !== t.id), t])
                    scoped.reload()
                  }}
                  onRemoved={(t) => {
                    const rest = templates.filter((x) => x.id !== t.id)
                    scoped.set(rest)
                    scoped.reload()
                    // A choice that was not saved yet cannot name a design that is gone: it goes back to the design the campaign has saved, never to another card.
                    if (draft.templateId === t.id && savedTemplateId && savedTemplateId !== t.id)
                      set({ templateId: savedTemplateId, ...(savedDesignMode ? { designMode: savedDesignMode } : {}) })
                  }}
                />
              </>
            ) : null}
            {shown.templateId ? (
              <p className="hint hint-error" role="alert">
                {shown.templateId[0]}
              </p>
            ) : null}
            <h3 className="bf-sub">Sizes to make</h3>
            <SizePicker formats={formats} value={draft.formatIds} onChange={(ids) => set({ formatIds: ids })} />
            {shown.formatIds ? (
              <p className="hint hint-error" role="alert">
                {shown.formatIds[0]}
              </p>
            ) : null}
            <div className="bf-sizes-foot">
              <Button icon="plus" variant="quiet" onClick={() => setSizing(true)}>
                Add a custom size
              </Button>
              <span className="hint">
                {draft.formatIds.length} {draft.formatIds.length === 1 ? 'size' : 'sizes'} selected
              </span>
            </div>
          </PartRow>
        </GroupedList>
      </div>

      {/* The dialogs sit outside the brief's own markup: a dialog's form inside another form would submit the page. */}
      <FormDialog
        open={sizing}
        title="Add a custom size"
        confirmLabel="Add size"
        busy={busy}
        onConfirm={() => void addSize()}
        onCancel={() => setSizing(false)}
      >
        <Field
          label="Name"
          value={size.name}
          onChange={(e) => setSize({ ...size, name: e.target.value })}
          placeholder="Store window"
          autoFocus
        />
        <div className="bf-two">
          <Field
            label="Width (px)"
            mono
            inputMode="numeric"
            value={size.width}
            onChange={(e) => setSize({ ...size, width: e.target.value })}
          />
          <Field
            label="Height (px)"
            mono
            inputMode="numeric"
            value={size.height}
            onChange={(e) => setSize({ ...size, height: e.target.value })}
            error={sizeError}
          />
        </div>
      </FormDialog>

      <ConfirmSheet
        open={removing !== undefined}
        title={'Remove "' + (removing?.name.trim() || 'this product') + '"?'}
        consequences={
          impact && impact.creatives > 0
            ? [
                { label: 'Creatives', detail: String(impact.creatives) },
                { label: 'Approvals', detail: String(impact.approvals) }
              ]
            : undefined
        }
        safe={{ label: 'Keep it', onClick: () => setRemoving(undefined) }}
        danger={{
          label: 'Remove product',
          disabled: impact === undefined,
          onClick: () => {
            if (removing) removeNow(removing)
            setRemoving(undefined)
          }
        }}
      >
        {impact === undefined
          ? 'Counting what was made for it.'
          : impact.creatives === 0
            ? 'Nothing has been made for it yet.'
            : 'Its creatives and approvals leave the campaign.'}
      </ConfirmSheet>
    </>
  )
}
