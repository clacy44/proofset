import { describe, expect, it } from 'vitest'
import {
  addTokens,
  announceAdd,
  announceRemove,
  chipKeyAction,
  describeChips,
  focusAfterRemove,
  hasSeparator,
  inputKeyAction,
  isRefusal,
  sameToken,
  splitTokens,
  takeFromText,
  type InputKey
} from './tokenModel'

describe('splitting what is pasted', () => {
  it('splits at commas and at line breaks, of either kind', () => {
    expect(splitTokens('a, b,c')).toEqual(['a', 'b', 'c'])
    expect(splitTokens('a\nb\r\nc')).toEqual(['a', 'b', 'c'])
    expect(splitTokens('garantizado, mejor del mundo\n  gratis ')).toEqual(['garantizado', 'mejor del mundo', 'gratis'])
  })

  it('trims each part and drops the empty ones', () => {
    expect(splitTokens('  a  ,, ,\n\n b ,')).toEqual(['a', 'b'])
    expect(splitTokens('   ')).toEqual([])
    expect(splitTokens('')).toEqual([])
  })

  it('knows when a text has something to split', () => {
    expect(hasSeparator('one word')).toBe(false)
    expect(hasSeparator('a,b')).toBe(true)
    expect(hasSeparator('a\nb')).toBe(true)
  })

  it('keeps the unfinished part in the input when text with a comma arrives from a keyboard', () => {
    expect(takeFromText('mango,', false)).toEqual({ parts: ['mango'], rest: '' })
    expect(takeFromText('mango, kiw', false)).toEqual({ parts: ['mango'], rest: 'kiw' })
    expect(takeFromText('a,b,c', false)).toEqual({ parts: ['a', 'b'], rest: 'c' })
    expect(takeFromText('a,b,c', true)).toEqual({ parts: ['a', 'b', 'c'], rest: '' })
  })
})

describe('adding', () => {
  it('adds a word, trimmed, after the others', () => {
    const o = addTokens(['one'], ['  two  '])
    expect(o.next).toEqual(['one', 'two'])
    expect(o.added).toEqual(['two'])
  })

  it('adds nothing for an empty part', () => {
    const values = ['one']
    const o = addTokens(values, ['', '   '])
    expect(o.added).toEqual([])
    expect(o.next).toEqual(['one'])
  })

  it('does not add a word twice, ignoring case, and says which chip held it', () => {
    const o = addTokens(['Garantizado', 'gratis'], ['garantizado', 'GRATIS', 'nuevo'])
    expect(o.next).toEqual(['Garantizado', 'gratis', 'nuevo'])
    expect(o.added).toEqual(['nuevo'])
    expect(o.duplicates).toEqual(['Garantizado', 'gratis'])
    expect(sameToken('Á', 'á')).toBe(true)
  })

  it('does not add the same word twice from one paste', () => {
    const o = addTokens([], ['a', 'A', 'b'])
    expect(o.next).toEqual(['a', 'b'])
    expect(o.duplicates).toEqual(['a'])
  })

  it('leaves out a word longer than the limit and says so', () => {
    const o = addTokens([], ['short', 'far too long for this'], { maxLength: 8 })
    expect(o.next).toEqual(['short'])
    expect(o.tooLong).toEqual(['far too long for this'])
  })

  it('stops at the most chips allowed', () => {
    const o = addTokens(['a', 'b'], ['c', 'd', 'e'], { max: 3 })
    expect(o.next).toEqual(['a', 'b', 'c'])
    expect(o.overflow).toEqual(['d', 'e'])
    expect(addTokens(['a', 'b', 'c'], ['d'], { max: 3 }).added).toEqual([])
  })

  it('still reports a repeat when the field is full', () => {
    expect(addTokens(['a', 'b'], ['A'], { max: 2 }).duplicates).toEqual(['a'])
  })
})

describe('what is announced', () => {
  it('names what was added, up to three, then counts', () => {
    expect(announceAdd(addTokens([], ['MigaSol']))).toBe('Added MigaSol.')
    expect(announceAdd(addTokens([], ['a', 'b']))).toBe('Added 2: a, b.')
    expect(announceAdd(addTokens([], ['a', 'b', 'c', 'd']))).toBe('Added 4.')
  })

  it('says a repeat is already there', () => {
    expect(announceAdd(addTokens(['MigaSol'], ['migasol']))).toBe('MigaSol is already there.')
    expect(announceAdd(addTokens(['a', 'b'], ['a', 'b']))).toBe('2 were already there.')
  })

  it('says what was refused and why', () => {
    const limits = { max: 2, maxLength: 5 }
    const long = addTokens([], ['toolongword'], limits)
    expect(announceAdd(long, limits)).toBe('Too long: 5 characters at most.')
    expect(isRefusal(long)).toBe(true)
    const full = addTokens(['a', 'b'], ['c'], limits)
    expect(announceAdd(full, limits)).toBe('Only 2 allowed.')
    expect(isRefusal(full)).toBe(true)
    expect(isRefusal(addTokens([], ['a']))).toBe(false)
    expect(isRefusal(addTokens(['a'], ['A']))).toBe(false)
  })

  it('combines what went in with what did not', () => {
    expect(announceAdd(addTokens(['a'], ['A', 'b']))).toBe('Added b. a is already there.')
  })

  it('says nothing for nothing', () => {
    expect(announceAdd(addTokens([], ['  ']))).toBe('')
  })

  it('announces a removal', () => {
    expect(announceRemove('MigaSol')).toBe('Removed MigaSol.')
  })
})

describe('keys in the input', () => {
  const key = (over: Partial<InputKey>): InputKey => ({
    key: 'a',
    text: '',
    selectionStart: 0,
    selectionEnd: 0,
    count: 2,
    ...over
  })

  it('adds on Enter and on a comma, whatever is typed', () => {
    expect(inputKeyAction(key({ key: 'Enter', text: 'word' }))).toBe('commit')
    expect(inputKeyAction(key({ key: ',', text: 'word' }))).toBe('commit')
    expect(inputKeyAction(key({ key: 'Enter', text: '', count: 0 }))).toBe('commit') // swallowed: it never submits the form
  })

  it('leaves Enter alone while an input method is composing', () => {
    expect(inputKeyAction(key({ key: 'Enter', text: 'に', composing: true }))).toBeNull()
  })

  it('selects the last chip on Backspace in an empty input, not when there is text', () => {
    expect(inputKeyAction(key({ key: 'Backspace' }))).toBe('selectLast')
    expect(inputKeyAction(key({ key: 'Backspace', text: 'x', selectionStart: 1, selectionEnd: 1 }))).toBeNull()
    expect(inputKeyAction(key({ key: 'Backspace', count: 0 }))).toBeNull()
  })

  it('does not select a chip from a held Backspace', () => {
    expect(inputKeyAction(key({ key: 'Backspace', repeat: true }))).toBeNull()
  })

  it('goes to the last chip on Left only when the caret is at the start', () => {
    expect(inputKeyAction(key({ key: 'ArrowLeft' }))).toBe('selectLast')
    expect(inputKeyAction(key({ key: 'ArrowLeft', text: 'ab', selectionStart: 1, selectionEnd: 1 }))).toBeNull()
    expect(inputKeyAction(key({ key: 'ArrowLeft', text: 'ab', selectionStart: 0, selectionEnd: 2 }))).toBeNull()
  })

  it('leaves Left to the caret when there is text, even at the very start', () => {
    // half-typed text must not be turned into a chip by walking the caret to its start and pressing Left
    expect(inputKeyAction(key({ key: 'ArrowLeft', text: 'half typed', selectionStart: 0, selectionEnd: 0 }))).toBeNull()
    expect(inputKeyAction(key({ key: 'ArrowLeft', text: ' ', selectionStart: 0, selectionEnd: 0 }))).toBeNull()
  })

  it('leaves letters to the input', () => {
    expect(inputKeyAction(key({ key: 'x' }))).toBeNull()
  })

  it('adds on a comma unless the field does not split on commas, and still on Enter', () => {
    expect(inputKeyAction(key({ key: ',', text: 'Fresh', splitOnComma: true }))).toBe('commit')
    expect(inputKeyAction(key({ key: ',', text: 'Fresh', splitOnComma: false }))).toBeNull()
    expect(inputKeyAction(key({ key: 'Enter', text: 'Fresh, every morning.', splitOnComma: false }))).toBe('commit')
  })
})

describe('a field that does not split on commas', () => {
  const sentence = 'Fresh, every morning.'

  it('treats a comma as an ordinary character and a line break as the end of a word', () => {
    expect(hasSeparator(sentence, false)).toBe(false)
    expect(hasSeparator('a\nb', false)).toBe(true)
    expect(hasSeparator('a\r\nb', false)).toBe(true)
    expect(hasSeparator(sentence)).toBe(true) // the default is the comma splitting
    expect(hasSeparator(sentence, true)).toBe(true)
  })

  it('splits a paste at line breaks only, keeping every comma inside its line', () => {
    expect(splitTokens('Fresh, every morning.\nReady in minutes, not hours.\n', false)).toEqual([
      'Fresh, every morning.',
      'Ready in minutes, not hours.'
    ])
    expect(splitTokens(sentence, false)).toEqual([sentence])
    expect(splitTokens(sentence)).toEqual(['Fresh', 'every morning.'])
  })

  it('keeps the unfinished line in the input when a line break arrives from a keyboard', () => {
    expect(takeFromText('One, two\nThree, fo', false, false)).toEqual({ parts: ['One, two'], rest: 'Three, fo' })
    expect(takeFromText('One, two\n', false, false)).toEqual({ parts: ['One, two'], rest: '' })
    expect(takeFromText('One, two\nThree, four', true, false)).toEqual({ parts: ['One, two', 'Three, four'], rest: '' })
    // a comma at the end is not the end of a line here
    expect(takeFromText('One,', true, false)).toEqual({ parts: ['One,'], rest: '' })
    expect(takeFromText('a,b,c', false)).toEqual({ parts: ['a', 'b'], rest: 'c' }) // unchanged by default
  })
})

describe('what a screen reader hears about the chips', () => {
  it('says nothing for none, and names the first three', () => {
    expect(describeChips([])).toBe('')
    expect(describeChips(['a'])).toBe('1 word: a.')
    expect(describeChips(['a', 'b'])).toBe('2 words: a, b.')
    expect(describeChips(['a', 'b', 'c'])).toBe('3 words: a, b, c.')
  })

  it('counts the rest after the first three', () => {
    expect(describeChips(['a', 'b', 'c', 'd'])).toBe('4 words: a, b, c, …and 1 more.')
    expect(describeChips(['a', 'b', 'c', 'd', 'e', 'f'])).toBe('6 words: a, b, c, …and 3 more.')
  })
})

describe('keys on a chip', () => {
  it('moves along the chips without wrapping, and Right on the last goes back to the input', () => {
    expect(chipKeyAction('ArrowLeft', 2, 3)).toEqual({ type: 'chip', index: 1 })
    expect(chipKeyAction('ArrowLeft', 0, 3)).toBeNull()
    expect(chipKeyAction('ArrowRight', 0, 3)).toEqual({ type: 'chip', index: 1 })
    expect(chipKeyAction('ArrowRight', 2, 3)).toEqual({ type: 'input' })
    expect(chipKeyAction('Home', 2, 3)).toEqual({ type: 'chip', index: 0 })
    expect(chipKeyAction('End', 0, 3)).toEqual({ type: 'chip', index: 2 })
  })

  it('removes on Delete and on Backspace, one chip per press', () => {
    expect(chipKeyAction('Delete', 1, 3)).toEqual({ type: 'remove' })
    expect(chipKeyAction('Backspace', 1, 3)).toEqual({ type: 'remove' })
    expect(chipKeyAction('Backspace', 1, 3, true)).toBeNull()
  })

  it('goes back to typing on Escape and Enter', () => {
    expect(chipKeyAction('Escape', 1, 3)).toEqual({ type: 'input' })
    expect(chipKeyAction('Enter', 1, 3)).toEqual({ type: 'input' })
    expect(chipKeyAction('a', 1, 3)).toBeNull()
  })

  it('puts the focus on the chip that took the removed ones place, or on the input', () => {
    expect(focusAfterRemove(1, 2)).toEqual({ type: 'chip', index: 1 })
    expect(focusAfterRemove(2, 2)).toEqual({ type: 'input' })
    expect(focusAfterRemove(0, 0)).toEqual({ type: 'input' })
  })
})
