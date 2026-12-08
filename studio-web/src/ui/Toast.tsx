import { createContext, useCallback, useContext, useEffect, useMemo, useRef, useState, type ReactNode } from 'react'
import { cx } from './cx'
import { Icon } from './icons'
import './toast.css'

export type ToastTone = 'info' | 'success' | 'error'

export interface ToastSpec {
  message: string
  tone?: ToastTone
  /** A quiet action beside the message: "Undo". */
  actionLabel?: string
  onAction?: () => void
  /** Milliseconds before it leaves; errors stay until dismissed unless this is given. */
  durationMs?: number
}

interface ToastItem extends ToastSpec {
  id: number
}

export interface ToastViewProps extends ToastSpec {
  onDismiss?: () => void
  /** Draws the toast in the flow instead of fixed at the bottom: for the style guide. */
  inline?: boolean
}

/** One toast: a dark slip with a vermilion offset shadow. */
export function ToastView({ message, tone = 'info', actionLabel, onAction, onDismiss, inline }: ToastViewProps) {
  return (
    <div
      className={cx('toast', 'on', 'toast-' + tone, inline && 'toast-inline')}
      role={tone === 'error' ? 'alert' : 'status'}
    >
      {tone === 'error' ? <Icon name="warn" /> : tone === 'success' ? <Icon name="check" /> : null}
      <span>{message}</span>
      {actionLabel ? (
        <button type="button" className="toast-act" onClick={onAction}>
          {actionLabel}
        </button>
      ) : null}
      {onDismiss ? (
        <button type="button" className="toast-x" aria-label="Dismiss" onClick={onDismiss}>
          <Icon name="x" size={14} />
        </button>
      ) : null}
    </div>
  )
}

interface ToastApi {
  show: (spec: ToastSpec) => void
}

const ToastContext = createContext<ToastApi | null>(null)

/** Shows a toast from anywhere under a ToastProvider. */
export function useToast(): ToastApi {
  const api = useContext(ToastContext)
  if (!api) throw new Error('useToast needs a ToastProvider above it')
  return api
}

const DEFAULT_MS = 4500

export function ToastProvider({ children }: { children: ReactNode }) {
  const [items, setItems] = useState<ToastItem[]>([])
  const next = useRef(1)
  const timers = useRef(new Map<number, number>())

  const dismiss = useCallback((id: number) => {
    window.clearTimeout(timers.current.get(id))
    timers.current.delete(id)
    setItems((all) => all.filter((t) => t.id !== id))
  }, [])

  const show = useCallback(
    (spec: ToastSpec) => {
      const id = next.current++
      setItems((all) => [...all.slice(-2), { ...spec, id }])
      const ms = spec.durationMs ?? (spec.tone === 'error' ? undefined : DEFAULT_MS)
      if (ms !== undefined)
        timers.current.set(
          id,
          window.setTimeout(() => dismiss(id), ms)
        )
    },
    [dismiss]
  )

  useEffect(() => {
    const pending = timers.current
    return () => pending.forEach((t) => window.clearTimeout(t))
  }, [])

  const api = useMemo(() => ({ show }), [show])
  return (
    <ToastContext.Provider value={api}>
      {children}
      <div className="toast-stack">
        {items.map((t) => (
          <ToastView
            key={t.id}
            {...t}
            onAction={() => {
              t.onAction?.()
              dismiss(t.id)
            }}
            onDismiss={() => dismiss(t.id)}
          />
        ))}
      </div>
    </ToastContext.Provider>
  )
}
