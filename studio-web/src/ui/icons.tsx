import type { ReactNode, SVGProps } from 'react'

/*
 * The line icons of the Proof Sheet direction: 24 px grid, 1.6 stroke, round caps and joins, drawn in
 * currentColor so they follow the text around them.
 */
const PATHS = {
  chev: (
    <>
      <path d="M6 9l6 6 6-6" />
    </>
  ),
  check: (
    <>
      <path d="M5 12.5l4.5 4.5L19 7.5" />
    </>
  ),
  plus: (
    <>
      <path d="M12 5v14M5 12h14" />
    </>
  ),
  minus: (
    <>
      <path d="M5 12h14" />
    </>
  ),
  regen: (
    <>
      <path d="M20 12a8 8 0 1 1-2.6-5.9M20 4v5h-5" />
    </>
  ),
  replace: (
    <>
      <rect x="3.5" y="4.5" width="17" height="15" rx="1.5" />
      <path d="M4 17l5-5 4 4 3-3 4 4" />
      <circle cx="9" cy="9.5" r="1.3" />
    </>
  ),
  ref: (
    <>
      <path d="M4 8h3l1.5-2h7L17 8h3v11H4z" />
      <circle cx="12" cy="13" r="3.2" />
    </>
  ),
  crop: (
    <>
      <path d="M7 3v14h14M3 7h14v14" />
    </>
  ),
  move: (
    <>
      <path d="M12 3v18M3 12h18M12 3l-3 3M12 3l3 3M12 21l-3-3M12 21l3-3M3 12l3-3M3 12l3 3M21 12l-3-3M21 12l-3 3" />
    </>
  ),
  spark: (
    <>
      <path d="M12 3l1.9 5.1L19 10l-5.1 1.9L12 17l-1.9-5.1L5 10l5.1-1.9zM19 16l.8 2.2L22 19l-2.2.8L19 22l-.8-2.2L16 19l2.2-.8z" />
    </>
  ),
  arrow: (
    <>
      <path d="M5 12h14M13 6l6 6-6 6" />
    </>
  ),
  down: (
    <>
      <path d="M12 4v11M7 11l5 5 5-5M5 20h14" />
    </>
  ),
  safe: (
    <>
      <rect x="3.5" y="3.5" width="17" height="17" strokeDasharray="3 2.4" />
      <rect x="8" y="8" width="8" height="8" />
    </>
  ),
  ext: (
    <>
      <path d="M7 17L17 7M9 7h8v8" />
    </>
  ),
  grid: (
    <>
      <rect x="4" y="4" width="6.5" height="6.5" />
      <rect x="13.5" y="4" width="6.5" height="6.5" />
      <rect x="4" y="13.5" width="6.5" height="6.5" />
      <rect x="13.5" y="13.5" width="6.5" height="6.5" />
    </>
  ),
  lock: (
    <>
      <rect x="5" y="10.5" width="14" height="9.5" rx="1.2" />
      <path d="M8 10.5V8a4 4 0 0 1 8 0v2.5" />
    </>
  ),
  undo: (
    <>
      <path d="M9 7L4.5 11.5 9 16M5 11.5h8.5a5.5 5.5 0 0 1 0 11H11" />
    </>
  ),
  redo: (
    <>
      <path d="M15 7l4.5 4.5L15 16M19 11.5h-8.5a5.5 5.5 0 0 0 0 11H13" />
    </>
  ),
  text: (
    <>
      <path d="M5 6.5V5h14v1.5M12 5v14M9 19h6" />
    </>
  ),
  layers: (
    <>
      <path d="M12 4l8.5 4.5L12 13 3.5 8.5zM3.5 12.5L12 17l8.5-4.5M3.5 16L12 20.5 20.5 16" />
    </>
  ),
  eye: (
    <>
      <path d="M2.5 12S6 5.5 12 5.5 21.5 12 21.5 12 18 18.5 12 18.5 2.5 12 2.5 12z" />
      <circle cx="12" cy="12" r="2.8" />
    </>
  ),
  trash: (
    <>
      <path d="M4.5 7h15M9.5 7V4.5h5V7M6.5 7l1 13h9l1-13M10 10.5v6M14 10.5v6" />
    </>
  ),
  copy: (
    <>
      <rect x="8.5" y="8.5" width="11" height="11" rx="1.2" />
      <path d="M15.5 8.5V5.5a1 1 0 0 0-1-1h-9a1 1 0 0 0-1 1v9a1 1 0 0 0 1 1h3" />
    </>
  ),
  archive: (
    <>
      <rect x="3.5" y="4.5" width="17" height="4.5" rx="1" />
      <path d="M5.5 9v10h13V9M10 13h4" />
    </>
  ),
  search: (
    <>
      <circle cx="10.5" cy="10.5" r="6" />
      <path d="M15 15l5 5" />
    </>
  ),
  upload: (
    <>
      <path d="M12 16V5M7 9.5L12 4.5l5 5M5 19.5h14" />
    </>
  ),
  list: (
    <>
      <path d="M9 6.5h11M9 12h11M9 17.5h11" />
      <circle cx="4.8" cy="6.5" r=".6" />
      <circle cx="4.8" cy="12" r=".6" />
      <circle cx="4.8" cy="17.5" r=".6" />
    </>
  ),
  wand: (
    <>
      <path d="M5 19L15.5 8.5M14 4.5l1 2.2 2.2 1-2.2 1-1 2.2-1-2.2-2.2-1 2.2-1zM19 14l.6 1.4 1.4.6-1.4.6L19 18l-.6-1.4-1.4-.6 1.4-.6z" />
    </>
  ),
  x: (
    <>
      <path d="M6 6l12 12M18 6L6 18" />
    </>
  ),
  more: (
    <>
      <circle cx="5.5" cy="12" r="1" fill="currentColor" />
      <circle cx="12" cy="12" r="1" fill="currentColor" />
      <circle cx="18.5" cy="12" r="1" fill="currentColor" />
    </>
  ),
  warn: (
    <>
      <path d="M12 4.5l9 15.5H3zM12 10v4.5M12 17v.4" />
    </>
  ),
  pointer: (
    <>
      <path d="M6 4l12 7.5-5.2 1.3-2.6 5.2z" />
    </>
  ),
  shape: (
    <>
      <circle cx="9" cy="10" r="5" />
      <rect x="11.5" y="11.5" width="8" height="8" rx="1" />
    </>
  ),
  image: (
    <>
      <rect x="3.5" y="4.5" width="17" height="15" rx="1.5" />
      <path d="M4 17l5-5 4 4 3-3 4 4" />
      <circle cx="9" cy="9.5" r="1.3" />
    </>
  ),
  compare: (
    <>
      <rect x="3.5" y="5" width="7.5" height="14" rx="1" />
      <rect x="13" y="5" width="7.5" height="14" rx="1" />
    </>
  ),
  hand: (
    <>
      <path d="M8 12V6.2a1.2 1.2 0 0 1 2.4 0V11M10.4 10V4.7a1.2 1.2 0 0 1 2.4 0V10.5M12.8 10.5V6a1.2 1.2 0 0 1 2.4 0v5.5M15.2 9.5a1.2 1.2 0 0 1 2.4 0V15a6 6 0 0 1-6 6 5.5 5.5 0 0 1-4.7-2.7L4.5 14.5a1.3 1.3 0 0 1 2-1.6L8 14.5" />
    </>
  ),
  target: (
    <>
      <circle cx="12" cy="12" r="6" />
      <circle cx="12" cy="12" r="1.6" />
      <path d="M12 1.5v7M12 15.5v7M1.5 12h7M15.5 12h7" />
    </>
  ),
} satisfies Record<string, ReactNode>

export type IconName = keyof typeof PATHS

export const ICON_NAMES = Object.keys(PATHS) as IconName[]

export interface IconProps extends Omit<SVGProps<SVGSVGElement>, 'children'> {
  name: IconName
  /** Pixel size of the square; the stylesheet default is 16. */
  size?: number
  /** Stroke width; the stylesheet default is 1.6. */
  strokeWidth?: number
}

export function Icon({ name, size, strokeWidth, className, style, ...rest }: IconProps) {
  const sized = size === undefined ? style : { width: size, height: size, ...style }
  return (
    <svg
      viewBox="0 0 24 24"
      className={className ? 'i ' + className : 'i'}
      style={strokeWidth === undefined ? sized : { strokeWidth, ...sized }}
      aria-hidden="true"
      focusable="false"
      {...rest}
    >
      {PATHS[name]}
    </svg>
  )
}
