import { useEffect, useRef, useState } from 'react'
import { useNavigate, useParams } from 'react-router'
import type { CreativeRef } from '../api/http'
import { buildDocuments, getDocument, getMatrix } from '../api/documents'
import { getBrand } from '../api/brands'
import { listFonts } from '../api/catalogs'
import { isApiError } from '../api/http'
import type { FontFamilyInfo } from '../api/types'
import { CampaignFrame, useCampaignFrame } from '../app/CampaignFrame'
import { errorText, problemsOf } from '../shared/errors'
import { useFontsVersion } from '../shared/fontsVersion'
import { EMPTY_MATRIX, whenMissing } from '../shared/whenMissing'
import { Button, Dialog, EmptyState, Spinner, useToast } from '../ui'
import { useLoad } from '../shared/useLoad'
import { EditorWorkspace } from './EditorWorkspace'
import { matrixReadIsEmpty, missingScreen } from './session/missingScreen'
import { waitForPendingSave } from './session/session'
import { TopRow } from './bars/StageHeader'
import { campaignPath } from '../shared/paths'
import './editor.css'

/** The editor's entry in the route table: the campaign frame around the editor of one creative. */
export function EditorRoute() {
  const { campaignId = '', productId = '', formatId = '', locale = '' } = useParams()
  return (
    <CampaignFrame campaignId={campaignId} active="design" reviews={false}>
      <EditorLoader creative={{ campaignId, productId, formatId, locale }} />
    </CampaignFrame>
  )
}

const NO_FONTS: FontFamilyInfo[] = []

function EditorLoader({ creative }: { creative: CreativeRef }) {
  const frame = useCampaignFrame()
  const navigate = useNavigate()
  const toast = useToast()
  const key = creative.productId + '/' + creative.formatId + '/' + creative.locale
  const doc = useLoad(
    async (signal) => {
      await waitForPendingSave(creative) // a creative just left is saved first
      return getDocument(creative, { signal })
    },
    [creative.campaignId, key]
  )
  // Only a 501 is "no matrix yet"; a 404 stays an error, so the screen says the creative could not be opened (missingScreen).
  const matrix = useLoad(
    (signal) =>
      getMatrix(creative.campaignId, { signal }).catch((e: unknown) => {
        if (isApiError(e) && matrixReadIsEmpty(e.status)) return EMPTY_MATRIX
        throw e
      }),
    [creative.campaignId, key]
  )
  const brandId = frame.view.campaign.brandId
  const brand = useLoad((signal) => getBrand(brandId, { signal }), [brandId])
  const fontsVersion = useFontsVersion()
  const fonts = useLoad((signal) => whenMissing(listFonts({ signal, brandId }), NO_FONTS), [brandId, fontsVersion])
  const [busy, setBusy] = useState(false)
  const [confirm, setConfirm] = useState(false)

  // A 404 that the matrix says is out of date is answered by one reload of the document per matrix answer.
  const missing =
    doc.error && isApiError(doc.error) && doc.error.status === 404 ? missingScreen(key, matrix) : undefined
  const reloaded = useRef<{ matrix: unknown; error: unknown } | undefined>(undefined)
  const reloadNow = missing === 'reloadDoc' && reloaded.current?.matrix !== matrix.data
  useEffect(() => {
    if (!reloadNow) return
    reloaded.current = { matrix: matrix.data, error: doc.error }
    doc.reload()
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [reloadNow, matrix.data])

  const create = async (mode: 'missing' | 'rebuild') => {
    setBusy(true)
    try {
      const out = await buildDocuments(creative.campaignId, { keys: [key], mode })
      if (out.failed.length > 0)
        toast.show({ tone: 'error', message: out.failed[0]?.reason ?? 'The creative could not be made.' })
      doc.reload()
      matrix.reload()
      frame.reload()
    } catch (e) {
      toast.show({ tone: 'error', message: errorText(e) })
    } finally {
      setBusy(false)
      setConfirm(false)
    }
  }

  const bar = { creative, matrix: matrix.data, campaign: frame.view }
  const header = <TopRow lead={<span className="ed-save" />} bar={bar} />
  const back = (
    <Button variant="secondary" onClick={() => navigate(campaignPath(creative.campaignId))}>
      All creatives
    </Button>
  )

  const opening = (
    <div className="ed ed-missing">
      <section className="ed-panel ed-center">
        <div className="ed-missing-body">
          <Spinner size={22} label="Opening the creative" />
        </div>
      </section>
    </div>
  )

  if (doc.error) {
    const e = doc.error
    if (isApiError(e) && e.status === 404) {
      if (missing === 'wait') return opening
      // Asked again for this matrix answer: still waiting for it (same error), or it answered 404 again (a new error).
      const asked = missing === 'reloadDoc' && reloaded.current?.matrix === matrix.data
      if (missing === 'reloadDoc' && (!asked || reloaded.current?.error === e)) return opening
      if (missing === 'unknown' || missing === 'reloadDoc') {
        return (
          <div className="ed ed-missing">
            <section className="ed-panel ed-center">
              {header}
              <div className="ed-missing-body">
                <EmptyState
                  title="This creative could not be opened"
                  action={
                    <>
                      {back}
                      <Button
                        variant="primary"
                        onClick={() => {
                          doc.reload()
                          matrix.reload()
                        }}
                      >
                        Try again
                      </Button>
                    </>
                  }
                >
                  {matrix.error ? errorText(matrix.error) : 'The studio could not say whether this creative exists.'}
                </EmptyState>
              </div>
            </section>
          </div>
        )
      }
      const failure = missing === 'failed' ? matrix.data?.cells.find((c) => c.key === key)?.failure : undefined
      return (
        <div className="ed ed-missing">
          <section className="ed-panel ed-center">
            {header}
            <div className="ed-missing-body">
              <EmptyState
                title={failure ? 'This creative could not be laid out' : 'This creative has not been created yet'}
                action={
                  <>
                    {back}
                    <Button variant="primary" loading={busy} onClick={() => void create('missing')}>
                      {failure ? 'Try again' : 'Create this creative'}
                    </Button>
                  </>
                }
              >
                {failure ? 'The design did not fit: ' + failure.reason : 'Nothing has been made for this format yet.'}
              </EmptyState>
            </div>
          </section>
        </div>
      )
    }
    if (isApiError(e) && e.status === 422) {
      const problems = problemsOf(e)
      return (
        <div className="ed ed-missing">
          <section className="ed-panel ed-center">
            {header}
            <div className="ed-missing-body">
              <EmptyState
                title="This creative can no longer be opened"
                action={
                  <>
                    {back}
                    <Button variant="primary" danger onClick={() => setConfirm(true)}>
                      Lay it out again
                    </Button>
                  </>
                }
              >
                {problems.length > 0 ? problems.join(' ') : e.message}
              </EmptyState>
            </div>
          </section>
          <Dialog
            open={confirm}
            title="Lay this creative out again?"
            confirmLabel="Lay it out again"
            danger
            busy={busy}
            consequences={[{ label: 'Your edits to this creative are replaced by a fresh copy of its design' }]}
            onConfirm={() => void create('rebuild')}
            onCancel={() => setConfirm(false)}
          >
            The saved creative does not pass the checks, so it cannot be edited.
          </Dialog>
        </div>
      )
    }
    return (
      <div className="ed ed-missing">
        <section className="ed-panel ed-center">
          {header}
          <div className="ed-missing-body">
            <EmptyState
              title="This creative could not be opened"
              action={
                <>
                  {back}
                  <Button variant="primary" onClick={doc.reload}>
                    Try again
                  </Button>
                </>
              }
            >
              {errorText(e)}
            </EmptyState>
          </div>
        </section>
      </div>
    )
  }

  if (!doc.data) return opening

  return (
    <EditorWorkspace
      creative={creative}
      view={doc.data}
      campaign={frame.view}
      brand={brand.data}
      fonts={fonts.data ?? NO_FONTS}
      matrix={matrix.data}
    />
  )
}
