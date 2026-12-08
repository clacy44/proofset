/** The fonts of a brand kit in words. */
import { WEIGHT_WORDS } from '../../shared/fonts'

/** A font weight in words: 400 is "Regular", 800 is "Extra bold". A weight with no name of its own says "Weight 450". */
export const weightWord = (weight: number): string => WEIGHT_WORDS[weight] ?? 'Weight ' + weight

/** A font the kit names that is not one of the studio's own families ("brand:display"): it is shown as the brand's own font, never by its identifier. */
export const isBrandFont = (family: string): boolean => family.startsWith('brand:')

export const fontName = (family: string): string => (isBrandFont(family) ? "This brand's font" : family)
