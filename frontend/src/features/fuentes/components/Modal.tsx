import { useEffect, useId, useRef, type ReactNode } from 'react'

/** Dialogo modal nativo (foco atrapado, Esc para cerrar, foco devuelto al abrir otro encima). Se cierra solo si no esta ocupado. */
export function Modal({ titulo, ancho = '40rem', ocupado = false, alCerrar, children }: { titulo: string; ancho?: string; ocupado?: boolean; alCerrar: () => void; children: ReactNode }) {
  const ref = useRef<HTMLDialogElement>(null)
  const idTitulo = useId()
  useEffect(() => { const previo = document.activeElement as HTMLElement | null; ref.current?.showModal(); return () => previo?.focus?.() }, [])
  return (
    <dialog ref={ref} aria-labelledby={idTitulo} aria-modal="true" onCancel={(e) => { e.preventDefault(); if (!ocupado) alCerrar() }} onMouseDown={(e) => { if (e.target === e.currentTarget) { if (!ocupado) alCerrar() } }}
      style={{ width: `min(${ancho}, calc(100% - 2rem))` }}
      className="fixed inset-0 m-auto max-h-[92dvh] overflow-y-auto rounded-xl border border-line bg-surface p-0 text-fg shadow-xl backdrop:bg-scrim">
      <div className="space-y-4 p-5">
        <h2 id={idTitulo} className="text-lg font-semibold">{titulo}</h2>
        {children}
      </div>
    </dialog>
  )
}
