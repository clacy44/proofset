import { describe, expect, it } from 'vitest'
import { FONT_EMPTY, FONT_TOO_LARGE, MAX_FONT_BYTES } from '../api/fonts'
import { addAnswered, canSend, choseFile, fileProblem, NO_DRAFT, rowAfterRemoval, rowNote } from './fontsModel'

const file = new File([new Uint8Array(4)], 'Fraunces-Bold.ttf')

describe('a file that cannot be added', () => {
  it('says so before anything is sent: a file with nothing in it, and one over 10 MB', () => {
    expect(fileProblem({ size: 0 })).toBe('That file is empty.')
    expect(FONT_EMPTY).toBe('That file is empty.')
    expect(fileProblem({ size: MAX_FONT_BYTES + 1 })).toBe(FONT_TOO_LARGE)
  })

  it('lets a file of one byte up to exactly 10 MB be tried', () => {
    expect(fileProblem({ size: 1 })).toBeUndefined()
    expect(fileProblem({ size: MAX_FONT_BYTES })).toBeUndefined()
  })
})

describe('the confirmation of the license', () => {
  it('sends nothing until a file is chosen and the box is ticked, and nothing while an add is running', () => {
    expect(canSend(NO_DRAFT, false)).toBe(false)
    expect(canSend({ confirmed: true }, false)).toBe(false)
    expect(canSend(choseFile(file), false)).toBe(false)
    expect(canSend({ file, confirmed: true }, false)).toBe(true)
    expect(canSend({ file, confirmed: true }, true)).toBe(false)
  })

  it('starts unconfirmed whenever a file is chosen, also when the one before was confirmed', () => {
    expect(choseFile(file)).toEqual({ file, confirmed: false })
  })

  it('is cleared after an add that worked, with the file', () => {
    expect(addAnswered({ file, confirmed: true }, true)).toEqual(NO_DRAFT)
  })

  it('is cleared after an add that failed too, while the same file stays chosen', () => {
    const after = addAnswered({ file, confirmed: true }, false)
    expect(after).toEqual({ file, confirmed: false })
    expect(canSend(after, false)).toBe(false)
  })
})

describe('where the focus goes when a font is removed', () => {
  const rows = [{ id: 'a' }, { id: 'b' }, { id: 'c' }]

  it('goes to the row that takes its place, or the one before when it was the last', () => {
    expect(rowAfterRemoval(rows, 'a')).toBe('b')
    expect(rowAfterRemoval(rows, 'b')).toBe('c')
    expect(rowAfterRemoval(rows, 'c')).toBe('b')
  })

  it('goes to nothing (the Add font button) when no row is left, or the row is not there', () => {
    expect(rowAfterRemoval([{ id: 'a' }], 'a')).toBeUndefined()
    expect(rowAfterRemoval(rows, 'z')).toBeUndefined()
  })
})

describe('what a row says after its family', () => {
  it('is the weight in words', () => {
    expect(rowNote({ weight: 700, state: 'ready' })).toBe('Bold')
  })

  it('keeps the weight for a font whose file is gone, then says the file is gone', () => {
    expect(rowNote({ weight: 700, state: 'missing' })).toBe('Bold. Its file is gone from the workspace.')
    expect(rowNote({ weight: 400, state: 'missing' })).not.toBe(rowNote({ weight: 700, state: 'missing' }))
  })
})
