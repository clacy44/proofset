import { useEffect, useId, useRef } from 'react'
import type { Asset } from '../../api/types'
import { useAssetsById } from '../../assets/useAssets'
import { previewScale } from '../../design/layoutModel'
import { Button } from '../../ui'
import { LayoutFrame } from './LayoutFrame'
import { usePreview } from './PreviewContext'
import { closeThen, OTHER_SIZES, previewAssetId, sizeWords } from './previewModel'

/** What one of the candidate's own buttons says and does: the same as on its tile. */
export interface FocusAction {
  label: string
  run: () => void
}

export interface PreviewFocusProps {
  asset: Asset
  /** The "Larger" button that opened the view: the keyboard focus goes back to it. */
  opener: HTMLElement | null | undefined
  onClose: () => void
  here?: FocusAction
  every?: FocusAction
  /** Another picture is being used: the buttons wait, as they do on the tiles. */
  disabled?: boolean
}

/**
 * One candidate large: the creative as it is now beside the creative with this picture, then the other sizes if the picture were
 * used for every format. Its buttons are the tile's own; pressing one closes the view first, then does what the tile's button does.
 */
export function PreviewFocus({ asset, opener, onClose, here, every, disabled }: PreviewFocusProps) {
  const pv = usePreview()
  const ref = useRef<HTMLDialogElement>(null)
  const titleId = useId()
  const back = useRef(opener)
  back.current = opener
  const current = useAssetsById([pv?.current]).get(pv?.current ?? '')

  useEffect(() => {
    const el = ref.current
    if (!el) return
    if (!el.open) el.showModal()
    return () => {
      if (el.open) el.close()
      const at = document.activeElement
      if (!at || at === document.body || el.contains(at)) back.current?.focus()
    }
  }, [])

  if (!pv || !pv.format) return null
  const { target, format, strip } = pv
  // The creative as it is now: this creative's document, or the picture the product has now in every format. Nothing to compare with when there is none.
  const now = target.kind === 'here' || pv.current !== undefined
  const focusScale = previewScale(format, 900)
  const others = every && strip ? strip : undefined
  const action = (a: FocusAction, primary: boolean) => (
    <Button
      size="sm"
      variant={primary ? 'primary' : 'secondary'}
      disabled={disabled}
      onClick={closeThen(onClose, a.run)}
    >
      {a.label}
    </Button>
  )
  return (
    <dialog
      ref={ref}
      className="dlg"
      aria-labelledby={titleId}
      onCancel={(e) => {
        e.stopPropagation()
        e.preventDefault()
        onClose()
      }}
      onClick={(e) => {
        if (e.target === e.currentTarget) onClose()
      }}
    >
      <div className="dlg-box pv-focus">
        <header className="pv-focus-head">
          <h3 id={titleId}>{asset.name}</h3>
          <Button variant="secondary" size="sm" onClick={onClose}>
            Close
          </Button>
        </header>
        <div className="pv-pair">
          {now ? (
            <figure className="pv-fig">
              <figcaption className="pv-cap pv-cap-now">Now</figcaption>
              <LayoutFrame
                asset={current ?? undefined}
                target={target}
                assetId={pv.current === undefined ? undefined : previewAssetId(target, pv.current, true)}
                format={format}
                scale={focusScale}
                size="focus"
                alt={'The creative now, in ' + format.name}
              />
            </figure>
          ) : null}
          <figure className="pv-fig pv-fig-new">
            <figcaption className="pv-cap">With this one</figcaption>
            <LayoutFrame
              asset={asset}
              target={target}
              assetId={asset.id}
              format={format}
              scale={focusScale}
              size="focus"
              alt={asset.name + ' in ' + format.name}
            />
          </figure>
        </div>
        {others ? (
          <section className="pv-others" aria-label={OTHER_SIZES}>
            <h4 className="pv-cap">{OTHER_SIZES}</h4>
            <div className="pv-strip">
              {others.formats.map((f) => (
                <figure key={f.id} className="pv-fig">
                  <LayoutFrame
                    asset={asset}
                    target={others.target}
                    assetId={asset.id}
                    format={f}
                    scale={previewScale(f, 300)}
                    size="strip"
                    alt={asset.name + ' in ' + f.name}
                  />
                  <figcaption className="pv-size">{sizeWords(f)}</figcaption>
                </figure>
              ))}
            </div>
          </section>
        ) : null}
        <footer className="pv-focus-foot">
          {here ? action(here, !every) : null}
          {every ? action(every, !here) : null}
          <Button size="sm" variant="quiet" onClick={onClose}>
            Close
          </Button>
        </footer>
      </div>
    </dialog>
  )
}
