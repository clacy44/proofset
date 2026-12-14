import { Button } from '../ui'
import {
  PHOTOROOM_WORDS,
  separateLine,
  separateStartable,
  type DestinationsRead,
  type PhotoroomState
} from './photoroomModel'

export interface PhotoroomSeparateProps {
  state: PhotoroomState
  /** Whether the keys and the providers are read: the button waits until the line can name every place the photograph goes. */
  read: DestinationsRead
  /** The photograph is a stand-in the studio drew, which is never sent. */
  standIn?: boolean
}

export interface PhotoroomSeparateButtonProps extends PhotoroomSeparateProps {
  /** The request that starts the job is on its way. */
  busy?: boolean
  /** Another request of the same card is running. */
  disabled?: boolean
  onClick: () => void
}

/** "Separate with Photoroom": enabled only when the key can be used, the picture is a photograph and every place it goes is known. Nothing is sent before the click. */
export function PhotoroomSeparateButton({
  state,
  read,
  standIn = false,
  busy = false,
  disabled = false,
  onClick
}: PhotoroomSeparateButtonProps) {
  return (
    <Button
      variant="secondary"
      size="sm"
      icon="wand"
      loading={busy}
      disabled={disabled || !separateStartable(state, standIn, read)}
      onClick={onClick}
    >
      {PHOTOROOM_WORDS.separate}
    </Button>
  )
}

export interface PhotoroomSeparateLineProps extends PhotoroomSeparateProps {
  /** The name of the provider that would draw the backdrop; undefined when none would. */
  backdropBy?: string
  /** How many things the campaign's brief still needs: while it needs any, the backdrop is a plain color, whoever could draw it. */
  briefProblems?: number
  /** Reads again what failed to be read; offered beside the sentence that says the keys could not be read. */
  onRetry?: () => void
  className?: string
}

/** The line that says where the photograph goes before the button is pressed, or why the button cannot be used. */
export function PhotoroomSeparateLine({
  state,
  read,
  backdropBy,
  briefProblems = 0,
  standIn = false,
  onRetry,
  className
}: PhotoroomSeparateLineProps) {
  const retry = read === 'failed' && state !== 'notSetUp' && state !== 'unusable' && !standIn ? onRetry : undefined
  return (
    <p className={className}>
      {separateLine(state, backdropBy, standIn, read, briefProblems)}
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
