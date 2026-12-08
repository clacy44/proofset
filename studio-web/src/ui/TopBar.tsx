import { useEffect, useId, useRef, useState, type ReactNode } from 'react'
import { Breadcrumb, type BreadcrumbItem } from './Breadcrumb'
import { GuideBand } from './GuideBand'
import { Button } from './Button'
import { cx } from './cx'
import { Icon } from './icons'
import { stepStateWord, stepTabLabel, type StepInfo, type StepState } from './Stages'
import './topbar.css'

export { stepStateWord, stepTabLabel, type StepInfo, type StepState }

/** The three places everything lives, always one click away. */
export type NavSection = 'campaigns' | 'brands' | 'assets'

export const PRIMARY_NAV: readonly { key: NavSection; label: string; to: string }[] = [
  { key: 'campaigns', label: 'Campaigns', to: '/campaigns' },
  { key: 'brands', label: 'Brand kits', to: '/brands' },
  { key: 'assets', label: 'Asset library', to: '/assets' }
]

/** Which primary item a path belongs to. Everything inside a campaign, asset step included, belongs to Campaigns. */
export function sectionOfPath(pathname: string): NavSection | undefined {
  if (pathname === '/brands' || pathname.startsWith('/brands/')) return 'brands'
  if (pathname === '/assets' || pathname.startsWith('/assets/')) return 'assets'
  if (pathname === '/campaigns' || pathname.startsWith('/campaigns/')) return 'campaigns'
  return undefined
}

export interface CampaignChoice {
  id: string
  name: string
  /** A line under the name: "MigaSol - Mexico - 40 creatives". */
  caption?: string
  /** A small boxed word at the right: "Open", "Ready", "Draft". */
  badge?: string
  /** The badge is filled ink: this is the campaign you are in. */
  badgeAccent?: boolean
  /** A round thumbnail: an image or an Icon. */
  thumb?: ReactNode
}

export interface ExportAction {
  label?: string
  disabled?: boolean
  /** Why it is disabled, shown to assistive technology and as a tooltip. */
  reason?: string
  onClick: () => void
}

export interface TopBarProps {
  /** The product's name, set in Bricolage Grotesque. */
  wordmark: string
  /** Makes the wordmark a link. */
  homeHref?: string
  onHome?: () => void
  /** The campaign you are in. It shows in the breadcrumb, where it opens the campaign switcher. */
  campaign?: { name: string; caption?: string }
  /** Which primary item is current ("Campaigns", "Brand kits", "Asset library"). */
  section?: NavSection
  /** Called with the path of a primary item. Without it the items are plain links. */
  onNavigate?: (to: string) => void
  /** Replaces the default breadcrumb ("Campaigns / <campaign>"). */
  breadcrumb?: readonly BreadcrumbItem[]
  /** Small caption above the campaign's name. */
  switcherLabel?: string
  campaigns?: readonly CampaignChoice[]
  onSelectCampaign?: (id: string) => void
  /** The last item of the switcher: "All campaigns". Also the first crumb's action. */
  onAllCampaigns?: () => void
  /** The five-step path with its real state. */
  steps?: readonly StepInfo[]
  onStep?: (key: string) => void
  /** A line under the bar on a screen that has no steps: a title and a note. Hidden when it only repeats the current item. */
  crumb?: { title: string; note?: string }
  /** Counters at the right of the second row: <b>40</b> creatives and <b>0</b> flags. */
  tally?: ReactNode
  /** The Export button. Leave out to hide it. */
  exportAction?: ExportAction
  /** At the far right of the bar, after Export: the frame's own controls (the Settings button). */
  trailing?: ReactNode
}

function Switcher({
  campaign,
  label,
  campaigns,
  onSelect,
  onAll
}: {
  campaign: { name: string; caption?: string }
  label: string
  campaigns: readonly CampaignChoice[]
  onSelect?: (id: string) => void
  onAll?: () => void
}) {
  const [open, setOpen] = useState(false)
  const root = useRef<HTMLDivElement>(null)
  const menuId = useId()
  useEffect(() => {
    if (!open) return
    const onDown = (e: PointerEvent) => {
      if (root.current && !root.current.contains(e.target as Node)) setOpen(false)
    }
    const onKey = (e: KeyboardEvent) => {
      if (e.key === 'Escape') setOpen(false)
    }
    document.addEventListener('pointerdown', onDown)
    document.addEventListener('keydown', onKey)
    return () => {
      document.removeEventListener('pointerdown', onDown)
      document.removeEventListener('keydown', onKey)
    }
  }, [open])
  return (
    <div className="camp" ref={root}>
      <button
        type="button"
        aria-haspopup="menu"
        aria-expanded={open}
        aria-controls={menuId}
        aria-label={label + ': ' + campaign.name + '. Switch'}
        onClick={() => setOpen((o) => !o)}
      >
        <b>{campaign.name}</b>
        <Icon name="chev" size={14} />
      </button>
      {open ? (
        <div className="menu" id={menuId} role="menu">
          {campaigns.map((c) => (
            <button
              key={c.id}
              type="button"
              role="menuitem"
              className="menu-i"
              onClick={() => {
                setOpen(false)
                onSelect?.(c.id)
              }}
            >
              <span className="th">{c.thumb}</span>
              <span>
                <b>{c.name}</b>
                {c.caption ? <small>{c.caption}</small> : null}
              </span>
              {c.badge ? <span className={cx('pill', c.badgeAccent && 'vm')}>{c.badge}</span> : <span />}
            </button>
          ))}
          {onAll ? (
            <button
              type="button"
              role="menuitem"
              className="menu-i menu-all"
              onClick={() => {
                setOpen(false)
                onAll()
              }}
            >
              <span className="th">
                <Icon name="grid" />
              </span>
              <span>
                <b>All campaigns</b>
                <small>See every campaign</small>
              </span>
              <span />
            </button>
          ) : null}
        </div>
      ) : null}
    </div>
  )
}

/** The left of the campaign strip: the campaign's name. */
export function campaignLead(
  props: Pick<
    TopBarProps,
    'campaign' | 'switcherLabel' | 'campaigns' | 'onSelectCampaign' | 'onAllCampaigns' | 'onNavigate'
  >
): ReactNode {
  const { campaign, switcherLabel = 'Campaign', campaigns = [], onSelectCampaign, onAllCampaigns } = props
  if (!campaign) return null
  // Inside the strip only the campaign's name shows: the top bar's Campaigns link is the way back. Given a list of
  // other campaigns, the name opens the switcher.
  if (campaigns.length === 0)
    return (
      <b className="g-name" title={campaign.name}>
        {campaign.name}
      </b>
    )
  return (
    <Switcher
      campaign={campaign}
      label={switcherLabel}
      campaigns={campaigns}
      onSelect={onSelectCampaign}
      onAll={onAllCampaigns}
    />
  )
}

/**
 * The top bar: the product and its three places, plain text, the current one in ink. The counters and the Export
 * button sit at the right. A screen with steps gets the campaign strip beneath it (AppShell passes the steps on to
 * the GuideBand, so a screen never shows two).
 */
export function TopBar({
  wordmark,
  homeHref,
  onHome,
  campaign,
  section,
  onNavigate,
  breadcrumb,
  switcherLabel,
  campaigns,
  onSelectCampaign,
  onAllCampaigns,
  steps,
  onStep,
  crumb,
  tally,
  exportAction,
  trailing
}: TopBarProps) {
  const mark = (
    <>
      <Icon name="target" size={22} strokeWidth={1.5} />
      {wordmark}
    </>
  )
  const hasSteps = !!steps && steps.length > 0
  const sectionLabel = PRIMARY_NAV.find((n) => n.key === section)?.label
  const crumbRedundant = !!crumb && !crumb.note && crumb.title === sectionLabel
  const crumbs: readonly BreadcrumbItem[] | undefined =
    breadcrumb ?? (!hasSteps && crumb && !crumbRedundant ? [{ label: crumb.title }] : undefined)
  return (
    <header className="top">
      <div className="top-main">
        {homeHref !== undefined || onHome ? (
          <a
            className="brand"
            href={homeHref ?? '/'}
            aria-label={wordmark + ', all campaigns'}
            onClick={(e) => {
              if (onHome) {
                e.preventDefault()
                onHome()
              }
            }}
          >
            {mark}
          </a>
        ) : (
          <span className="brand">{mark}</span>
        )}
        <nav className="mainnav" aria-label="Main">
          {PRIMARY_NAV.map((n) => (
            <a
              key={n.key}
              href={n.to}
              className={cx('pn', section === n.key && 'on')}
              aria-current={section === n.key ? 'page' : undefined}
              onClick={(e) => {
                if (onNavigate) {
                  e.preventDefault()
                  onNavigate(n.to)
                }
              }}
            >
              {n.label}
            </a>
          ))}
        </nav>
        <div className="top-r">
          {tally ? <div className="tally">{tally}</div> : null}
          {exportAction ? (
            <Button
              variant="secondary"
              icon="down"
              disabled={exportAction.disabled}
              title={exportAction.disabled ? exportAction.reason : undefined}
              onClick={exportAction.onClick}
            >
              {exportAction.label ?? 'Export'}
            </Button>
          ) : null}
          {trailing}
        </div>
      </div>
      {crumbs || (!hasSteps && crumb?.note) ? (
        <div className="top-sub">
          {crumbs ? <Breadcrumb items={crumbs} /> : null}
          {!hasSteps && crumb?.note ? <span className="crumb-note">{crumb.note}</span> : null}
        </div>
      ) : null}
      {hasSteps ? (
        <GuideBand
          lead={campaignLead({ campaign, switcherLabel, campaigns, onSelectCampaign, onAllCampaigns, onNavigate })}
          steps={steps}
          onStep={onStep}
        />
      ) : null}
    </header>
  )
}
