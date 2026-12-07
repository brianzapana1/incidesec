import { useEffect, useId, useRef, useState, type FormEvent } from 'react'
import { useTranslation } from 'react-i18next'
import { mensajeDeError } from '@/shared/lib/errores'
import { Alert } from '@/shared/ui/Alert'
import { Button } from '@/shared/ui/Button'
import { Field } from '@/shared/ui/Field'
import { useAjustarSondeo } from '../hooks/useFuentes'
import type { Fuente } from '../types'

/**
 * Ajustes de la consulta automatica de una fuente Wazuh: intervalo e incidentes automaticos. Funciona con la fuente ACTIVA y NO toca credenciales,
 * confirmacion de propiedad ni cursor (la edicion completa si descartaria la prueba de acceso). El responsable del incidente es quien activa la opcion.
 */
export function AjustesSondeoDialog({ fuente, alCerrar }: { fuente: Fuente; alCerrar: () => void }) {
  const { t } = useTranslation()
  const ref = useRef<HTMLDialogElement>(null)
  const idTitulo = useId()
  const ajustar = useAjustarSondeo()
  const cfg = fuente.configuracion
  const [intervalo, setIntervalo] = useState((fuente.intervaloSegundos ?? 3600).toString())
  const [auto, setAuto] = useState(cfg.incidentesAutomaticos === true)
  const [minima, setMinima] = useState(typeof cfg.incidentesSeveridadMinima === 'string' ? cfg.incidentesSeveridadMinima : '70')
  const [intento, setIntento] = useState(false)
  const [fallo, setFallo] = useState<unknown>(null)
  useEffect(() => { const previo = document.activeElement as HTMLElement | null; ref.current?.showModal(); return () => previo?.focus?.() }, [])

  const intervaloMal = !(Number(intervalo) >= 30 && Number(intervalo) <= 86400)
  const minimaMal = auto && !(Number(minima) >= 0 && Number(minima) <= 100 && /^\d{1,3}$/.test(minima))
  const errIntervalo = intento && intervaloMal ? t('sources.form.intervalHelp') : undefined
  const errMinima = intento && minimaMal ? t('sources.adjust.minHelp') : undefined
  const enviar = async (e: FormEvent) => {
    e.preventDefault()
    setIntento(true)
    if (intervaloMal || minimaMal) return
    setFallo(null)
    try {
      await ajustar.mutateAsync({ id: fuente.id, datos: { intervaloSegundos: Number(intervalo), incidentesAutomaticos: auto, severidadMinima: auto ? Number(minima) : undefined } })
      alCerrar()
    } catch (err) {
      setFallo(err)
    }
  }
  const detalle = fallo ? mensajeDeError(fallo, t) : null
  const enviando = ajustar.isPending

  return (
    <dialog ref={ref} aria-labelledby={idTitulo} aria-modal="true" onCancel={(e) => { e.preventDefault(); if (!enviando) alCerrar() }} onMouseDown={(e) => { if (e.target === e.currentTarget && !enviando) alCerrar() }}
      className="fixed inset-0 m-auto max-h-[92dvh] w-[min(32rem,calc(100%-2rem))] overflow-y-auto rounded-xl border border-line bg-surface p-0 text-fg shadow-xl backdrop:bg-scrim">
      <form onSubmit={(e) => void enviar(e)} noValidate className="space-y-4 p-5">
        <h2 id={idTitulo} className="text-lg font-semibold">{t('sources.adjust.title', { nombre: fuente.nombre })}</h2>
        <p className="text-sm text-fg-muted">{t('sources.adjust.note')}</p>
        {detalle && <Alert tipo="error" referencia={detalle.referencia}>{detalle.texto}</Alert>}
        <Field etiqueta={t('sources.interval')} type="number" min={30} max={86400} value={intervalo} disabled={enviando} onChange={(e) => setIntervalo(e.target.value)} ayuda={t('sources.adjust.intervalHint')} error={errIntervalo} />
        <label className="flex items-start gap-2 text-sm">
          <input type="checkbox" className="mt-0.5" checked={auto} disabled={enviando} onChange={(e) => setAuto(e.target.checked)} />
          <span><span className="block font-medium">{t('sources.adjust.auto')}</span><span className="block text-fg-muted">{t('sources.adjust.autoHelp')}</span></span>
        </label>
        {auto && <Field etiqueta={t('sources.adjust.min')} type="number" min={0} max={100} value={minima} disabled={enviando} onChange={(e) => setMinima(e.target.value)} ayuda={t('sources.adjust.minHelp')} error={errMinima} />}
        <div className="flex flex-wrap justify-end gap-2">
          <Button type="button" variante="secondary" disabled={enviando} onClick={alCerrar}>{t('sources.form.cancel')}</Button>
          <Button type="submit" cargando={enviando}>{t('sources.form.save')}</Button>
        </div>
      </form>
    </dialog>
  )
}
