import { useId } from 'react'
import { Button } from '../ui'
import { KEEP_LARGEST, keepName, piecesLine } from './piecesModel'

export interface PiecesLineProps {
  /** How many separate things the product picture holds. */
  pieces: number
  /** The name of the product, which the button's name carries for a person who cannot see the picture. */
  productName: string
  /** The button is at work: a request is on its way, or the change is not yet read back. */
  busy?: boolean
  /** Called when the person presses the button. */
  onKeep: () => void
}

/** One quiet line under the product picture that holds several things, with the small button that keeps only the largest. */
export function PiecesLine({ pieces, productName, busy = false, onKeep }: PiecesLineProps) {
  const lineId = useId()
  return (
    <div className="pw-pieces" data-pieces={pieces}>
      <span className="pw-pieces-line" id={lineId}>
        {piecesLine(pieces)}
      </span>
      <Button
        variant="secondary"
        size="sm"
        loading={busy}
        aria-label={keepName(productName)}
        aria-describedby={lineId}
        onClick={onKeep}
      >
        {KEEP_LARGEST}
      </Button>
    </div>
  )
}
