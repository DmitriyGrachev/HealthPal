import { useEffect, useId, useRef } from 'react'
import type { ReactNode } from 'react'
export function ContextDialog({ title, onClose, children, drawer = false }: { title: string; onClose: () => void; children: ReactNode; drawer?: boolean }) {
  const ref = useRef<HTMLDialogElement>(null), id = useId()
  useEffect(() => { const previous = document.activeElement as HTMLElement | null; ref.current?.showModal()
    return () => { ref.current?.close(); previous?.focus() }
  }, [])
  return <dialog className={'context-dialog' + (drawer ? ' context-drawer' : '')} aria-labelledby={id} ref={ref} onCancel={e => { e.preventDefault(); onClose() }}>
    <div className="dialog-heading"><h2 id={id}>{title}</h2><button className="text-button" onClick={onClose}>Закрыть</button></div>{children}
  </dialog>
}
