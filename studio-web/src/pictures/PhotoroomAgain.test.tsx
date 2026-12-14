import { renderToStaticMarkup } from 'react-dom/server'
import { describe, expect, it } from 'vitest'
import { PhotoroomAgain, PhotoroomAgainButton, PhotoroomAgainLine } from './PhotoroomAgain'
import type { DestinationsRead, PhotoroomState } from './photoroomModel'

const none = () => undefined
const block = (
  state: PhotoroomState,
  read: DestinationsRead,
  over: Partial<Parameters<typeof PhotoroomAgain>[0]> = {}
) => renderToStaticMarkup(<PhotoroomAgain state={state} read={read} onClick={none} {...over} />)
const openTag = (html: string) => /<button[^>]*>/.exec(html)?.[0] ?? ''

describe('the Cut out again with Photoroom button', () => {
  it('is there, enabled, with a usable key and every place the photograph goes read', () => {
    const out = renderToStaticMarkup(<PhotoroomAgainButton state="ready" read="known" onClick={none} />)
    expect(out).toContain('Cut out again with Photoroom')
    expect(openTag(out)).not.toContain('disabled')
  })

  it('is not there in any other state', () => {
    for (const state of ['notSetUp', 'unusable', 'unknown'] as const)
      expect(renderToStaticMarkup(<PhotoroomAgainButton state={state} read="known" onClick={none} />)).toBe('')
    for (const read of ['reading', 'failed'] as const)
      expect(renderToStaticMarkup(<PhotoroomAgainButton state="ready" read={read} onClick={none} />)).toBe('')
  })

  it('shows its loading state while the request is on its way, and is off while the product has a job running', () => {
    const busy = openTag(block('ready', 'known', { busy: true }))
    expect(busy).toContain('disabled')
    expect(busy).toContain('aria-busy="true"')
    const waiting = openTag(block('ready', 'known', { disabled: true }))
    expect(waiting).toContain('disabled')
    expect(waiting).not.toContain('aria-busy')
  })
})

describe('the line under it', () => {
  it('says where the photograph goes, what is replaced and what stays', () => {
    const line = renderToStaticMarkup(<PhotoroomAgainLine state="ready" read="known" backdropBy="Gemini" />)
    expect(line.replace('&#x27;', "'")).toBe(
      "<p>Sends this photograph from this computer to Photoroom and uses one image of the Photoroom account. Proofset's cut-out and backdrop are replaced, and the photograph goes on to Gemini to draw the backdrop without the product. The old cut-out and backdrop stay in the library, and the creatives are made again and need review again.</p>"
    )
  })

  it('says the backdrop is a plain color while the brief is not complete', () => {
    const line = renderToStaticMarkup(
      <PhotoroomAgainLine state="ready" read="known" backdropBy="Gemini" briefProblems={2} />
    )
    expect(line).toContain('; the backdrop is then a plain color, because the creative brief is not complete yet.')
    expect(line).not.toContain('Gemini')
    expect(line).toContain('stay in the library.</p>')
    expect(line).not.toContain('creatives')
  })

  it('has the usual words for a key that cannot be used and for providers that are not read', () => {
    expect(renderToStaticMarkup(<PhotoroomAgainLine state="unusable" read="known" />)).toBe(
      '<p>Not available: the saved Photoroom key cannot be used. Replace it in Settings.</p>'
    )
    expect(renderToStaticMarkup(<PhotoroomAgainLine state="ready" read="reading" />)).toContain(
      'has not read your keys yet'
    )
    const failed = renderToStaticMarkup(<PhotoroomAgainLine state="ready" read="failed" onRetry={none} />)
    expect(failed).toContain('could not read your keys')
    expect(failed).toContain('Try again')
  })

  it('offers no retry unless the keys could not be read', () => {
    expect(renderToStaticMarkup(<PhotoroomAgainLine state="ready" read="known" onRetry={none} />)).not.toContain(
      'Try again'
    )
    expect(renderToStaticMarkup(<PhotoroomAgainLine state="unusable" read="failed" onRetry={none} />)).not.toContain(
      'Try again'
    )
  })
})

describe('the control as a whole', () => {
  it('is nothing at all when no Photoroom key is saved: no line and no button', () => {
    for (const read of ['reading', 'failed', 'known'] as const) expect(block('notSetUp', read)).toBe('')
  })

  it('is nothing at all while the keys are not read or cannot be read', () => {
    for (const read of ['reading', 'failed', 'known'] as const) expect(block('unknown', read)).toBe('')
    expect(renderToStaticMarkup(<PhotoroomAgainLine state="unknown" read="failed" onRetry={none} />)).toBe('')
  })

  it('is only the line, with no button, for a key that cannot be used and for providers that are not read', () => {
    for (const [state, read] of [
      ['unusable', 'known'],
      ['ready', 'reading'],
      ['ready', 'failed']
    ] as const) {
      const out = block(state, read)
      expect(out).toContain('<p>')
      expect(out).not.toContain('<button')
    }
  })

  it('has the button and the line when it is ready', () => {
    const out = block('ready', 'known')
    expect(out).toContain('<button')
    expect(out).toContain('The old cut-out and backdrop stay in the library')
  })
})
