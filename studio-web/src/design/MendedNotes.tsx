import { Disclosure } from '../ui'
import { plural } from '../shared/text'
import { FindingLine } from './FindingLine'
import { mendedGroups, type MendedRow } from './mendedModel'
import './mended-notes.css'

interface MendedNotesProps {
  /** The studio's own first sentence about it, without the layout's number: kept word for word, at the top of the opened list. */
  lead: string | undefined
  /** What the studio corrected, one sentence each, as the server said them. */
  sentences: readonly string[]
  /** The shape each sentence was made in, when the server said so, in the order of the sentences. */
  shapes?: readonly (string | null | undefined)[]
}

function Row({ row, family }: { row: MendedRow; family: string | undefined }) {
  return (
    <li className="lm-mend">
      {row.size ? (
        <>
          <span className="lm-mend-size">{row.size}</span>
          <span className="sr-only">: </span>
        </>
      ) : null}
      {row.shapeLead ? (
        <span className={row.shapeLead === family ? 'sr-only' : 'lm-mend-size'}>{row.shapeLead + ': '}</span>
      ) : null}
      <FindingLine head={row.head} reason={row.reason} />
    </li>
  )
}

/**
 * What the studio corrected in a model's answer before it judged it: one quiet line with the count and a chip for each size family, and a
 * button that opens every sentence, grouped by family, one row each. An event that carried no sentences is its lead alone.
 */
export function MendedNotes({ lead, sentences, shapes }: MendedNotesProps) {
  if (sentences.length === 0) return lead ? <p className="lm-mended-lead">{lead}</p> : null
  const groups = mendedGroups(sentences, shapes)
  return (
    <Disclosure
      variant="plain"
      className="lm-mended"
      title={plural(sentences.length, 'correction')}
      secondary={
        <span className="lm-fams">
          {groups.map((g) => (
            <span key={g.family ?? ''} className="lm-fam">
              {g.label}
              <i>{g.rows.length}</i>
            </span>
          ))}
        </span>
      }
    >
      {lead ? <p className="lm-mended-lead">{lead}</p> : null}
      <div className="lm-mend-groups">
        {groups.map((g) => (
          <section
            key={g.family ?? ''}
            className="lm-mend-group"
            aria-label={g.label + ', ' + plural(g.rows.length, 'correction')}
          >
            <p className="lm-mend-fam" aria-hidden="true">
              {g.label}
              <i>{g.rows.length}</i>
            </p>
            <ul className="lm-mend-rows" role="list">
              {g.rows.map((row, i) => (
                <Row key={i} row={row} family={g.family} />
              ))}
            </ul>
          </section>
        ))}
      </div>
    </Disclosure>
  )
}
