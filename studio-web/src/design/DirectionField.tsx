import { Field } from '../ui'
import { LAYOUT_WORDS } from './layoutModel'

/** The one free-text line of the maker: a direction, or (when a design is being revised) what should change. */
export function DirectionField({
  id,
  revising,
  value,
  disabled,
  onChange,
  onEnter
}: {
  id: string
  revising: boolean
  value: string
  disabled: boolean
  onChange: (next: string) => void
  /** Enter was pressed (not while a composition is in progress). */
  onEnter: () => void
}) {
  return (
    <Field
      id={id}
      label={revising ? LAYOUT_WORDS.whatShouldChange : LAYOUT_WORDS.direction}
      optional={!revising}
      value={value}
      placeholder={revising ? LAYOUT_WORDS.reviseHint : LAYOUT_WORDS.directionHint}
      disabled={disabled}
      autoComplete="off"
      onChange={(e) => onChange(e.target.value)}
      onKeyDown={(e) => {
        if (e.key === 'Enter' && !e.nativeEvent.isComposing) {
          e.preventDefault()
          onEnter()
        }
      }}
    />
  )
}
