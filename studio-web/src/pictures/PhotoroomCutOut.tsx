import { Button } from '../ui'
import { cutOutLine, PHOTOROOM_WORDS, photoroomUsable, type PhotoroomState } from './photoroomModel'

export interface PhotoroomCutOutButtonProps {
  state: PhotoroomState
  /** The request is on its way. */
  busy?: boolean
  /** Another request of the same place is running. */
  disabled?: boolean
  onClick: () => void
}

/** "Cut out with Photoroom": enabled only when the key can be used. Nothing is sent before the click. */
export function PhotoroomCutOutButton({ state, busy = false, disabled = false, onClick }: PhotoroomCutOutButtonProps) {
  return (
    <Button
      variant="secondary"
      size="sm"
      icon="wand"
      loading={busy}
      disabled={disabled || !photoroomUsable(state)}
      onClick={onClick}
    >
      {PHOTOROOM_WORDS.cutOut}
    </Button>
  )
}

/** The line that says only this click sends the photograph to Photoroom, or why the button cannot be used. */
export function PhotoroomCutOutLine({ state, className }: { state: PhotoroomState; className?: string }) {
  return <p className={className}>{cutOutLine(state)}</p>
}
