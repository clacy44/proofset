/*
 * New layers for the add menu and the tools (contract I.4). Every layer made here is a free copy: no slot, no link,
 * no overrides, so it is never touched by a rebuild. Sizes scale with the artboard (1080 px is the unit), colours and
 * fonts are brand tokens, and a new layer is placed in the middle of the safe area unless the user pointed at a spot.
 */
import type {
  Asset,
  CreativeDocument,
  CtaLayer,
  BadgeLayer,
  Layer,
  LogoVariant,
  Point,
  ShapeLayer,
  TextLayer
} from '../../api/types'
import { luminance } from '../../shared/color'
import { ctaPreset, type CtaPresetId } from './ctaPresets'
import type { Rect } from '../canvas/geometry'
import { uniqueId } from '../layers/ops/copies'
import { coversArtboard } from '../layers/ops/basics'
import { layerLabel } from '../layers/layerName'
import { leadColor, resolveColor } from '../inspectors/colorModel'

export type AddGroup = 'Text' | 'Button' | 'Badge' | 'Shape' | 'Backdrop'

export type AddPresetId =
  | 'text:headline'
  | 'text:body'
  | 'text:legal'
  | `cta:${CtaPresetId}`
  | 'badge:circle'
  | 'badge:burst'
  | 'badge:ribbon'
  | 'badge:pill'
  | 'shape:rect'
  | 'shape:ellipse'
  | 'shape:diagonal'
  | 'shape:divider'
  | 'background'
  | 'gradient'

export interface AddPreset {
  id: AddPresetId
  group: AddGroup
  label: string
}

export const ADD_PRESETS: readonly AddPreset[] = [
  { id: 'text:headline', group: 'Text', label: 'Headline' },
  { id: 'text:body', group: 'Text', label: 'Body text' },
  { id: 'text:legal', group: 'Text', label: 'Legal line' },
  { id: 'cta:pill', group: 'Button', label: 'Pill' },
  { id: 'cta:pillOutline', group: 'Button', label: 'Pill outline' },
  { id: 'cta:rounded', group: 'Button', label: 'Rounded' },
  { id: 'cta:square', group: 'Button', label: 'Square' },
  { id: 'cta:ghost', group: 'Button', label: 'Ghost' },
  { id: 'badge:circle', group: 'Badge', label: 'Circle' },
  { id: 'badge:burst', group: 'Badge', label: 'Burst' },
  { id: 'badge:ribbon', group: 'Badge', label: 'Ribbon' },
  { id: 'badge:pill', group: 'Badge', label: 'Pill' },
  { id: 'shape:rect', group: 'Shape', label: 'Rectangle' },
  { id: 'shape:ellipse', group: 'Shape', label: 'Ellipse' },
  { id: 'shape:diagonal', group: 'Shape', label: 'Diagonal panel' },
  { id: 'shape:divider', group: 'Shape', label: 'Divider' },
  { id: 'background', group: 'Backdrop', label: 'Background colour' },
  { id: 'gradient', group: 'Backdrop', label: 'Gradient' }
]

/** The corners of the diagonal panel preset (box-relative, contract B.1). */
export const DIAGONAL_PANEL: readonly Point[] = [
  { x: 0, y: 0 },
  { x: 1, y: 0 },
  { x: 0.76, y: 1 },
  { x: 0, y: 1 }
]

/** The brand colours by token name (the brand kit's tokens), for choosing a readable colour. */
export type BrandTokens = Readonly<Record<string, string>>

/** Is this point inside the layer: its box, or its corners for a polygon? */
export function covers(l: Layer, x: number, y: number): boolean {
  if (x < l.x || y < l.y || x > l.x + l.width || y > l.y + l.height) return false
  if (l.type !== 'shape' || l.shape !== 'polygon' || l.points.length < 3) return true
  const px = (x - l.x) / l.width
  const py = (y - l.y) / l.height
  let inside = false
  for (let i = 0, j = l.points.length - 1; i < l.points.length; j = i++) {
    const a = l.points[i]!
    const b = l.points[j]!
    if (a.y > py !== b.y > py && px < ((b.x - a.x) * (py - a.y)) / (b.y - a.y) + a.x) inside = !inside
  }
  return inside
}

/**
 * The colour for new type placed in this box: the brand's ink on a light ground, its "on primary" colour on a dark one,
 * judged by the first layer of the design under the start of the line (a solid or gradient shape). Under a picture, or
 * with no brand colours known, it is the ink.
 */
export function readableColor(doc: CreativeDocument, box: Rect, tokens: BrandTokens | undefined): string {
  const x = box.x + Math.min(40, box.width / 2)
  const y = box.y + box.height / 2
  for (let i = doc.layers.length - 1; i >= 0; i--) {
    const l = doc.layers[i]!
    if (l.type === 'text' || !l.visible || l.opacity < 0.5 || !covers(l, x, y)) continue // type is not a ground
    if (l.type !== 'shape' || !l.fill) return 'brand:ink' // a picture or anything else: the ground is not known
    const ground = resolveColor(leadColor(l.fill, 'brand:ink'), tokens)
    if (!ground) return 'brand:ink'
    return luminance(ground) < 0.4 ? 'brand:onPrimary' : 'brand:ink'
  }
  return 'brand:ink'
}

export interface Placement {
  /** Where the user clicked (the layer is centred there), in artboard px. */
  at?: Point
  /** A rectangle the user dragged out; it becomes the box. */
  rect?: Rect
}

const round = (n: number) => Math.round(n * 100) / 100

export function unit(doc: CreativeDocument): number {
  return Math.min(doc.artboard.width, doc.artboard.height) / 1080
}

export function safeRect(doc: CreativeDocument): Rect {
  const { width, height, safeArea: s } = doc.artboard
  return {
    x: s.left,
    y: s.top,
    width: Math.max(1, width - s.left - s.right),
    height: Math.max(1, height - s.top - s.bottom)
  }
}

/** A box of this size, centred on the click, or in the middle of the safe area, kept inside the artboard. */
export function placeBox(doc: CreativeDocument, width: number, height: number, p?: Placement): Rect {
  const safe = safeRect(doc)
  if (p?.rect && p.rect.width >= 2 && p.rect.height >= 2) {
    const r = p.rect
    return { x: round(r.x), y: round(r.y), width: round(r.width), height: round(r.height) }
  }
  const w = Math.min(width, doc.artboard.width)
  const h = Math.min(height, doc.artboard.height)
  const cx = p?.at ? p.at.x : safe.x + safe.width / 2
  const cy = p?.at ? p.at.y : safe.y + safe.height / 2
  const x = Math.min(Math.max(0, cx - w / 2), doc.artboard.width - w)
  const y = Math.min(Math.max(0, cy - h / 2), doc.artboard.height - h)
  return { x: round(x), y: round(y), width: round(w), height: round(h) }
}

/**
 * A name no other layer shows: the name as given when it is free, else with " 2", " 3" and so on (the first free number), so that
 * the list never has two rows of one name and the layer just added can be told from the one that was there. A layer is known by
 * the name its row shows (a studio-made "CTA" shows "Button") as well as the one it is stored under.
 */
export function freeName(doc: CreativeDocument, name: string): string {
  const taken = new Set<string>()
  for (const l of doc.layers) {
    taken.add(l.name)
    taken.add(layerLabel(l))
  }
  if (!taken.has(name)) return name
  let n = 2
  while (taken.has(name + ' ' + n)) n++
  return name + ' ' + n
}

function common(doc: CreativeDocument, base: string, name: string, box: Rect) {
  return {
    id: uniqueId(doc, base),
    name: freeName(doc, name),
    x: box.x,
    y: box.y,
    width: box.width,
    height: box.height,
    rotation: 0,
    opacity: 1,
    visible: true,
    locked: false,
    overrides: [] as string[]
  }
}

function text(
  doc: CreativeDocument,
  id: 'headline' | 'body' | 'legal',
  p?: Placement,
  tokens?: BrandTokens
): TextLayer {
  const u = unit(doc)
  const safe = safeRect(doc)
  const spec = {
    headline: {
      name: 'Headline',
      text: 'Your headline',
      family: 'brand:display',
      weight: 800,
      size: 80 * u,
      lh: 1.0,
      w: 720 * u,
      h: 180 * u,
      ls: -0.02
    },
    body: {
      name: 'Body text',
      text: 'Add a short line of text.',
      family: 'brand:text',
      weight: 400,
      size: 34 * u,
      lh: 1.3,
      w: 600 * u,
      h: 110 * u,
      ls: 0
    },
    legal: {
      name: 'Legal line',
      text: 'Add the legal line here.',
      family: 'brand:text',
      weight: 400,
      size: 17 * u,
      lh: 1.25,
      w: 540 * u,
      h: 52 * u,
      ls: 0
    }
  }[id]
  const box = placeBox(doc, Math.min(spec.w, safe.width), Math.min(spec.h, safe.height), p)
  // A dragged box sets the size of the type: about two lines fill its height.
  const size =
    p?.rect && p.rect.height >= 2
      ? Math.min(240, Math.max(10, round(p.rect.height / (spec.lh * 2.2))))
      : round(spec.size)
  return {
    type: 'text',
    ...common(doc, id, spec.name, box),
    text: spec.text,
    font: { family: spec.family, weight: spec.weight, italic: false },
    fontSize: size,
    lineHeight: spec.lh,
    letterSpacing: spec.ls,
    align: 'left',
    verticalAlign: 'top',
    color: readableColor(doc, box, tokens),
    transform: 'none'
  }
}

/** The size a hugging button starts at; the server sets the exact width when the document is saved. */
function ctaSize(label: string, fontSize: number, padX: number, padY: number): { width: number; height: number } {
  return {
    width: round(label.length * fontSize * 0.56 + padX * 2 + fontSize),
    height: round(fontSize * 1.2 + padY * 2)
  }
}

function cta(doc: CreativeDocument, id: CtaPresetId, p?: Placement): CtaLayer {
  const u = unit(doc)
  const label = 'Learn more'
  const fontSize = round(32 * u)
  const paddingX = round(40 * u)
  const paddingY = round(19 * u)
  const size = ctaSize(label, fontSize, paddingX, paddingY)
  const box = placeBox(doc, size.width, size.height, p?.at ? { at: p.at } : undefined)
  const look = ctaPreset(id, { height: box.height, fontSize })
  return {
    type: 'cta',
    ...common(doc, 'cta', 'Button', box),
    text: label,
    font: { family: 'brand:text', weight: 600, italic: false },
    fontSize,
    ...look,
    paddingX,
    paddingY,
    icon: 'none',
    letterSpacing: 0,
    transform: 'none',
    hug: true,
    anchor: 'center' // the server sets the width from the label on save; the button then stays centred where it was put
  }
}

function badge(doc: CreativeDocument, id: 'circle' | 'burst' | 'ribbon' | 'pill', p?: Placement): BadgeLayer {
  const u = unit(doc)
  const spec = {
    circle: {
      name: 'Offer badge',
      lines: ['20%', 'OFF'],
      w: 190,
      h: 190,
      size: 56,
      fill: 'brand:primary',
      ink: 'brand:onPrimary'
    },
    burst: {
      name: 'Burst badge',
      lines: ['NEW'],
      w: 200,
      h: 200,
      size: 60,
      fill: 'brand:accent',
      ink: 'brand:onAccent'
    },
    ribbon: {
      name: 'Ribbon badge',
      lines: ['Limited time'],
      w: 320,
      h: 84,
      size: 34,
      fill: 'brand:primary',
      ink: 'brand:onPrimary'
    },
    pill: {
      name: 'Pill badge',
      lines: ['Free delivery'],
      w: 300,
      h: 76,
      size: 32,
      fill: 'brand:accent',
      ink: 'brand:onAccent'
    }
  }[id]
  const box = placeBox(doc, spec.w * u, spec.h * u, p?.rect ? p : p?.at ? { at: p.at } : undefined)
  return {
    type: 'badge',
    ...common(doc, 'badge', spec.name, box),
    shape: id,
    lines: spec.lines,
    font: { family: 'brand:text', weight: 800, italic: false },
    fontSize: round(spec.size * u),
    textColor: spec.ink,
    fill: { type: 'solid', color: spec.fill },
    transform: 'uppercase'
  }
}

function shape(doc: CreativeDocument, id: 'rect' | 'ellipse' | 'diagonal' | 'divider', p?: Placement): ShapeLayer {
  const u = unit(doc)
  const safe = safeRect(doc)
  switch (id) {
    case 'rect':
      return {
        type: 'shape',
        ...common(doc, 'rect', 'Rectangle', placeBox(doc, 360 * u, 240 * u, p)),
        shape: 'rect',
        cornerRadius: 0,
        points: [],
        fill: { type: 'solid', color: 'brand:accent' }
      }
    case 'ellipse':
      return {
        type: 'shape',
        ...common(doc, 'ellipse', 'Ellipse', placeBox(doc, 280 * u, 280 * u, p)),
        shape: 'ellipse',
        cornerRadius: 0,
        points: [],
        fill: { type: 'solid', color: 'brand:accent' }
      }
    case 'diagonal':
      return {
        type: 'shape',
        ...common(doc, 'panel', 'Diagonal panel', placeBox(doc, safe.width * 0.55, safe.height, p)),
        shape: 'polygon',
        cornerRadius: 0,
        points: DIAGONAL_PANEL.map((q) => ({ ...q })),
        fill: { type: 'solid', color: 'brand:primary' }
      }
    case 'divider': {
      const h = Math.max(2, round(4 * u))
      const box = placeBox(doc, Math.min(480 * u, safe.width), h, p)
      return {
        type: 'shape',
        ...common(doc, 'divider', 'Divider', box),
        shape: 'rect',
        cornerRadius: round(h / 2),
        points: [],
        fill: { type: 'solid', color: 'brand:ink' }
      }
    }
  }
}

/** What the two backdrop entries of the add menu fill with: the paper colour, or a gradient from the brand's first colour to its second. */
export function backdropFill(id: 'background' | 'gradient'): ShapeLayer['fill'] {
  return id === 'background'
    ? { type: 'solid', color: 'brand:surface' }
    : {
        type: 'linear',
        angle: 90,
        stops: [
          { offset: 0, color: 'brand:primary', opacity: 1 },
          { offset: 1, color: 'brand:secondary', opacity: 1 }
        ]
      }
}

export function backdrop(doc: CreativeDocument, id: 'background' | 'gradient'): ShapeLayer {
  const full = { x: 0, y: 0, width: doc.artboard.width, height: doc.artboard.height }
  const fill = backdropFill(id)
  return {
    type: 'shape',
    ...common(doc, id, id === 'background' ? 'Background colour' : 'Gradient', full),
    shape: 'rect',
    cornerRadius: 0,
    points: [],
    fill
  }
}

/** The layer an add-menu entry makes, ready to put in the document. */
export function buildLayer(doc: CreativeDocument, preset: AddPresetId, p?: Placement, tokens?: BrandTokens): Layer {
  const [kind, which] = preset.split(':') as [string, string | undefined]
  switch (kind) {
    case 'text':
      return text(doc, which as 'headline' | 'body' | 'legal', p, tokens)
    case 'cta':
      return cta(doc, which as CtaPresetId, p)
    case 'badge':
      return badge(doc, which as 'circle' | 'burst' | 'ribbon' | 'pill', p)
    case 'shape':
      return shape(doc, which as 'rect' | 'ellipse' | 'diagonal' | 'divider', p)
    default:
      return backdrop(doc, preset as 'background' | 'gradient')
  }
}

/** An image from the library, as large as fits the safe area (up to 60 percent of it) with its own proportions. */
export function buildImageLayer(
  doc: CreativeDocument,
  asset: Pick<Asset, 'id' | 'name' | 'file'>,
  p?: Placement
): Layer {
  const safe = safeRect(doc)
  const aspect = asset.file.width > 0 && asset.file.height > 0 ? asset.file.width / asset.file.height : 1
  let w = safe.width * 0.6
  let h = w / aspect
  if (h > safe.height * 0.6) {
    h = safe.height * 0.6
    w = h * aspect
  }
  const box = placeBox(doc, w, h, p)
  return {
    type: 'image',
    ...common(doc, 'image', asset.name.replace(/\.[a-z0-9]+$/i, '') || 'Image', box),
    asset: asset.id,
    fit: 'cover',
    crop: { focusX: 0.5, focusY: 0.5, zoom: 1 }
  }
}

/** A logo of one of the brand's variants. The picture is drawn whole inside the box, aligned to the left. */
export function buildLogoLayer(doc: CreativeDocument, variant: LogoVariant, p?: Placement): Layer {
  const u = unit(doc)
  const box = placeBox(doc, 240 * u, 120 * u, p)
  return { type: 'logo', ...common(doc, 'logo', 'Logo', box), variant, align: 'left' }
}

/**
 * Whether a layer is a backdrop of the creative: a shape (a background, a gradient) or a picture that covers the artboard. A picture
 * from the library is at most 60 percent of the safe area, so it never is one; a generated backdrop is.
 */
function isBackdrop(doc: CreativeDocument, layer: Layer): boolean {
  return (layer.type === 'shape' || layer.type === 'image') && coversArtboard(doc, layer)
}

/**
 * Where a new layer goes in the stack: on top, except a backdrop (a background, a gradient or a picture that covers the artboard),
 * which goes just above the layers that already cover it, that is directly above the background layer. A picture linked to the
 * campaign's content (the product's hero) is not skipped, so a backdrop never hides it.
 */
export function insertIndex(doc: CreativeDocument, layer: Layer): number {
  if (isBackdrop(doc, layer)) {
    let i = 0
    while (
      i < doc.layers.length &&
      coversArtboard(doc, doc.layers[i] as Layer) &&
      !(doc.layers[i] as Layer).groupId &&
      !isDesignPicture(doc.layers[i] as Layer)
    )
      i++
    return i
  }
  return doc.layers.length
}

/** A picture linked to the campaign's content (the product's hero): part of the design, never a backdrop. */
function isDesignPicture(l: Layer): boolean {
  return l.type === 'image' && l.link !== undefined
}

export function insertLayer(doc: CreativeDocument, layer: Layer): CreativeDocument {
  const at = insertIndex(doc, layer)
  const layers = doc.layers.slice()
  layers.splice(at, 0, layer)
  return { ...doc, layers }
}
