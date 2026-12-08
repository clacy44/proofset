import type { ReactNode } from 'react'
import { errorFromResponse } from '../api/http'

/** The studio's own sentence for an answer that was not the file: its error envelope, or a plain line when it sent none. */
async function sentenceOf(res: Response): Promise<string> {
  return (await errorFromResponse(res)).message
}

function fileNameOf(res: Response, fallback: string): string {
  const header = res.headers.get('Content-Disposition') ?? ''
  const star = /filename\*=UTF-8''([^;]+)/i.exec(header)
  if (star) {
    try {
      return decodeURIComponent(star[1])
    } catch {
      // fall through to the plain form
    }
  }
  const plain = /filename="?([^";]+)"?/i.exec(header)
  return plain ? plain[1] : fallback
}

/**
 * Fetches a file the studio renders and hands it to the browser as a download; a refusal (409 brand_kit_missing, say) is told as the
 * studio's sentence through onProblem, and a new attempt starts with onProblem(undefined). What DownloadLink does on a click, for a
 * caller that has no link to click (an item of a menu).
 */
export async function downloadFile(
  href: string,
  fallbackName: string,
  onProblem: (sentence: string | undefined) => void
): Promise<void> {
  onProblem(undefined)
  try {
    const res = await fetch(href)
    if (!res.ok) {
      onProblem(await sentenceOf(res))
      return
    }
    const url = URL.createObjectURL(await res.blob())
    const a = document.createElement('a')
    a.href = url
    a.download = fileNameOf(res, fallbackName)
    document.body.appendChild(a)
    a.click()
    a.remove()
    window.setTimeout(() => URL.revokeObjectURL(url), 10_000)
  } catch {
    onProblem('The studio could not be reached.')
  }
}

export interface DownloadLinkProps {
  href: string
  /** Used when the studio names no file. */
  fallbackName: string
  className?: string
  children: ReactNode
  /** Called with the studio's sentence when it refuses the file, and with undefined when a new attempt starts. */
  onProblem: (sentence: string | undefined) => void
}

/**
 * A download that can be refused. The link still points at the file, but a click fetches it first, so a refusal (409
 * brand_kit_missing, say) is shown as the studio's sentence instead of a failed download the page never hears of.
 */
export function DownloadLink({ href, fallbackName, className, children, onProblem }: DownloadLinkProps) {
  const click = (e: React.MouseEvent<HTMLAnchorElement>) => {
    e.preventDefault()
    void downloadFile(href, fallbackName, onProblem)
  }
  return (
    <a className={className} href={href} download onClick={click}>
      {children}
    </a>
  )
}
