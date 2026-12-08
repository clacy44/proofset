import type { ReactNode } from 'react'
import { cx } from './cx'
import { Icon } from './icons'
import { Spinner } from './Progress'
import './statusbadge.css'

/** The states a campaign, a creative or a check can be in, as a person would say them. */
export type BadgeStatus =
  'approved' | 'inReview' | 'warning' | 'blocked' | 'draft' | 'ready' | 'archived' | 'processing'

/** The word each status shows. A caller can pass its own `label`, but these are the plain defaults. */
export const STATUS_LABELS: Record<BadgeStatus, string> = {
  approved: 'Approved',
  inReview: 'In review',
  warning: 'Warning',
  blocked: 'To fix',
  draft: 'Draft',
  ready: 'Ready to export',
  archived: 'Archived',
  processing: 'Processing'
}

/** Every status, in the order a person meets them. */
export const BADGE_STATUSES = [
  'draft',
  'processing',
  'inReview',
  'warning',
  'blocked',
  'approved',
  'ready',
  'archived'
] as const satisfies readonly BadgeStatus[]

/** The word a badge shows: the caller's label when there is one, else the plain word for the status. */
export function statusBadgeLabel(status: BadgeStatus, label?: string): string {
  const own = label?.trim()
  return own ? own : STATUS_LABELS[status]
}

/** The icon that tells the status apart without colour. */
export type BadgeGlyph = 'check' | 'dot' | 'triangle' | 'square' | 'ring' | 'spinner' | 'dash'

export const STATUS_GLYPHS: Record<BadgeStatus, BadgeGlyph> = {
  approved: 'check',
  inReview: 'dot',
  warning: 'triangle',
  blocked: 'square',
  draft: 'ring',
  ready: 'check',
  archived: 'dash',
  processing: 'spinner'
}

export interface StatusBadgeProps {
  status: BadgeStatus
  /** Replaces the default word ("2 to fix"). */
  label?: ReactNode
  /** md is the badge of a list; lg is the badge of a page header. */
  size?: 'md' | 'lg'
  className?: string
}

/** The small shape that tells a status apart without colour; StatusBadge and the creative-state badge both draw it. */
export function BadgeGlyphMark({ glyph }: { glyph: BadgeGlyph }) {
  switch (glyph) {
    case 'check':
      return <Icon name="check" size={12} strokeWidth={2.4} />
    case 'triangle':
      return <Icon name="warn" size={12} strokeWidth={2.2} />
    case 'spinner':
      return <Spinner size={11} label="" />
    default:
      return <span className={cx('sb-g', 'sb-' + glyph)} aria-hidden="true" />
  }
}

/**
 * A status as a small badge: a colour, an icon and a word, so it reads without any one of them. It is the one
 * way the interface shows the state of a thing.
 */
export function StatusBadge({ status, label, size = 'md', className }: StatusBadgeProps) {
  const text = typeof label === 'string' ? statusBadgeLabel(status, label) : (label ?? STATUS_LABELS[status])
  return (
    <span className={cx('sbadge', 'sb-' + status, size === 'lg' && 'sbadge-lg', className)}>
      <BadgeGlyphMark glyph={STATUS_GLYPHS[status]} />
      <span>{text}</span>
    </span>
  )
}
