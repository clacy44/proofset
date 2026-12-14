import type { ProviderInfo } from '../api/types'
import { ProviderPicker } from '../shared/ProviderPicker'
import { designChoiceOf, designOptions, PICKER_WORDS } from '../shared/pickerModel'
import { writerLine } from './layoutModel'

export interface WriterChoiceProps {
  /** A design can be asked for now. */
  canAsk: boolean
  /** Why not, said in place of the writer's name. */
  reason?: string
  /** The provider that writes designs and its model, as the studio's list says. */
  provider?: string
  model?: string
  /** The studio's provider list; undefined while it is being read. */
  providers: readonly ProviderInfo[] | undefined
  /** The provider a person picked for this request, if any. */
  chosen?: string
  onChoose: (id: string) => void
  /** A request is starting: the choice waits. */
  disabled?: boolean
}

/**
 * Who writes the designs, beside the action: the quiet line of today when one key is set (or the action cannot be used), and a picker
 * when both keys are set, so one request can be written by the other provider.
 */
export function WriterChoice({
  canAsk,
  reason,
  provider,
  model,
  providers,
  chosen,
  onChoose,
  disabled
}: WriterChoiceProps) {
  const choice = canAsk ? designChoiceOf(providers, chosen) : undefined
  if (!choice || !providers)
    return <span className="lm-writer">{canAsk ? writerLine(provider ?? 'gemini', model) : reason}</span>
  return (
    <ProviderPicker
      purpose={PICKER_WORDS.designs}
      options={designOptions(providers)}
      value={choice.id}
      onChange={onChoose}
      disabled={disabled}
      align="start"
    />
  )
}
