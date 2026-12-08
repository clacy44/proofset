import { CREATIVE_STATES, creativeStateCount, type CreativeStateKey } from './creativeState'
import { BadgeGlyphMark, cx } from '../ui'
import './StateBadge.css'

export interface StateBadgeProps {
  state: CreativeStateKey
  /** A count that belongs with the word ("3 To fix"). The word, the shape and the colour stay the state's own: nothing else can be put in the badge. */
  count?: number
  /** md is the badge of a list; lg is the badge of a page header. */
  size?: 'md' | 'lg'
  className?: string
}

/** A creative's state as a small badge: a colour, a shape and the one word every screen uses for it. */
export function StateBadge({ state, count, size = 'md', className }: StateBadgeProps) {
  const spec = CREATIVE_STATES[state]
  return (
    <span
      className={cx('sbadge', 'st-' + spec.key, 'st-' + spec.tone, size === 'lg' && 'sbadge-lg', className)}
      title={spec.meaning}
    >
      <BadgeGlyphMark glyph={spec.icon} />
      <span>{count === undefined ? spec.label : creativeStateCount(state, count)}</span>
    </span>
  )
}
