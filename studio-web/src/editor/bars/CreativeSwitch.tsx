import { useNavigate } from 'react-router'
import type { CampaignView, Matrix } from '../../api/types'
import type { CreativeRef } from '../../api/http'
import { languageName } from '../../shared/languages'
import { MenuButton, type MenuItem } from '../../ui'
import { languageTag } from './languageTag'
import { SizeControl } from './SizeMenu'
import { editorPath } from '../../shared/paths'

export interface FormatBarProps {
  creative: CreativeRef
  matrix: Matrix | undefined
  campaign: CampaignView
}

function useGo(creative: CreativeRef) {
  const navigate = useNavigate()
  return (next: Partial<CreativeRef>) => {
    const to = { ...creative, ...next }
    navigate(editorPath(to.campaignId, to))
  }
}

/**
 * One of the two menus at the right of the top row: the name of what is open, a chevron, and the others in a menu. The full name is
 * the button's accessible name and the text's title; `short` is what a narrow stage head shows in its place (editor.css decides which).
 */
function PickMenu({
  kind,
  items,
  now,
  short,
  className
}: {
  kind: string
  items: readonly MenuItem[]
  now: string
  short?: string
  className: string
}) {
  return (
    <MenuButton label={kind + ': ' + now} trigger="button" align="end" className={'ed-pick ' + className} items={items}>
      <span className="ed-pick-text" title={now}>
        {short === undefined ? (
          now
        ) : (
          <>
            <span className="ed-pick-full">{now}</span>
            <span className="ed-pick-short" aria-hidden="true">
              {short}
            </span>
          </>
        )}
      </span>
    </MenuButton>
  )
}

/** Choosing another product opens that product's creative of the same size and language. Not shown for a campaign with one product. */
export function ProductPicker({ creative, matrix, campaign }: FormatBarProps) {
  const go = useGo(creative)
  const products = matrix?.products ?? campaign.campaign.brief.products
  if (products.length < 2) return null
  const items = products.map((p) => ({
    label: p.name,
    checked: p.id === creative.productId,
    onSelect: () => go({ productId: p.id })
  }))
  const now = products.find((p) => p.id === creative.productId)?.name ?? creative.productId
  return <PickMenu kind="Product" now={now} items={items} className="ed-product" />
}

/** The languages of the campaign, any number of them. Not shown for a campaign with one language. */
export function LanguageSwitch({ creative, matrix, campaign }: FormatBarProps) {
  const go = useGo(creative)
  const locales = matrix?.locales ?? campaign.locales
  if (locales.length < 2) return null
  const items = locales.map((l) => ({
    label: languageName(l),
    checked: l === creative.locale,
    onSelect: () => go({ locale: l })
  }))
  return (
    <PickMenu
      kind="Language"
      now={languageName(creative.locale)}
      short={languageTag(creative.locale)}
      items={items}
      className="ed-language"
    />
  )
}

/**
 * The size of the creative that is open: every size of the campaign grouped as the formats are, and the arrows to the one
 * before and after. A size that has not been created yet is marked, and opening it says so.
 */
export function SizeSwitch({ creative, matrix }: FormatBarProps) {
  const go = useGo(creative)
  const cells = matrix?.cells ?? []
  const exists = (formatId: string) =>
    cells.find((c) => c.productId === creative.productId && c.formatId === formatId && c.locale === creative.locale)
      ?.exists ?? false
  return (
    <SizeControl
      formats={matrix?.formats ?? []}
      currentId={creative.formatId}
      exists={exists}
      onPick={(formatId) => go({ formatId })}
    />
  )
}
