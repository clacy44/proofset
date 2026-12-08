import { useSessionState, useEditorEnv } from '../context'
import { EditorIcon } from '../icons'
import { saveLabel, saveReason } from './saveMachine'

/** "Saved", "Saving", "Unsaved changes" or "Not saved", with a way to try again after a failure. The reason of a failure is the inline notice's, and this one's tooltip. */
export function SaveIndicator() {
  const { session } = useEditorEnv()
  const save = useSessionState((s) => s.save)
  const label = saveLabel(save)
  const reason = saveReason(save)
  return (
    <span
      className="ed-save"
      data-status={save.status}
      role="status"
      aria-live="polite"
      title={reason ? label + ': ' + reason : label}
    >
      {save.status === 'saved' ? (
        <EditorIcon name="done" size={16} />
      ) : save.status === 'failed' ? (
        <EditorIcon name="cloud" size={16} />
      ) : (
        <span className="ed-save-dot" />
      )}
      <span className="ed-save-text">{label}</span>
      {save.status === 'failed' && save.kind !== 'conflict' ? (
        <button type="button" className="ed-save-retry" onClick={() => session.retry()}>
          Try again
        </button>
      ) : null}
    </span>
  )
}
