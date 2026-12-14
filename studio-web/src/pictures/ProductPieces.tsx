import { useEffect, useRef, useState } from 'react'
import type { Asset } from '../api/types'
import { rememberAsset } from '../assets/useAssets'
import { Button, Notice } from '../ui'
import { reviewAgainLine, wellChangedTitle } from './heroModel'
import { PiecesLine } from './PiecesLine'
import { createKeeper } from './piecesKeeper'
import {
  holdsSeveral,
  KEEP_LARGEST_FAILED,
  KEEP_NOT_SET_TITLE,
  keepBusy,
  piecesHeld,
  readBack,
  savedNotSetLine
} from './piecesModel'
import { useHeroChoice } from './useHeroChoice'

export interface ProductPiecesProps {
  campaignId: string
  productId: string
  /** The name of the product, for the name of the button. */
  productName: string
  /** The product picture now, once it is read. */
  product: Asset | null | undefined
  /** How many reads of the campaign have ended (with an answer or a failure): a read that follows the change is over when this grows. */
  settled: number
  /** Called after the product picture changed, so the screen reads the campaign again. */
  onChanged: () => void
}

/**
 * Under the product picture of a card: when the cut-out holds more than one thing, the line that says so and the button that keeps only the
 * largest. The click makes the new cut-out in the library and then uses it as the product picture in every format, as choosing it from the
 * library does, so the creatives are made again as for any change. A refusal shows as the problem and nothing changes. When the cut-out was
 * made but could not be set, the notice says it is saved, and the next press sets that same cut-out; so does a press on a picture that was put
 * back, so the library does not fill with copies. The button stays at work from the click until the campaign has been read again with the new
 * picture, or that read has ended without it, so a second click cannot make a second cut-out. A problem is dropped when the product's picture
 * changes another way.
 */
export function ProductPieces({ campaignId, productId, productName, product, settled, onChanged }: ProductPiecesProps) {
  // The press has a cut-out to set: it was made now or earlier, so a failure after this is a failure of the setting alone.
  const [cutMade, setCutMade] = useState(false)
  const [keeper] = useState(() => createKeeper(rememberAsset, () => setCutMade(true)))
  // The cut-out the last click was made for, and how many reads had ended when its change succeeded; both clear once they no longer hold.
  const [clickedFor, setClickedFor] = useState<string>()
  const [changedAt, setChangedAt] = useState<number>()
  const latest = useRef(settled)
  latest.current = settled
  const choice = useHeroChoice({
    campaignId,
    productId,
    heroAssetId: product?.id,
    role: 'product',
    prepare: keeper.prepare,
    onChanged
  })
  const productAssetId = product?.id
  const { clearProblem } = choice
  useEffect(() => {
    if (clickedFor !== undefined && clickedFor !== productAssetId) setClickedFor(undefined)
  }, [clickedFor, productAssetId])
  useEffect(() => {
    if (readBack(changedAt, settled)) {
      setChangedAt(undefined)
      setClickedFor(undefined)
    }
  }, [changedAt, settled])
  useEffect(() => {
    clearProblem()
  }, [productAssetId, clearProblem])
  const outcome = choice.outcome
  const problem = choice.problem && cutMade ? savedNotSetLine(choice.problem) : choice.problem
  return (
    <>
      {product && holdsSeveral(product) ? (
        <PiecesLine
          pieces={piecesHeld(product)}
          productName={productName}
          busy={keepBusy(choice.busy !== undefined, clickedFor, product.id)}
          onKeep={() => {
            choice.clear()
            setCutMade(false)
            setChangedAt(undefined)
            setClickedFor(product.id)
            void choice.use(product).then((used) => {
              if (used) setChangedAt(latest.current)
              else setClickedFor(undefined)
            })
          }}
        />
      ) : null}
      {problem ? (
        <div className="pw-pieces-note">
          <Notice tone="hold" title={cutMade ? KEEP_NOT_SET_TITLE : KEEP_LARGEST_FAILED}>
            {problem}
          </Notice>
        </div>
      ) : null}
      {outcome ? (
        <div className="pw-pieces-note">
          <Notice
            tone="note"
            icon="check"
            title={outcome.back ? 'Earlier picture is back' : wellChangedTitle('product')}
          >
            {reviewAgainLine(outcome.creatives)}
            {!outcome.back && outcome.previous ? (
              <span className="gp-actions">
                <Button
                  size="sm"
                  variant="secondary"
                  loading={choice.busy !== undefined}
                  onClick={() => void choice.putBack(outcome.previous as string)}
                >
                  Use earlier picture
                </Button>
              </span>
            ) : null}
          </Notice>
        </div>
      ) : null}
    </>
  )
}
