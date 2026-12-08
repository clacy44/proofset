/** The short form of a language for a narrow bar: language and region in capitals ("es-MX" is "ES-MX", "zh-Hant-TW" is "ZH-TW"). */
export function languageTag(locale: string): string {
  try {
    const l = new Intl.Locale(locale)
    return (l.region ? l.language + '-' + l.region : l.language).toUpperCase()
  } catch {
    return locale.toUpperCase()
  }
}
