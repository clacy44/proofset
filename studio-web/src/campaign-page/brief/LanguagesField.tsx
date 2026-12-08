import { useId, useMemo, useRef, useState, type KeyboardEvent } from 'react'
import { RTL_NOTE } from '../../shared/languageList'
import { BASE_LANGUAGE, languageName } from '../../shared/languages'
import { Button, ConfirmSheet, Icon } from '../../ui'
import {
  addableLanguages,
  formLocales,
  isBaseLanguage,
  languageHasText,
  marketLanguage,
  searchByName,
  typedLanguage,
  type BriefDraft
} from './brief'
import { Pop, PickList, optionId, type PickOption } from './PickList'

interface AddLanguageProps {
  draft: BriefDraft
  onAdd: (tag: string) => void
}

/** "Add language": a button that opens a search over every language the campaign does not have yet, the market's own language first. */
function AddLanguage({ draft, onAdd }: AddLanguageProps) {
  const list = useId()
  const trigger = useId()
  const pop = useRef<HTMLDivElement>(null)
  const [open, setOpen] = useState(false)
  const [query, setQuery] = useState('')
  const [active, setActive] = useState(0)

  const have = formLocales(draft)
  const options = useMemo<PickOption[]>(() => {
    const likely = marketLanguage(draft)
    const found = searchByName(addableLanguages(draft), query, (l) => l.tag)
    const rows = found.map((l) => ({
      value: l.tag,
      label: l.name,
      note: query.trim() === '' && l.tag === likely ? 'Most likely for ' + draft.region.trim() : undefined
    }))
    // A tag the list lacks, such as one for a region of a language ("fr-CA"), is offered as typed.
    const tag = typedLanguage(query, have)
    if (tag) rows.unshift({ value: tag, label: languageName(tag), note: undefined })
    return rows
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [draft.region, draft.locale, draft.translations, draft.copy, query])

  const close = (refocus: boolean) => {
    setOpen(false)
    setQuery('')
    setActive(0)
    if (refocus) document.getElementById(trigger)?.focus()
  }
  const pick = (o: PickOption) => {
    onAdd(o.value)
    close(true)
  }
  const onKey = (e: KeyboardEvent<HTMLInputElement>) => {
    const n = options.length
    if (e.key === 'ArrowDown' || e.key === 'ArrowUp') {
      e.preventDefault()
      if (n > 0) setActive(e.key === 'ArrowDown' ? (active + 1) % n : (active - 1 + n) % n)
    } else if (e.key === 'Enter') {
      e.preventDefault()
      const o = options[active]
      if (o) pick(o)
    } else if (e.key === 'Escape') {
      e.preventDefault()
      e.stopPropagation()
      close(true)
    } else if (e.key === 'Tab') {
      close(false)
    }
  }

  return (
    <>
      <Button
        id={trigger}
        variant="secondary"
        size="sm"
        icon="plus"
        aria-haspopup="listbox"
        aria-expanded={open}
        aria-controls={open ? list : undefined}
        onClick={() => (open ? close(false) : setOpen(true))}
      >
        Add language
      </Button>
      <Pop
        open={open}
        anchor={() => document.getElementById(trigger)}
        size={options.length}
        onClose={() => close(false)}
        popRef={pop}
        className="bf-pop-lang"
      >
        <div className="bf-search">
          <Icon name="search" size={16} />
          <input
            autoFocus
            type="text"
            role="combobox"
            aria-label="Search languages"
            aria-expanded
            aria-controls={list}
            aria-autocomplete="list"
            aria-activedescendant={active >= 0 && options[active] ? optionId(list, active) : undefined}
            placeholder="Search, or type a tag such as fr-CA"
            autoComplete="off"
            spellCheck={false}
            value={query}
            onChange={(e) => {
              setQuery(e.target.value)
              setActive(0)
            }}
            onKeyDown={onKey}
          />
        </div>
        {options.length > 0 ? (
          <PickList id={list} label="Languages" options={options} active={active} onPick={pick} onActive={setActive} />
        ) : (
          <p className="bf-opts-none">No language matches.</p>
        )}
        <p className="bf-pop-foot">{RTL_NOTE}</p>
      </Pop>
    </>
  )
}

export interface LanguagesFieldProps {
  draft: BriefDraft
  onAdd: (tag: string) => void
  onRemove: (tag: string) => void
}

/**
 * The languages of a campaign: the base language, which stays, a chip for each other one that can be taken away, and "Add language".
 * Taking away a language that holds words asks first.
 */
export function LanguagesField({ draft, onAdd, onRemove }: LanguagesFieldProps) {
  const label = useId()
  const [asking, setAsking] = useState<string>()
  const locales = formLocales(draft)
  const ask = (tag: string) => (languageHasText(draft, tag) ? setAsking(tag) : onRemove(tag))
  const base = languageName(BASE_LANGUAGE)

  return (
    <>
      <div className="field bf-langs" role="group" aria-labelledby={label}>
        <span className="lbl" id={label}>
          <span>Languages</span>
        </span>
        <ul className="bf-lang-list">
          {locales.map((tag) => (
            <li key={tag} className={isBaseLanguage(tag) ? 'bf-lang bf-lang-base' : 'bf-lang'}>
              <span className="bf-lang-name">{languageName(tag)}</span>
              {isBaseLanguage(tag) ? (
                <small>Base</small>
              ) : (
                <button
                  type="button"
                  className="bf-lang-x"
                  aria-label={'Remove ' + languageName(tag)}
                  onClick={() => ask(tag)}
                >
                  <Icon name="x" size={14} strokeWidth={2} />
                </button>
              )}
            </li>
          ))}
          <li className="bf-lang-add">
            <AddLanguage draft={draft} onAdd={onAdd} />
          </li>
        </ul>
        <p className="hint">{base + ' is the base. Each language you add gets its own headline and copy.'}</p>
      </div>
      <ConfirmSheet
        open={asking !== undefined}
        title={'Remove ' + (asking ? languageName(asking) : 'this language') + '?'}
        safe={{ label: 'Keep it', onClick: () => setAsking(undefined) }}
        danger={{
          label: 'Remove language',
          onClick: () => {
            if (asking) onRemove(asking)
            setAsking(undefined)
          }
        }}
      >
        Its headline and copy are removed with it.
      </ConfirmSheet>
    </>
  )
}
