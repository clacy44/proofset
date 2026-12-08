import { useEffect, useState } from 'react'
import { getPaletteSuggestion } from '../api/brands'
import { isApiError } from '../api/http'
import type { BrandView, PaletteSuggestion } from '../api/types'
import { isHex } from '../shared/color'
import { errorText } from '../shared/errors'
import { Button, Panel } from '../ui'
import { type FormProblems } from './model/problems'
import { applySuggestion, type BrandDraft } from './model/draft'
import {
  COLOR_ROLES,
  colorOf,
  contrastRows,
  GRADE_WORDS,
  normalizeHex,
  ratioText,
  withColor,
  withDerivedColors,
  type ColorRole
} from './model/colors'

function ColorRow({
  role,
  label,
  value,
  problem,
  onChange
}: {
  role: ColorRole
  label: string
  value: string
  problem?: string
  onChange: (v: string) => void
}) {
  const [text, setText] = useState(value)
  useEffect(() => setText(value), [value])
  const ok = isHex(text) && !problem
  return (
    <div className="bk-color-item">
      <div className="bk-color">
        <input
          type="color"
          aria-label={label + ' color'}
          value={isHex(value) ? value.toLowerCase() : '#000000'}
          onChange={(e) => onChange(e.target.value.toUpperCase())}
        />
        <span className="bk-color-t">
          <b>{label}</b>
        </span>
        <input
          className={'in sm mono' + (ok ? '' : ' bad')}
          aria-label={label + ' hex value'}
          aria-invalid={!ok}
          data-role={role}
          value={text}
          maxLength={7}
          onChange={(e) => {
            setText(e.target.value)
            const n = normalizeHex(e.target.value)
            if (isHex(n)) onChange(n)
          }}
          onBlur={() => setText(value)}
        />
      </div>
      {problem ? (
        <p className="hint hint-error bk-color-bad" role="alert">
          {problem}
        </p>
      ) : null}
    </div>
  )
}

function Suggestion({
  view,
  draft,
  onChange
}: {
  view: BrandView
  draft: BrandDraft
  onChange: (d: BrandDraft) => void
}) {
  const [suggestion, setSuggestion] = useState<PaletteSuggestion>()
  const [roles, setRoles] = useState<(ColorRole | '')[]>([])
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState<string>()
  const logo = draft.meta.logoAssets.primary
  const ask = async () => {
    setBusy(true)
    setError(undefined)
    try {
      const s = await getPaletteSuggestion(view.id, logo)
      setSuggestion(s)
      setRoles(s.colors.map(() => ''))
    } catch (e) {
      setError(isApiError(e) && e.status === 404 ? 'This server cannot suggest a palette.' : errorText(e))
    } finally {
      setBusy(false)
    }
  }
  return (
    <div className="bk-sug">
      <Button size="sm" loading={busy} onClick={() => void ask()}>
        Suggest from logo
      </Button>
      {error ? (
        <p className="hint hint-error" role="alert">
          {error}
        </p>
      ) : null}
      {suggestion ? (
        <>
          <div className="bk-sug-list">
            {suggestion.colors.map((c, i) => (
              <div key={c + i} className="bk-sug-i">
                <i style={{ background: c }} aria-hidden="true" />
                <code>{c}</code>
                <select
                  className="in sm"
                  aria-label={'Role of ' + c}
                  value={roles[i] ?? ''}
                  onChange={(e) => setRoles(roles.map((r, j) => (j === i ? (e.target.value as ColorRole | '') : r)))}
                >
                  <option value="">Do not use</option>
                  {COLOR_ROLES.map((r) => (
                    <option key={r.role} value={r.role}>
                      {r.label}
                    </option>
                  ))}
                </select>
              </div>
            ))}
          </div>
          <Button
            size="sm"
            variant="primary"
            disabled={roles.every((r) => !r)}
            onClick={() => {
              onChange({
                ...draft,
                brand: applySuggestion(withDerivedColors(draft.brand, view.tokens), suggestion.colors, roles)
              })
              setSuggestion(undefined)
            }}
          >
            Use the chosen colors
          </Button>
        </>
      ) : null}
    </div>
  )
}

/** The seven colors of the kit, how well the pairs in use read, and the colors the logo suggests. */
export function ColorsPanel({
  view,
  draft,
  problems,
  onChange
}: {
  view: BrandView
  draft: BrandDraft
  problems: FormProblems
  onChange: (d: BrandDraft) => void
}) {
  const shown = withDerivedColors(draft.brand, view.tokens)
  const rows = contrastRows(shown)
  return (
    <Panel title="Colours">
      <div className="bk-stack">
        <div className="bk-colors">
          {COLOR_ROLES.map((r) => (
            <ColorRow
              key={r.role}
              role={r.role}
              label={r.label}
              value={colorOf(shown, r.role)}
              problem={problems.byKey['color:' + r.role]}
              onChange={(v) => onChange({ ...draft, brand: withColor(shown, r.role, v) })}
            />
          ))}
        </div>
        <h3>Contrast</h3>
        <ul className="bk-contrast">
          {rows.map((r) => (
            <li key={r.id}>
              <span className="bk-pair" style={{ background: r.background, color: r.foreground }} aria-hidden="true">
                Aa
              </span>
              <span>{r.label}</span>
              <code>{ratioText(r.ratio)}</code>
              <em className={'bk-g bk-g-' + r.grade}>{GRADE_WORDS[r.grade]}</em>
            </li>
          ))}
        </ul>
        <Suggestion view={view} draft={draft} onChange={onChange} />
      </div>
    </Panel>
  )
}
