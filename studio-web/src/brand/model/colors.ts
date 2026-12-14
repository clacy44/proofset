/** Colors of a brand kit: the roles, their contrast, and the colors a kit derives from them. */
import type { BrandInput, LogoVariant } from '../../api/types'
import { contrast } from '../../shared/color'

export type ColorRole = 'primary' | 'secondary' | 'surface' | 'ink' | 'onAccent' | 'accent' | 'text'

export interface RoleInfo {
  role: ColorRole
  label: string
}

/** The seven colors of a brand kit, in the order they are shown. The labels are the product's one set of color words (the editor's color list says the same). */
export const COLOR_ROLES: readonly RoleInfo[] = [
  { role: 'primary', label: 'Brand' },
  { role: 'secondary', label: 'Second' },
  { role: 'surface', label: 'Background' },
  { role: 'ink', label: 'Text' },
  { role: 'accent', label: 'Button' },
  { role: 'onAccent', label: 'Button text' },
  { role: 'text', label: 'Text on brand' }
]

/** The label of a role, for the pairs listed under the colors. */
const roleLabel = (role: ColorRole): string => COLOR_ROLES.find((r) => r.role === role)!.label

/**
 * The five versions of a logo. `help` is said only where the label alone leaves a question: a limit, or which background it is for.
 * `onDark` marks the version made for a dark background: it is previewed on one, the others on a light one.
 */
export const LOGO_VARIANTS: readonly {
  variant: LogoVariant
  label: string
  help?: string
  required?: boolean
  onDark?: boolean
}[] = [
  { variant: 'primary', label: 'Primary logo', help: 'Required', required: true },
  { variant: 'secondary', label: 'Secondary logo' },
  { variant: 'mark', label: 'Logo mark' },
  { variant: 'light', label: 'Light logo', help: 'On dark', onDark: true },
  { variant: 'dark', label: 'Dark logo', help: 'On light' }
]

/** "#abc" or "ABCDEF" to "#ABCDEF"; the text unchanged when it is no color. */
export function normalizeHex(s: string): string {
  const t = s.trim().replace(/^#?/, '')
  if (/^[0-9a-f]{3}$/i.test(t))
    return (
      '#' +
      t
        .split('')
        .map((c) => c + c)
        .join('')
    ).toUpperCase()
  if (/^[0-9a-f]{6}$/i.test(t)) return ('#' + t).toUpperCase()
  return s.trim()
}

export type Grade = 'good' | 'large' | 'low' | 'unknown'

/** 4.5 reads for any text; 3 reads for large text only; below that it does not read. */
export function grade(ratio: number): Grade {
  if (Number.isNaN(ratio)) return 'unknown'
  return ratio >= 4.5 ? 'good' : ratio >= 3 ? 'large' : 'low'
}

export const GRADE_WORDS: Record<Grade, string> = {
  good: 'Reads well',
  large: 'Large text only',
  low: 'Hard to read',
  unknown: 'Not a color'
}

export interface ContrastRow {
  id: string
  label: string
  foreground: string
  background: string
  ratio: number
  grade: Grade
}

/**
 * A brand kit with no colors of its own has them derived by the server and reports them as tokens.
 * This returns the brand with those derived colors filled in, so the form can show and edit them; it is only
 * used for what is shown, so a brand that is saved without a color change keeps its colors derived.
 */
export function withDerivedColors(brand: BrandInput, tokens: Record<string, string>): BrandInput {
  if (brand.colors) return brand
  const pick = (k: string) => tokens[k] ?? ''
  return {
    ...brand,
    colors: {
      primary: pick('primary'),
      secondary: pick('secondary'),
      surface: pick('surface'),
      ink: pick('ink'),
      onAccent: pick('onAccent')
    }
  }
}

/** The color of a role, from the brand as the form holds it. */
export function colorOf(brand: BrandInput, role: ColorRole): string {
  switch (role) {
    case 'accent':
      return brand.accentColor
    case 'text':
      return brand.textColor
    default:
      return brand.colors?.[role] ?? ''
  }
}

/** Sets the color of a role. */
export function withColor(brand: BrandInput, role: ColorRole, value: string): BrandInput {
  if (role === 'accent') return { ...brand, accentColor: value }
  if (role === 'text') return { ...brand, textColor: value }
  const colors = { primary: '', secondary: '', surface: '', ink: '', onAccent: '', ...brand.colors, [role]: value }
  return { ...brand, colors }
}

/** The pairs of colors that are used together, with how well each reads. */
export function contrastRows(brand: BrandInput): ContrastRow[] {
  const pairs: [string, ColorRole, ColorRole][] = [
    ['ink', 'ink', 'surface'],
    ['text', 'text', 'primary'],
    ['onAccent', 'onAccent', 'accent'],
    ['primary', 'primary', 'surface']
  ]
  return pairs.map(([id, fg, bg]) => {
    // "Text on brand" already says what it is set on
    const label = fg === 'text' ? roleLabel(fg) : roleLabel(fg) + ' on ' + roleLabel(bg).toLowerCase()
    const foreground = colorOf(brand, fg)
    const background = colorOf(brand, bg)
    const ratio = contrast(foreground, background)
    return { id, label, foreground, background, ratio, grade: grade(ratio) }
  })
}

/** "12.1:1". */
export const ratioText = (r: number): string => (Number.isNaN(r) ? 'n/a' : r.toFixed(1) + ':1')
