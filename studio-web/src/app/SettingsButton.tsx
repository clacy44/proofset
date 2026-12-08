import { useState } from 'react'
import { SettingsDialog } from '../settings/SettingsDialog'
import { SETTINGS_WORDS } from '../settings/settingsModel'
import { Button } from '../ui'

/** The "Settings" button at the far right of the top bar on every screen: it opens the dialog where the provider keys are set. */
export function SettingsButton() {
  const [open, setOpen] = useState(false)
  return (
    <>
      <Button variant="quiet" aria-haspopup="dialog" onClick={() => setOpen(true)}>
        {SETTINGS_WORDS.open}
      </Button>
      <SettingsDialog open={open} onClose={() => setOpen(false)} />
    </>
  )
}
