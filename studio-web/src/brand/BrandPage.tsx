import { useEffect, useRef, useState } from 'react'
import { useNavigate, useParams } from 'react-router'
import { listBrands } from '../api/brands'
import type { BrandView } from '../api/types'
import { errorText } from '../shared/errors'
import { libraryTopBar } from '../app/libraryTopBar'
import { AppShell } from '../app/Shell'
import { Button, EmptyState, MenuButton, Spinner, useToast } from '../ui'
import { useLoad } from '../shared/useLoad'
import { BrandEditor } from './BrandEditor'
import { nextKitAfter } from './model/draft'
import { NewBrandKit } from './NewBrandKit'
import './brand.css'

/** Where the keyboard focus goes once the address has moved to the kit a person made or to the kit that opened after a delete. */
type Settle = { kind: 'kit'; id: string } | { kind: 'empty' }

/** The brand kits: one kit open at a time (a menu switches kits and makes a new one), with its logos, colors, fonts, voice and languages. */
export function BrandPage() {
  const { brandId } = useParams()
  const navigate = useNavigate()
  const toast = useToast()
  const brands = useLoad((signal) => listBrands({ signal }), [])
  const [fresh, setFresh] = useState<Record<string, BrandView>>({})
  const [making, setMaking] = useState(false)
  /** The kit that was just deleted: it stays on the screen for the moment before the address moves to the next one. */
  const [leaving, setLeaving] = useState<BrandView | null>(null)
  const settle = useRef<Settle | null>(null)
  const list = (brands.data ?? []).map((b) => fresh[b.id] ?? b)
  const current =
    list.find((b) => b.id === brandId) ?? (brandId ? (leaving?.id === brandId ? leaving : undefined) : list[0])

  useEffect(() => {
    if (!brandId && list[0]) navigate('/brands/' + encodeURIComponent(list[0].id), { replace: true })
  }, [brandId, list, navigate])
  useEffect(() => {
    if (leaving && brandId !== leaving.id) setLeaving(null)
  }, [brandId, leaving])

  // A kit made or opened by an action of this page: the focus goes to the menu (or the button of the empty page), where the action came from.
  useEffect(() => {
    const s = settle.current
    if (!s) return
    if (s.kind === 'kit' ? current?.id === s.id : brands.data !== undefined && list.length === 0) {
      settle.current = null
      document
        .querySelector<HTMLElement>(s.kind === 'kit' ? '.bk-switch button' : '.bk-page .empty-action button')
        ?.focus({ preventScroll: true })
    }
  })

  const forget = (id: string) => setFresh(({ [id]: _gone, ...rest }) => rest)

  const created = (view: BrandView) => {
    brands.set(
      [...(brands.data ?? []).filter((b) => b.id !== view.id), view].sort((a, b) =>
        a.id < b.id ? -1 : a.id > b.id ? 1 : 0
      )
    )
    forget(view.id)
    setMaking(false)
    settle.current = { kind: 'kit', id: view.id }
    toast.show({ tone: 'success', message: 'Brand kit created.' })
    navigate('/brands/' + encodeURIComponent(view.id))
  }

  const deleted = (id: string) => {
    const next = nextKitAfter(
      list.map((b) => b.id),
      id
    )
    setLeaving(current ?? null)
    brands.set((brands.data ?? []).filter((b) => b.id !== id))
    forget(id)
    settle.current = next ? { kind: 'kit', id: next } : { kind: 'empty' }
    navigate(next ? '/brands/' + encodeURIComponent(next) : '/brands', { replace: true })
  }

  // The editor says whether the open kit has changes that are not saved or on their way (a logo still uploading): making a kit moves to it afterwards, and the guard would ask then, after the kit exists.
  const switcher = current
    ? (unsaved: boolean) => (
        <div className="bk-switch">
          <MenuButton
            trigger="button"
            label={current.brand.name + ', switch brand kit'}
            items={[
              ...list.map((b) => ({
                label: b.brand.name,
                checked: b.id === current.id,
                onSelect: () => navigate('/brands/' + encodeURIComponent(b.id))
              })),
              {
                label: 'New brand kit',
                icon: 'plus' as const,
                separatorBefore: true,
                disabled: unsaved,
                reason: 'Save your changes first.',
                onSelect: () => setMaking(true)
              }
            ]}
          >
            <span className="bk-switch-name">{current.brand.name}</span>
          </MenuButton>
        </div>
      )
    : undefined

  return (
    <AppShell topBar={libraryTopBar('brands', navigate)}>
      <div className="bk-page">
        {brands.error && !brands.data ? (
          <EmptyState
            eyebrow="Not available"
            title="The brand kits could not be loaded"
            action={
              <Button variant="primary" onClick={brands.reload}>
                Try again
              </Button>
            }
          >
            {errorText(brands.error)}
          </EmptyState>
        ) : !brands.data ? (
          <div className="frame-wait">
            <Spinner size={22} label="Loading the brand kits" />
          </div>
        ) : list.length === 0 ? (
          <EmptyState
            eyebrow="Nothing here yet"
            title="No brand kits"
            frame="dashed"
            action={
              <Button variant="primary" onClick={() => setMaking(true)}>
                New brand kit
              </Button>
            }
          />
        ) : !current ? (
          <EmptyState
            eyebrow="Not found"
            title="This brand kit does not exist"
            action={
              <Button variant="primary" onClick={() => navigate('/brands')}>
                All brand kits
              </Button>
            }
          >
            It may have been deleted.
          </EmptyState>
        ) : (
          <BrandEditor
            key={current.id}
            view={current}
            switcher={switcher}
            onSaved={(v) => setFresh({ ...fresh, [v.id]: v })}
            onDeleted={deleted}
          />
        )}
      </div>
      <NewBrandKit open={making} kits={list} onClose={() => setMaking(false)} onCreated={created} />
    </AppShell>
  )
}
