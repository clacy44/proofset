/* Builders for tests. Not imported by any screen, so never part of the build. */
import type { Campaign, CampaignSummary, CampaignView, Counts, HeroState, Matrix, MatrixCell } from '../api/types'

export const counts = (over: Partial<Counts> = {}): Counts => ({
  expected: 8,
  documents: 8,
  failed: 0,
  blocking: 0,
  warnings: 0,
  approved: 0,
  reviewed: 0,
  ...over
})

export function campaign(over: Partial<Campaign> = {}): Campaign {
  return {
    id: 'golden',
    name: 'Golden',
    brandId: 'migasol',
    revision: 1,
    archived: false,
    seeded: false,
    brief: {
      market: { region: 'Mexico', locale: 'es-MX' },
      audience: 'Adults',
      message: 'Make mornings golden',
      translations: { 'es-MX': 'Dale un toque dorado' },
      products: [
        { id: 'pancake', name: 'Pancake Mix', description: 'A carton' },
        { id: 'syrup', name: 'Syrup', description: 'A bottle' }
      ]
    },
    objective: '',
    templateId: 'arch',
    formatIds: ['social-square', 'story'],
    copy: {},
    media: { pancake: { heroAssetId: 'ast_a' }, syrup: { heroAssetId: 'ast_b' } },
    createdAt: '2026-01-01T00:00:00Z',
    updatedAt: '2026-01-02T00:00:00Z',
    ...over
  }
}

export function view(
  over: {
    campaign?: Partial<Campaign>
    counts?: Partial<Counts>
    problems?: string[]
    heroes?: Record<string, HeroState>
    locales?: string[]
  } = {}
): CampaignView {
  const c = campaign(over.campaign)
  return {
    campaign: c,
    status: 'inProduction',
    locales: over.locales ?? ['en', 'es-MX'],
    briefProblems: over.problems ?? [],
    briefIssues: (over.problems ?? []).map((message) => ({ field: 'brief', kind: 'invalid' as const, message })),
    heroes: over.heroes ?? Object.fromEntries(c.brief.products.map((p) => [p.id, 'photo' as const])),
    counts: counts(over.counts)
  }
}

export function cell(over: Partial<MatrixCell> = {}): MatrixCell {
  return {
    key: 'pancake/story/en',
    productId: 'pancake',
    formatId: 'story',
    locale: 'en',
    exists: true,
    approved: false,
    approvalStale: false,
    ...over
  }
}

export const matrix = (cells: MatrixCell[]): Matrix => ({ products: [], formats: [], locales: ['en'], cells })

export function summary(over: Partial<CampaignSummary> = {}): CampaignSummary {
  return {
    id: 'golden',
    name: 'Golden',
    brandId: 'migasol',
    brandName: 'MigaSol',
    status: 'inProduction',
    archived: false,
    seeded: false,
    updatedAt: '2026-01-02T00:00:00Z',
    counts: counts(),
    ...over
  }
}
