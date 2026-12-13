import { campaignLead, GuideBand, type StepInfo } from '../ui'
import { Part } from './parts'

/*
 * The campaign strip at the full width of the window, with what a real campaign says in it (the text of the steps and the sentence that
 * follows them). The strip is the one place where five steps, a campaign name and a sentence with its button share one row, so it is
 * drawn here at the width of the window: the screenshots take it at 1024 to 1920. A box marked data-state is what the screenshots take.
 */

const none = () => undefined

const EXPORTED: StepInfo[] = [
  { key: 'brief', label: 'Brief', state: 'done', text: 'Complete' },
  { key: 'assets', label: 'Assets', state: 'done', text: '2/2 pictures' },
  { key: 'design', label: 'Design', state: 'done', text: '60 creatives' },
  { key: 'review', label: 'Review', state: 'todo', text: '3/60 approved', attention: true, next: true },
  { key: 'export', label: 'Export', state: 'current', text: '2 exports' }
]

const WAITING: StepInfo[] = [
  { key: 'brief', label: 'Brief', state: 'done', text: 'Complete' },
  { key: 'assets', label: 'Assets', state: 'done', text: '2/2 pictures' },
  { key: 'design', label: 'Design', state: 'done', text: '60 creatives' },
  { key: 'review', label: 'Review', state: 'done', text: 'All approved' },
  { key: 'export', label: 'Export', state: 'current', text: '12 exports', next: true }
]

const CAMPAIGNS = [
  { id: 'a', name: 'Golden Mornings' },
  { id: 'b', name: 'Citrus Water' }
]

function Strip({ label, steps, name, title }: { label: string; steps: StepInfo[]; name: string; title: string }) {
  return (
    <div className="dev-setting" data-state={label}>
      <span className="dev-label">{label}</span>
      <GuideBand
        className="dev-stepbar"
        lead={campaignLead({ campaign: { name }, campaigns: CAMPAIGNS })}
        steps={steps}
        step="Step 5 of 5"
        title={title}
        why="Approved creatives are exported."
        action={{ label: 'Approve creatives', onClick: none }}
      />
    </div>
  )
}

export function StepBarParts() {
  return (
    <Part id="stepbar" title="The campaign strip at the width of the window" note="ui/GuideBand.tsx, ui/Stages.tsx">
      <Strip
        label="Review under way, two exports"
        steps={EXPORTED}
        name="Golden Mornings"
        title="Approve the remaining 57 creatives"
      />
      <Strip
        label="The longest words"
        steps={WAITING}
        name="Golden Mornings of the Summer Refresh"
        title="Approve the remaining 57 creatives in Review and then export them all"
      />
    </Part>
  )
}
