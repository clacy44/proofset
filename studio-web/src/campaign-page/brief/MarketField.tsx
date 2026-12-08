import { useId, useMemo, useRef, useState, type KeyboardEvent } from 'react'
import { likelyLocaleFor } from '../../shared/languageList'
import { knownLanguageShort } from '../../shared/languages'
import { Field } from '../../ui'
import { allRegions, regionNamed, sameMarket, searchByName } from './brief'
import { Pop, PickList, optionId, type PickOption } from './PickList'

export interface MarketFieldProps {
  id: string
  /** The market as written: a country, or any text. */
  value: string
  error?: string
  /** The text changed: it is the market as it stands (a region such as "Latin America" is as good as a country). */
  onType: (text: string) => void
  /** The market was settled: a country chosen or typed in full, or other text left in the box. `from` is the market the box held when it was entered. */
  onChoose: (text: string, from: string) => void
}

/** The language a country most likely speaks, in a word: the quiet line under its name. None when this browser has no name for it (never the tag). */
const noteFor = (code: string): string | undefined => {
  const tag = likelyLocaleFor(code)
  return tag ? knownLanguageShort(tag) : undefined
}

/**
 * The market: a box that takes any text and offers every country as you type. The list opens on a press, an arrow key or typing;
 * Enter chooses the option the arrows are on; Escape closes it. A country typed in full is taken as chosen when the box is left,
 * and so is text which is not a country.
 */
export function MarketField({ id, value, error, onType, onChoose }: MarketFieldProps) {
  const list = useId()
  const pop = useRef<HTMLDivElement>(null)
  const [open, setOpen] = useState(false)
  /** What was typed since the list opened; before that the list is whole, whatever the box holds. */
  const [typed, setTyped] = useState<string>()
  const [active, setActive] = useState(-1)
  /** The market the box held when it was entered: the box writes the region on every key. */
  const from = useRef(value)
  const choose = (text: string) => {
    onChoose(text, from.current)
    from.current = text
  }

  const options = useMemo<PickOption[]>(() => {
    const found = searchByName(allRegions(), typed ?? '')
    return found.map((r) => ({ value: r.name, label: r.name, note: noteFor(r.code) }))
  }, [typed])

  const show = (at?: number) => {
    setOpen(true)
    if (at !== undefined) setActive(at)
  }
  const close = () => {
    setOpen(false)
    setTyped(undefined)
    setActive(-1)
  }
  const pick = (o: PickOption) => {
    choose(o.value)
    close()
  }
  // A country typed in full is a choice too: it takes the platform's name for it and proposes its language.
  const settle = () => {
    if (typed !== undefined && value.trim() !== '' && (regionNamed(value) || !sameMarket(value, from.current)))
      choose(value)
    close()
  }
  const current = options.findIndex((o) => o.value === value)

  const onKey = (e: KeyboardEvent<HTMLInputElement>) => {
    if (e.key === 'ArrowDown' || e.key === 'ArrowUp') {
      e.preventDefault()
      if (!open) return show(current >= 0 ? current : 0)
      const n = options.length
      if (n > 0) setActive(e.key === 'ArrowDown' ? (active + 1) % n : (active - 1 + n) % n)
    } else if (e.key === 'Enter') {
      const o = open ? options[active] : undefined
      if (o) {
        e.preventDefault()
        pick(o)
      } else if (regionNamed(value)) {
        e.preventDefault()
        choose(value)
        close()
      }
    } else if (e.key === 'Escape' && open) {
      e.preventDefault()
      e.stopPropagation()
      close()
    }
  }

  return (
    <>
      <Field
        id={id}
        label="Market"
        value={value}
        placeholder="A country or region"
        help={error ? undefined : 'Choose a country, or type any region.'}
        error={error}
        autoComplete="off"
        role="combobox"
        aria-expanded={open}
        aria-controls={open ? list : undefined}
        aria-autocomplete="list"
        aria-activedescendant={open && active >= 0 ? optionId(list, active) : undefined}
        onChange={(e) => {
          onType(e.target.value)
          setTyped(e.target.value)
          setActive(e.target.value.trim() === '' ? -1 : 0)
          setOpen(true)
        }}
        onFocus={(e) => {
          from.current = value
          e.target.select()
        }}
        onPointerDown={() => !open && show(current)}
        onBlur={settle}
        onKeyDown={onKey}
      />
      <Pop
        open={open}
        anchor={() => document.getElementById(id)}
        matchWidth
        size={options.length}
        onClose={close}
        popRef={pop}
      >
        {options.length > 0 ? (
          <PickList
            id={list}
            label="Countries and regions"
            options={options}
            active={active}
            selected={value}
            onPick={pick}
            onActive={setActive}
          />
        ) : (
          <p className="bf-opts-none">No country matches. What you typed is used as it is.</p>
        )}
      </Pop>
    </>
  )
}
