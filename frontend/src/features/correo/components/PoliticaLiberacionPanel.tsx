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
          {p.modo === 'DIRECTA' && (
            <span className="block text-xs text-fg-muted">{p.maxPuntuacion == null ? t('mail.policy.noCap') : t('mail.policy.cap', { max: p.maxPuntuacion })}</span>
          )}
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
  const idTope = useId()
  const [modo, setModo] = useState<PoliticaLiberacion['modo']>(actual.modo)
  const [tope, setTope] = useState(actual.maxPuntuacion == null ? '' : String(actual.maxPuntuacion))
  const [enviando, setEnviando] = useState(false)
  const [fallo, setFallo] = useState<unknown>(null)
  const [invalido, setInvalido] = useState(false)
  useEffect(() => { const previo = document.activeElement as HTMLElement | null; ref.current?.showModal(); return () => previo?.focus?.() }, [])

  const enviar = async (e: FormEvent) => {
    e.preventDefault()
    const texto = tope.trim().replace(',', '.')
    const n = texto === '' ? null : Number(texto)
    if (n != null && (!Number.isFinite(n) || n < 0 || n > 9999.99)) { setInvalido(true); return }
    setInvalido(false); setFallo(null); setEnviando(true)
    try {
      await correoApi.fijarPolitica(modo, n)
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
    <dialog ref={ref} aria-labelledby={idTitulo} aria-modal="true" onCancel={(e) => { e.preventDefault(); if (!enviando) alCerrar() }}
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
            <div className="space-y-1.5">
              <label htmlFor={idTope} className="block text-sm font-medium">{t('mail.policy.capLabel')}</label>
              <input id={idTope} inputMode="decimal" value={tope} onChange={(e) => setTope(e.target.value)} disabled={enviando}
                aria-invalid={invalido ? true : undefined} className="h-11 w-full rounded-lg border border-line-strong bg-surface px-3 text-[15px] focus:border-focus" />
              {invalido && <p role="alert" className="text-sm text-danger">{t('mail.policy.capInvalid')}</p>}
            </div>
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
