import { useNavigate } from 'react-router'
import { AppShell } from './Shell'
import { Button, EmptyState } from '../ui'
import { CAMPAIGNS_PATH } from '../shared/paths'

/** What an address that matches no screen shows: it says so and offers a way back. */
export function NotFound({ missing }: { missing?: string }) {
  const navigate = useNavigate()
  const back = (
    <Button variant="secondary" icon="grid" onClick={() => navigate(CAMPAIGNS_PATH)}>
      All campaigns
    </Button>
  )
  return (
    <AppShell topBar={{ crumb: { title: 'Not found', note: 'No such page' } }}>
      <div className="stub">
        <div className="stub-card">
          <EmptyState eyebrow="Nothing here" title="There is no page at this address" action={back}>
            {missing
              ? missing + ' does not match any screen of the studio.'
              : 'The address does not match any screen of the studio.'}
          </EmptyState>
        </div>
      </div>
    </AppShell>
  )
}
