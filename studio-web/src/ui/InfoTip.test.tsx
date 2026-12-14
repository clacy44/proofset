import { renderToStaticMarkup } from 'react-dom/server'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { Field, InfoTip, TextArea } from '../ui'
import { isOutside, onFocusLeave, placePopover, tipKey, tipName, TIP_EDGE, TIP_GAP } from './infoTipModel'

const html = (el: React.ReactElement) => renderToStaticMarkup(el)
const VIEW = { width: 1000, height: 800 }
const POP = { width: 280, height: 90 }
const at = (left: number, top: number, w = 18, h = 18) => ({ left, top, right: left + w, bottom: top + h })

describe('InfoTip: the markup', () => {
  const out = html(<InfoTip label="Safe area">The dashed line.</InfoTip>)

  it('is a button named "About <label>", closed, that controls its popover', () => {
    expect(out).toMatch(/<button[^>]*type="button"/)
    expect(out).toContain('aria-label="About Safe area"')
    expect(out).toContain('aria-expanded="false"')
    const id = /aria-controls="([^"]+)"/.exec(out)?.[1]
    expect(id).toBeTruthy()
    expect(out).toContain('id="' + id + '"')
  })

  it('holds the text in a popover that is hidden until the button is pressed', () => {
    expect(out).toMatch(/<span[^>]*class="infotip-pop"[^>]*hidden/)
    expect(out).toContain('The dashed line.')
  })

  it('marks the popover so that the editor leaves its keys alone, and never opens on hover alone', () => {
    expect(out).toContain('data-keeps-focus')
    expect(out).not.toMatch(/onMouse|onPointerEnter|title=/)
  })
})

describe('InfoTip: the name and the keys', () => {
  it('names the button after the label it follows', () => {
    expect(tipName('Safe area')).toBe('About Safe area')
    expect(tipName('  Prompt ')).toBe('About Prompt')
  })

  it('closes on Escape when open, and takes no other key', () => {
    expect(tipKey(true, 'Escape')).toBe('close')
    expect(tipKey(false, 'Escape')).toBeNull()
    for (const k of ['Enter', ' ', 'Tab', 'v', 'Delete']) expect(tipKey(true, k)).toBeNull()
  })

  it('counts a press outside the button and the popover as outside, and a press inside either as not', () => {
    const inner = { contains: () => false } as unknown as Node
    const button = { contains: (n: Node) => n === (inner as Node) } as unknown as Node
    const pop = { contains: (n: Node) => n === pop } as unknown as Node
    const elsewhere = { contains: () => false } as unknown as Node
    expect(isOutside(elsewhere, [button, pop])).toBe(true)
    expect(isOutside(inner, [button, pop])).toBe(false)
    expect(isOutside(pop, [button, pop])).toBe(false)
    expect(isOutside(elsewhere, [null, null])).toBe(true)
    expect(isOutside(null, [button, pop])).toBe(false)
  })
})

describe('InfoTip: the focus leaving it', () => {
  class FakeNode extends EventTarget {
    contains(other: unknown) {
      return other === this
    }
  }
  const focusOut = (from: EventTarget, to: unknown) => {
    const event = Object.assign(new Event('focusout'), { relatedTarget: to })
    from.dispatchEvent(event)
  }
  afterEach(() => vi.unstubAllGlobals())

  it('closes when the focus goes from the button or from inside the popover to something outside both', () => {
    vi.stubGlobal('Node', FakeNode)
    const button = new FakeNode()
    const pop = new FakeNode()
    const elsewhere = new FakeNode()
    const left = vi.fn()
    onFocusLeave([button, pop] as unknown as HTMLElement[], [button, pop] as unknown as Node[], left)
    focusOut(button, elsewhere)
    expect(left).toHaveBeenCalledTimes(1)
    focusOut(pop, elsewhere)
    expect(left).toHaveBeenCalledTimes(2)
  })

  it('stays open when the focus moves between the button and the popover, or goes nowhere', () => {
    vi.stubGlobal('Node', FakeNode)
    const button = new FakeNode()
    const pop = new FakeNode()
    const left = vi.fn()
    onFocusLeave([button, pop] as unknown as HTMLElement[], [button, pop] as unknown as Node[], left)
    focusOut(button, pop)
    focusOut(pop, button)
    focusOut(pop, null)
    expect(left).not.toHaveBeenCalled()
  })

  it('stops watching when told to', () => {
    vi.stubGlobal('Node', FakeNode)
    const pop = new FakeNode()
    const left = vi.fn()
    const stop = onFocusLeave([pop, null] as unknown as HTMLElement[], [pop] as unknown as Node[], left)
    stop()
    focusOut(pop, new FakeNode())
    expect(left).not.toHaveBeenCalled()
  })
})

describe('InfoTip: where the popover goes', () => {
  it('sits under the button, a little left of it', () => {
    const p = placePopover(at(300, 100), POP, VIEW)
    expect(p).toEqual({ left: 300 - TIP_GAP, top: 118 + TIP_GAP, above: false })
  })

  it('moves left to stay inside the window, and never off its left edge', () => {
    expect(placePopover(at(950, 100), POP, VIEW).left).toBe(VIEW.width - TIP_EDGE - POP.width)
    expect(placePopover(at(2, 100), POP, VIEW).left).toBe(TIP_EDGE)
  })

  it('goes above the button when there is no room below and there is above', () => {
    const p = placePopover(at(300, 760), POP, VIEW)
    expect(p.above).toBe(true)
    expect(p.top).toBe(760 - TIP_GAP - POP.height)
  })

  it('stays inside a window that is shorter than the popover', () => {
    const p = placePopover(at(300, 20), { width: 280, height: 200 }, { width: 1000, height: 150 })
    expect(p.top).toBeGreaterThanOrEqual(TIP_EDGE)
  })
})

describe('InfoTip on a field', () => {
  it('follows the label and keeps the count at the far edge', () => {
    const out = html(
      <Field
        label="Headline"
        maxLength={40}
        value="Make mornings golden"
        info="The main message."
        onChange={() => undefined}
      />
    )
    expect(out).toContain('aria-label="About Headline"')
    expect(out).toContain('20/40')
    expect(out.indexOf('Headline')).toBeLessThan(out.indexOf('About Headline'))
    expect(out.indexOf('About Headline')).toBeLessThan(out.indexOf('20/40'))
    expect(out).toContain('The main message.')
  })

  it('has no button when it has no information', () => {
    expect(html(<Field label="Headline" value="" onChange={() => undefined} />)).not.toContain('infotip')
  })

  it('says "(optional)" quietly after the label, in a field and in a text area', () => {
    const a = html(<Field label="Eyebrow" optional value="" onChange={() => undefined} />)
    expect(a).toContain('Eyebrow<span class="lbl-opt"> (optional)</span>')
    const b = html(<TextArea label="Notes" optional value="" onChange={() => undefined} />)
    expect(b).toContain('lbl-opt')
    expect(html(<Field label="Eyebrow" value="" onChange={() => undefined} />)).not.toContain('optional')
  })
})
