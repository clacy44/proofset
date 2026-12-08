import { useEffect, useId, useRef, useState, type KeyboardEvent } from 'react'
import { RTL_NOTE } from '../shared/languageList'
import { Disclosure, Field } from '../ui'
import { addOptions, typedLanguage, type LanguageChoice } from './model/languages'
import type { BrandInput } from '../api/types'

/** The words that say why nothing is offered for what was typed. */
function noneSentence(brand: BrandInput, query: string): string {
  const typed = typedLanguage(brand, query)
  if (typed?.kind === 'taken') return typed.name + ' is already in this kit.'
  if (typed?.kind === 'right-to-left') return typed.name + ' is written right to left.'
  return 'No language matches \u201c' + query.trim() + '\u201d. A tag such as fr-CA adds one the list does not have.'
}

/**
 * The last row of the Languages group: it opens in place to a search over every language the kit does not have. A tag typed
 * in full (the studio's form: fr, fr-CA, zh-Hant-TW) is offered when the list lacks it. Arrow keys move through the matches,
 * Enter adds the one that is marked, Escape closes. The right-to-left sentence is at its foot.
 */
export function AddLanguage({ brand, onAdd }: { brand: BrandInput; onAdd: (tag: string) => void }) {
  const id = useId()
  const [open, setOpen] = useState(false)
  const [query, setQuery] = useState('')
  const [active, setActive] = useState(0)
  const box = useRef<HTMLDivElement>(null)
  const inputId = id + '-q'
  const listId = id + '-list'
  const options: (LanguageChoice & { typed?: boolean })[] = addOptions(brand, query)
  const marked = Math.min(active, options.length - 1)

  // The search takes the keyboard focus as soon as the row opens, and once the row has unfolded the whole of it is brought into view.
  useEffect(() => {
    if (!open) return
    document.getElementById(inputId)?.focus({ preventScroll: true })
    const t = window.setTimeout(() => box.current?.scrollIntoView({ block: 'nearest' }), 220)
    return () => window.clearTimeout(t)
  }, [open, inputId])
  // The marked match stays in view while the arrow keys move through a long list.
  useEffect(() => {
    if (open) document.getElementById(id + '-o' + marked)?.scrollIntoView({ block: 'nearest' })
  }, [open, marked, id])

  const close = (refocus: boolean) => {
    setOpen(false)
    setQuery('')
    setActive(0)
    if (refocus) box.current?.closest<HTMLElement>('.disc')?.querySelector<HTMLElement>('.disc-head')?.focus()
  }
  const choose = (tag: string) => {
    close(false)
    onAdd(tag)
  }
  const onKey = (e: KeyboardEvent<HTMLInputElement>) => {
    if (e.key === 'ArrowDown' || e.key === 'ArrowUp') {
      e.preventDefault()
      if (options.length > 0) setActive((marked + (e.key === 'ArrowDown' ? 1 : options.length - 1)) % options.length)
    } else if (e.key === 'Home' || e.key === 'End') {
      // the arrow keys of the text box itself (the caret) stay with the text; these two go to the list only with a Control key
      if (e.ctrlKey && options.length > 0) {
        e.preventDefault()
        setActive(e.key === 'Home' ? 0 : options.length - 1)
      }
    } else if (e.key === 'Enter') {
      e.preventDefault()
      const pick = options[marked]
      if (pick) choose(pick.tag)
    } else if (e.key === 'Escape') {
      e.preventDefault()
      e.stopPropagation()
      close(true)
    }
  }

  return (
    <Disclosure
      title="Add language"
      icon="plus"
      className="bk-add-row"
      open={open}
      onOpenChange={(o) => (o ? setOpen(true) : close(false))}
    >
      <div ref={box} className="bk-add">
        <Field
          id={inputId}
          search
          label="Find a language"
          placeholder="Name or code, for example Portuguese or pt-BR"
          autoComplete="off"
          spellCheck={false}
          value={query}
          onChange={(e) => {
            setQuery(e.target.value)
            setActive(0)
          }}
          onKeyDown={onKey}
          role="combobox"
          aria-expanded
          aria-controls={listId}
          aria-autocomplete="list"
          aria-activedescendant={options.length > 0 ? id + '-o' + marked : undefined}
        />
        {options.length > 0 ? (
          <ul id={listId} className="bk-add-list" role="listbox" aria-label="Languages to add">
            {options.map((o, i) => (
              <li
                key={o.tag}
                id={id + '-o' + i}
                role="option"
                aria-selected={i === marked}
                className={'bk-add-opt' + (i === marked ? ' is-marked' : '')}
                onMouseDown={(e) => e.preventDefault()}
                onClick={() => choose(o.tag)}
              >
                <span className="bk-add-name">{o.name}</span>
                <code className="bk-add-tag">{o.tag}</code>
              </li>
            ))}
          </ul>
        ) : (
          <p id={listId} className="bk-add-none" role="status">
            {noneSentence(brand, query)}
          </p>
        )}
        <p className="bk-add-note">{RTL_NOTE}</p>
      </div>
    </Disclosure>
  )
}
