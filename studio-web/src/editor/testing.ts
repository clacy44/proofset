/** Small documents for the editor's unit tests. */
import type { CreativeDocument, Layer, ShapeLayer, TextLayer } from '../api/types'

export function shape(
  id: string,
  x: number,
  y: number,
  width: number,
  height: number,
  extra: Partial<ShapeLayer> = {}
): ShapeLayer {
  return {
    type: 'shape',
    id,
    name: id,
    x,
    y,
    width,
    height,
    rotation: 0,
    opacity: 1,
    visible: true,
    locked: false,
    overrides: [],
    shape: 'rect',
    cornerRadius: 0,
    points: [],
    ...extra
  }
}

export function text(
  id: string,
  x: number,
  y: number,
  width: number,
  height: number,
  extra: Partial<TextLayer> = {}
): TextLayer {
  return {
    type: 'text',
    id,
    name: id,
    x,
    y,
    width,
    height,
    rotation: 0,
    opacity: 1,
    visible: true,
    locked: false,
    overrides: [],
    text: 'Hello',
    font: { family: 'brand:text', weight: 500, italic: false },
    fontSize: 40,
    lineHeight: 1.15,
    letterSpacing: 0,
    align: 'left',
    verticalAlign: 'top',
    color: 'brand:ink',
    transform: 'none',
    ...extra
  }
}

export function group(id: string, members: Layer[]): Layer[] {
  const x1 = Math.min(...members.map((m) => m.x))
  const y1 = Math.min(...members.map((m) => m.y))
  const x2 = Math.max(...members.map((m) => m.x + m.width))
  const y2 = Math.max(...members.map((m) => m.y + m.height))
  const g: Layer = {
    type: 'group',
    id,
    name: id,
    x: x1,
    y: y1,
    width: x2 - x1,
    height: y2 - y1,
    rotation: 0,
    opacity: 1,
    visible: true,
    locked: false,
    overrides: []
  }
  return [g, ...members.map((m) => ({ ...m, groupId: id }) as Layer)]
}

export function doc(layers: Layer[], width = 1000, height = 1000): CreativeDocument {
  return {
    schema: 1,
    revision: 1,
    artboard: { width, height, safeArea: { top: 50, right: 50, bottom: 50, left: 50 } },
    layers,
    removedSlots: []
  }
}

export function ids(d: CreativeDocument): string[] {
  return d.layers.map((l) => l.id)
}
