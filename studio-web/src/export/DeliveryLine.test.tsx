import { renderToStaticMarkup } from 'react-dom/server'
import { describe, expect, it } from 'vitest'
import type { CreativeDelivery, DeliveryView } from '../api/delivery'
import { DeliveryLineView, DeliveryUnreadableView } from './DeliveryLine'

const HOST = 'hook.example.test'
const none = () => undefined
const done = (key: string): CreativeDelivery => ({ key, state: 'delivered', host: HOST, receipt: 'rcpt-' + key })
const view = (creatives: CreativeDelivery[], over: Partial<DeliveryView> = {}): DeliveryView => ({
  configured: true,
  host: HOST,
  creatives,
  summary: 'waiting',
  ...over
})
const html = (v: DeliveryView, asking?: string) =>
  renderToStaticMarkup(
    <DeliveryLineView
      view={v}
      name={(k) => 'Name of ' + k}
      onStart={none}
      onAsk={none}
      onDismiss={none}
      asking={asking}
      onFinished={none}
    />
  )

describe('the delivery line of an export', () => {
  it('delivered: one sentence, and the receipts in a disclosure a keyboard can open, not in a tooltip', () => {
    const out = html(view([done('a'), done('b')], { summary: 'delivered' }))
    expect(out).toContain('Delivered to ' + HOST + ': 2 creatives and the summary.')
    expect(out).toMatch(/<button[^>]*aria-expanded="false"[^>]*>.*?Receipts/s)
    expect(out).toContain('Name of a: <span class="mono">rcpt-a</span>')
    expect(out).toContain('Name of b: <span class="mono">rcpt-b</span>')
    expect(out).not.toMatch(/title="/)
    // no receipts, no disclosure
    expect(html(view([{ key: 'a', state: 'delivered' }], { summary: 'delivered' }))).not.toContain('Receipts')
  })

  it('not confirmed: the sentence, a line with the creative\u2019s name and the studio\u2019s reason, and Retry', () => {
    const reason = 'Not confirmed: no answer within 200 seconds. The webhook may have filed it.'
    const out = html(view([done('a'), { key: 'b', state: 'notConfirmed', reason }]))
    expect(out).toContain('1 of 2 delivered to ' + HOST + '.')
    expect(out).toContain('<b>Name of b</b>' + reason)
    expect(out).toMatch(/<button[^>]*data-delivery="retry"[^>]*>.*?Retry/s)
    // the question is asked on press, not drawn now
    expect(out).not.toContain('may already be in the scenario')
  })

  it('held: how many, in the studio\u2019s words, and no button', () => {
    const held = (key: string): CreativeDelivery => ({
      key,
      state: 'held',
      reason: 'Not approved when it was exported.'
    })
    const out = html(view([held('a'), held('b')]))
    expect(out).toContain('2 held back: not approved, blocked by the review, or approval removed.')
    expect(out).not.toContain('<button')
  })

  it('never delivered, with a webhook: Not delivered. and Deliver', () => {
    const out = html(view([{ key: 'a', state: 'waiting' }]))
    expect(out).toContain('Not delivered.')
    expect(out).toMatch(/<button[^>]*data-delivery="deliver"[^>]*>.*?Deliver/s)
  })

  it('delivered once, webhook now off: the sentence, "Delivery is off (Settings).", and no button', () => {
    const out = html(view([done('a')], { summary: 'delivered', configured: false, host: undefined }))
    expect(out).toContain('Delivered to ' + HOST + ': 1 creative and the summary.')
    expect(out).toContain('Delivery is off (Settings).')
    expect(out).not.toContain('data-delivery')
  })

  it('an export with nothing to say draws nothing', () => {
    expect(html(view([{ key: 'a', state: 'waiting' }], { configured: false, host: undefined }))).toBe('')
  })

  it('the sheet is closed until it is asked, and asks with the sentence it is given: the view\u2019s own, or the studio\u2019s when the view was out of date', () => {
    const stale = view([{ key: 'a', state: 'waiting' }])
    expect(html(stale)).not.toContain('<dialog class="dlg dlg-danger" aria-labelledby="_R_8_" open')
    const sentence = '1 creative may already be in the scenario. Choose Retry to send it again.'
    const out = html(stale, sentence)
    expect(out).toContain('Retry the delivery?')
    expect(out).toContain('<p>' + sentence + '</p>')
    // closed: no body at all
    expect(html(stale)).not.toContain(sentence)
  })

  it('an unreadable record: the studio\u2019s sentence alone, and Try again', () => {
    const sentence =
      "The record of this export's delivery cannot be read, or is not this export's, so nothing was sent."
    const out = renderToStaticMarkup(<DeliveryUnreadableView sentence={sentence} onTryAgain={none} />)
    expect(out).toContain(sentence.replace(/'/g, '&#x27;'))
    expect(out).toMatch(/<button[^>]*>.*?Try again/s)
  })

  it('the sheet shows one sentence, never the page\u2019s and the studio\u2019s together', () => {
    // the view reports a creative that may be filed, so the page would ask with its own sentence
    const asks = view([done('a'), { key: 'b', state: 'notConfirmed', reason: 'r' }])
    const own = '1 creative may already be in the scenario. Retry sends it again.'
    const studio = '1 creative may already be in the scenario. Choose Retry to send it again.'
    const out = html(asks, studio)
    expect(out).toContain('<p>' + studio + '</p>')
    expect(out).not.toContain(own)
    expect(out.split('may already be in the scenario')).toHaveLength(2)
    // and the page's own sentence is what is on the sheet when the page asked
    const mine = html(asks, own)
    expect(mine).toContain('<p>' + own + '</p>')
    expect(mine).not.toContain('Choose Retry')
    // closed, the line itself never says either
    expect(html(asks)).not.toContain('may already be in the scenario')
  })
})
