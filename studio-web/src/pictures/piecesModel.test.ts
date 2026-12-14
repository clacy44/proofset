import { describe, expect, it } from 'vitest'
import type { Asset } from '../api/types'
import {
  holdsSeveral,
  keepBusy,
  keepName,
  piecesHeld,
  piecesLine,
  readBack,
  SAVED_NOT_SET,
  savedNotSetLine
} from './piecesModel'

const cutOf = (pieces: number) =>
  ({ cutout: { canvasWidth: 10, canvasHeight: 10, x: 0, y: 0, pieces } }) as Pick<Asset, 'cutout'>

describe('how many things a picture holds', () => {
  it('reads the number a cut-out records', () => {
    expect(piecesHeld(cutOf(3))).toBe(3)
    expect(piecesHeld(cutOf(1))).toBe(1)
  })

  it('reads one for a picture that has no cut-out facts, one not read yet and one that is gone', () => {
    expect(piecesHeld({})).toBe(1)
    expect(piecesHeld(undefined)).toBe(1)
    expect(piecesHeld(null)).toBe(1)
  })

  it('offers to keep the largest only for a picture that holds more than one thing', () => {
    expect(holdsSeveral(cutOf(2))).toBe(true)
    expect(holdsSeveral(cutOf(1))).toBe(false)
    expect(holdsSeveral({})).toBe(false)
    expect(holdsSeveral(undefined)).toBe(false)
  })

  it('says the number in one plain sentence', () => {
    expect(piecesLine(2)).toBe('Holds 2 separate things.')
    expect(piecesLine(7)).toBe('Holds 7 separate things.')
  })
})

describe('the button of a card that holds several things', () => {
  it('carries the name of the product in its name', () => {
    expect(keepName('Coffee bag')).toBe('Keep only the largest thing in the picture of Coffee bag')
  })

  it('is at work while a request is on its way', () => {
    expect(keepBusy(true, undefined, 'ast_a')).toBe(true)
    expect(keepBusy(true, 'ast_a', 'ast_a')).toBe(true)
  })

  it('stays at work after the request has ended, until the product picture is another one', () => {
    expect(keepBusy(false, 'ast_a', 'ast_a')).toBe(true)
    expect(keepBusy(false, 'ast_a', 'ast_b')).toBe(false)
    expect(keepBusy(false, 'ast_a', undefined)).toBe(false)
  })

  it('is at rest before any click', () => {
    expect(keepBusy(false, undefined, 'ast_a')).toBe(false)
  })

  it('says a cut-out that is saved but not set in one plain sentence, then the reason', () => {
    expect(SAVED_NOT_SET).toBe(
      'The cut-out with only the largest thing is saved in the library, but it could not be set as the product picture.'
    )
    expect(savedNotSetLine('The campaign changed meanwhile.')).toBe(SAVED_NOT_SET + ' The campaign changed meanwhile.')
  })
})

describe('reading the campaign back after a change', () => {
  it('is not over while no read has ended since the change succeeded', () => {
    expect(readBack(4, 4)).toBe(false)
  })

  it('is over when a read has ended since, whether it ended with the new picture or with a failure', () => {
    expect(readBack(4, 5)).toBe(true)
    expect(readBack(0, 1)).toBe(true)
  })

  it('has nothing to wait for when no change succeeded', () => {
    expect(readBack(undefined, 9)).toBe(false)
  })
})
