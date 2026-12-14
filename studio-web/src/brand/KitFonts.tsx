import { kitFontsApi } from '../api/fonts'
import { AddedFonts } from '../fonts/AddedFonts'
import { FONT_WORDS } from '../fonts/fontsModel'
import { useAddedFonts } from '../fonts/useAddedFonts'
import { plural } from '../shared/text'
import { Disclosure, useToast } from '../ui'

/** The fonts of this brand kit alone: a row that opens to the list. An add takes effect at once, outside the draft; the kit's font choices then offer it. */
export function KitFonts({ brandId, onBusyChange }: { brandId: string; onBusyChange: (busy: boolean) => void }) {
  const toast = useToast()
  const api = kitFontsApi(brandId)
  const fonts = useAddedFonts(api, brandId)
  const count = fonts.data?.length
  return (
    <Disclosure
      title={FONT_WORDS.kitHeading}
      secondary={count === undefined ? undefined : count === 0 ? FONT_WORDS.none : plural(count, 'font')}
    >
      <div className="bk-kitfonts">
        <AddedFonts
          api={api}
          fonts={fonts}
          brandId={brandId}
          onNotice={(n) => n && toast.show(n)}
          onBusyChange={onBusyChange}
        />
      </div>
    </Disclosure>
  )
}
