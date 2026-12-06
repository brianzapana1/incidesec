import { useEffect, useId, useRef } from 'react'
import { useTranslation } from 'react-i18next'
import { Button } from '@/shared/ui/Button'
import type { Fuente } from '../types'
import { PoliticasCorreoPanel } from './PoliticasCorreoPanel'

/** Politicas de una fuente en un dialogo modal (desde Fuentes). La pantalla completa esta en /correo/politicas (PoliticasCorreoPage). */
export function PoliticasCorreoDialog({ fuente, puedeGestionar, puedePublicar, alCerrar }: { fuente: Fuente; puedeGestionar: boolean; puedePublicar: boolean; alCerrar: () => void }) {
  const { t } = useTranslation()
  const ref = useRef<HTMLDialogElement>(null)
  const idTitulo = useId()
  useEffect(() => { const previo = document.activeElement as HTMLElement | null; ref.current?.showModal(); return () => previo?.focus?.() }, [])
  return (
    <dialog ref={ref} aria-labelledby={idTitulo} aria-modal="true" onCancel={(e) => { e.preventDefault(); alCerrar() }} onMouseDown={(e) => { if (e.target === e.currentTarget) { alCerrar() } }}
      className="fixed inset-0 m-auto max-h-[92dvh] w-[min(52rem,calc(100%-2rem))] overflow-y-auto rounded-xl border border-line bg-surface p-0 text-fg shadow-xl backdrop:bg-scrim">
      <div className="space-y-4 p-5">
        <h2 id={idTitulo} className="text-lg font-semibold">{t('sources.policies.title', { nombre: fuente.nombre })}</h2>
        <PoliticasCorreoPanel fuente={fuente} puedeGestionar={puedeGestionar} puedePublicar={puedePublicar} />
        <div className="flex justify-end">
          <Button type="button" variante="secondary" onClick={alCerrar}>{t('sources.policies.close')}</Button>
        </div>
      </div>
    </dialog>
  )
}
