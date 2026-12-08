import type { Status } from '../api/types'
import type { BadgeStatus } from '../ui'

export interface BadgeLook {
  status: BadgeStatus
  label: string
}

/** One check's outcome as a StatusBadge. (A creative's own state is a StateBadge.) */
export function outcomeBadge(status: Status): BadgeLook {
  switch (status) {
    case 'blocking':
      return { status: 'blocked', label: 'To fix' }
    case 'warning':
      return { status: 'warning', label: 'Warning' }
    case 'notChecked':
      return { status: 'draft', label: 'Not checked' }
    case 'info':
      return { status: 'inReview', label: 'Note' }
    case 'pass':
      return { status: 'ready', label: 'Passed' }
  }
}
