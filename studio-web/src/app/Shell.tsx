import type { ReactNode } from 'react'
import { useLocation, useNavigate } from 'react-router'
import { PRODUCT_NAME } from './brand'
import { campaignLead, cx, GuideBand, sectionOfPath, TopBar, type GuideBandProps, type TopBarProps } from '../ui'
import { ActivityButton } from '../activity/ActivityButton'
import { SettingsButton } from './SettingsButton'
import { StorageLine } from './StorageLine'
import { CAMPAIGNS_PATH } from '../shared/paths'
import './shell.css'

export interface AppShellProps {
  /** What the top bar shows beyond the wordmark; the wordmark, the main navigation and their links are filled in. */
  topBar?: Omit<TopBarProps, 'wordmark' | 'homeHref' | 'onHome'>
  /** The "next step" band; leave out on a screen that has no next step to name. */
  guide?: GuideBandProps
  /** The screen. It fills the space under the bars and scrolls itself. */
  children: ReactNode
  className?: string
}

/** The frame of every screen: top bar, optional guide band, and the screen itself. */
export function AppShell({ topBar, guide, children, className }: AppShellProps) {
  const navigate = useNavigate()
  const { pathname } = useLocation()
  // The steps and the campaign belong to the strip under the bar, which is the guide: give them to it.
  const { steps, onStep, campaign, switcherLabel, campaigns, onSelectCampaign, onAllCampaigns, ...bar } = topBar ?? {}
  const onNavigate = (to: string) => navigate(to)
  const hasSteps = !!steps && steps.length > 0
  const strip: GuideBandProps | undefined = hasSteps
    ? {
        ...guide,
        lead: campaignLead({ campaign, switcherLabel, campaigns, onSelectCampaign, onAllCampaigns, onNavigate }),
        steps,
        onStep
      }
    : guide
  return (
    <div className={cx('app', strip && 'app-guided', className)}>
      <TopBar
        wordmark={PRODUCT_NAME}
        homeHref={CAMPAIGNS_PATH}
        onHome={() => navigate(CAMPAIGNS_PATH)}
        section={sectionOfPath(pathname)}
        onNavigate={onNavigate}
        {...bar}
        trailing={
          <>
            <ActivityButton />
            <SettingsButton />
          </>
        }
      />
      {strip ? <GuideBand {...strip} /> : null}
      <main className="main">{children}</main>
      <StorageLine />
    </div>
  )
}
