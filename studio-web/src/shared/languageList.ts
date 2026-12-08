/*
 * The lists behind "any market, any language": every country or region, the language a region most likely speaks, and
 * the languages "Add language" offers. The platform's own locale data does the naming and the guessing, so there is no
 * hand-kept table of markets to drift from it.
 */
import { canonicalTag, knownLanguageName } from './languages'

/** Every ISO 3166-1 alpha-2 code officially assigned. */
export const REGION_CODES: readonly string[] = [
  'AD',
  'AE',
  'AF',
  'AG',
  'AI',
  'AL',
  'AM',
  'AO',
  'AQ',
  'AR',
  'AS',
  'AT',
  'AU',
  'AW',
  'AX',
  'AZ',
  'BA',
  'BB',
  'BD',
  'BE',
  'BF',
  'BG',
  'BH',
  'BI',
  'BJ',
  'BL',
  'BM',
  'BN',
  'BO',
  'BQ',
  'BR',
  'BS',
  'BT',
  'BV',
  'BW',
  'BY',
  'BZ',
  'CA',
  'CC',
  'CD',
  'CF',
  'CG',
  'CH',
  'CI',
  'CK',
  'CL',
  'CM',
  'CN',
  'CO',
  'CR',
  'CU',
  'CV',
  'CW',
  'CX',
  'CY',
  'CZ',
  'DE',
  'DJ',
  'DK',
  'DM',
  'DO',
  'DZ',
  'EC',
  'EE',
  'EG',
  'EH',
  'ER',
  'ES',
  'ET',
  'FI',
  'FJ',
  'FK',
  'FM',
  'FO',
  'FR',
  'GA',
  'GB',
  'GD',
  'GE',
  'GF',
  'GG',
  'GH',
  'GI',
  'GL',
  'GM',
  'GN',
  'GP',
  'GQ',
  'GR',
  'GS',
  'GT',
  'GU',
  'GW',
  'GY',
  'HK',
  'HM',
  'HN',
  'HR',
  'HT',
  'HU',
  'ID',
  'IE',
  'IL',
  'IM',
  'IN',
  'IO',
  'IQ',
  'IR',
  'IS',
  'IT',
  'JE',
  'JM',
  'JO',
  'JP',
  'KE',
  'KG',
  'KH',
  'KI',
  'KM',
  'KN',
  'KP',
  'KR',
  'KW',
  'KY',
  'KZ',
  'LA',
  'LB',
  'LC',
  'LI',
  'LK',
  'LR',
  'LS',
  'LT',
  'LU',
  'LV',
  'LY',
  'MA',
  'MC',
  'MD',
  'ME',
  'MF',
  'MG',
  'MH',
  'MK',
  'ML',
  'MM',
  'MN',
  'MO',
  'MP',
  'MQ',
  'MR',
  'MS',
  'MT',
  'MU',
  'MV',
  'MW',
  'MX',
  'MY',
  'MZ',
  'NA',
  'NC',
  'NE',
  'NF',
  'NG',
  'NI',
  'NL',
  'NO',
  'NP',
  'NR',
  'NU',
  'NZ',
  'OM',
  'PA',
  'PE',
  'PF',
  'PG',
  'PH',
  'PK',
  'PL',
  'PM',
  'PN',
  'PR',
  'PS',
  'PT',
  'PW',
  'PY',
  'QA',
  'RE',
  'RO',
  'RS',
  'RU',
  'RW',
  'SA',
  'SB',
  'SC',
  'SD',
  'SE',
  'SG',
  'SH',
  'SI',
  'SJ',
  'SK',
  'SL',
  'SM',
  'SN',
  'SO',
  'SR',
  'SS',
  'ST',
  'SV',
  'SX',
  'SY',
  'SZ',
  'TC',
  'TD',
  'TF',
  'TG',
  'TH',
  'TJ',
  'TK',
  'TL',
  'TM',
  'TN',
  'TO',
  'TR',
  'TT',
  'TV',
  'TW',
  'TZ',
  'UA',
  'UG',
  'UM',
  'US',
  'UY',
  'UZ',
  'VA',
  'VC',
  'VE',
  'VG',
  'VI',
  'VN',
  'VU',
  'WF',
  'WS',
  'YE',
  'YT',
  'ZA',
  'ZM',
  'ZW'
]

/** Why the languages written right to left are not offered. */
export const RTL_NOTE = 'Right-to-left languages are not offered: the layout engine sets text left to right.'

const RIGHT_TO_LEFT_SCRIPTS = new Set(['Arab', 'Hebr', 'Thaa', 'Syrc', 'Nkoo', 'Adlm', 'Rohg', 'Mand', 'Samr'])

const regionNames: { names?: Intl.DisplayNames } = {}

/** The English name of a region ("MX" is "Mexico"); the code itself when the platform has no name for it. */
export function regionName(code: string): string {
  try {
    regionNames.names ??= new Intl.DisplayNames(['en'], { type: 'region', fallback: 'none' })
    return regionNames.names.of(code) || code
  } catch {
    return code
  }
}

/** Every region with its English name, sorted by name. */
export function regionOptions(): { code: string; name: string }[] {
  return REGION_CODES.map((code) => ({ code, name: regionName(code) })).sort(byName)
}

function byName(a: { name: string }, b: { name: string }): number {
  return a.name.localeCompare(b.name, 'en')
}

/** The tag maximized by the platform's likely-subtags data, or undefined for a tag it rejects. */
function maximized(tag: string): Intl.Locale | undefined {
  try {
    return new Intl.Locale(tag).maximize()
  } catch {
    return undefined
  }
}

/** The language a region most likely speaks as a tag ("MX" is "es-MX"), or undefined when the platform does not know. */
export function likelyLocaleFor(regionCode: string): string | undefined {
  const likely = maximized('und-' + regionCode)
  // An unknown region is filled in with the world default (en-US); that is not an answer for this region.
  if (!likely || !likely.language || likely.language === 'und' || likely.region !== regionCode.toUpperCase())
    return undefined
  return likely.language + '-' + likely.region
}

/** Whether the language of a tag is written right to left, by the script the platform infers for it. */
export function isRightToLeft(tag: string): boolean {
  const script = maximized(tag)?.script
  return script !== undefined && RIGHT_TO_LEFT_SCRIPTS.has(script)
}

function languageTags(): readonly string[] {
  const tags = new Set<string>()
  for (const code of REGION_CODES) {
    const likely = likelyLocaleFor(code)
    if (!likely) continue
    for (const tag of [likely, likely.split('-')[0] ?? '']) {
      const canonical = canonicalTag(tag)
      if (canonical && !isRightToLeft(canonical)) tags.add(canonical)
    }
  }
  return [...tags]
}

/** What "Add language" offers: each region's likely locale and the bare language of each, left to right only. */
export const LANGUAGE_TAGS: readonly string[] = languageTags()

/**
 * The languages to offer with their names, sorted by name, without the tags in exclude (compared ignoring case). A language this
 * browser has no name for is left out: a tag is never shown as if it were a name (a person can still type the tag).
 */
export function languageOptions(exclude: Iterable<string> = []): { tag: string; name: string }[] {
  const skip = new Set([...exclude].map((t) => t.toLowerCase()))
  return LANGUAGE_TAGS.filter((tag) => !skip.has(tag.toLowerCase()))
    .flatMap((tag) => {
      const name = knownLanguageName(tag)
      return name === undefined ? [] : [{ tag, name }]
    })
    .sort(byName)
}
