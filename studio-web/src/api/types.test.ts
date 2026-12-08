import { describe, expect, it } from 'vitest'
import type { CreativeDocument } from './types'

describe('the document types', () => {
  it('describe a document the way Kotlin encodes it (B.5 style), including the ARCH shape', () => {
    const doc: CreativeDocument = {
      schema: 1,
      revision: 3,
      artboard: { width: 1080, height: 1080, safeArea: { top: 65, right: 65, bottom: 65, left: 65 } },
      removedSlots: [],
      origin: {
        templateId: 'arch',
        formatId: 'social-square',
        productId: 'hot-cake-mix',
        locale: 'es-MX',
        dropped: [],
        templateOverridden: false
      },
      layers: [
        {
          type: 'shape',
          id: 'hero-window',
          name: 'Arch',
          x: 561,
          y: 281,
          width: 432,
          height: 799,
          rotation: 0,
          opacity: 1,
          visible: true,
          locked: false,
          overrides: [],
          shape: 'arch',
          cornerRadius: 0,
          points: [],
          fill: { type: 'solid', color: 'brand:accent' },
          stroke: { color: 'brand:primary', width: 6.5 }
        },
        {
          type: 'text',
          id: 'headline',
          slot: 'headline',
          link: 'headline',
          name: 'Headline',
          x: 0,
          y: 216,
          width: 497,
          height: 300,
          rotation: 0,
          opacity: 1,
          visible: true,
          locked: false,
          overrides: [],
          text: 'Make mornings golden',
          font: { family: 'brand:display', weight: 800, italic: false },
          fontSize: 96,
          fit: { minSize: 40, maxSize: 96, maxLines: 3 },
          lineHeight: 1.05,
          letterSpacing: -0.01,
          align: 'left',
          verticalAlign: 'top',
          color: 'brand:ink',
          transform: 'none'
        }
      ]
    }
    expect(JSON.parse(JSON.stringify(doc))).toEqual(doc)
    expect(doc.layers.map((l) => l.type)).toEqual(['shape', 'text'])
  })
})
