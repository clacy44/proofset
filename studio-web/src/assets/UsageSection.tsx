import { Link } from 'react-router'
import type { Dependent } from '../api/types'
import { languageName } from '../shared/languages'
import { Disclosure, GroupedList, ListRow } from '../ui'
import {
  creativeCount,
  groupUsage,
  languageMarks,
  languagesOf,
  roleWord,
  sizesOf,
  usageTitle,
  type UsedCreative
} from './library'
import { campaignPath, editorPathOfKey } from '../shared/paths'

export interface UsageSectionProps {
  dependents: readonly Dependent[]
  loading: boolean
  error?: string
}

/**
 * Where a picture is used, one row to a campaign and product ("Summer Refresh · Sea Salt Bar", its role, Open) with the
 * creatives behind a disclosure: one row to a size, and a size made in one language opens that creative in the editor, a size made
 * in several shows a small mark for each language, each opening its own. The page only arranges the fields the server sends.
 */
export function UsageSection({ dependents, loading, error }: UsageSectionProps) {
  if (loading) {
    return (
      <section className="ad-used" aria-label="Used in">
        <h3 className="ad-h">Used in</h3>
        <p className="ad-quiet">Looking&hellip;</p>
      </section>
    )
  }
  if (error) {
    return (
      <section className="ad-used" aria-label="Used in">
        <h3 className="ad-h">Used in</h3>
        <p className="hint hint-error">{error}</p>
      </section>
    )
  }
  if (dependents.length === 0) {
    return (
      <section className="ad-used" aria-label="Used in">
        <h3 className="ad-h">Used in</h3>
        <GroupedList label="Used in">
          <ListRow title="Not used anywhere" />
        </GroupedList>
      </section>
    )
  }
  const { groups, brands } = groupUsage(dependents)
  return (
    <section className="ad-used" aria-label="Used in">
      <h3 className="ad-h">Used in</h3>
      {groups.map((g) => {
        const title = usageTitle(g)
        return (
          <GroupedList key={g.id} label={title}>
            <ListRow title={title} secondary={roleWord(g)} href={campaignPath(g.campaignId)} trailing="Open" />
            {g.creatives.length > 0 ? (
              <Disclosure
                title={creativeCount(g.creatives.length)}
                secondary={languagesOf(g.creatives) || undefined}
                className="ad-sizes"
              >
                <SizeRows campaignId={g.campaignId} creatives={g.creatives} />
              </Disclosure>
            ) : null}
          </GroupedList>
        )
      })}
      {brands.length > 0 ? (
        <GroupedList label="Brand kits">
          {brands.map((b) => (
            <ListRow
              key={b.brandId + b.role}
              title={b.brandName}
              secondary={b.role === 'brandLogo' ? 'Logo' : 'Packaging photo'}
              href={'/brands/' + encodeURIComponent(b.brandId)}
              trailing="Open"
            />
          ))}
        </GroupedList>
      ) : null}
    </section>
  )
}

/** One row to a size. One language: the row opens that creative. Several: the row is a label and each language's mark opens its creative. */
function SizeRows({ campaignId, creatives }: { campaignId: string; creatives: readonly UsedCreative[] }) {
  const marks = languageMarks(creatives)
  return (
    <>
      {sizesOf(creatives).map((size) => {
        const title = size.formatName ?? 'Removed size'
        const only = size.creatives.length === 1 ? size.creatives[0]! : undefined
        if (only)
          return (
            <ListRow
              key={size.id}
              title={title}
              trailing={only.locale ? languageName(only.locale) : undefined}
              href={editorPathOfKey(campaignId, only.key)}
            />
          )
        return (
          <ListRow
            key={size.id}
            title={title}
            trailing={
              <span className="ad-langs">
                {size.creatives.map((c) => (
                  <Link
                    key={c.key}
                    to={editorPathOfKey(campaignId, c.key)}
                    aria-label={title + ', ' + (c.locale ? languageName(c.locale) : 'creative')}
                  >
                    {(c.locale && marks.get(c.locale)) || 'Open'}
                  </Link>
                ))}
              </span>
            }
          />
        )
      })}
    </>
  )
}
