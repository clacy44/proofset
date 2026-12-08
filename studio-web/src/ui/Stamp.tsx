import type { ReactNode } from 'react'
import type { BadgeStatus } from './StatusBadge'
import { StatusBadge } from './StatusBadge'

/** The five kinds of status the ledger used to stamp. */
export type StampKind = 'review' | 'hold' | 'ready' | 'draft' | 'archived'

/** The badge status each stamp kind now shows. */
export const STAMP_STATUS: Record<StampKind, BadgeStatus> = {
  review: 'inReview',
  hold: 'blocked',
  ready: 'ready',
  draft: 'draft',
  archived: 'archived',
}

export interface StampProps {
  kind: StampKind
  /** Replaces the default words. */
  children?: ReactNode
  /** md is the list size; lg is the page header size. */
  size?: 'md' | 'lg'
  /** Ignored: nothing is tilted any more. Kept so existing callers still compile. */
  tilt?: boolean
  className?: string
}

/** @deprecated Use StatusBadge. Kept so screens keep compiling; it renders a StatusBadge. */
export function Stamp({ kind, children, size = 'md', className }: StampProps) {
  return <StatusBadge status={STAMP_STATUS[kind]} label={children} size={size} className={className} />
}
