import { useEffect, useId, useRef, useState, type ReactNode } from 'react'
import { useTranslation } from 'react-i18next'
import { Alert } from './Alert'
import { Button } from './Button'

/**
 * Dialogo propio para confirmar una operacion sensible (sustituye a window.confirm). Con `casilla` el boton solo se habilita tras marcarla.
 * Escape y el clic exterior cancelan salvo mientras la operacion esta en curso (nunca se envia dos veces: el boton queda en carga).
 */
export function ConfirmarDialog({ titulo, children, casilla, etiquetaConfirmar, peligro, cargando, error, alConfirmar, alCancelar }: {
  titulo: string; children: ReactNode; casilla?: string; etiquetaConfirmar: string; peligro?: boolean; cargando?: boolean; error?: string | null
  alConfirmar: () => void; alCancelar: () => void
}) {
  const { t } = useTranslation()
  const ref = useRef<HTMLDialogElement>(null)
  const idTitulo = useId()
  const [marcada, setMarcada] = useState(false)
  useEffect(() => { const previo = document.activeElement as HTMLElement | null; ref.current?.showModal(); return () => previo?.focus?.() }, [])
  return (
    <dialog ref={ref} aria-labelledby={idTitulo} aria-modal="true" onCancel={(e) => { e.preventDefault(); if (!cargando) alCancelar() }}
      onMouseDown={(e) => { if (e.target === e.currentTarget && !cargando) alCancelar() }}
      className="fixed inset-0 m-auto max-h-[92dvh] w-[min(30rem,calc(100%-2rem))] overflow-y-auto rounded-xl border border-line bg-surface p-0 text-fg shadow-xl backdrop:bg-scrim">
      <div className="space-y-4 p-5">
        <h2 id={idTitulo} className="text-lg font-semibold">{titulo}</h2>
        <div className="space-y-2 text-sm">{children}</div>
        {casilla && (
          <label className="flex items-start gap-2 text-sm">
            <input type="checkbox" className="mt-0.5" checked={marcada} disabled={cargando} onChange={(e) => setMarcada(e.target.checked)} />
            <span>{casilla}</span>
          </label>
        )}
        {error && <Alert tipo="error">{error}</Alert>}
        <div className="flex flex-wrap justify-end gap-2">
          <Button type="button" variante="secondary" disabled={cargando} onClick={alCancelar}>{t('common.cancel')}</Button>
          <Button type="button" variante={peligro ? 'danger' : 'primary'} cargando={cargando} disabled={(!!casilla && !marcada) || cargando} onClick={alConfirmar}>{etiquetaConfirmar}</Button>
        </div>
      </div>
    </dialog>
  )
}
