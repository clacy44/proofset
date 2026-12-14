import { useRef, type CSSProperties } from 'react'
import type { FontFamilyInfo, FontRef, Typography } from '../api/types'
import { errorText } from '../shared/errors'
import { Disclosure, GroupedList, Icon, ListRow } from '../ui'
import { nearest } from '../shared/numbers'
import { fontName, isBrandFont, weightWord } from './model/fonts'
import { useFontFaces, type FontWant } from './fontFaces'
import { KitFonts } from './KitFonts'

/** The two fonts of a kit, as the person names them: the headlines and the body text. */
export type FontSlot = 'headlines' | 'body'

export const FONT_SLOTS: readonly { slot: FontSlot; key: keyof Typography; label: string }[] = [
  { slot: 'headlines', key: 'display', label: 'Headlines' },
  { slot: 'body', key: 'text', label: 'Body text' }
]

export const isFontSlot = (s: string | null): s is FontSlot => s === 'headlines' || s === 'body'

const used = (f: FontRef) => f.family + ' ' + weightWord(f.weight)

interface FontsProps {
  typography: Typography
  /** The kit's name and its English button text: the sample is the kit's own words, never another brand's. */
  name: string
  buttonText: string
  fonts: { data?: FontFamilyInfo[]; error?: unknown }
  /** The kit these fonts are chosen for: its own fonts are drawn under its id, and its font row adds to it. */
  brandId: string
  /** A font is being added to the kit: the page counts it as a change on its way. */
  onBusyChange: (busy: boolean) => void
  problems: Record<string, string>
  /** The font rows that are open. */
  open: readonly FontSlot[]
  onToggle: (slot: FontSlot, open: boolean) => void
  onChange: (next: Typography) => void
}

type Face = (family: string, weight: number) => CSSProperties

/** The sample: the kit's name in its headline font, its button text in its body font. It stays above the rows, so it shows each choice as it is made. */
function Sample({
  typography,
  name,
  buttonText,
  face
}: {
  typography: Typography
  name: string
  buttonText: string
  face: Face
}) {
  const head = (
    <span className="bk-sample-h" style={face(typography.display.family, typography.display.weight)}>
      {name || 'Your brand'}
    </span>
  )
  const body = (
    <span className="bk-sample-b" style={face(typography.text.family, typography.text.weight)}>
      {buttonText || name || 'Your brand'}
    </span>
  )
  return <ListRow className="bk-sample-row" title={head} secondary={body} />
}

/** One choice of a group (a font or a weight): a radio button, so the arrow keys move through the group, drawn as a box that says the word in its own face. */
function Choice({
  group,
  label,
  style,
  chosen,
  pill,
  onChoose
}: {
  group: string
  label: string
  style?: CSSProperties
  chosen: boolean
  pill?: boolean
  onChoose: () => void
}) {
  return (
    <label className={'bk-opt' + (pill ? ' bk-opt-pill' : '')}>
      <input type="radio" name={group} checked={chosen} onChange={onChoose} />
      <span className="bk-opt-box" style={style}>
        <span className="bk-opt-text">{label}</span>
        {chosen ? <Icon name="check" size={16} strokeWidth={2.2} className="bk-check" /> : null}
      </span>
    </label>
  )
}

/** What one font row opens to: the families, each set in its own face, and the weights of the chosen family in words. */
function FontChoice({
  slot,
  typography,
  fonts,
  face,
  onChange
}: {
  slot: FontSlot
  typography: Typography
  fonts: FontsProps['fonts']
  face: Face
  onChange: (next: Typography) => void
}) {
  const key = FONT_SLOTS.find((s) => s.slot === slot)!.key
  const value = typography[key]
  const families = fonts.data ?? []
  const current = families.find((f) => f.family === value.family)
  const weights = current?.weights ?? [value.weight]
  const set = (next: FontRef) => onChange({ ...typography, [key]: next })
  // The weight the person last chose: arrowing through families that lack it moves the weight, and arrowing back gives it again.
  const wanted = useRef(value.weight)
  return (
    <div className="bk-fchoice">
      {fonts.error && !fonts.data ? <p className="hint hint-error">{errorText(fonts.error)}</p> : null}
      <fieldset className="bk-opts">
        <legend>Font</legend>
        <div className="bk-opts-grid">
          {families.length === 0 || isBrandFont(value.family) ? (
            <Choice group={'font-' + slot} label={fontName(value.family)} chosen onChoose={() => undefined} />
          ) : null}
          {families.map((f) => {
            const at = nearest(wanted.current, f.weights)
            return (
              <Choice
                key={f.family}
                group={'font-' + slot}
                label={f.family}
                style={face(f.family, at)}
                chosen={f.family === value.family}
                onChoose={() => set({ ...value, family: f.family, weight: at })}
              />
            )
          })}
        </div>
      </fieldset>
      {families.length > 0 && current ? (
        <fieldset className="bk-opts">
          <legend>Weight</legend>
          <div className="bk-opts-row">
            {weights.map((w) => (
              <Choice
                key={w}
                group={'weight-' + slot}
                label={weightWord(w)}
                style={face(value.family, w)}
                chosen={w === value.weight}
                pill
                onChoose={() => {
                  wanted.current = w
                  set({ ...value, weight: w })
                }}
              />
            ))}
          </div>
        </fieldset>
      ) : null}
    </div>
  )
}

/** The Fonts group of the kit page: the sample, then one row for each font that opens in place to its choices. */
export function FontsGroup({
  typography,
  name,
  buttonText,
  fonts,
  brandId,
  onBusyChange,
  problems,
  open,
  onToggle,
  onChange
}: FontsProps) {
  const families = fonts.data ?? []
  /** The kit a family belongs to when the kit added it itself: such a font is told apart from a studio font of the same name. */
  const ownerOf = (family: string) =>
    families.find((f) => f.family === family)?.source === 'kit' ? brandId : undefined
  const want = (family: string, weight: number): FontWant => {
    const owner = ownerOf(family)
    return owner ? { family, weight, brandId: owner } : { family, weight }
  }
  // The faces the open rows draw: each family at the weight it would be chosen at, and every weight of the chosen family.
  const wants = FONT_SLOTS.filter((s) => open.includes(s.slot)).flatMap(({ key }) => {
    const value = typography[key]
    const weights = families.find((f) => f.family === value.family)?.weights ?? [value.weight]
    return [
      ...families.map((f) => want(f.family, nearest(value.weight, f.weights))),
      ...weights.map((w) => want(value.family, w))
    ]
  })
  // Until the families are known, a kit's own font cannot be told from a studio font of the same name: nothing is asked for yet.
  const faces = useFontFaces(
    fonts.data
      ? [
          want(typography.display.family, typography.display.weight),
          want(typography.text.family, typography.text.weight),
          ...wants
        ]
      : []
  )
  const face: Face = (family, weight) => faces(family, weight, ownerOf(family))
  return (
    <GroupedList header="Fonts">
      <Sample typography={typography} name={name} buttonText={buttonText} face={face} />
      {FONT_SLOTS.map(({ slot, key, label }) => {
        const f = typography[key]
        const problem = problems['font:' + key]
        return (
          <Disclosure
            key={slot}
            title={label}
            secondary={problem ? <span className="bk-bad-text">{problem}</span> : undefined}
            className={problem ? 'bk-bad' : undefined}
            trailing={
              <span className="lrow-value" style={face(f.family, f.weight)}>
                {isBrandFont(f.family) ? fontName(f.family) : used(f)}
              </span>
            }
            open={open.includes(slot)}
            onOpenChange={(o) => onToggle(slot, o)}
          >
            <FontChoice
              key={slot + (open.includes(slot) ? ':open' : '')}
              slot={slot}
              typography={typography}
              fonts={fonts}
              face={face}
              onChange={onChange}
            />
          </Disclosure>
        )
      })}
      <KitFonts brandId={brandId} onBusyChange={onBusyChange} />
    </GroupedList>
  )
}
