import { Button } from '../ui'
import { PHOTOROOM_WORDS, separateLine, separateStartable, type PhotoroomState } from './photoroomModel'

export interface PhotoroomSeparateProps {
  state: PhotoroomState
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

/** "Separate with Photoroom": enabled only when the key can be used and the picture is a photograph. Nothing is sent before the click. */
export function PhotoroomSeparateButton({
  state,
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
      disabled={disabled || !separateStartable(state, standIn)}
      onClick={onClick}
    >
      {PHOTOROOM_WORDS.separate}
    </Button>
  )
}

export interface PhotoroomSeparateLineProps extends PhotoroomSeparateProps {
  /** The name of the provider that would draw the backdrop; undefined when none would. */
  backdropBy?: string
  className?: string
}

/** The line that says where the photograph goes before the button is pressed, or why the button cannot be used. */
export function PhotoroomSeparateLine({ state, backdropBy, standIn = false, className }: PhotoroomSeparateLineProps) {
  return <p className={className}>{separateLine(state, backdropBy, standIn)}</p>
}
