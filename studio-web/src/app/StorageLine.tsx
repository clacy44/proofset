import { storageLine } from '../shared/storage'
import { useStorage } from '../shared/useStorage'
import './storageline.css'

/** The quiet line at the foot of the frame that says where everything is saved; nothing at all while the studio has not said. */
export function StorageLine() {
  const line = storageLine(useStorage())
  return line ? (
    <footer className="storage-line" aria-label="Where everything is saved">
      <span className="storage-dot" aria-hidden="true" />
      {line}
    </footer>
  ) : null
}
