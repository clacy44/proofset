import { useEffect, useRef, useState } from 'react'
import { patchAsset } from '../api/assets'
import type { Asset, AssetKind } from '../api/types'
import { errorText } from '../shared/errors'
import { GroupedList, ListRow, Panel, TokenField, useToast } from '../ui'
import { AssetThumb } from './AssetThumb'
import { KIND_LABELS, UPLOAD_KINDS } from './kinds'
import { nameList, normalizeTags, sharedTags } from './library'
import { useSaved } from './Saved'
import { rememberAsset } from './useAssets'

export interface BulkPanelProps {
  assets: Asset[]
  onPatched: (changed: Asset[]) => void
  onDelete: (assets: Asset[]) => void
  onClear: () => void
}

/** What the panel shows when several assets are selected: shared actions for all of them. */
export function BulkPanel({ assets, onPatched, onDelete, onClear }: BulkPanelProps) {
  const toast = useToast()
  const saved = useSaved()
  const [busy, setBusy] = useState(false)
  const [tags, setTags] = useState(() => sharedTags(assets))
  // The panel's own copy of the selected assets, kept in step with what was saved, so a second edit builds on the first.
  const current = useRef(assets)
  const queue = useRef<Promise<void>>(Promise.resolve())
  const key = assets.map((a) => a.id).join('|')

  // A different selection starts again from the tags it shares; a save of this one does not reset the field.
  useEffect(() => {
    current.current = assets
    setTags(sharedTags(assets))
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [key])

  const patchAll = async (
    make: (a: Asset) => Parameters<typeof patchAsset>[1] | null,
    done: string
  ): Promise<boolean> => {
    setBusy(true)
    const changed: Asset[] = []
    let failure: string | undefined
    for (const a of current.current) {
      const body = make(a)
      if (!body) continue
      try {
        const next = await patchAsset(a.id, body)
        rememberAsset(next)
        changed.push(next)
      } catch (e) {
        failure = a.name + ': ' + errorText(e)
        break
      }
    }
    if (changed.length) {
      current.current = current.current.map((a) => changed.find((c) => c.id === a.id) ?? a)
      onPatched(changed)
    }
    if (failure) toast.show({ tone: 'error', message: failure })
    else if (done) toast.show({ tone: 'success', message: done })
    setBusy(false)
    return !failure
  }

  const changeTags = (next: string[]) => {
    const clean = normalizeTags(next)
    const before = tags
    setTags(clean)
    const add = clean.filter((t) => !before.includes(t))
    const drop = before.filter((t) => !clean.includes(t))
    queue.current = queue.current.then(async () => {
      const ok = await patchAll((a) => {
        const merged = [...a.tags.filter((t) => !drop.includes(t)), ...add.filter((t) => !a.tags.includes(t))]
        return merged.join('|') === a.tags.join('|') ? null : { tags: merged }
      }, '')
      if (ok) saved.flash()
      else setTags(sharedTags(current.current))
    })
  }

  return (
    <div className="ad-panel">
      <div className="bulk-stack" aria-hidden="true">
        {assets.slice(0, 3).map((a) => (
          <AssetThumb key={a.id} asset={a} decorative />
        ))}
      </div>
      <div className="ad-name">
        <h2>{assets.length} assets selected</h2>
        <p className="bulk-names">{nameList(assets.map((a) => a.name))}</p>
      </div>

      <Panel className="ad-edit">
        <TokenField
          label="Tags for all"
          values={tags}
          onChange={changeTags}
          placeholder="Add a tag"
          info={saved.mark}
        />
        <div className="field">
          <label className="lbl" htmlFor="bulk-kind">
            <span>File all as</span>
          </label>
          <select
            id="bulk-kind"
            className="in sm"
            value=""
            disabled={busy}
            onChange={(e) => {
              const kind = e.target.value as AssetKind
              if (kind)
                void patchAll(
                  (a) => (a.kind === kind ? null : { kind }),
                  'Filed ' + assets.length + ' assets as ' + KIND_LABELS[kind].toLowerCase() + '.'
                )
            }}
          >
            <option value="">Choose a type</option>
            {UPLOAD_KINDS.map((k) => (
              <option key={k} value={k}>
                {KIND_LABELS[k]}
              </option>
            ))}
          </select>
        </div>
      </Panel>

      <GroupedList label="Actions">
        <ListRow icon="x" title="Clear selection" chevron={false} onClick={onClear} />
        <ListRow icon="trash" tone="danger" title={'Delete ' + assets.length} onClick={() => onDelete(assets)} />
      </GroupedList>
    </div>
  )
}
