import { useEffect, useId, useRef, useState, type FormEvent } from 'react'
import { useQuery, useQueryClient } from '@tanstack/react-query'
import { useTranslation } from 'react-i18next'
import { useAuth } from '@/features/auth/state/authContext'
import { mensajeDeError } from '@/shared/lib/errores'
import { Alert } from '@/shared/ui/Alert'
import { Button } from '@/shared/ui/Button'
import { correoApi } from '../api/correoApi'
import type { PoliticaLiberacion } from '../types'

/**
 * Modo de liberacion de la organizacion: DOBLE (otra persona aprueba) o DIRECTA (quien tiene CORREO_LIBERAR_DIRECTO libera con un clic) y, opcionalmente,
 * un tope de puntaje de Rspamd por encima del cual SIEMPRE se exige doble aprobacion. Todos lo ven; solo quien tiene CORREO_POLITICAS_PUBLICAR lo cambia
 * (el servidor lo vuelve a comprobar y lo audita).
 */
export function PoliticaLiberacionPanel() {
  const { t } = useTranslation()
  const { tienePermiso } = useAuth()
  const [abierto, setAbierto] = useState(false)
  const politica = useQuery({ queryKey: ['correo', 'politica'], queryFn: correoApi.politica })
  const p = politica.data
  if (!p) return null
  return (
    <section aria-label={t('mail.policy.title')} className="rounded-xl border border-line bg-surface p-4 text-sm">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <div className="min-w-0">
          <span className="font-medium">{t('mail.policy.title')}: </span>
          <span>{t(`mail.policy.${p.modo}`)}</span>
          <span className="block text-xs text-fg-muted">{t('mail.policy.help')}</span>
          {p.maxPuntuacion != null && <span className="block text-xs text-warn">{t('mail.policy.historicCap', { max: p.maxPuntuacion })}</span>}
        </div>
        {tienePermiso('CORREO_POLITICAS_PUBLICAR') && <Button variante="secondary" className="h-8 px-2" onClick={() => setAbierto(true)}>{t('mail.policy.change')}</Button>}
      </div>
      {abierto && <Dialogo actual={p} alCerrar={() => setAbierto(false)} />}
    </section>
  )
}

function Dialogo({ actual, alCerrar }: { actual: PoliticaLiberacion; alCerrar: () => void }) {
  const { t } = useTranslation()
  const qc = useQueryClient()
  const ref = useRef<HTMLDialogElement>(null)
  const idTitulo = useId()
  const idQuitar = useId()
  const [modo, setModo] = useState<PoliticaLiberacion['modo']>(actual.modo)
  // el servidor propio no emite puntuacion Rspamd: el campo ya no se ofrece. Un tope historico se CONSERVA salvo que la persona pida quitarlo (nunca se borra en silencio).
  const [quitarTope, setQuitarTope] = useState(false)
  const [enviando, setEnviando] = useState(false)
  const [fallo, setFallo] = useState<unknown>(null)
  useEffect(() => { const previo = document.activeElement as HTMLElement | null; ref.current?.showModal(); return () => previo?.focus?.() }, [])

  const enviar = async (e: FormEvent) => {
    e.preventDefault()
    setFallo(null); setEnviando(true)
    try {
      const max = actual.maxPuntuacion != null && !quitarTope ? Number(actual.maxPuntuacion) : null
      await correoApi.fijarPolitica(modo, max)
      await qc.invalidateQueries({ queryKey: ['correo'] })
      alCerrar()
    } catch (err) {
      setFallo(err)
    } finally {
      setEnviando(false)
    }
  }
  const detalle = fallo ? mensajeDeError(fallo, t) : null
  return (
    <dialog ref={ref} aria-labelledby={idTitulo} aria-modal="true" onCancel={(e) => { e.preventDefault(); if (!enviando) alCerrar() }} onMouseDown={(e) => { if (e.target === e.currentTarget) { if (!enviando) alCerrar() } }}
      className="fixed inset-0 m-auto max-h-[90dvh] w-[min(32rem,calc(100%-2rem))] overflow-y-auto rounded-xl border border-line bg-surface p-0 text-fg shadow-xl backdrop:bg-scrim">
      <form onSubmit={(e) => void enviar(e)} noValidate className="space-y-4 p-5">
        <h2 id={idTitulo} className="text-lg font-semibold">{t('mail.policy.dialogTitle')}</h2>
        {detalle && <Alert tipo="error" referencia={detalle.referencia}>{detalle.texto}</Alert>}
        <fieldset className="space-y-2" disabled={enviando}>
          {(['DOBLE', 'DIRECTA'] as const).map((m) => (
            <label key={m} className="flex items-start gap-2">
              <input type="radio" name="modo" className="mt-1" checked={modo === m} onChange={() => setModo(m)} />
              <span>{t(`mail.policy.${m}`)}</span>
            </label>
          ))}
        </fieldset>
        {modo === 'DIRECTA' && (
          <>
            <Alert tipo="info">{t('mail.policy.warnDirect')}</Alert>
            {actual.maxPuntuacion != null && (
              <label htmlFor={idQuitar} className="flex items-start gap-2 text-sm">
                <input id={idQuitar} type="checkbox" className="mt-1" checked={quitarTope} disabled={enviando} onChange={(e) => setQuitarTope(e.target.checked)} />
                <span>{t('mail.policy.removeCap')} <span className="block text-xs text-fg-muted">{t('mail.policy.historicCap', { max: actual.maxPuntuacion })}</span></span>
              </label>
            )}
          </>
        )}
        <div className="flex flex-wrap justify-end gap-2">
          <Button type="button" variante="secondary" disabled={enviando} onClick={alCerrar}>{t('senales.detail.cancel')}</Button>
          <Button type="submit" cargando={enviando}>{t('mail.policy.save')}</Button>
        </div>
      </form>
    </dialog>
  )
}
