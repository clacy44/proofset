import { useEffect, useState } from 'react'
import { useNavigate } from 'react-router'
import { importCampaign } from '../api/campaigns'
import { isApiError } from '../api/http'
import type { BrandView, PipelineBrief } from '../api/types'
import { errorText } from '../shared/errors'
import { FormDialog, useToast } from '../ui'
import { idTakenOf, isCampaignId, isReservedId, nameOfId, type IdTaken } from './importTaken'
import { describeImportProblem } from '../campaign-page/brief/problems'
import { campaignPath } from '../shared/paths'

export interface ImportBriefProps {
  /** The file the person chose, or null while the dialog is closed. */
  file: File | null
  brands: BrandView[]
  onClose: () => void
  onImported: () => void
}

/** Reads a pipeline brief file, asks which brand kit it is for, and creates the campaign through the API. */
export function ImportBrief({ file, brands, onClose, onImported }: ImportBriefProps) {
  const navigate = useNavigate()
  const toast = useToast()
  const [brandId, setBrandId] = useState('')
  const [brief, setBrief] = useState<PipelineBrief | null>(null)
  const [readError, setReadError] = useState<string>()
  const [problems, setProblems] = useState<string[]>([])
  const [failure, setFailure] = useState<string>()
  const [busy, setBusy] = useState(false)
  // Set when the id of the file is taken: the campaign that holds it, and the id the person may choose instead.
  const [taken, setTaken] = useState<IdTaken>()
  const [newId, setNewId] = useState('')

  useEffect(() => {
    setBrief(null)
    setBrandId('')
    setReadError(undefined)
    setProblems([])
    setFailure(undefined)
    setTaken(undefined)
    if (!file) return
    let live = true
    void file.text().then((text) => {
      if (!live) return
      try {
        const parsed: unknown = JSON.parse(text)
        if (typeof parsed !== 'object' || parsed === null || Array.isArray(parsed))
          throw new Error('The file is not a creative brief.')
        setBrief(parsed as PipelineBrief)
      } catch {
        setReadError(file.name + ' is not a brief file: it is not valid JSON.')
      }
    })
    return () => {
      live = false
    }
  }, [file])

  const submit = async () => {
    if (!brief) return
    setBusy(true)
    setProblems([])
    setFailure(undefined)
    try {
      const view = await importCampaign(brandId, brief, taken ? { query: { asId: newId } } : undefined)
      toast.show({ tone: 'success', message: 'Imported "' + view.campaign.name + '".' })
      onImported()
      navigate(campaignPath(view.campaign.id))
    } catch (e) {
      const issues = isApiError(e) ? (e.details?.issues ?? []) : []
      const refused = isApiError(e) && e.status === 409 ? idTakenOf(e.details) : undefined
      if (refused) {
        // The refusal stands. The person sees which campaign holds the id and the new name before anything is made.
        setTaken(refused)
        setNewId(refused.suggestedId)
      } else if (issues.length) setProblems([...new Set(issues.map(describeImportProblem))])
      else setFailure(errorText(e))
    } finally {
      setBusy(false)
    }
  }

  return (
    <FormDialog
      open={file !== null}
      title="Import a brief file"
      confirmLabel={taken ? 'Import as a new campaign' : 'Import the brief'}
      busy={busy}
      confirmDisabled={!brief || brandId === '' || (taken !== undefined && !isCampaignId(newId))}
      onConfirm={() => void submit()}
      onCancel={onClose}
    >
      {file ? <p className="imp-file">{file.name}</p> : null}
      {brands.length > 0 ? (
        <div className="field">
          <label className="lbl" htmlFor="imp-brand">
            <span>Brand kit</span>
          </label>
          <select id="imp-brand" className="in" value={brandId} onChange={(e) => setBrandId(e.target.value)}>
            <option value="" disabled>
              Choose a brand kit
            </option>
            {brands.map((b) => (
              <option key={b.id} value={b.id}>
                {b.brand.name}
              </option>
            ))}
          </select>
        </div>
      ) : null}
      {taken ? (
        <div className="field" role="alert">
          <p className="hint hint-error">
            {taken.existingName ? 'The campaign "' + taken.existingName + '"' : 'A campaign'} already has the id "
            {taken.existingId}", so this file was not imported.
          </p>
          <label className="lbl" htmlFor="imp-new-id">
            <span>Import it as a new campaign with the id</span>
          </label>
          <input
            id="imp-new-id"
            className="in mono"
            value={newId}
            spellCheck={false}
            onChange={(e) => setNewId(e.target.value.trim())}
            aria-invalid={!isCampaignId(newId) || undefined}
          />
          <p className="hint">
            {isCampaignId(newId)
              ? 'It will be called "' + nameOfId(newId) + '".'
              : isReservedId(newId)
                ? 'That id is a reserved name on Windows; choose another.'
                : 'Use lowercase letters, digits and single hyphens.'}
          </p>
        </div>
      ) : null}
      {readError ? (
        <p className="hint hint-error" role="alert">
          {readError}
        </p>
      ) : null}
      {failure ? (
        <p className="hint hint-error" role="alert">
          {failure}
        </p>
      ) : null}
      {problems.length ? (
        <div role="alert">
          <p className="hint hint-error">The file needs a few changes:</p>
          <ul className="problem-list">
            {problems.map((p) => (
              <li key={p}>{p}</li>
            ))}
          </ul>
        </div>
      ) : null}
    </FormDialog>
  )
}
