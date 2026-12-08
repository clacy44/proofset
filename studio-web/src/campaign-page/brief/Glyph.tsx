import type { ReactNode } from 'react'
import type { BrandView } from '../../api/types'

const FALLBACK = { surface: '#F4EFE4', primary: '#1F3D3A', secondary: '#7E918B', accent: '#E4412B' }

/** The brand kit's colors a glyph is drawn in (the defaults are for a campaign that has no kit chosen yet). */
interface Ink {
  surface: string
  primary: string
  secondary: string
  accent: string
}

type Draw = (c: Ink) => ReactNode

/** The ids a glyph is drawn for: the twelve standard designs, in the order the studio lists them. Any other id gets the neutral drawing. */
export const GLYPH_IDS = [
  'diagonal',
  'orbit',
  'arch',
  'fullbleed',
  'quiet-arcs',
  'swiss-grid',
  'poster-type',
  'gallery-mat',
  'mid-band',
  'quarter-disc',
  'ticket-stub',
  'bottom-shelf'
] as const

/*
 * One 120 by 80 drawing for each standard design, read from the design's square layout: where the picture sits and the shape that
 * gives the design its name. They are drawings of the idea, not of a creative.
 */
const DRAW: Record<string, Draw> = {
  diagonal: (c) => (
    <>
      <polygon points="0,80 0,38 120,8 120,80" fill={c.primary} opacity="0.14" />
      <rect x="10" y="12" width="46" height="6" fill={c.primary} />
      <rect x="10" y="22" width="34" height="4" fill={c.primary} opacity="0.5" />
      <rect x="10" y="32" width="20" height="8" rx="4" fill={c.accent} />
      <rect x="72" y="26" width="30" height="40" rx="3" fill={c.primary} />
    </>
  ),
  orbit: (c) => (
    <>
      <circle cx="78" cy="42" r="30" fill="none" stroke={c.accent} strokeWidth="3" />
      <circle cx="78" cy="42" r="22" fill={c.primary} opacity="0.9" />
      <rect x="10" y="14" width="42" height="6" fill={c.primary} />
      <rect x="10" y="24" width="30" height="4" fill={c.primary} opacity="0.5" />
      <rect x="10" y="60" width="20" height="8" rx="4" fill={c.accent} />
    </>
  ),
  arch: (c) => (
    <>
      <path d="M60 14 a24 24 0 0 1 24 24 v34 h-48 v-34 a24 24 0 0 1 24 -24z" fill={c.primary} opacity="0.9" />
      <rect x="52" y="44" width="16" height="22" rx="2" fill={c.accent} />
      <rect x="12" y="10" width="30" height="5" fill={c.primary} />
      <rect x="12" y="19" width="22" height="4" fill={c.primary} opacity="0.5" />
    </>
  ),
  fullbleed: (c) => (
    <>
      <rect x="0" y="0" width="120" height="80" fill={c.primary} opacity="0.85" />
      <rect x="10" y="52" width="58" height="7" fill={c.surface} />
      <rect x="10" y="63" width="38" height="4" fill={c.surface} opacity="0.7" />
      <rect x="82" y="58" width="26" height="9" rx="4.5" fill={c.accent} />
    </>
  ),
  // The picture takes the left half to its edge; hairline arcs ripple from a point on that edge, and an accent pill sits across it.
  'quiet-arcs': (c) => (
    <>
      <rect x="0" y="0" width="60" height="80" fill={c.primary} opacity="0.8" />
      <g fill="none" stroke={c.secondary}>
        <circle cx="60" cy="62" r="15" strokeWidth="6" opacity="0.14" />
        <circle cx="60" cy="62" r="12" strokeWidth="0.8" opacity="0.85" />
        <circle cx="60" cy="62" r="20" strokeWidth="0.8" opacity="0.85" />
        <circle cx="60" cy="62" r="28" strokeWidth="0.8" opacity="0.85" />
        <circle cx="60" cy="62" r="36" strokeWidth="0.8" opacity="0.85" />
      </g>
      <rect x="47" y="57" width="26" height="10" rx="5" fill={c.accent} stroke={c.surface} strokeWidth="1.5" />
      <rect x="70" y="10" width="14" height="2" fill={c.primary} opacity="0.5" />
      <rect x="70" y="16" width="40" height="6" fill={c.primary} />
      <rect x="70" y="25" width="28" height="6" fill={c.accent} />
      <rect x="70" y="35" width="34" height="2.5" fill={c.primary} opacity="0.45" />
    </>
  ),
  // The page is cut into flat tiles with hairline gutters: the picture in the largest, the words on the primary, an accent tile with a ring.
  'swiss-grid': (c) => (
    <>
      <rect width="120" height="80" fill={c.primary} />
      <rect x="44" y="0" width="76" height="47" fill={c.surface} opacity="0.3" />
      <polygon points="44,47 70,24 84,36 98,18 120,38 120,47" fill={c.surface} opacity="0.35" />
      <rect x="0" y="0" width="44" height="10" fill={c.surface} />
      <rect x="4" y="3.5" width="14" height="3" fill={c.primary} />
      <rect x="44" y="47" width="26" height="33" fill={c.secondary} />
      <rect x="70" y="47" width="50" height="33" fill={c.accent} />
      <circle cx="95" cy="63.5" r="9" fill="none" stroke={c.surface} strokeWidth="0.8" opacity="0.8" />
      <g stroke={c.surface} strokeWidth="1">
        <line x1="44" y1="0" x2="44" y2="80" />
        <line x1="44" y1="47" x2="120" y2="47" />
        <line x1="70" y1="47" x2="70" y2="80" />
        <line x1="0" y1="10" x2="44" y2="10" />
      </g>
      <rect x="6" y="17" width="28" height="6" fill={c.surface} />
      <rect x="6" y="26" width="20" height="6" fill={c.surface} />
      <rect x="6" y="36" width="26" height="2.5" fill={c.surface} opacity="0.55" />
      <rect x="6" y="58" width="18" height="7" fill={c.accent} />
    </>
  ),
  // A deep page led by a huge headline under a masthead rule and a halftone screen; a seam with a bar divides the words from the picture below.
  'poster-type': (c) => (
    <>
      <rect width="120" height="80" fill={c.primary} />
      {[0, 1, 2].map((row) =>
        [0, 1, 2, 3, 4].map((col) => (
          <circle key={row + '-' + col} cx={80 + col * 8} cy={4.5 + row * 4.5} r={0.6 + col * 0.5} fill={c.secondary} />
        ))
      )}
      <rect x="6" y="5" width="26" height="3" fill={c.surface} opacity="0.85" />
      <rect x="6" y="15" width="108" height="0.8" fill={c.surface} opacity="0.85" />
      <rect x="6" y="19" width="104" height="12" fill={c.accent} />
      <rect x="6" y="33" width="78" height="12" fill={c.surface} />
      <rect x="46" y="48" width="74" height="32" fill={c.surface} opacity="0.3" />
      <polygon points="46,80 68,62 82,72 98,56 120,76 120,80" fill={c.surface} opacity="0.35" />
      <rect x="0" y="47.5" width="120" height="0.8" fill={c.surface} opacity="0.55" />
      <rect x="6" y="46.5" width="17" height="2.6" fill={c.surface} />
      <rect x="6" y="53" width="32" height="2.5" fill={c.surface} opacity="0.6" />
      <g stroke={c.secondary} strokeWidth="0.9">
        {[0, 1, 2, 3, 4, 5, 6].map((i) => (
          <line key={i} x1={8 + i * 4} y1={72} x2={12 + i * 4} y2={65} />
        ))}
      </g>
    </>
  ),
  // A deep wall with the picture hung in a broad light mat inside a hairline frame with diamond corners, under a lamp.
  'gallery-mat': (c) => (
    <>
      <rect width="120" height="80" fill={c.primary} />
      <polygon points="60,4 46,26 74,26" fill={c.surface} opacity="0.08" />
      <rect x="54" y="2.5" width="12" height="1.5" fill={c.surface} />
      <rect x="33.5" y="10.5" width="53" height="36" fill="none" stroke={c.surface} strokeWidth="0.8" opacity="0.6" />
      {[
        [33.5, 10.5],
        [86.5, 10.5],
        [33.5, 46.5],
        [86.5, 46.5]
      ].map(([x, y]) => (
        <rect
          key={x + '-' + y}
          x={(x as number) - 1.8}
          y={(y as number) - 1.8}
          width="3.6"
          height="3.6"
          fill={c.surface}
          transform={'rotate(45 ' + x + ' ' + y + ')'}
        />
      ))}
      <rect x="36" y="13" width="48" height="31" fill={c.surface} />
      <rect x="40" y="17" width="40" height="23" fill={c.primary} opacity="0.85" />
      <polygon points="40,40 54,28 62,35 70,26 80,36 80,40" fill={c.secondary} opacity="0.7" />
      <circle cx="85" cy="12.5" r="3.2" fill={c.accent} />
      <rect x="50" y="50" width="20" height="0.9" fill={c.accent} />
      <rect x="36" y="56" width="48" height="4" fill={c.surface} opacity="0.95" />
      <rect x="46" y="63" width="28" height="2.4" fill={c.surface} opacity="0.55" />
      <rect x="46" y="69" width="28" height="7" rx="3.5" fill="none" stroke={c.surface} strokeWidth="1" />
    </>
  ),
  // The picture above and a solid colour band across the lower half carrying every word, with an accent trim, a light tab and chevrons.
  'mid-band': (c) => (
    <>
      <rect width="120" height="80" fill={c.surface} />
      <rect x="0" y="0" width="120" height="50" fill={c.primary} opacity="0.22" />
      <polygon points="0,50 0,34 24,18 40,30 66,8 94,32 120,20 120,50" fill={c.primary} opacity="0.3" />
      <rect x="0" y="50" width="120" height="1.6" fill={c.accent} />
      <rect x="0" y="52" width="120" height="23" fill={c.primary} />
      <rect x="0" y="75" width="120" height="5" fill={c.secondary} />
      {[0, 1, 2, 3, 4, 5].map((i) => (
        <polygon
          key={i}
          points={78 + i * 6 + ',75 ' + (82 + i * 6) + ',75 ' + (84 + i * 6) + ',80 ' + (80 + i * 6) + ',80'}
          fill={c.accent}
          opacity="0.55"
        />
      ))}
      <rect x="6" y="41" width="32" height="13" fill={c.surface} />
      <rect x="10" y="45" width="20" height="4.5" fill={c.primary} opacity="0.7" />
      {[0, 1, 2].map((i) => (
        <polygon
          key={i}
          points={
            74 +
            i * 9 +
            ',42 ' +
            (78 + i * 9) +
            ',46.5 ' +
            (74 + i * 9) +
            ',51 ' +
            (74 + i * 9) +
            ',48.5 ' +
            (75.5 + i * 9) +
            ',46.5 ' +
            (74 + i * 9) +
            ',44.5'
          }
          fill={c.accent}
          opacity={1 - i * 0.3}
        />
      ))}
      <rect x="6" y="57" width="52" height="5" fill={c.surface} />
      <rect x="6" y="65" width="36" height="3" fill={c.surface} opacity="0.6" />
      <rect x="74" y="59" width="28" height="9" rx="4.5" fill={c.accent} />
    </>
  ),
  // A giant dark quarter disc rising from the bottom-left corner carries the words; an accent ring and beads echo its edge; the picture stands upper right.
  'quarter-disc': (c) => (
    <>
      <rect width="120" height="80" fill={c.surface} />
      <rect x="76" y="8" width="36" height="30" fill={c.primary} opacity="0.3" />
      <polygon points="76,38 88,24 96,31 104,20 112,30 112,38" fill={c.primary} opacity="0.4" />
      <circle cx="0" cy="80" r="72" fill="none" stroke={c.secondary} strokeWidth="4" opacity="0.35" />
      <circle cx="0" cy="80" r="69" fill="none" stroke={c.accent} strokeWidth="0.9" />
      <circle cx="0" cy="80" r="66" fill={c.primary} />
      <circle cx="56.5" cy="40.4" r="2.6" fill={c.accent} />
      <circle cx="23.6" cy="15.2" r="1.8" fill={c.accent} />
      <rect x="8" y="42" width="34" height="5" fill={c.surface} />
      <rect x="8" y="50" width="26" height="5" fill={c.accent} />
      <rect x="8" y="59" width="30" height="2.4" fill={c.surface} opacity="0.55" />
      <rect x="8" y="66" width="22" height="7" rx="3.5" fill={c.accent} />
    </>
  ),
  // A ticket: a rounded picture window beside a perforation with a notch at each end, a stub with the words, and tilted cards behind.
  'ticket-stub': (c) => (
    <>
      <rect width="120" height="80" fill={c.surface} />
      <rect
        x="10"
        y="11"
        width="100"
        height="58"
        rx="3"
        fill={c.secondary}
        opacity="0.5"
        transform="rotate(-4 60 40)"
      />
      <rect
        x="10"
        y="11"
        width="100"
        height="58"
        rx="3"
        fill={c.secondary}
        opacity="0.85"
        transform="rotate(3 60 40)"
      />
      <rect x="8" y="12" width="104" height="58" rx="3" fill={c.primary} />
      <rect x="12" y="16" width="44" height="50" rx="5" fill={c.surface} opacity="0.85" />
      <polygon points="12,66 24,46 32,56 42,38 56,58 56,61 51,66" fill={c.primary} opacity="0.3" />
      {[0, 1, 2, 3, 4, 5, 6].map((i) => (
        <circle key={i} cx="60" cy={19 + i * 7} r="1.3" fill={c.surface} />
      ))}
      <circle cx="60" cy="12" r="4.5" fill={c.surface} />
      <circle cx="60" cy="70" r="4.5" fill={c.surface} />
      <rect x="66" y="21" width="16" height="2.4" fill={c.surface} opacity="0.7" />
      <rect x="66" y="27" width="40" height="6" fill={c.surface} />
      <rect x="66" y="36" width="30" height="6" fill={c.surface} />
      <rect x="66" y="52" width="24" height="8" rx="4" fill={c.accent} />
    </>
  ),
  // A thin frame; a chamfered picture window stands on an accent shelf across the bottom with light rays behind it, under a centred headline.
  'bottom-shelf': (c) => (
    <>
      <rect width="120" height="80" fill={c.surface} />
      <g fill={c.accent} opacity="0.15">
        <polygon points="60,44 8,28 8,40" />
        <polygon points="60,44 28,3 44,3" />
        <polygon points="60,44 76,3 92,3" />
        <polygon points="60,44 112,28 112,40" />
      </g>
      <rect x="3" y="3" width="114" height="74" fill="none" stroke={c.primary} strokeWidth="1" />
      <rect x="2" y="2" width="3" height="3" fill={c.accent} />
      <rect x="115" y="2" width="3" height="3" fill={c.accent} />
      <rect x="24" y="9" width="72" height="6" fill={c.primary} />
      <rect x="34" y="18" width="52" height="6" fill={c.accent} />
      <polygon points="42,28 78,28 83,33 83,58 37,58 37,33" fill={c.primary} opacity="0.9" />
      <polygon points="42,28 78,28 83,33 83,58 37,58 37,33" fill="none" stroke={c.accent} strokeWidth="0.9" />
      <rect x="3" y="58" width="114" height="14" fill={c.accent} />
      <rect x="3" y="72" width="114" height="5" fill={c.primary} />
      <ellipse cx="60" cy="58" rx="22" ry="1.8" fill={c.primary} opacity="0.3" />
      <rect x="44" y="62" width="32" height="7" rx="3.5" fill={c.primary} />
    </>
  )
}

/** The drawing for an id the page does not know: a picture block and lines of text. It belongs to no design, so it is never taken for one. */
const neutral: Draw = (c) => (
  <>
    <rect x="66" y="16" width="42" height="48" rx="3" fill={c.primary} opacity="0.35" />
    <polygon points="66,64 80,44 88,54 96,38 108,60 108,64" fill={c.primary} opacity="0.35" />
    <rect x="12" y="16" width="40" height="6" fill={c.primary} />
    <rect x="12" y="27" width="32" height="4" fill={c.primary} opacity="0.5" />
    <rect x="12" y="35" width="36" height="4" fill={c.primary} opacity="0.5" />
    <rect x="12" y="52" width="20" height="8" rx="4" fill={c.accent} />
  </>
)

/** Whether the page has a drawing of its own for this design. */
export const hasGlyph = (id: string): boolean => Object.prototype.hasOwnProperty.call(DRAW, id)

/** A small drawing of a standard design, in the colors of the chosen brand kit. The card's name says which; the drawing is not read out. */
export function Glyph({ id, brand }: { id: string; brand: BrandView | undefined }) {
  const t = brand?.tokens
  const primary = t?.primary ?? FALLBACK.primary
  const ink: Ink = {
    surface: t?.surface ?? FALLBACK.surface,
    primary,
    secondary: t?.secondary ?? FALLBACK.secondary,
    accent: t?.accent ?? FALLBACK.accent
  }
  return (
    <svg viewBox="0 0 120 80" width="120" height="80" aria-hidden="true">
      <rect width="120" height="80" fill={ink.surface} />
      {hasGlyph(id) ? DRAW[id]!(ink) : neutral(ink)}
    </svg>
  )
}
