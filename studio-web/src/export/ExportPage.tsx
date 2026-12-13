import { useEffect, useMemo, useRef, useState } from 'react'
import { Link, useParams } from 'react-router'
import { createExport, getExport, listExports } from '../api/exports'
import { getDeliverySettings } from '../api/delivery'
import { urls } from '../api/http'
import type { ExportFormat, ExportRecord, Format, Job, Product } from '../api/types'
import { CampaignFrame, stepPath, useCampaignFrame } from '../app/CampaignFrame'
import { useKeysVersion } from '../shared/keysVersion'
import { whenMissing } from '../shared/whenMissing'
import { errorText } from '../shared/errors'
import { dayAndTime, formatBytes, plural } from '../shared/text'
import { languageName } from '../shared/languages'
import {
  Button,
  buttonClass,
  cx,
  EmptyState,
  Icon,
  Notice,
  PageHeader,
  Panel,
  SegmentedControl,
  Spinner,
  useToast
} from '../ui'
import { useLoad } from '../shared/useLoad'
import { JobProgress } from '../jobs/JobProgress'
import {
  choices,
  creativeName,
  creativeParts,
  defaultSelection,
  earlierExports,
  exportActionTitle,
  exportIdOf,
  exportRequest,
  exportTitle,
  finishedExportTitle,
  formatName,
  requestTitle,
  totalBytes,
  type Choice,
  type ExportChoice
} from './exportModel'
import { DeliveryLine } from './DeliveryLine'
import { deliveryNote } from './deliveryModel'
import { FileList, Result, type Namer } from './ExportResult'
import { ProductionNote } from './ProductionNote'
import { useAttachedExport } from './useAttachedExport'
import './export.css'

/** The choices in the words of the review: Approved is the state, All and Selected say how many. */
const TITLES: Record<ExportChoice, { title: string; detail: string }> = {
  approved: { title: 'Approved', detail: 'Creatives you have approved' },
  all: { title: 'All', detail: 'Approved or not' }
}

const FILE_TYPES: Record<ExportFormat, string> = {
  png: 'Keeps transparency',
  jpeg: 'Smaller files, flattened on white'
}

/** The name of a creative from the campaign's products and formats; an id the campaign does not know is shown as it is. */
function useNamer(products: readonly Product[] | undefined, formats: readonly Format[] | undefined): Namer {
  return useMemo(() => {
    const p = new Map((products ?? []).map((x) => [x.id, x.name]))
    const f = new Map((formats ?? []).map((x) => [x.id, x.name]))
    const name = (key: string) => creativeName(key, p, f, languageName)
    name.parts = (key: string) => creativeParts(key, p, f, languageName)
    name.product = (productId: string) => p.get(productId) ?? productId
    return name
  }, [products, formats])
}

function ChoiceRow({ choice, checked, onChoose }: { choice: Choice; checked: boolean; onChoose: () => void }) {
  const text = TITLES[choice.selection]
  return (
    <label className={cx('ex-choice', checked && 'on')}>
      <input type="radio" name="selection" value={choice.selection} checked={checked} onChange={onChoose} />
      <span className="ex-choice-text">
        <b>{text.title}</b>
        <small>{text.detail}</small>
      </span>
      <span className="mono ex-choice-count">{choice.count}</span>
    </label>
  )
}

function HistoryRow({
  record,
  campaignId,
  latest,
  name,
  revealed
}: {
  record: ExportRecord
  campaignId: string
  latest: boolean
  name: Namer
  /** A notice about this export's delivery took the person here: the row opens and takes the focus. */
  revealed: boolean
}) {
  const [open, setOpen] = useState(false)
  const row = useRef<HTMLDivElement>(null)
  useEffect(() => {
    if (!revealed) return
    setOpen(true)
    row.current?.querySelector<HTMLElement>('button')?.focus()
  }, [revealed])
  return (
    <div className="ex-hrow" ref={row}>
      <div className="ex-hmain">
        <div className="ex-htext">
          <b>
            {dayAndTime(record.createdAt)} {latest ? <span className="ex-latest">Latest</span> : null}
          </b>
          <small>
            {plural(record.items.length, 'creative')} &middot; {formatName(record.format)} &middot;{' '}
            <span className="mono">{formatBytes(totalBytes(record.items))}</span>
            {record.skipped.length > 0 ? ' · ' + record.skipped.length + ' left out' : ''}
          </small>
        </div>
        <Button size="sm" variant="quiet" aria-expanded={open} onClick={() => setOpen(!open)}>
          {open ? 'Hide files' : 'Files'}
        </Button>
        <a
          className={buttonClass({ variant: 'secondary', size: 'sm' })}
          href={urls.exportZip(campaignId, record.id)}
          download
        >
          <Icon name="down" />
          Download ZIP
        </a>
      </div>
      {open ? (
        <>
          <FileList record={record} name={name} />
          <DeliveryLine campaignId={campaignId} exportId={record.id} name={name} />
        </>
      ) : null}
    </div>
  )
}

function ExportScreen() {
  const { view, matrix, reload } = useCampaignFrame()
  const name = useNamer(matrix?.products, matrix?.formats)
  const toast = useToast()
  const campaignId = view.campaign.id
  const counts = view.counts
  const [selection, setSelection] = useState<ExportChoice>(() => defaultSelection(counts))
  const [format, setFormat] = useState<ExportFormat>('png')
  const [refusal, setRefusal] = useState<string>()
  const [starting, setStarting] = useState(false)
  const [jobId, setJobId] = useState<string>()
  const [title, setTitle] = useState('')
  const [finished, setFinished] = useState<Job>()
  const [record, setRecord] = useState<ExportRecord>()
  const [recordError, setRecordError] = useState<string>()

  const history = useLoad((signal) => whenMissing(listExports(campaignId, { signal }), []), [campaignId])
  // Where exports are delivered, read again when the webhook is saved or removed in Settings; a studio that does not say shows no line.
  const keysVersion = useKeysVersion()
  const delivery = useLoad((signal) => getDeliverySettings({ signal }), [keysVersion])
  const deliveryLine = deliveryNote(delivery.data, counts.approved)

  // An export that is running when the screen opens, or one a notice took the person back to (running or ended), is followed here.
  const { resumedJobId, revealedExportId, started } = useAttachedExport(campaignId, jobId, (id, header) => {
    setFinished(undefined)
    setRecord(undefined)
    setRecordError(undefined)
    setJobId(id)
    setTitle(header)
  })

  const options = useMemo(() => choices(counts), [counts])
  const chosen = options.find((o) => o.selection === selection) ?? options[options.length - 1]
  const running = jobId !== undefined && finished === undefined
  const count = chosen?.count ?? 0

  const start = async () => {
    if (!chosen) return
    setStarting(true)
    setRefusal(undefined)
    setFinished(undefined)
    setRecord(undefined)
    setRecordError(undefined)
    try {
      const out = await createExport(campaignId, exportRequest(chosen.selection, format))
      setTitle(
        chosen.selection === 'approved' && count === 0
          ? requestTitle({ selection: 'approved', format })
          : exportTitle(count, format)
      )
      started(out.jobId)
      setJobId(out.jobId)
    } catch (e) {
      setJobId(undefined)
      setRefusal(errorText(e))
    } finally {
      setStarting(false)
    }
  }

  const onFinished = (job: Job) => {
    setFinished(job)
    history.reload()
    reload()
    const exportId = exportIdOf(job.result)
    if (job.status !== 'succeeded' || !exportId) return
    getExport(campaignId, exportId).then(
      (r) => setRecord(r),
      (e: unknown) => {
        setRecordError(errorText(e))
        toast.show({ tone: 'error', message: errorText(e) })
      }
    )
  }

  if (counts.documents === 0 && !jobId) {
    return (
      <div className="ex">
        <PageHeader title="Export" />
        <EmptyState
          title="Nothing to export yet"
          action={
            <Link className={buttonClass({ variant: 'primary' })} to={stepPath(campaignId, 'design')}>
              Go to the creatives
            </Link>
          }
        >
          Create the creatives first.
        </EmptyState>
        {(history.data ?? []).length > 0 ? (
          <History records={history.data ?? []} campaignId={campaignId} name={name} revealedId={revealedExportId} />
        ) : null}
      </div>
    )
  }

  return (
    <div className="ex">
      <PageHeader title="Export" />
      <div className="ex-cols">
        <div className="ex-main">
          <Panel title="What to export" padding="none">
            <div className="ex-choices" role="radiogroup" aria-label="What to export">
              {options.map((o) => (
                <ChoiceRow
                  key={o.selection}
                  choice={o}
                  checked={chosen?.selection === o.selection}
                  onChoose={() => setSelection(o.selection)}
                />
              ))}
            </div>
          </Panel>

          <Panel title="File type">
            <SegmentedControl
              label="File type"
              value={format}
              options={[
                { value: 'png', label: 'PNG' },
                { value: 'jpeg', label: 'JPEG' }
              ]}
              onChange={setFormat}
            />
            <p className="ex-help">{FILE_TYPES[format]}</p>
          </Panel>

          <div className="ex-start">
            {deliveryLine ? <p className="ex-start-note">{deliveryLine}</p> : null}
            <Button
              variant="primary"
              size="lg"
              loading={starting}
              disabled={running || !chosen}
              onClick={() => void start()}
            >
              {count > 0 ? 'Export ' + plural(count, 'creative') : 'Export approved creatives'}
            </Button>
            {running ? <span className="ex-start-note">An export is running. Start another when it ends.</span> : null}
          </div>
          <ProductionNote campaignId={campaignId} />
          {refusal ? (
            <Notice tone="hold" title="The export did not start">
              {refusal}
            </Notice>
          ) : null}
        </div>

        <div className="ex-side">
          {jobId ? (
            <JobProgress
              key={jobId}
              jobId={jobId}
              title={title || 'Exporting'}
              endedTitle={(job) =>
                job.status === 'succeeded'
                  ? finishedExportTitle(title || 'Exporting', record)
                  : exportActionTitle(title || 'Exporting')
              }
              onFinished={onFinished}
              focusOnStart={resumedJobId === jobId}
            />
          ) : null}
          {record ? (
            <Result record={record} campaignId={campaignId} name={name} focusDownload={resumedJobId !== jobId} />
          ) : null}
          {record ? <DeliveryLine key={record.id} campaignId={campaignId} exportId={record.id} name={name} /> : null}
          {recordError ? (
            <Notice tone="hold" title="The export finished, but its files could not be listed">
              {recordError}
            </Notice>
          ) : null}
          {history.loading && !history.data ? (
            <div className="frame-wait">
              <Spinner size={20} label="Loading earlier exports" />
            </div>
          ) : (history.data ?? []).length > 0 ? (
            <History
              records={history.data ?? []}
              shownId={record?.id}
              campaignId={campaignId}
              name={name}
              revealedId={revealedExportId}
            />
          ) : !jobId ? (
            <EmptyState frame="plain" title="No exports yet">
              Exports are listed here.
            </EmptyState>
          ) : null}
        </div>
      </div>
    </div>
  )
}

/** Every export but the one "Your export" shows above: one export is listed once. */
function History({
  records,
  shownId,
  campaignId,
  name,
  revealedId
}: {
  records: ExportRecord[]
  shownId?: string
  campaignId: string
  name: Namer
  revealedId?: string
}) {
  const { list, latestId } = earlierExports(records, shownId)
  if (list.length === 0) return null
  return (
    <Panel title="Earlier exports" padding="none" className="ex-history">
      {list.map((r) => (
        <HistoryRow
          key={r.id}
          record={r}
          campaignId={campaignId}
          latest={r.id === latestId}
          name={name}
          revealed={r.id === revealedId}
        />
      ))}
    </Panel>
  )
}

/** The export screen of one campaign: choose what and which file type, follow the job, download the ZIP, read the history. */
export function ExportRoute() {
  const { campaignId = '' } = useParams()
  return (
    <CampaignFrame campaignId={campaignId} active="export">
      <ExportScreen />
    </CampaignFrame>
  )
}
