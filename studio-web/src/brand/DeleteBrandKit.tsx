import { useRef, useState } from 'react'
import { deleteBrand } from '../api/brands'
import { listCampaigns } from '../api/campaigns'
import { isApiError } from '../api/http'
import { errorText } from '../shared/errors'
import { Button, ConfirmSheet, useToast } from '../ui'
import type { CampaignSummary } from '../api/types'
import { campaignsUsing, inUseSentence, IN_USE_RULE } from './model/draft'

/** What the sheet is showing: nothing, the question, the answer that campaigns use the kit, or the studio's own refusal. */
type Sheet =
  | { kind: 'confirm' }
  | { kind: 'inUse'; campaigns: Pick<CampaignSummary, 'name' | 'archived'>[] }
  | { kind: 'refused'; message: string }
  | null

/**
 * The foot of a kit's page: one quiet red button, "Delete brand kit". Pressing it first asks the studio which campaigns use the
 * kit (live and archived): a kit that campaigns use gets a sheet that says so and has Close only, because the studio would
 * refuse; a kit nothing uses gets the confirming sheet. The studio has the last word: a refusal at the moment of deleting is
 * shown as it wrote it, and nothing is removed from the page.
 *
 * The studio's delete removes the kit's folder (its brand file, its own font and its kit data) and nothing else: the logos and
 * pictures that were uploaded stay on disk, but no screen lists them again (the asset library shows the existing kits only), so
 * the sheet says they are "no longer shown" and does not promise they stay.
 */
export function DeleteBrandKit({ id, name, onDeleted }: { id: string; name: string; onDeleted: () => void }) {
  const toast = useToast()
  const [sheet, setSheet] = useState<Sheet>(null)
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState<string>()
  const asking = useRef(false)

  const start = async () => {
    if (asking.current) return
    asking.current = true
    try {
      const [live, archived] = await Promise.all([listCampaigns(false), listCampaigns(true)])
      const byId = new Map([...live, ...archived].map((c) => [c.id, c]))
      const using = campaignsUsing([...byId.values()], id)
      setError(undefined)
      setSheet(
        using.length > 0
          ? { kind: 'inUse', campaigns: using.map((c) => ({ name: c.name, archived: c.archived })) }
          : { kind: 'confirm' }
      )
    } catch (e) {
      toast.show({ tone: 'error', message: 'Could not check which campaigns use this brand kit. ' + errorText(e) })
    } finally {
      asking.current = false
    }
  }

  const remove = async () => {
    setBusy(true)
    setError(undefined)
    try {
      await deleteBrand(id)
      setSheet(null)
      toast.show({ tone: 'success', message: 'Brand kit deleted.' })
      onDeleted()
    } catch (e) {
      if (isApiError(e) && e.status === 409) setSheet({ kind: 'refused', message: errorText(e) })
      else setError(errorText(e))
    } finally {
      setBusy(false)
    }
  }

  const close = () => setSheet(null)
  const informs = sheet?.kind === 'inUse' || sheet?.kind === 'refused'

  return (
    <>
      <div className="bk-delete">
        <Button variant="quiet" danger icon="trash" onClick={() => void start()}>
          Delete brand kit
        </Button>
      </div>
      <ConfirmSheet
        open={sheet !== null}
        title={informs ? 'Brand kit in use' : 'Delete "' + name + '"?'}
        consequences={
          sheet?.kind === 'confirm'
            ? [
                { label: 'Colours, fonts, languages, voice', detail: 'removed' },
                { label: 'Its logos and pictures', detail: 'no longer shown' }
              ]
            : undefined
        }
        safe={informs ? { label: 'Close', onClick: close } : { label: 'Keep it', onClick: close }}
        danger={
          sheet?.kind === 'confirm' ? { label: 'Delete brand kit', onClick: () => void remove(), busy } : undefined
        }
        busy={busy}
        error={sheet?.kind === 'confirm' ? error : undefined}
      >
        {sheet?.kind === 'inUse' ? (
          <>
            <p>{inUseSentence(name, sheet.campaigns)}</p>
            <p>{IN_USE_RULE}</p>
          </>
        ) : sheet?.kind === 'refused' ? (
          sheet.message
        ) : sheet?.kind === 'confirm' ? (
          'This cannot be undone.'
        ) : null}
      </ConfirmSheet>
    </>
  )
}
