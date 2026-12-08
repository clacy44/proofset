/** Small, pure formatters shared by the screens. */

/** "1 creative", "2 creatives": the count and the word, in the singular for one. Pass the plural when it is not the word with an s. */
export const plural = (n: number, one: string, many = one + 's'): string => n + ' ' + (n === 1 ? one : many)

/** 1536000 -> "1.5 MB". */
export function formatBytes(n: number): string {
  if (n < 1024) return n + ' B'
  if (n < 1024 * 1024) return Math.round(n / 1024) + ' KB'
  return (n / (1024 * 1024)).toFixed(1) + ' MB'
}

const DAY = 86_400_000

/** "today", "yesterday", "3 days ago", "last week", or a short date for anything older. */
export function relativeDay(iso: string, now: Date = new Date()): string {
  const t = Date.parse(iso)
  if (Number.isNaN(t)) return ''
  const days = Math.floor((startOfDay(now) - startOfDay(new Date(t))) / DAY)
  if (days <= 0) return 'today'
  if (days === 1) return 'yesterday'
  if (days < 7) return days + ' days ago'
  if (days < 14) return 'last week'
  if (days < 60) return Math.floor(days / 7) + ' weeks ago'
  return new Date(t).toLocaleDateString('en-GB', { day: 'numeric', month: 'short', year: 'numeric' })
}

function startOfDay(d: Date): number {
  return new Date(d.getFullYear(), d.getMonth(), d.getDate()).getTime()
}

/** "Today 10:42", "Yesterday 16:05", "12 Nov 10:42". */
export function dayAndTime(iso: string, now: Date = new Date()): string {
  const t = new Date(iso)
  if (Number.isNaN(t.getTime())) return ''
  const hm = t.toLocaleTimeString('en-GB', { hour: '2-digit', minute: '2-digit' })
  const day = relativeDay(iso, now)
  if (day === 'today') return 'Today ' + hm
  if (day === 'yesterday') return 'Yesterday ' + hm
  return t.toLocaleDateString('en-GB', { day: 'numeric', month: 'short' }) + ' ' + hm
}

/** A name at most `max` characters long: the name is cut with an ellipsis, so the sentence around it stays whole. */
export function shortName(name: string, max = 24): string {
  const chars = Array.from(name)
  return chars.length <= max
    ? name
    : chars
        .slice(0, max - 1)
        .join('')
        .trimEnd() + '\u2026'
}
