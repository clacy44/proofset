import type { ReactNode, SVGProps } from 'react'

/*
 * Line icons the editor needs that the design system's set does not have: the same 24 px grid, round caps and joins,
 * drawn in currentColor.
 */
const PATHS = {
  eyeOn: (
    <>
      <path d="M2.5 12S6 5.5 12 5.5 21.5 12 21.5 12 18 18.5 12 18.5 2.5 12 2.5 12z" />
      <circle cx="12" cy="12" r="2.8" />
    </>
  ),
  lockOn: (
    <>
      <rect x="5" y="10.5" width="14" height="9.5" rx="1.2" />
      <path d="M8 10.5V8a4 4 0 0 1 8 0v2.5" />
    </>
  ),
  eyeOff: (
    <>
      <path d="M3 3l18 18M10.6 5.7A9.6 9.6 0 0 1 12 5.5c6 0 9.5 6.5 9.5 6.5a16 16 0 0 1-3.2 3.9M6.6 7.1A16 16 0 0 0 2.5 12S6 18.5 12 18.5a9.4 9.4 0 0 0 4-.9M9.9 9.9a3 3 0 0 0 4.2 4.2" />
    </>
  ),
  unlock: (
    <>
      <rect x="5" y="10.5" width="14" height="9.5" rx="1.2" />
      <path d="M8 10.5V8a4 4 0 0 1 7.5-1.9" />
    </>
  ),
  rect: (
    <>
      <rect x="4" y="6" width="16" height="12" rx="1.5" />
    </>
  ),
  ellipse: (
    <>
      <ellipse cx="12" cy="12" rx="8" ry="6.5" />
    </>
  ),
  cta: (
    <>
      <rect x="3" y="8" width="18" height="8" rx="4" />
      <path d="M9 12h6M13 10l2 2-2 2" />
    </>
  ),
  badge: (
    <>
      <path d="M12 3.5l2.3 1.9 3-.2.8 2.9 2.6 1.5-1.2 2.8 1.2 2.8-2.6 1.5-.8 2.9-3-.2L12 20.5l-2.3-1.9-3 .2-.8-2.9-2.6-1.5L4.5 11.6 3.3 8.8l2.6-1.5.8-2.9 3 .2z" />
    </>
  ),
  logo: (
    <>
      <circle cx="12" cy="12" r="8" />
      <path d="M8.5 15.5V9l3.5 4 3.5-4v6.5" />
    </>
  ),
  group: (
    <>
      <path d="M4 8.5V6a1.5 1.5 0 0 1 1.5-1.5H8M16 4.5h2.5A1.5 1.5 0 0 1 20 6v2.5M20 15.5V18a1.5 1.5 0 0 1-1.5 1.5H16M8 19.5H5.5A1.5 1.5 0 0 1 4 18v-2.5" />
      <rect x="8" y="8" width="8" height="8" rx="1" />
    </>
  ),
  chevRight: (
    <>
      <path d="M9 6l6 6-6 6" />
    </>
  ),
  alignLeft: (
    <>
      <path d="M4 4v16M8 7h12M8 14h7" />
    </>
  ),
  alignCenterH: (
    <>
      <path d="M12 3v18M6 7h12M8.5 14h7" />
    </>
  ),
  alignRight: (
    <>
      <path d="M20 4v16M4 7h12M9 14h7" />
    </>
  ),
  alignTop: (
    <>
      <path d="M4 4h16M7 8v12M14 8v7" />
    </>
  ),
  alignMiddleV: (
    <>
      <path d="M3 12h18M7 6v12M14 8.5v7" />
    </>
  ),
  alignBottom: (
    <>
      <path d="M4 20h16M7 4v12M14 9v7" />
    </>
  ),
  distributeH: (
    <>
      <path d="M4 4v16M20 4v16M10 8h4v8h-4z" />
    </>
  ),
  distributeV: (
    <>
      <path d="M4 4h16M4 20h16M8 10h8v4H8z" />
    </>
  ),
  front: (
    <>
      <rect x="4" y="4" width="10" height="10" rx="1" />
      <path d="M10 20h10V10" />
    </>
  ),
  back: (
    <>
      <rect x="10" y="10" width="10" height="10" rx="1" />
      <path d="M4 14V4h10" />
    </>
  ),
  cursor: (
    <>
      <path d="M6 4l12 7.5-5.2 1.3-2.6 5.2z" />
    </>
  ),
  link: (
    <>
      <path d="M10 14a4 4 0 0 0 5.7 0l3-3a4 4 0 0 0-5.7-5.7l-1 1M14 10a4 4 0 0 0-5.7 0l-3 3a4 4 0 0 0 5.7 5.7l1-1" />
    </>
  ),
  unlink: (
    <>
      <path d="M10 14a4 4 0 0 0 5.7 0l3-3a4 4 0 0 0-5.7-5.7l-1 1M14 10a4 4 0 0 0-5.7 0l-3 3a4 4 0 0 0 5.7 5.7l1-1M4 4l3 3M20 20l-3-3" />
    </>
  ),
  zoomIn: (
    <>
      <circle cx="10.5" cy="10.5" r="6" />
      <path d="M15 15l5 5M10.5 8v5M8 10.5h5" />
    </>
  ),
  zoomOut: (
    <>
      <circle cx="10.5" cy="10.5" r="6" />
      <path d="M15 15l5 5M8 10.5h5" />
    </>
  ),
  trash: (
    <>
      <path d="M4.5 7h15M9.5 7V4.5h5V7M6.5 7l1 13h9l1-13M10 10.5v6M14 10.5v6" />
    </>
  ),
  duplicate: (
    <>
      <rect x="8.5" y="8.5" width="11" height="11" rx="1.2" />
      <path d="M15.5 8.5V5.5a1 1 0 0 0-1-1h-9a1 1 0 0 0-1 1v9a1 1 0 0 0 1 1h3" />
    </>
  ),
  done: (
    <>
      <circle cx="12" cy="12" r="8.5" />
      <path d="M8.5 12.3l2.4 2.4 4.6-4.9" />
    </>
  ),
  keyboard: (
    <>
      <rect x="2.5" y="6" width="19" height="12" rx="2" />
      <path d="M6 10h.01M9.5 10h.01M13 10h.01M16.5 10h.01M7 14h10" />
    </>
  ),
  grip: (
    <>
      <path strokeWidth="2.6" d="M9 6h.01M15 6h.01M9 12h.01M15 12h.01M9 18h.01M15 18h.01" />
    </>
  ),
  cloud: (
    <>
      <path d="M7 18a4 4 0 0 1-.5-8 5.5 5.5 0 0 1 10.6 1.2A3.4 3.4 0 0 1 17 18z" />
    </>
  ),
} satisfies Record<string, ReactNode>

export type EditorIconName = keyof typeof PATHS

export interface EditorIconProps extends Omit<SVGProps<SVGSVGElement>, 'children'> {
  name: EditorIconName
  size?: number
}

export function EditorIcon({ name, size, className, style, ...rest }: EditorIconProps) {
  return (
    <svg
      viewBox="0 0 24 24"
      className={className ? 'i ' + className : 'i'}
      style={size === undefined ? style : { width: size, height: size, ...style }}
      aria-hidden="true"
      focusable="false"
      {...rest}
    >
      {PATHS[name]}
    </svg>
  )
}
