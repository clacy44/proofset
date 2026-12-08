/** Colour arithmetic shared by the brand kit and the editor. A colour here is "#RRGGBB". */

const HEX = /^#[0-9a-f]{6}$/i

/** Is this text a colour written as "#RRGGBB"? Spaces round it are ignored. */
export const isHex = (s: string): boolean => HEX.test(s.trim())

function channel(v: number): number {
  const c = v / 255
  return c <= 0.03928 ? c / 12.92 : Math.pow((c + 0.055) / 1.055, 2.4)
}

/** The WCAG relative luminance of a "#rrggbb" colour, 0 (black) to 1 (white). Only the first six digits are read: an alpha pair is ignored. */
export function luminance(hex: string): number {
  const part = (i: number) => channel(parseInt(hex.slice(i, i + 2), 16))
  return 0.2126 * part(1) + 0.7152 * part(3) + 0.0722 * part(5)
}

/** WCAG contrast ratio, 1 to 21. NaN when either colour is not "#RRGGBB". */
export function contrast(a: string, b: string): number {
  if (!isHex(a) || !isHex(b)) return NaN
  const la = luminance(a)
  const lb = luminance(b)
  return (Math.max(la, lb) + 0.05) / (Math.min(la, lb) + 0.05)
}
