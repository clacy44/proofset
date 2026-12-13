/*
 * The one writer of the page's title. Screens give it their own words (setPageTitle); the activity layer puts "(2) " in front while
 * notices are up (setTitlePrefix). The desktop window's title follows document.title, so this is how a person looking at another
 * window learns that something finished. Neither call grows the title: each rewrites it from its two parts.
 */
let base = typeof document === 'undefined' ? '' : document.title
let prefix = ''

function write(): void {
  if (typeof document !== 'undefined') document.title = prefix + base
}

/** The screen's own title, without any prefix. */
export function setPageTitle(title: string): void {
  base = title
  write()
}

/** What goes in front of the title: '' for nothing, "(2) " for two notices. */
export function setTitlePrefix(next: string): void {
  prefix = next
  write()
}
