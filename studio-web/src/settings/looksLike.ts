/*
 * A guess, from a model's name alone, of what kind of model it is. The guess is used only to order and fold the long list a provider
 * sends: the names that look right come first and the others sit behind "All N models". It never refuses a name: every name the
 * provider lists can still be chosen, and a name that is typed or saved is kept whatever it looks like.
 */

/** The kinds of model the Models part lets a person choose a name for. */
export type NameKind = 'picture' | 'language'

/** The words that mark a picture model. A word matches at the start of a part of the name: "image" also finds "imagen" and "images". */
export const PICTURE_WORDS: readonly string[] = ['image', 'dall-e', 'banana']

/**
 * The words that mark a model that is not a chat model, by what it is for. A language model is a name with none of these and none of
 * the picture words. Add a word here when a provider lists a new kind of model that is not meant for writing designs.
 */
export const OTHER_WORDS: Readonly<Record<string, readonly string[]>> = {
  speechAndSound: ['tts', 'audio', 'speech', 'voice', 'whisper', 'transcribe', 'realtime', 'live'],
  embedding: ['embed'],
  moderation: ['moderation'],
  videoAndMusic: ['veo', 'sora', 'lyria', 'video', 'music'],
  agentsAndTools: ['robotics', 'computer-use', 'deep-research', 'aqa'],
  completionsOnly: ['davinci', 'babbage', 'instruct']
}

const wordsPattern = (words: readonly string[]): RegExp => new RegExp('(^|[^a-z0-9])(' + words.join('|') + ')', 'i')

const PICTURE = wordsPattern(PICTURE_WORDS)
const OTHER = wordsPattern(Object.values(OTHER_WORDS).flat())

/** Whether the name looks like a model of the kind. A guess from the name, for ordering and folding a list only. */
export function looksLike(name: string, kind: NameKind): boolean {
  return kind === 'picture' ? PICTURE.test(name) : !PICTURE.test(name) && !OTHER.test(name)
}

/** A date that ends a name: 2025-04-14, 04-2026, 20250414 or 0613. */
const DATE_END = /-(\d{4}-\d{2}-\d{2}|\d{2}-\d{4}|\d{8}|\d{4})$/

/** The name without the date that ends it, or undefined when it does not end in one. */
export function withoutDate(name: string): string | undefined {
  return DATE_END.test(name) ? name.replace(DATE_END, '') : undefined
}
