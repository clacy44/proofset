import { useEffect, useMemo, useRef, useState } from 'react'
import { Link, useParams } from 'react-router'
import { createExport, getExport, listExports } from '../api/exports'
import { listJobs } from '../api/jobs'
import { urls } from '../api/http'
import type { ExportFormat, ExportItem, ExportRecord, Format, Job, Product } from '../api/types'
import { CampaignFrame, stepPath, useCampaignFrame } from '../app/CampaignFrame'
import { whenMissing } from '../shared/whenMissing'
import { errorText } from '../shared/errors'
import { dayAndTime, formatBytes, plural } from '../shared/text'
import { languageName } from '../shared/languages'
import { StateBadge } from '../shared/StateBadge'
import { exportBucketPlace } from '../shared/storage'
import { useStorage } from '../shared/useStorage'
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
import { findActiveJob } from '../jobs/jobView'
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
  exportTree,
  finishedExportTitle,
  formatName,
  itemState,
  requestTitle,
  totalBytes,
  unreviewedCount,
  type Choice,
  type ExportChoice
} from './exportModel'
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

/** What a creative is called on this screen: the product, the format and the language by name, never the key. */
type Namer = ((key: string) => string) & {
  parts: (key: string) => { product: string; detail: string }
  product: (productId: string) => string
}

/** The files of an export as the folders they sit in: the product, under it each aspect ratio with its count (what the ZIP holds, said without opening it). */
function ExportTree({ record, name }: { record: ExportRecord; name: Namer }) {
  const { products } = exportTree(record.items)
  if (products.length === 0) return null
  return (
    <ul className="ex-tree" aria-label="Folders in the ZIP">
      {products.map((p) => (
        <li key={p.product}>
          <span className="ex-tree-product" title={p.product + '/'}>
            {name.product(p.product)}
          </span>
          <ul>
            {p.ratios.map((r) => (
              <li key={r.ratio}>
                <span className="mono ex-tree-ratio">{r.ratio}/</span>
                <span className="mono ex-tree-count">{plural(r.items.length, 'file')}</span>
              </li>
            ))}
          </ul>
        </li>
      ))}
    </ul>
  )
}

function FileRow({ item, name }: { item: ExportItem; name: Namer }) {
  return (
    <li>
      <span className="ex-file" title={item.file}>
        <span className="ex-file-name">{name.parts(item.key).product}</span>
        <span className="ex-file-detail">{name.parts(item.key).detail}</span>
      </span>
      <StateBadge state={itemState(item)} />
      <span className="mono ex-file-size">{formatBytes(item.bytes)}</span>
    </li>
  )
}

function FileList({ record, name }: { record: ExportRecord; name: Namer }) {
  const { products, loose } = exportTree(record.items)
  return (
    <>
      {products.map((p) =>
        p.ratios.map((r) => (
          <section key={p.product + '/' + r.ratio} className="ex-group">
            <h4>
              {name.product(p.product)}{' '}
              <span className="mono">
                {p.product}/{r.ratio}/
              </span>
            </h4>
            <ul className="ex-files">
              {r.items.map((i) => (
                <FileRow key={i.key} item={i} name={name} />
              ))}
            </ul>
          </section>
        ))
      )}
      {loose.length > 0 ? (
        <ul className="ex-files">
          {loose.map((i) => (
            <FileRow key={i.key} item={i} name={name} />
          ))}
        </ul>
      ) : null}
      {record.skipped.length > 0 ? (
        <div className="ex-skipped">
          <h4>{plural(record.skipped.length, 'creative')} left out</h4>
          <ul>
            {record.skipped.map((s) => (
              <li key={s.key}>
                <b>{name(s.key)}</b>
                {s.reason}
              </li>
            ))}
          </ul>
        </div>
      ) : null}
    </>
  )
}

function Result({ record, campaignId, name }: { record: ExportRecord; campaignId: string; name: Namer }) {
  const notApproved = unreviewedCount(record)
  // The export has just finished: the keyboard focus goes to the one thing to do next, so a person who started it by keyboard can download it by keyboard.
  const download = useRef<HTMLAnchorElement>(null)
  const inBucket = exportBucketPlace(useStorage(), campaignId, record.id)
  useEffect(() => {
    download.current?.focus()
  }, [record.id])
  return (
    <Panel title="Your export" className="ex-result">
      <div className="ex-result-head">
        <div>
          <p className="ex-result-line">
            <b>{plural(record.items.length, 'creative')}</b> as {formatName(record.format)}
          </p>
          <p className="ex-result-sub mono">{formatBytes(totalBytes(record.items))} of files, packed in one ZIP</p>
          {inBucket ? <p className="ex-result-sub mono ex-where">In Amazon S3: {inBucket}</p> : null}
        </div>
        <a
          ref={download}
          className={buttonClass({ variant: 'primary' })}
          href={urls.exportZip(campaignId, record.id)}
          download
        >
          <Icon name="down" />
          Download ZIP
        </a>
      </div>
      {notApproved > 0 ? (
        <Notice tone="note" icon="warn">
          {notApproved === record.items.length
            ? 'None of these creatives is approved.'
            : plural(notApproved, 'creative') + (notApproved === 1 ? ' is' : ' are') + ' not approved.'}{' '}
          Each file below says where it stands.
        </Notice>
      ) : null}
      <ExportTree record={record} name={name} />
      <details className="ex-details" open={record.skipped.length > 0 || record.items.length <= 8}>
        <summary>Files in the ZIP</summary>
        <FileList record={record} name={name} />
      </details>
    </Panel>
  )
}

function HistoryRow({
  record,
  campaignId,
  latest,
  name
}: {
  record: ExportRecord
  campaignId: string
  latest: boolean
  name: Namer
}) {
  const [open, setOpen] = useState(false)
  return (
    <div className="ex-hrow">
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
      {open ? <FileList record={record} name={name} /> : null}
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
  const attached = useRef(false)

  const history = useLoad((signal) => whenMissing(listExports(campaignId, { signal }), []), [campaignId])
  const jobs = useLoad((signal) => whenMissing(listJobs(campaignId, { signal }), []), [campaignId])

  // A reload while an export runs: the jobs list still holds it, so follow it again.
  useEffect(() => {
    if (attached.current || !jobs.data) return
    attached.current = true
    const active = findActiveJob(jobs.data, 'export')
    if (active) {
      setJobId(active.id)
      setTitle(requestTitle(active.request))
    }
  }, [jobs.data])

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
          <History records={history.data ?? []} campaignId={campaignId} name={name} />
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
            />
          ) : null}
          {record ? <Result record={record} campaignId={campaignId} name={name} /> : null}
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
            <History records={history.data ?? []} shownId={record?.id} campaignId={campaignId} name={name} />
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
  name
}: {
  records: ExportRecord[]
  shownId?: string
  campaignId: string
  name: Namer
}) {
  const { list, latestId } = earlierExports(records, shownId)
  if (list.length === 0) return null
  return (
    <Panel title="Earlier exports" padding="none" className="ex-history">
      {list.map((r) => (
        <HistoryRow key={r.id} record={r} campaignId={campaignId} latest={r.id === latestId} name={name} />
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
