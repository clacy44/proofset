import { describe, expect, it } from 'vitest'
import { bucketPath, exportBucketPlace, parseStorage, storageLine } from './storage'

describe('parseStorage', () => {
  it('reads the two answers the studio gives', () => {
    expect(parseStorage({ mode: 's3', location: 's3://proofset/studio' })).toEqual({
      mode: 's3',
      location: 's3://proofset/studio'
    })
    expect(parseStorage({ mode: 'local', location: null })).toEqual({ mode: 'local', location: null })
  })
  it('reads nothing from a shape it does not know', () => {
    for (const v of [
      undefined,
      null,
      'x',
      3,
      {},
      { mode: 's3' },
      { mode: 's3', location: 'file:///x' },
      { mode: 's3', location: 's3://' },
      { mode: 'nfs', location: null }
    ]) {
      expect(parseStorage(v)).toBeUndefined()
    }
  })
})

describe('bucketPath', () => {
  it('drops the scheme and a trailing slash', () => {
    expect(bucketPath('s3://proofset/studio/')).toBe('proofset/studio')
    expect(bucketPath('s3://proofset')).toBe('proofset')
    expect(bucketPath('s3://proofset/')).toBe('proofset')
    expect(bucketPath('https://proofset')).toBeUndefined()
  })
})

describe('storageLine', () => {
  it('says where everything is saved', () => {
    expect(storageLine({ mode: 's3', location: 's3://proofset/studio' })).toBe('Saved in Amazon S3: proofset/studio')
    expect(storageLine({ mode: 'local', location: null })).toBe('Saved on this computer')
  })
  it('says nothing when the studio did not answer', () => {
    expect(storageLine(undefined)).toBeUndefined()
  })
})

describe('exportBucketPlace', () => {
  it('adds the export folder to the location in S3 mode only', () => {
    expect(exportBucketPlace({ mode: 's3', location: 's3://proofset/studio' }, 'summer', 'exp_1')).toBe(
      'proofset/studio/campaigns/summer/exports/exp_1/'
    )
    expect(exportBucketPlace({ mode: 'local', location: null }, 'summer', 'exp_1')).toBeUndefined()
    expect(exportBucketPlace(undefined, 'summer', 'exp_1')).toBeUndefined()
  })
})
