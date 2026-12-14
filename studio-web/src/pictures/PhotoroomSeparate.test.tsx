import { renderToStaticMarkup } from 'react-dom/server'
import { describe, expect, it } from 'vitest'
import { PhotoroomSeparateButton, PhotoroomSeparateLine } from './PhotoroomSeparate'

const none = () => undefined
const button = (over: Partial<Parameters<typeof PhotoroomSeparateButton>[0]> = {}) =>
  renderToStaticMarkup(<PhotoroomSeparateButton state="ready" onClick={none} {...over} />)
const openTag = (html: string) => /<button[^>]*>/.exec(html)?.[0] ?? ''

describe('the Separate with Photoroom button', () => {
  it('is enabled and labeled when the key can be used', () => {
    const out = button()
    expect(out).toContain('Separate with Photoroom')
    expect(openTag(out)).not.toContain('disabled')
    expect(openTag(button({ state: 'unknown' }))).not.toContain('disabled')
  })

  it('is disabled with no key, with a key that cannot be used, and for a stand-in', () => {
    expect(openTag(button({ state: 'notSetUp' }))).toContain('disabled')
    expect(openTag(button({ state: 'unusable' }))).toContain('disabled')
    expect(openTag(button({ standIn: true }))).toContain('disabled')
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
  const line = (props: Parameters<typeof PhotoroomSeparateLine>[0]) =>
    renderToStaticMarkup(<PhotoroomSeparateLine {...props} />)

  it('says where the photograph goes, with the provider that draws the backdrop', () => {
    expect(line({ state: 'ready', backdropBy: 'Gemini' })).toBe(
      '<p>Proofset first tries to cut the product out itself. Only if it cannot is this photograph sent to Photoroom, and then to Gemini to draw the backdrop without the product.</p>'
    )
  })

  it('says the backdrop is a plain color when no provider takes a photograph', () => {
    expect(line({ state: 'ready' })).toContain('the backdrop is then a plain color.')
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
