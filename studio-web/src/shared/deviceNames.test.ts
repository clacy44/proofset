import { describe, expect, it } from 'vitest'
import { deviceName, deviceSlotOfName, isDeviceName, leftOutName } from './deviceNames'
import { slotName } from './slotNames'

describe('the plain name of a seam device by its slot', () => {
  it('names each kind of the rider the engine draws', () => {
    expect(deviceName('rider-1-band')).toBe('Seam band')
    expect(deviceName('rider-2-ghost')).toBe('Faint seam band')
    expect(deviceName('rider-3-outline')).toBe('Seam outline')
    expect(deviceName('rider-1-outline-2')).toBe('Seam outline 2')
    expect(deviceName('rider-1-echo-4')).toBe('Echo line 4')
    expect(deviceName('rider-2-swath-1')).toBe('Corner stroke 1')
    expect(deviceName('rider-2-dots-9')).toBe('Dot 9')
  })

  it('names the rider itself, which a layout may leave out whole, by its number only', () => {
    expect(deviceName('rider-1')).toBe('Decoration 1')
    expect(deviceName('rider-3')).toBe('Decoration 3')
  })

  it('names the panel on each side of the seam', () => {
    expect(['top', 'bottom', 'left', 'right'].map((s) => deviceName('seam-wedge-' + s))).toEqual([
      'Seam panel, top',
      'Seam panel, bottom',
      'Seam panel, left',
      'Seam panel, right'
    ])
  })

  it('counts the parts of one device when it is given every slot', () => {
    const all = ['background', 'rider-2-swath-1', 'rider-2-swath-2', 'headline']
    expect(deviceName('rider-2-swath-1', all)).toBe('Corner stroke 1 of 2')
    expect(deviceName('rider-2-swath-2', all)).toBe('Corner stroke 2 of 2')
  })

  it('gives a device drawn in one part no number, and a single part of a kind no "of"', () => {
    expect(deviceName('rider-1-band', ['rider-1-band'])).toBe('Seam band')
    expect(deviceName('rider-2-swath-1', ['rider-2-swath-1'])).toBe('Corner stroke')
    expect(deviceName('rider-1-outline', ['rider-1-outline', 'rider-1-outline-1', 'rider-1-outline-2'])).toBe(
      'Seam outline'
    )
    expect(deviceName('rider-1-outline-2', ['rider-1-outline', 'rider-1-outline-1', 'rider-1-outline-2'])).toBe(
      'Seam outline 2 of 2'
    )
  })

  it('counts the dots of a fan', () => {
    const all = Array.from({ length: 15 }, (_, i) => 'rider-2-dots-' + (i + 1))
    expect(deviceName('rider-2-dots-15', all)).toBe('Dot 15 of 15')
  })

  it('says which set when two riders draw the same kind', () => {
    const all = ['rider-1-swath-1', 'rider-1-swath-2', 'rider-3-swath-1', 'rider-3-swath-2', 'rider-2-band']
    expect(deviceName('rider-1-swath-1', all)).toBe('Corner stroke 1 of 2, set 1')
    expect(deviceName('rider-3-swath-2', all)).toBe('Corner stroke 2 of 2, set 2')
    expect(deviceName('rider-2-band', all)).toBe('Seam band')
  })

  it('leaves every other slot to the caller', () => {
    for (const s of [
      'headline',
      'logo-plate',
      'wash-1',
      'rider',
      'rider-x',
      'rider-1-frame',
      'rider-1-swath-x',
      'seam-wedge-up',
      'seam-wedge',
      ''
    ]) {
      expect(deviceName(s)).toBeUndefined()
    }
  })
})

describe('the stored names the engine gives the same layers', () => {
  it('turns each into its slot', () => {
    expect(deviceSlotOfName('Rider 2 swath 1')).toBe('rider-2-swath-1')
    expect(deviceSlotOfName('Rider 1 band')).toBe('rider-1-band')
    expect(deviceSlotOfName('Rider 1 ghost')).toBe('rider-1-ghost')
    expect(deviceSlotOfName('Rider 1 outline')).toBe('rider-1-outline')
    expect(deviceSlotOfName('Rider 3 echo 2')).toBe('rider-3-echo-2')
    expect(deviceSlotOfName('Rider 2 dots 15')).toBe('rider-2-dots-15')
    expect(deviceSlotOfName('Seam wedge top')).toBe('seam-wedge-top')
  })

  it('knows a default name from one a person typed', () => {
    expect(isDeviceName('Rider 2 swath 1')).toBe(true)
    expect(isDeviceName('Seam wedge left')).toBe(true)
    expect(isDeviceName('My rider')).toBe(false)
    expect(isDeviceName('Rider 2 swath 1 copy')).toBe(false)
    expect(isDeviceName('Wash 1')).toBe(false)
    expect(deviceSlotOfName('Wash 1')).toBeUndefined()
  })
})

describe('the plain name of a slot', () => {
  it('reads a device slot through the one table, and an unknown name falls through unchanged', () => {
    expect(slotName('rider-1')).toBe('Decoration 1')
    expect(slotName('seam-wedge-bottom')).toBe('Seam panel, bottom')
    expect(slotName('sun-halo')).toBe('Sun halo')
    expect(slotName('wash-2')).toBe('Wash 2')
  })
})

describe('the name of an item the layout left out', () => {
  it('takes the kind of a rider from the studio sentence that names it', () => {
    expect(
      leftOutName(
        'rider-1',
        "The rider-1 layer was left out: the seam's band was left out: it would lie over the badge.",
        slotName
      )
    ).toBe('Seam band')
    expect(leftOutName('rider-2', "the seam's outline was left out: it has no room", slotName)).toBe('Seam outline')
    expect(leftOutName('rider-2', "the seam's ghost was left out", slotName)).toBe('Faint seam band')
    expect(leftOutName('rider-4', "the seam's dots was left out", slotName)).toBe('Dots')
    expect(leftOutName('rider-3', 'its stroke was moved from the top left', slotName)).toBe('Corner stroke')
  })

  it('keeps the slot name where the sentence names no kind, where there is no sentence and for a slot that is not a rider', () => {
    expect(leftOutName('rider-1', 'The rider-1 layer was left out: no room.', slotName)).toBe('Decoration 1')
    expect(leftOutName('rider-1', undefined, slotName)).toBe('Decoration 1')
    expect(leftOutName('badge', "the seam's band was left out", slotName)).toBe('Badge')
    expect(leftOutName('rider-1-band', "the seam's outline was left out", slotName)).toBe('Seam band')
  })
})
