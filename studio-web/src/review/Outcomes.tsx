import { Button, Icon, StatusBadge } from '../ui'
import type { CheckOutcome } from '../api/types'
import { leftOutName } from '../shared/deviceNames'
import { slotName } from '../shared/slotNames'
import { outcomeBadge } from './outcomeBadge'
import { checkName, groupOutcomes, passedLine, type OutcomeGroup } from './outcomeWords'

export interface OutcomesProps {
  outcomes: readonly CheckOutcome[]
  /** The layers of the creative by id, with their names; undefined while they are not known. */
  layers: ReadonlyMap<string, string> | undefined
  /** What the button beside a layer says. */
  layerAction: string
  /** The button beside a layer was pressed. */
  onLayer: (layerId: string) => void
  /** The outcomes are from an earlier review: shown quieter. */
  earlier?: boolean
  /** False when the footer of the panel already carries the action for what blocks (the default is true: every outcome with a layer has its button). */
  actOnBlocking?: boolean
}

function Layer({
  id,
  layers,
  action,
  onLayer,
  leftOut,
  sentence
}: {
  id: string
  layers: OutcomesProps['layers']
  action: string
  onLayer: (id: string) => void
  /** The outcome tells of an item the layout left out: its id is a slot, which has no layer to open. */
  leftOut: boolean
  /** The studio's sentence of the outcome: where it names the kind of a rider that was left out, the line says that and not the slot's number. */
  sentence?: string
}) {
  const name = layers?.get(id)
  if (leftOut && name === undefined) {
    return (
      <span className="rv-out-layer">
        Left out: <b>{leftOutName(id, sentence, slotName)}</b>
      </span>
    )
  }
  if (layers && name === undefined) {
    return <span className="rv-out-layer">It names "{id}", a layer this creative does not have.</span>
  }
  return (
    <span className="rv-out-layer">
      <span>
        Layer: <b>{name ?? id}</b>
      </span>
      {layers ? (
        <Button size="sm" variant="secondary" onClick={() => onLayer(id)}>
          {action}
        </Button>
      ) : null}
    </span>
  )
}

type RowProps = Pick<OutcomesProps, 'layers' | 'layerAction' | 'onLayer'> & { showBadge: boolean; showLayer: boolean }

function OutcomeRow({ o, layers, layerAction, onLayer, showBadge, showLayer }: { o: CheckOutcome } & RowProps) {
  const look = outcomeBadge(o.status)
  return (
    <li className="rv-out" data-check={o.check} data-status={o.status}>
      <div className="rv-out-main">
        <span className="rv-out-head">
          <b>{checkName(o.check)}</b>
          {showBadge ? <StatusBadge status={look.status} label={look.label} /> : null}
        </span>
        <p>{o.message}</p>
        {o.layerId && showLayer ? (
          <Layer
            id={o.layerId}
            layers={layers}
            action={layerAction}
            onLayer={onLayer}
            leftOut={o.check === 'layout_dropped'}
            sentence={o.message}
          />
        ) : null}
      </div>
    </li>
  )
}

function Group({
  g,
  solo,
  actOnBlocking,
  ...rest
}: { g: OutcomeGroup; solo: boolean } & Pick<OutcomesProps, 'layers' | 'layerAction' | 'onLayer' | 'actOnBlocking'>) {
  // The badge says why a row is "To look at" (a warning, or something not checked); under the other headings the heading says it all.
  const row = {
    showBadge: g.status === 'toLookAt',
    showLayer: g.status !== 'blocking' || actOnBlocking !== false,
    ...rest
  }
  if (g.status === 'pass') {
    // What passed is one closed line, never open by itself; opened, it names the checks and nothing more (the sentence waits in the tooltip).
    return (
      <details
        className="rv-group"
        data-status={g.status}
        onToggle={(e) => (e.currentTarget.open ? e.currentTarget.scrollIntoView({ block: 'nearest' }) : undefined)}
      >
        <summary>{passedLine(g.outcomes.length, solo)}</summary>
        <ul className="rv-passed">
          {g.outcomes.map((o, i) => (
            <li key={o.check + ':' + (o.layerId ?? '') + ':' + i} data-check={o.check} title={o.message}>
              <Icon name="check" size={13} strokeWidth={2} />
              {checkName(o.check)}
            </li>
          ))}
        </ul>
      </details>
    )
  }
  const rows = g.outcomes.map((o, i) => <OutcomeRow key={o.check + ':' + (o.layerId ?? '') + ':' + i} o={o} {...row} />)
  return (
    <section className="rv-group" data-status={g.status}>
      <h3>
        {g.title} <span className="mono">{g.outcomes.length}</span>
      </h3>
      <ul className="rv-outs">{rows}</ul>
    </section>
  )
}

/** A creative's outcomes grouped, worst first: the check in plain words, the studio's sentence, what it measured and the layer it names. */
export function Outcomes({ outcomes, earlier, ...rest }: OutcomesProps) {
  const groups = groupOutcomes(outcomes)
  return (
    <div
      className={earlier ? 'rv-outcomes earlier' : 'rv-outcomes'}
      aria-label={earlier ? 'Outcomes of the earlier review' : 'Outcomes of the review'}
    >
      {groups.map((g) => (
        <Group key={g.status} g={g} solo={groups.length === 1} {...rest} />
      ))}
    </div>
  )
}
