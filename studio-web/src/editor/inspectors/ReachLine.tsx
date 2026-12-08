import { useEffect, useRef, useState, type RefObject } from 'react'
import { Link } from 'react-router'
import type { Layer } from '../../api/types'
import { buttonClass } from '../../ui'
import { useEditorEnv } from '../context'
import { briefHref, reachOf } from './reach'
import { picturesPath } from '../../shared/paths'

/** How long "Reverted" stays in the status line. */
const SAID_MS = 2000

/**
 * One quiet line under the words or the picture that came from the campaign: an edit made here is for this size only,
 * and a link opens the campaign where it is edited for every size. A layer that was edited here says so and offers to
 * put the campaign's words or picture back (the studio does it, as one undo step).
 *
 * The logo's version is chosen here and nowhere else: its line shows only once it was edited, with Revert and no link.
 *
 * Revert removes itself from the page, so a keyboard user's place would fall to the page: when Revert had the focus (a click
 * does not leave it there: the editor gives the keys back to itself after a pointer press), the focus goes to "Edit for all sizes" (or, for the logo, to `focusTo`, the control that was edited), and a status line
 * for screen readers says "Reverted" for two seconds.
 */
export function ReachLine({
  layer,
  focusTo
}: {
  layer: Layer
  /** Where the focus goes after Revert when there is no "Edit for all sizes" link. */ focusTo?: RefObject<HTMLElement | null>
}) {
  const { ref, session } = useEditorEnv()
  const all = useRef<HTMLAnchorElement>(null)
  const [said, setSaid] = useState(false)
  const timer = useRef<ReturnType<typeof setTimeout> | undefined>(undefined)
  useEffect(() => () => clearTimeout(timer.current), [])
  const reach = reachOf(layer, session.savedLayer(layer.id))
  if (!reach) return null
  const href =
    reach.link === 'hero'
      ? picturesPath(ref.campaignId, ref.productId)
      : briefHref(ref.campaignId, reach.link, ref.locale)
  const revert = (button: HTMLButtonElement) => {
    const hadFocus = document.activeElement === button
    session.resetToCampaign(layer.id, [reach.property])
    setSaid(true)
    clearTimeout(timer.current)
    timer.current = setTimeout(() => setSaid(false), SAID_MS)
    // The button is gone on the next render: the focus must be somewhere that stays.
    if (hadFocus) requestAnimationFrame(() => (all.current ?? focusTo?.current)?.focus())
  }
  // The status line is always there, so that a screen reader has a live region to hear the change in.
  const status = (
    <span className="sr-only" role="status">
      {said ? 'Reverted' : ''}
    </span>
  )
  if (!reach.offerAll && !reach.edited) return status
  return (
    <>
      <p className="ed-reach" data-edited={reach.edited || undefined}>
        <span className="ed-reach-lead">
          <span className="ed-reach-state">{reach.edited ? 'Edited here' : 'This size only'}</span>
          {reach.edited ? (
            <button
              type="button"
              className={buttonClass({ variant: 'quiet', size: 'sm' }, 'ed-reach-revert')}
              onClick={(e) => revert(e.currentTarget)}
            >
              Revert
            </button>
          ) : null}
        </span>
        {reach.offerAll ? (
          <Link ref={all} className={buttonClass({ variant: 'quiet', size: 'sm' }, 'ed-reach-all')} to={href}>
            Edit for all sizes
          </Link>
        ) : null}
      </p>
      {status}
    </>
  )
}
