import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { Link } from 'react-router-dom'
import { useAuth } from '@/features/auth/state/authContext'
import { PERM } from '@/features/auth/permisos'
import { fechaHora } from '@/shared/lib/format'
import { mensajeDeError } from '@/shared/lib/errores'
import { Alert } from '@/shared/ui/Alert'
import { Button } from '@/shared/ui/Button'
import { useAsistente, useDecidir, useEstadoIa, useSolicitar, useSugerencias } from '../hooks/useIa'
import { CATEGORIAS_V2, ESTADOS_HUMANOS, type SalidaClasificacion, type SalidaResumen, type SalidaSimilares, type Sugerencia } from '../types'

/**
 * Asistencia de IA del incidente. El padre solo lo monta con IA_USAR. Todo lo que se ve es una PROPUESTA guardada tal cual la produjo
 * la IA; decidir (IA_DECIDIR) no cambia el incidente: aplicar una categoria sigue siendo una edicion normal del incidente.
 * Si el clasificador no esta disponible se dice NO DISPONIBLE; nunca se muestra una prediccion inventada.
 */
export function IaPanel({ incidenteId }: { incidenteId: string }) {
  const { t } = useTranslation()
  const estado = useEstadoIa()
  const lista = useSugerencias(incidenteId)
  const clasificar = useSolicitar(incidenteId, 'clasificar')
  const similares = useSolicitar(incidenteId, 'similares')
  const resumen = useSolicitar(incidenteId, 'resumen')
  const fallo = clasificar.error ?? similares.error ?? resumen.error
  const e = estado.data
  const operativa = !!e?.habilitada && e.servicioDisponible

  return (
    <section aria-labelledby="ia-titulo" className="space-y-4">
      <div>
        <h2 id="ia-titulo" className="font-semibold">{t('ia.title')}</h2>
        <p className="text-sm text-fg-muted">{t('ia.subtitle')}</p>
      </div>
      {estado.isPending && <p className="text-fg-muted" role="status">{t('common.loading')}</p>}
      {estado.isError && <Alert tipo="error">{mensajeDeError(estado.error, t).texto}</Alert>}
      {e && !e.habilitada && <Alert tipo="info">{t('ia.disabled')}</Alert>}
      {e && e.habilitada && !e.servicioDisponible && <Alert tipo="info">{t('ia.serviceDown')}</Alert>}
      {operativa && !e.clasificadorDisponible && <Alert tipo="info">{t('ia.classifierUnavailable', { motivo: e.motivoClasificador ?? '' })}</Alert>}
      {operativa && e.datosEnsayo && <Alert tipo="info">{t('ia.testModel')}</Alert>}
      {operativa && (
        <div className="flex flex-wrap gap-2">
          <Button variante="secondary" onClick={() => clasificar.mutate()} cargando={clasificar.isPending} disabled={!e.clasificadorDisponible}>{t('ia.classify')}</Button>
          <Button variante="secondary" onClick={() => similares.mutate()} cargando={similares.isPending}>{t('ia.similar')}</Button>
          <Button variante="secondary" onClick={() => resumen.mutate()} cargando={resumen.isPending}>{t('ia.summary')}</Button>
        </div>
      )}
      {fallo && <Alert tipo="error" referencia={mensajeDeError(fallo, t).referencia}>{mensajeDeError(fallo, t).texto}</Alert>}

      {lista.isError && <Alert tipo="error">{mensajeDeError(lista.error, t).texto}</Alert>}
      {lista.data && lista.data.length === 0 && <p className="rounded-xl border border-dashed border-line py-4 text-center text-sm text-fg-muted">{t('ia.empty')}</p>}
      {lista.data && lista.data.length > 0 && (
        <ol className="space-y-3">
          {lista.data.filter((s) => s.tipo !== 'RESPUESTA_CHAT').map((s) => <li key={s.id}><Tarjeta s={s} incidenteId={incidenteId} /></li>)}
        </ol>
      )}
      {operativa && <Asistente incidenteId={incidenteId} />}
    </section>
  )
}

function Tarjeta({ s, incidenteId }: { s: Sugerencia; incidenteId: string }) {
  const { t } = useTranslation()
  return (
    <article aria-label={t(`ia.types.${s.tipo}`)} className="space-y-3 rounded-xl border border-line bg-surface p-4">
      <header className="flex flex-wrap items-center justify-between gap-2">
        <h3 className="text-sm font-semibold">{t(`ia.types.${s.tipo}`)}</h3>
        <span className="rounded-full border border-line px-2 py-0.5 text-xs">{t(`ia.decisions.${s.decision}`)}</span>
      </header>
      <p className="text-xs text-fg-muted">{t('ia.meta', { code: s.modeloCodigo, version: s.versionModelo, state: s.estadoModelo, at: fechaHora(s.creadaAt) })}</p>
      {s.tipo === 'CLASIFICACION' && <Clasificacion o={s.salida as unknown as SalidaClasificacion} />}
      {s.tipo === 'RECUPERACION' && <Similares o={s.salida as unknown as SalidaSimilares} />}
      {s.tipo === 'RESUMEN' && <Resumen o={s.salida as unknown as SalidaResumen} />}
      {s.decision !== 'PENDIENTE' && s.decision !== 'NO_APLICA' && (
        <div className="rounded-lg bg-surface-2 p-3 text-xs">
          <p>{t('ia.decidedBy', { id: (s.decisionPor ?? '').slice(0, 8), at: s.decisionAt ? fechaHora(s.decisionAt) : '' })}</p>
          {s.justificacion && <p className="mt-1 whitespace-pre-wrap">{t('ia.reason')}: {s.justificacion}</p>}
          {s.salidaModificada && <p className="mt-1">{t('ia.modifiedTo')}: {etiquetaModificada(s.salidaModificada, t)}</p>}
        </div>
      )}
      {s.decision === 'PENDIENTE' && <Decidir s={s} incidenteId={incidenteId} />}
    </article>
  )
}

function etiquetaModificada(m: Record<string, unknown>, t: (k: string) => string) {
  if (typeof m.categoriaCanonica === 'string') return t(`ia.categories.${m.categoriaCanonica}`)
  if (typeof m.estado === 'string') return t(`ia.humanStates.${m.estado}`)
  return JSON.stringify(m)
}

function Clasificacion({ o }: { o: SalidaClasificacion }) {
  const { t } = useTranslation()
  return (
    <div className="space-y-1 text-sm">
      {o.datosEnsayo && <p className="text-xs font-semibold text-danger">{t('ia.testModelShort')}</p>}
      {o.abstencion ? <p>{t('ia.abstained')}</p> : <p>{t('ia.proposed')}: <strong>{t(`ia.categories.${o.categoriaCanonica}`)}</strong></p>}
      {!o.abstencion && <p className="text-xs text-fg-muted">{o.aplicable ? t('ia.applicable', { name: o.categoriaNombre }) : t('ia.notApplicable')}</p>}
      <p className="text-xs text-fg-muted">{t('ia.margin', { m: o.margen.toFixed(3), u: o.umbral.toFixed(3) })}</p>
    </div>
  )
}

function Similares({ o }: { o: SalidaSimilares }) {
  const { t } = useTranslation()
  return (
    <div className="space-y-2 text-sm">
      {o.sinAntecedentes ? <p>{t('ia.noPrecedents')}</p> : (
        <ul className="space-y-1">
          {o.resultados.map((r) => (
            <li key={r.incidenteId}>
              <Link to={`/incidentes/${r.incidenteId}`} className="font-mono text-brand underline">{r.codigo}</Link> {r.titulo}
              <span className="text-xs text-fg-muted"> · {t('ia.similarity', { s: r.similitud.toFixed(2) })}</span>
            </li>
          ))}
        </ul>
      )}
      <p className="text-xs text-fg-muted">{t('ia.lexicalNote', { u: o.umbral.toFixed(2), n: o.candidatosEvaluados })}</p>
    </div>
  )
}

function Resumen({ o }: { o: SalidaResumen }) {
  const { t } = useTranslation()
  const bloque = (titulo: string, filas: string[]) => filas.length > 0 && (
    <div><p className="text-xs font-semibold">{titulo}</p><ul className="list-disc pl-5">{filas.map((f, i) => <li key={i}>{f}</li>)}</ul></div>
  )
  return (
    <div className="space-y-2 text-sm">
      <p className="text-xs text-fg-muted">{t('ia.extractiveNote')}</p>
      {o.estado_actual && <p>{t('ia.currentState')}: <strong>{o.estado_actual.texto}</strong></p>}
      {bloque(t('ia.facts'), o.hechos.map((h) => `${h.etiqueta}: ${h.texto} [${h.fuente}]`))}
      {bloque(t('ia.evidence'), o.evidencias_consultadas.map((e) => `${e.texto} (${e.estado})`))}
      {bloque(t('ia.actions'), o.acciones_registradas.map((a) => `${a.tipo}${a.texto ? `: ${a.texto}` : ''}`))}
      {bloque(t('ia.uncertainties'), o.incertidumbres.map((x) => t(`ia.rules.${x.regla}`, { defaultValue: x.texto })))}
      {bloque(t('ia.unknown'), o.datos_desconocidos)}
      {o.advertencias.length > 0 && <Alert tipo="info">{t('ia.injectionWarning')}</Alert>}
      {(o.seccionesOcultas?.length ?? 0) > 0 && <p className="text-xs text-fg-muted">{t('ia.hiddenSections')}</p>}
    </div>
  )
}

function Decidir({ s, incidenteId }: { s: Sugerencia; incidenteId: string }) {
  const { t } = useTranslation()
  const { tienePermiso } = useAuth()
  const decidir = useDecidir(incidenteId)
  const [motivo, setMotivo] = useState('')
  const [nuevo, setNuevo] = useState('')
  const [faltaMotivo, setFaltaMotivo] = useState(false)
  if (!tienePermiso(PERM.IA_DECIDIR)) return <p className="text-xs text-fg-muted">{t('ia.pendingNoPermission')}</p>
  const esClasificacion = s.tipo === 'CLASIFICACION'
  const enviar = (decision: 'ACEPTADA' | 'MODIFICADA' | 'RECHAZADA') => {
    // Regla de UX; el servidor la vuelve a exigir (400 DECISION_INVALIDA).
    if (decision !== 'ACEPTADA' && !motivo.trim()) return setFaltaMotivo(true)
    setFaltaMotivo(false)
    const clave = (CATEGORIAS_V2 as readonly string[]).includes(nuevo) ? 'categoriaCanonica' : 'estado'
    const salidaModificada: Record<string, string> | undefined = decision === 'MODIFICADA' ? { [clave]: nuevo } : undefined
    decidir.mutate({ id: s.id, cuerpo: { decision, motivo: motivo.trim() || undefined, salidaModificada } })
  }
  const idMotivo = `motivo-${s.id}`
  const idNuevo = `nuevo-${s.id}`
  return (
    <div className="space-y-2 border-t border-line pt-3">
      {decidir.isError && <Alert tipo="error">{mensajeDeError(decidir.error, t).texto}</Alert>}
      <label htmlFor={idMotivo} className="block text-xs font-medium">{t('ia.reasonLabel')}</label>
      <textarea id={idMotivo} rows={2} maxLength={1000} value={motivo} onChange={(e) => setMotivo(e.target.value)} aria-invalid={faltaMotivo || undefined}
        className="w-full rounded-lg border border-line-strong bg-surface px-3 py-2 text-sm hover:border-fg-muted focus:border-focus" />
      {faltaMotivo && <p role="alert" className="text-xs text-danger">{t('ia.reasonRequired')}</p>}
      {esClasificacion && (
        <>
          <label htmlFor={idNuevo} className="block text-xs font-medium">{t('ia.modifyLabel')}</label>
          <select id={idNuevo} value={nuevo} onChange={(e) => setNuevo(e.target.value)} className="h-9 w-full rounded-lg border border-line-strong bg-surface px-3 text-sm">
            <option value="">{t('ia.choose')}</option>
            {CATEGORIAS_V2.map((c) => <option key={c} value={c}>{t(`ia.categories.${c}`)}</option>)}
            {ESTADOS_HUMANOS.map((c) => <option key={c} value={c}>{t(`ia.humanStates.${c}`)}</option>)}
          </select>
        </>
      )}
      <div className="flex flex-wrap gap-2">
        <Button onClick={() => enviar('ACEPTADA')} cargando={decidir.isPending}>{t('ia.accept')}</Button>
        {esClasificacion && <Button variante="secondary" disabled={!nuevo} onClick={() => enviar('MODIFICADA')}>{t('ia.modify')}</Button>}
        <Button variante="danger" onClick={() => enviar('RECHAZADA')}>{t('ia.reject')}</Button>
      </div>
      <p className="text-xs text-fg-muted">{t('ia.decisionNote')}</p>
    </div>
  )
}

function Asistente({ incidenteId }: { incidenteId: string }) {
  const { t } = useTranslation()
  const preguntar = useAsistente()
  const [consulta, setConsulta] = useState('')
  const r = preguntar.data
  return (
    <form className="space-y-2 rounded-xl border border-line bg-surface p-4" onSubmit={(e) => { e.preventDefault(); if (consulta.trim()) preguntar.mutate({ consulta: consulta.trim(), incidenteId }) }}>
      <h3 className="text-sm font-semibold">{t('ia.assistant')}</h3>
      <p className="text-xs text-fg-muted">{t('ia.assistantNote')}</p>
      <label htmlFor="ia-consulta" className="block text-xs font-medium">{t('ia.question')}</label>
      <input id="ia-consulta" maxLength={2000} value={consulta} onChange={(e) => setConsulta(e.target.value)}
        className="h-10 w-full rounded-lg border border-line-strong bg-surface px-3 text-sm hover:border-fg-muted focus:border-focus" />
      <Button type="submit" variante="secondary" cargando={preguntar.isPending}>{t('ia.ask')}</Button>
      {preguntar.isError && <Alert tipo="error">{mensajeDeError(preguntar.error, t).texto}</Alert>}
      {r && (
        <div className="space-y-1 text-sm" aria-live="polite">
          <p className={r.rechazada ? 'text-danger' : undefined}>{r.texto}</p>
          {r.referencias.length > 0 && <p className="text-xs text-fg-muted">{t('ia.references')}: {r.referencias.join(', ')}</p>}
          {r.advertencias.length > 0 && <p className="text-xs text-fg-muted">{t('ia.injectionWarning')}</p>}
        </div>
      )}
    </form>
  )
}
