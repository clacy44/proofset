import { InfoTip } from '../ui'
import { CAST_WORDS, type CastInfo } from './castModel'

/**
 * One quiet line that says who chose a design's system, and under it, for the model, its own reason, told apart by its label (which ends in a colon) and its style, with no quotation marks added, and marked as its words.
 * What the studio chose says so and keeps the studio's notes behind an information button. Everything here is text: nothing a model wrote is markup.
 */
export function CastLine({ cast, className }: { cast: CastInfo; className?: string }) {
  const byModel = cast.by === 'model'
  return (
    <div className={className ? 'lm-cast ' + className : 'lm-cast'} data-cast={cast.by}>
      <p className="lm-cast-line">
        {byModel ? CAST_WORDS.byModel + cast.system : CAST_WORDS.byStudio + (cast.system ? ': ' + cast.system : '')}
        {!byModel && cast.notes.length > 0 ? (
          <InfoTip label={CAST_WORDS.notesLabel}>
            {cast.notes.map((n, i) => (
              <span key={i} className="lm-cast-note">
                {n}
              </span>
            ))}
          </InfoTip>
        ) : null}
      </p>
      {byModel && cast.reason ? (
        <p className="lm-cast-reason" data-model-words="">
          <span className="lm-cast-tag">{CAST_WORDS.reasonLabel}</span> {cast.reason}
        </p>
      ) : null}
    </div>
  )
}
