import { lazy, Suspense, type ReactNode } from 'react'
import { Navigate, redirect, useLocation, type RouteObject } from 'react-router'
import { CampaignPage } from '../campaign-page/CampaignPage'
import { CampaignsPage } from '../campaigns/CampaignsPage'
import { NewCampaignPage } from '../campaign-page/NewCampaignPage'
import { NotFound } from './NotFound'
import { Spinner } from '../ui'
import { campaignPath } from '../shared/paths'

/*
 * The big screens load when they are opened, one chunk each: the editor, generation, review, export,
 * the brand kit, the asset library and the style guide. The campaign list and the campaign page, where people arrive, stay in the
 * first chunk.
 */
const AssetsRoute = lazy(() => import('../assets/AssetsRoute').then((m) => ({ default: m.AssetsRoute })))
const BrandPage = lazy(() => import('../brand/BrandPage').then((m) => ({ default: m.BrandPage })))
const EditorRoute = lazy(() => import('../editor/EditorRoute').then((m) => ({ default: m.EditorRoute })))
const ExportRoute = lazy(() => import('../export/ExportPage').then((m) => ({ default: m.ExportRoute })))
const GenerationRoute = lazy(() => import('../pictures/GenerationPage').then((m) => ({ default: m.GenerationRoute })))
const ReviewRoute = lazy(() => import('../review/ReviewPage').then((m) => ({ default: m.ReviewRoute })))
const DevUi = lazy(() => import('../styleguide/DevUi').then((m) => ({ default: m.DevUi })))

/** The waiting state while a screen's chunk arrives: the studio's own spinner. */
function Loading({ children }: { children: ReactNode }) {
  return (
    <Suspense
      fallback={
        <div className="frame-wait screen-wait">
          <Spinner size={22} label="Opening the screen" />
        </div>
      }
    >
      {children}
    </Suspense>
  )
}

/** Any address that matches no screen. */
function Missing() {
  const { pathname } = useLocation()
  return <NotFound missing={pathname} />
}

export const routes: RouteObject[] = [
  { path: '/', element: <Navigate to="/campaigns" replace /> },
  { path: '/campaigns', element: <CampaignsPage /> },
  { path: '/campaigns/new', element: <NewCampaignPage /> },
  { path: '/campaigns/:campaignId', element: <CampaignPage /> },
  {
    path: '/campaigns/:campaignId/assets',
    element: (
      <Loading>
        <AssetsRoute />
      </Loading>
    )
  },
  {
    path: '/campaigns/:campaignId/editor/:productId/:formatId/:locale',
    element: (
      <Loading>
        <EditorRoute />
      </Loading>
    )
  },
  // The address the creatives page had before the campaign page took over its work: an old link opens the campaign page.
  { path: '/campaigns/:campaignId/matrix', loader: ({ params }) => redirect(campaignPath(params.campaignId ?? '')) },
  {
    path: '/campaigns/:campaignId/export',
    element: (
      <Loading>
        <ExportRoute />
      </Loading>
    )
  },
  {
    path: '/campaigns/:campaignId/generate',
    element: (
      <Loading>
        <GenerationRoute />
      </Loading>
    )
  },
  {
    path: '/campaigns/:campaignId/review',
    element: (
      <Loading>
        <ReviewRoute />
      </Loading>
    )
  },
  {
    path: '/assets',
    element: (
      <Loading>
        <AssetsRoute />
      </Loading>
    )
  },
  {
    path: '/brands',
    element: (
      <Loading>
        <BrandPage />
      </Loading>
    )
  },
  {
    path: '/brands/:brandId',
    element: (
      <Loading>
        <BrandPage />
      </Loading>
    )
  },
  {
    path: '/dev/ui',
    element: (
      <Loading>
        <DevUi />
      </Loading>
    )
  },
  { path: '*', element: <Missing /> }
]
