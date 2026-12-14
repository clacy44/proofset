import { Button } from '../ui'
import {
  cutOutAgainLine,
  cutOutAgainStartable,
  PHOTOROOM_WORDS,
  type DestinationsRead,
  type PhotoroomState
} from './photoroomModel'

export interface PhotoroomAgainProps {
  state: PhotoroomState
  /** Whether the keys and the providers are read: the button waits until the line can name every place the photograph goes. */
  read: DestinationsRead
}

export interface PhotoroomAgainButtonProps extends PhotoroomAgainProps {
  /** The request that starts the job is on its way. */
  busy?: boolean
  /** Another request of the same product is running. */
  disabled?: boolean
  onClick: () => void
}

/** "Cut out again with Photoroom": shown only when the key can be used and every place it goes is known. Nothing is sent unasked. */
export function PhotoroomAgainButton({
  state,
  read,
  busy = false,
  disabled = false,
  onClick
}: PhotoroomAgainButtonProps) {
  if (!cutOutAgainStartable(state, read)) return null
  return (
    <Button variant="secondary" size="sm" icon="wand" loading={busy} disabled={disabled} onClick={onClick}>
      {PHOTOROOM_WORDS.cutOutAgain}
    </Button>
  )
}

export interface PhotoroomAgainLineProps extends PhotoroomAgainProps {
  /** The name of the provider that would draw the backdrop; undefined when none would. */
  backdropBy?: string
  /** How many things the campaign's brief still needs: while it needs any, the backdrop is a plain color, whoever could draw it. */
  briefProblems?: number
  /** Reads again what failed to be read; offered beside the sentence that says the keys could not be read. */
  onRetry?: () => void
  className?: string
}

/** The line that says where the photograph goes, what is replaced and what stays, or why the button cannot be used. */
export function PhotoroomAgainLine({
  state,
  read,
  backdropBy,
  briefProblems = 0,
  onRetry,
  className
}: PhotoroomAgainLineProps) {
  const line = cutOutAgainLine(state, backdropBy, read, briefProblems)
  if (line === undefined) return null
  const retry = read === 'failed' && state !== 'unusable' ? onRetry : undefined
  return (
    <p className={className}>
      {line}
      {retry ? (
        <>
          {' '}
          <Button variant="quiet" size="sm" onClick={retry}>
            {PHOTOROOM_WORDS.tryAgain}
          </Button>
        </>
      ) : null}
    </p>
  )
}

export interface PhotoroomAgainBlockProps extends PhotoroomAgainLineProps {
  busy?: boolean
  disabled?: boolean
  onClick: () => void
}

/**
 * The button and the line under it, for a product the studio separated. Nothing at all while no Photoroom key is saved, and none
 * while the keys are not read or cannot be read: the page cannot say then whether one is.
 */
export function PhotoroomAgain({ busy, disabled, onClick, ...line }: PhotoroomAgainBlockProps) {
  if (line.state === 'notSetUp' || line.state === 'unknown') return null
  return (
    <div className="pb-again">
      <PhotoroomAgainButton state={line.state} read={line.read} busy={busy} disabled={disabled} onClick={onClick} />
      <PhotoroomAgainLine {...line} />
    </div>
  )
}
