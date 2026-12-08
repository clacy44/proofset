import type { NavigateFunction } from 'react-router'
import type { BreadcrumbItem, NavSection, TopBarProps } from '../ui'

export type LibraryPage = NavSection

/** The top bar of a screen outside any campaign: the three places, with the current one marked. */
export function libraryTopBar(
  page: LibraryPage,
  navigate: NavigateFunction,
  breadcrumb?: readonly BreadcrumbItem[]
): Omit<TopBarProps, 'wordmark'> {
  return {
    section: page,
    onNavigate: (to) => navigate(to),
    breadcrumb
  }
}
