import { BASE_LANGUAGE, languageName } from '../shared/languages'
import { Button, Disclosure, Field, GroupedList, TokenField } from '../ui'
import { brandLanguages, copyOf, withCopy, withWords, wordsOf } from './model/languages'
import { AddLanguage } from './AddLanguage'
import type { BrandInput } from '../api/types'
import { plural } from '../shared/text'

function languageLine(brand: BrandInput, language: string): string {
  const cta = copyOf(brand, language, 'cta')
  const words = wordsOf(brand, language).length
  return [cta ? '\u201c' + cta + '\u201d' : 'No button text', words > 0 ? plural(words, 'word') + ' to avoid' : null]
    .filter(Boolean)
    .join(' \u00b7 ')
}

/** One language's fields, shown where its row opens: its button text, its legal line, its words to avoid, and Remove language (never for the base language). */
function LanguageFields({
  language,
  brand,
  problems,
  onChange,
  onRemove
}: {
  language: string
  brand: BrandInput
  problems: Record<string, string>
  onChange: (next: BrandInput) => void
  onRemove: () => void
}) {
  return (
    <div className="bk-stack bk-lang-fields">
      <Field
        label="Button text"
        value={copyOf(brand, language, 'cta')}
        error={problems['cta:' + language]}
        onChange={(e) => onChange(withCopy(brand, language, 'cta', e.target.value))}
      />
      <Field
        label="Legal line"
        value={copyOf(brand, language, 'legal')}
        error={problems['legal:' + language]}
        onChange={(e) => onChange(withCopy(brand, language, 'legal', e.target.value))}
      />
      <TokenField
        label="Words to avoid"
        values={wordsOf(brand, language)}
        onChange={(w) => onChange(withWords(brand, language, w))}
        placeholder="Type a word, then Enter"
        help={
          problems['words:' + language] ? (
            <span className="bk-bad-text">{problems['words:' + language]}</span>
          ) : undefined
        }
      />
      {language !== BASE_LANGUAGE ? (
        <div className="bk-lang-remove">
          <Button variant="quiet" danger icon="trash" onClick={onRemove}>
            Remove language
          </Button>
        </div>
      ) : null}
    </div>
  )
}

interface LanguagesProps {
  brand: BrandInput
  problems: Record<string, string>
  /** The languages whose rows are open. */
  open: readonly string[]
  onToggle: (language: string, open: boolean) => void
  onChange: (next: BrandInput) => void
  onRemove: (language: string) => void
  onAdd: (tag: string) => void
}

/**
 * The Languages group of the kit page, all of it in place: the words every language avoids at its head, one row for each
 * language that opens to that language's fields, and Add language (a search over every language) at its foot.
 */
export function LanguagesGroup({ brand, problems, open, onToggle, onChange, onRemove, onAdd }: LanguagesProps) {
  return (
    <GroupedList header="Languages">
      <div className={'lrow-item bk-all' + (problems['words:all'] ? ' bk-all-bad' : '')} role="listitem">
        <TokenField
          label="Words to avoid in every language"
          values={brand.prohibitedWords}
          onChange={(w) => onChange(withWords(brand, 'all', w))}
          placeholder="Type a word, then Enter"
          help={problems['words:all'] ? <span className="bk-bad-text">{problems['words:all']}</span> : undefined}
        />
      </div>
      {brandLanguages(brand).map((l) => {
        const problem = problems['cta:' + l] ?? problems['legal:' + l] ?? problems['words:' + l]
        return (
          <Disclosure
            key={l}
            title={languageName(l)}
            secondary={problem ? <span className="bk-bad-text">{problem}</span> : languageLine(brand, l)}
            className={problem ? 'bk-bad' : undefined}
            open={open.includes(l)}
            onOpenChange={(o) => onToggle(l, o)}
          >
            <LanguageFields
              language={l}
              brand={brand}
              problems={problems}
              onChange={onChange}
              onRemove={() => onRemove(l)}
            />
          </Disclosure>
        )
      })}
      <AddLanguage brand={brand} onAdd={onAdd} />
    </GroupedList>
  )
}
