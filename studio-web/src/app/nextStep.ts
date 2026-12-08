/*
 * The "next step" band: the one thing to do next in a campaign, computed from what the server reports about it.
 * Pure functions: nothing here fetches or renders. A sentence appears only when the data gives a basis for it.
 */
import { staleBecause } from '../review/reviewModel'
import { briefPath, picturesPath } from '../shared/paths'
import { plural, shortName } from '../shared/text'
import { basics, needCount, productsWithHero, stepAddress, type CampaignFacts, type StepKey } from './steps'

export interface NextAction {
  label: string
  /** The label while the person is already on the screen the action points to ("Show me"); the same as `label` when absent. */
  hereLabel?: string
  /** Where the button goes. */
  to?: string
  /**
   * Or the creating of creatives: what it does depends on the campaign and the page (createDoes in jobs/createFlow.ts).
   * "Create creatives" goes to the campaign page and starts the production there; "Create missing" builds the missing ones in place.
   */
  run?: 'create'
  /** It does something on the screen it points to (it opens the field to fix), so the band keeps the button there. */
  here?: true
}

export interface NextStep {
  /** 1 to 5: which step of the path this belongs to. */
  step: number
  title: string
  why?: string
  action?: NextAction
  done?: boolean
  /**
   * The address of the screen where this work is done. On that screen the band shows the progress and no button,
   * unless the action is marked `here`: the screen itself has the controls.
   */
  page: string
}

/** The one thing to do next, or undefined when the data gives no basis for saying anything. */
export function nextStep(f: CampaignFacts): NextStep | undefined {
  const b = basics(f)
  const id = f.view.campaign.id
  const missing = productsWithHero(f.view, 'none')
  const standIns = productsWithHero(f.view, 'standIn')
  const failure = f.matrix?.cells.find((c) => c.failure)?.failure
  const page = (step: StepKey) => stepAddress(id, step)

  if (b.problems > 0) {
    return {
      step: 1,
      title: 'Complete the brief',
      why: f.view.briefProblems[0],
      action: { label: 'Open the brief', hereLabel: 'Show me', to: briefPath(id, 'problem'), here: true },
      page: page('brief')
    }
  }
  if (missing.length > 0) {
    const [first] = missing
    const one = missing.length === 1
    return {
      step: 2,
      title: one
        ? 'Add a picture for ' + shortName(first.name)
        : 'Add pictures for ' + plural(missing.length, 'product'),
      why: 'A product with no picture is made without one.',
      action: { label: one ? 'Add picture' : 'Add pictures', to: picturesPath(id, one ? first.id : undefined) },
      page: page('assets')
    }
  }
  // A stand-in the person chose is a picture: with no creative yet the next step is to create them (ruling G1); replacing it
  // is offered once creatives exist, because those are what a stand-in holds back.
  if (standIns.length > 0 && b.documents > 0) {
    const [first] = standIns
    const one = standIns.length === 1
    return {
      step: 2,
      title: one
        ? 'Replace stand-in picture for ' + shortName(first.name)
        : 'Replace ' + plural(standIns.length, 'stand-in picture'),
      why: 'A creative that uses a stand-in picture cannot be approved.',
      action: { label: one ? 'Replace picture' : 'Replace pictures', to: picturesPath(id, one ? first.id : undefined) },
      page: page('assets')
    }
  }
  if (b.documents + b.failed < b.expected) {
    const n = b.expected - b.documents - b.failed
    return {
      step: 3,
      title:
        b.documents === 0
          ? 'Create the ' + plural(b.expected, 'creative')
          : 'Create the ' + plural(n, 'missing creative'),
      action: { label: b.documents === 0 ? 'Create creatives' : 'Create missing', run: 'create' },
      page: page('design')
    }
  }
  if (b.failed > 0) {
    return {
      step: 3,
      title: plural(b.failed, 'creative') + ' could not be laid out',
      why: failure?.reason,
      action: { label: 'See what does not fit', to: page('design') },
      page: page('design')
    }
  }
  if (b.blocking > 0) {
    return {
      step: 4,
      title: 'Fix ' + plural(b.blocking, 'creative') + ' in Review',
      why: 'A creative that is to fix cannot be approved yet.',
      action: { label: 'Fix in review', to: page('review') },
      page: page('review')
    }
  }
  if (b.stale && b.stale.total > 0 && b.approved < b.expected) {
    // The studio says why each review stopped counting: the reason is its own, not worked out here. The number is the tally's: creatives
    // never reviewed need one too, so "again" is said only when every one of them had a review.
    const n = Math.max(b.stale.total, needCount(b))
    return {
      step: 4,
      title: 'Review ' + plural(n, 'creative') + (n === b.stale.total ? ' again' : ''),
      why:
        'Needs review: ' +
        staleBecause(b.stale) +
        ' since ' +
        (b.stale.total === 1 ? 'its' : 'their') +
        ' review, so ' +
        (b.stale.total === 1 ? 'it' : 'they') +
        ' cannot be approved yet.',
      action: { label: 'Review creatives', to: page('review') },
      page: page('review')
    }
  }
  if (b.reviewed === 0) {
    return {
      step: 4,
      title: 'Review the ' + plural(b.documents, 'creative'),
      action: { label: 'Review creatives', to: page('review') },
      page: page('review')
    }
  }
  if (b.reviewed < b.documents && b.approved < b.expected) {
    const n = b.documents - b.reviewed
    return {
      step: 4,
      title: 'Review ' + plural(n, 'creative') + ' again',
      why:
        n === 1
          ? 'Its review no longer counts, so it cannot be approved yet.'
          : 'Their reviews no longer count, so they cannot be approved yet.',
      action: { label: 'Review creatives', to: page('review') },
      page: page('review')
    }
  }
  if (b.approved < b.expected) {
    return {
      step: 4,
      title: 'Approve the ' + (b.approved === 0 ? '' : 'remaining ') + plural(b.expected - b.approved, 'creative'),
      why:
        b.warnings > 0
          ? plural(b.warnings, 'creative') + (b.warnings === 1 ? ' has' : ' have') + ' a warning to read first.'
          : undefined,
      action: { label: 'Approve creatives', to: page('review') },
      page: page('review')
    }
  }
  if (b.exports === 0) {
    return {
      step: 5,
      title: 'Export the ' + plural(b.approved, 'approved creative'),
      action: { label: 'Export creatives', to: page('export') },
      page: page('export')
    }
  }
  return { step: 5, title: 'Every creative is approved and exported', done: true, page: page('export') }
}
