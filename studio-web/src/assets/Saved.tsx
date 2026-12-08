import { useEffect, useState, type ReactNode } from 'react'
import { Icon } from '../ui'

/** The little "Saved" beside a field's label: shown only after the server has answered, and gone again after a moment. */
export function useSaved(): { mark: ReactNode; flash: () => void } {
  const [count, setCount] = useState(0)
  const [on, setOn] = useState(false)
  useEffect(() => {
    if (count === 0) return
    setOn(true)
    const t = window.setTimeout(() => setOn(false), 2400)
    return () => window.clearTimeout(t)
  }, [count])
  // The live region is always there, so a screen reader hears the word when it appears.
  const mark = (
    <span className="saved" role="status" aria-live="polite">
      {on ? (
        <span key={count} className="saved-in">
          <Icon name="check" size={13} strokeWidth={2.4} />
          Saved
        </span>
      ) : null}
    </span>
  )
  return { mark, flash: () => setCount((n) => n + 1) }
}
