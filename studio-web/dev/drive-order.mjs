/*
 * The order of a creative's layers is stored in its document, and a rebuild keeps it. A drive that reorders layers
 * puts the order back with this, so that it leaves the data as it found it.
 */
import { api, docUrl } from './drive-lib.mjs'

/** The ids of the stored layers, bottom of the stack first. */
export async function layerOrder(url = docUrl) {
  return (await api('GET', url)).json.document.layers.map((l) => l.id)
}

/** Puts the stored layers back in the order given; true when the document is in that order afterwards. */
export async function restoreLayerOrder(want, url = docUrl) {
  const cur = (await api('GET', url)).json.document
  const byId = new Map(cur.layers.map((l) => [l.id, l]))
  if (want.length === cur.layers.length && want.every((id, i) => cur.layers[i].id === id)) return true
  if (want.length !== cur.layers.length || want.some((id) => !byId.has(id))) return false
  const put = await api('PUT', url, {
    baseRevision: cur.revision,
    document: { ...cur, layers: want.map((id) => byId.get(id)) }
  })
  return put.status === 200
}
