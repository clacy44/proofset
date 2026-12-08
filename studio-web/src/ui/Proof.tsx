import type { KeyboardEvent, ReactNode } from 'react'
import { CREATIVE_STATES, type CreativeStateKey } from '../shared/creativeState'
import { cx } from './cx'
import { Icon } from './icons'
import { BadgeGlyphMark } from './StatusBadge'
import './proof.css'

/** Width over height, or the pair of pixel sizes it comes from. */
export type Aspect = number | { width: number; height: number }

export function aspectRatio(a: Aspect): number {
  return typeof a === 'number' ? a : a.width / a.height
}

export interface ProofFrameProps {
  /** The true aspect ratio of what the frame holds: the artwork is never stretched or cropped to fit. */
  aspect: Aspect
  /** Pixel width of the artwork (the sheet adds its margin). Leave out to fill the parent. */
  artWidth?: number
  /** The artwork: an image, or any element that fills its box. */
  children?: ReactNode
  /** The caption under the preview: usually a Slug. */
  slug?: ReactNode
  /** @deprecated Crop marks are gone from the design; accepted so existing callers compile, and ignored. */
  marks?: boolean
  /** The preview is chosen: an ink ring around the frame. */
  selected?: boolean
  /** Nothing to show yet: a dashed box with a label instead of the artwork. */
  ghost?: boolean
  /** What the ghost says ("Not created", "No hero"). */
  ghostLabel?: ReactNode
  /** An action inside a ghost: a Button. */
  ghostAction?: ReactNode
  /** Makes the whole sheet a button. */
  onSelect?: () => void
  /** Names the sheet when it is a button. */
  label?: string
  className?: string
}

/** The space between the preview and the edge of its frame, in pixels. */
export const FRAME_PAD = 6

/**
 * A creative preview with its caption beneath: the artwork under a soft shadow, held at its true aspect ratio.
 * Choosing it puts a 2 px ink outline round the artwork and a warm wash behind the frame.
 */
export function ProofFrame({
  aspect,
  artWidth,
  children,
  slug,
  selected,
  ghost,
  ghostLabel,
  ghostAction,
  onSelect,
  label,
  className
}: ProofFrameProps) {
  const interactive = onSelect !== undefined
  const onKey = (e: KeyboardEvent<HTMLElement>) => {
    if (e.target !== e.currentTarget) return
    if (e.key === 'Enter' || e.key === ' ') {
      e.preventDefault()
      onSelect?.()
    }
  }
  return (
    <figure
      className={cx('proof', selected && 'sel', interactive && 'proof-i', ghost && 'proof-ghost', className)}
      style={artWidth === undefined ? undefined : { width: artWidth + 2 * FRAME_PAD }}
      {...(interactive
        ? {
            role: 'button',
            tabIndex: 0,
            'aria-pressed': selected ?? false,
            'aria-label': label,
            onClick: onSelect,
            onKeyDown: onKey
          }
        : {})}
    >
      <div className="proof-sheet">
        <div className="proof-art-wrap">
          {ghost ? (
            <div className="proof-art proof-art-ghost" style={{ aspectRatio: String(aspectRatio(aspect)) }}>
              <div className="proof-ghost-in">
                {ghostLabel ? <b>{ghostLabel}</b> : null}
                {ghostAction}
              </div>
            </div>
          ) : (
            <div className="proof-art" style={{ aspectRatio: String(aspectRatio(aspect)) }}>
              {children}
            </div>
          )}
        </div>
        {slug ? <figcaption className="proof-slug">{slug}</figcaption> : null}
      </div>
    </figure>
  )
}

/** How a check, an approval or a wait reads in a caption. */
export type MarkTone = 'pass' | 'info' | 'notChecked' | 'warning' | 'blocking' | 'approved' | 'pending'

export interface StatusMarkProps {
  tone: MarkTone
  /**
   * A creative's state. The mark then draws the shape and colour that state has everywhere (CREATIVE_STATES: the same glyph the review
   * list and the creatives pane draw), and `tone` is ignored. One state, one mark.
   */
  state?: CreativeStateKey
  /** The words: "3 checks passed", "1 blocked". */
  children?: ReactNode
  className?: string
}

/**
 * A status told by shape and word, not by colour alone: a tick for what passed or was approved, a ring
 * for what waits, a hollow ring for what was not checked, a triangle for a warning, a filled square for a
 * blocking issue.
 */
export function StatusMark({ tone, state, children, className }: StatusMarkProps) {
  if (state) {
    const spec = CREATIVE_STATES[state]
    return (
      <span className={cx('mark', 'mark-state', 'mark-' + spec.tone, className)} data-state={state}>
        <BadgeGlyphMark glyph={spec.icon} />
        {children ? <span className="mark-tt">{children}</span> : null}
      </span>
    )
  }
  return (
    <span className={cx('mark', 'mark-' + tone, className)}>
      {tone === 'pass' || tone === 'approved' ? (
        <Icon name="check" size={12} strokeWidth={2} />
      ) : tone === 'warning' ? (
        <Icon name="warn" size={12} strokeWidth={2} />
      ) : tone === 'blocking' ? (
        <span className="sq" aria-hidden="true" />
      ) : (
        <span className="ring" aria-hidden="true" />
      )}
      {children ? <span className="mark-tt">{children}</span> : null}
    </span>
  )
}

export interface SlugProps {
  /** The format or file name. */
  name: string
  /** "1080x1080", or a file's kind and size. */
  size?: string
  /** A status line: a StatusMark, or plain words. */
  status?: ReactNode
  /** format: the name in bold with its pixel size in mono; file: a file name over a note. */
  variant?: 'format' | 'file'
  /** Second line of a file slug. */
  note?: ReactNode
  className?: string
}

/** The plain caption under a preview: what it is, its size, how it checks out. */
export function Slug({ name, size, status, variant = 'format', note, className }: SlugProps) {
  if (variant === 'file') {
    return (
      <span className={cx('slug slug-file', className)}>
        <b title={name}>{name}</b>
        {note ? <small>{note}</small> : null}
      </span>
    )
  }
  return (
    <span className={cx('slug', className)}>
      <span className="r1">
        <span className="nm">{name}</span>
        {size ? <span className="sz">{size}</span> : null}
      </span>
      {status ? <span className="slug-status">{status}</span> : null}
    </span>
  )
}
