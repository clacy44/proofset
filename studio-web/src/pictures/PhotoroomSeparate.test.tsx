import { renderToStaticMarkup } from 'react-dom/server'
import { describe, expect, it } from 'vitest'
import type { DestinationsRead } from './photoroomModel'
import { PhotoroomSeparateButton, PhotoroomSeparateLine } from './PhotoroomSeparate'

const none = () => undefined
const button = (over: Partial<Parameters<typeof PhotoroomSeparateButton>[0]> = {}) =>
  renderToStaticMarkup(<PhotoroomSeparateButton state="ready" read="known" onClick={none} {...over} />)
const openTag = (html: string) => /<button[^>]*>/.exec(html)?.[0] ?? ''

describe('the Separate with Photoroom button', () => {
  it('is enabled and labeled when the key can be used', () => {
    const out = button()
    expect(out).toContain('Separate with Photoroom')
    expect(openTag(out)).not.toContain('disabled')
  })

  it('is disabled with no key, with a key that cannot be used, and for a stand-in', () => {
    expect(openTag(button({ state: 'notSetUp' }))).toContain('disabled')
    expect(openTag(button({ state: 'unusable' }))).toContain('disabled')
    expect(openTag(button({ standIn: true }))).toContain('disabled')
  })

  it('is disabled while the keys are not read yet and when they could not be read', () => {
    expect(openTag(button({ state: 'unknown', read: 'reading' }))).toContain('disabled')
    expect(openTag(button({ state: 'unknown', read: 'failed' }))).toContain('disabled')
    expect(openTag(button({ read: 'reading' }))).toContain('disabled')
    expect(openTag(button({ read: 'failed' }))).toContain('disabled')
  })

  it('shows its loading state while the job starts, and is off while something else of the card runs', () => {
    const busy = openTag(button({ busy: true }))
    expect(busy).toContain('disabled')
    expect(busy).toContain('aria-busy="true"')
    const waiting = openTag(button({ disabled: true }))
    expect(waiting).toContain('disabled')
    expect(waiting).not.toContain('aria-busy')
  })
})

describe('the line under it', () => {
  const line = (props: Omit<Parameters<typeof PhotoroomSeparateLine>[0], 'read'> & { read?: DestinationsRead }) =>
    renderToStaticMarkup(<PhotoroomSeparateLine {...props} read={props.read ?? 'known'} />)

  it('says where the photograph goes, with the provider that draws the backdrop', () => {
    expect(line({ state: 'ready', backdropBy: 'Gemini' })).toBe(
      '<p>Proofset first tries to cut the product out itself. Only if it cannot is this photograph sent to Photoroom, and then to Gemini to draw the backdrop without the product.</p>'
    )
  })

  it('says the backdrop is a plain color while the brief is not complete, before the click', () => {
    expect(line({ state: 'ready', backdropBy: 'Gemini', briefProblems: 3 })).toBe(
      '<p>Proofset first tries to cut the product out itself. Only if it cannot is this photograph sent to Photoroom; the backdrop is then a plain color, because the creative brief is not complete yet.</p>'
    )
  })

  it('says the backdrop is a plain color when no provider takes a photograph', () => {
    expect(line({ state: 'ready' })).toContain('the backdrop is then a plain color.')
  })

  it('says the keys are not read yet, with no way to try again while they are being read', () => {
    const out = line({ state: 'unknown', read: 'reading', onRetry: none })
    expect(out).toBe('<p>Proofset has not read your keys yet, so it cannot say where this photograph would go.</p>')
  })

  it('says the keys could not be read, with the way to try again', () => {
    const out = line({ state: 'unknown', read: 'failed', onRetry: none })
    expect(out).toContain('Proofset could not read your keys, so it cannot say where this photograph would go.')
    expect(out).toContain('Try again')
    expect(line({ state: 'unknown', read: 'failed' })).not.toContain('Try again')
  })

  it('offers no retry when another sentence stands in its place', () => {
    expect(line({ state: 'notSetUp', read: 'failed', onRetry: none })).not.toContain('Try again')
    expect(line({ state: 'ready', read: 'failed', standIn: true, onRetry: none })).not.toContain('Try again')
  })

  it('says Not set up with no key', () => {
    expect(line({ state: 'notSetUp' })).toBe('<p>Not set up: add a Photoroom key in Settings.</p>')
  })

  it('says a stand-in is not sent', () => {
    expect(line({ state: 'ready', standIn: true })).toBe('<p>A stand-in is not sent to Photoroom.</p>')
  })

  it('takes the class of the place it stands in', () => {
    expect(line({ state: 'notSetUp', className: 'ed-hint' })).toContain('<p class="ed-hint">')
  })
})
