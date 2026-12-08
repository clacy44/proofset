import { describe, expect, it } from 'vitest'
import { cell, matrix } from '../../shared/testing'
import { matrixReadIsEmpty, missingScreen } from './missingScreen'

const KEY = 'pancake/story/en'

describe('what the editor says when a creative has no document', () => {
  it('waits while the matrix loads, with no data', () => {
    expect(missingScreen(KEY, { loading: true })).toBe('wait')
  })

  it('waits while the matrix reloads, though it still holds old data without a failure', () => {
    expect(missingScreen(KEY, { loading: true, data: matrix([cell({ exists: false })]) })).toBe('wait')
  })

  it('is unknown when the matrix itself failed', () => {
    expect(missingScreen(KEY, { loading: false, error: new Error('down') })).toBe('unknown')
  })

  it('says the layout failed when the cell has a failure', () => {
    const data = matrix([
      cell({
        exists: false,
        failure: {
          templateId: 'arch',
          formatId: 'story',
          productId: 'pancake',
          locale: 'en',
          slot: 'headline',
          reason: 'too wide'
        }
      })
    ])
    expect(missingScreen(KEY, { loading: false, data })).toBe('failed')
  })

  it('says not created when the cell does not exist and has no failure', () => {
    expect(missingScreen(KEY, { loading: false, data: matrix([cell({ exists: false })]) })).toBe('notCreated')
  })

  it('asks for the document again when the cell exists, as the 404 is out of date', () => {
    expect(missingScreen(KEY, { loading: false, data: matrix([cell({ exists: true })]) })).toBe('reloadDoc')
  })

  it('says not created for a key that is not in the matrix', () => {
    expect(missingScreen(KEY, { loading: false, data: matrix([cell({ key: 'syrup/story/en' })]) })).toBe('notCreated')
  })
})

describe('which answers of the matrix read mean there is no matrix yet', () => {
  it('takes a 501 as the empty matrix and nothing else', () => {
    expect(matrixReadIsEmpty(501)).toBe(true)
    for (const status of [400, 403, 404, 409, 500, 502, 503]) expect(matrixReadIsEmpty(status)).toBe(false)
  })

  it('reads a matrix that answered 404 as one that could not be read: the creative could not be opened, never "not created"', () => {
    expect(missingScreen(KEY, { loading: false, error: new Error('There is no campaign gone.') })).toBe('unknown')
    expect(missingScreen(KEY, { loading: false, data: matrix([]) })).toBe('notCreated')
  })
})
