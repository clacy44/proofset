import { useEffect, useRef } from 'react'
import { urls } from '../api/http'
import type { ExportItem, ExportRecord } from '../api/types'
import { formatBytes, plural } from '../shared/text'
import { StateBadge } from '../shared/StateBadge'
import { exportBucketPlace } from '../shared/storage'
import { useStorage } from '../shared/useStorage'
import { buttonClass, Icon, Notice, Panel } from '../ui'
import { exportTree, formatName, itemState, totalBytes, unreviewedCount } from './exportModel'

/** What a creative is called on this screen: the product, the format and the language by name, never the key. */
export type Namer = ((key: string) => string) & {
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

export function FileList({ record, name }: { record: ExportRecord; name: Namer }) {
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

export function Result({
  record,
  campaignId,
  name,
  focusDownload = true
}: {
  record: ExportRecord
  campaignId: string
  name: Namer
  /** The download takes the keyboard focus when the export has just finished; not for one the person was taken back to (its card has it). */
  focusDownload?: boolean
}) {
  const notApproved = unreviewedCount(record)
  // The export has just finished: the keyboard focus goes to the one thing to do next, so a person who started it by keyboard can download it by keyboard.
  const download = useRef<HTMLAnchorElement>(null)
  const inBucket = exportBucketPlace(useStorage(), campaignId, record.id)
  useEffect(() => {
    if (focusDownload) download.current?.focus()
    // eslint-disable-next-line react-hooks/exhaustive-deps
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
