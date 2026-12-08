import { afterEach, describe, expect, it, vi } from 'vitest'
import { MAX_UPLOAD_BYTES, tooLargeMessage, uploadWithProgress } from './upload'

describe('upload size check', () => {
  it('rejects a file over 25 MB before any request is made', async () => {
    const big = { name: 'huge.png', size: MAX_UPLOAD_BYTES + 1 } as File
    await expect(uploadWithProgress(big, { brandId: 'migasol', kind: 'hero' })).rejects.toMatchObject({
      status: 413,
      message: tooLargeMessage('huge.png')
    })
  })
})

/** A stand-in for XMLHttpRequest that answers every send with one status and body. */
function stubXhr(status: number, body: string) {
  const sent: { headers: Record<string, string> }[] = []
  class FakeXhr {
    status = 0
    responseText = ''
    upload: { onprogress?: unknown } = {}
    onload?: () => void
    onerror?: () => void
    private headers: Record<string, string> = {}
    open() {}
    setRequestHeader(name: string, value: string) {
      this.headers[name] = value
    }
    send() {
      sent.push({ headers: this.headers })
      this.status = status
      this.responseText = body
      queueMicrotask(() => this.onload?.())
    }
    abort() {}
  }
  vi.stubGlobal('XMLHttpRequest', FakeXhr)
  return sent
}

describe('upload refusals', () => {
  afterEach(() => vi.unstubAllGlobals())
  const file = new File(['x'], 'photo.png', { type: 'image/png' })

  it('shows the server sentence of a 411 and a 403, and sends the guard header', async () => {
    const answers = [
      [411, 'length_required', 'An upload must say how long it is.'],
      [403, 'forbidden', 'A request that changes something must carry the header X-Studio-Request: 1.']
    ] as const
    for (const [status, code, message] of answers) {
      const sent = stubXhr(status, JSON.stringify({ error: { code, message } }))
      await expect(uploadWithProgress(file, { brandId: 'migasol', kind: 'hero' })).rejects.toMatchObject({
        status,
        code,
        message
      })
      expect(sent[0]?.headers['X-Studio-Request']).toBe('1')
    }
  })

  it('gives a sentence, not a blank, when the refusal has no envelope', async () => {
    stubXhr(411, '')
    await expect(uploadWithProgress(file, { brandId: 'migasol', kind: 'hero' })).rejects.toMatchObject({
      status: 411,
      message: expect.stringMatching(/how large an upload is/)
    })
  })
})
