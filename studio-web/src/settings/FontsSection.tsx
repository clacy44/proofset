import { useState } from 'react'
import { studioFontsApi } from '../api/fonts'
import { AddedFonts, type FontNotice } from '../fonts/AddedFonts'
import { FONT_WORDS } from '../fonts/fontsModel'
import { useAddedFonts } from '../fonts/useAddedFonts'
import { cx } from '../ui'

/** The fonts of the whole studio, in the Settings dialog: its heading and sentence, the list, and what the last add came to. */
export function FontsSection() {
  const fonts = useAddedFonts(studioFontsApi, 'studio')
  const [notice, setNotice] = useState<FontNotice | undefined>()
  return (
    <section className="settings-part" aria-labelledby="settings-fonts">
      <h4 id="settings-fonts" className="sechead">
        {FONT_WORDS.studioHeading}
      </h4>
      <p className="settings-intro">{FONT_WORDS.studioIntro}</p>
      <AddedFonts api={studioFontsApi} fonts={fonts} onNotice={setNotice} />
      <p
        className={cx('key-live', notice && 'key-live-' + (notice.tone === 'success' ? 'ok' : 'block'))}
        role="status"
        aria-live="polite"
      >
        {notice?.message}
      </p>
    </section>
  )
}
