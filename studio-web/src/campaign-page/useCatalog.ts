import { useCallback, useState } from 'react'
import { listBrands } from '../api/brands'
import { listFormats, listTemplates } from '../api/catalogues'
import type { BrandView, Format, TemplateInfo } from '../api/types'
import { useLoad } from '../shared/useLoad'

export interface Catalog {
  brands: BrandView[]
  templates: TemplateInfo[]
  formats: Format[]
  loading: boolean
  error: Error | undefined
  reload: () => void
  /** A custom size created on the server joins the list at once. */
  addFormat: (f: Format) => void
}

/** What the brief form chooses from: the brand kits, the layouts and the sizes. */
export function useCatalog(): Catalog {
  const brands = useLoad((signal) => listBrands({ signal }), [])
  const templates = useLoad((signal) => listTemplates({ signal }), [])
  const formats = useLoad((signal) => listFormats({ signal }), [])
  const [added, setAdded] = useState<Format[]>([])
  const addFormat = useCallback((f: Format) => setAdded((a) => [...a, f]), [])
  const all = formats.data ? [...formats.data, ...added.filter((f) => !formats.data?.some((x) => x.id === f.id))] : []
  return {
    brands: brands.data ?? [],
    templates: templates.data ?? [],
    formats: all,
    loading: !brands.data || !templates.data || !formats.data,
    error: brands.error ?? templates.error ?? formats.error,
    reload: () => {
      brands.reload()
      templates.reload()
      formats.reload()
    },
    addFormat,
  }
}
