import { zodResolver } from '@hookform/resolvers/zod'
import { useMutation, useQuery } from '@tanstack/react-query'
import { useEffect, useState } from 'react'
import { useForm, useWatch } from 'react-hook-form'
import { useTranslation } from 'react-i18next'
import { Link } from 'react-router-dom'
import { useAuth } from '@/features/auth/state/authContext'
import { ApiError } from '@/shared/api/http'
import { fechaHora } from '@/shared/lib/format'
import { Alert } from '@/shared/ui/Alert'
import { Button } from '@/shared/ui/Button'
import { perfilOrgApi } from '../perfil/api'
import { registroExtra, type EvaluacionNexo, type RevisionJustificacion } from '../registro/registroApi'
import { TAMANO_HISTORIAL, useEvaluacionVigente, useEvaluar, useHistorialRiesgo, useMatriz, useModelo } from '../hooks/useRiesgos'
import { evaluacionSchema, type EvaluacionForm } from '../schemas/riesgoSchema'
import type { Evaluacion } from '../types'
import { criterios, mensajeRiesgo } from '../utils/riesgo'
import { solicitadas, sugerencias } from '../utils/sugerenciasNexo'
import { NivelBadge } from './NivelBadge'

/** Panel de riesgo del incidente. El padre solo lo monta con RIESGOS_LEER; el formulario exige ademas RIESGOS_EVALUAR. */
export function RiesgoPanel({ incidenteId }: { incidenteId: string }) {
  const { t } = useTranslation()
  const { tienePermiso } = useAuth()
  const vigente = useEvaluacionVigente(incidenteId)
  const [pagina, setPagina] = useState(0)
  const historial = useHistorialRiesgo(incidenteId, pagina)
  const sinEvaluar = vigente.error instanceof ApiError && vigente.error.status === 404 && vigente.error.codigo === 'NO_EVALUADO'
  const paginas = historial.data ? Math.max(1, Math.ceil(historial.data.total / TAMANO_HISTORIAL)) : 1

  return (
    <section aria-labelledby="riesgo-titulo" className="space-y-5">
      <h2 id="riesgo-titulo" className="font-semibold">{t('risk.panel.title')}</h2>

      {vigente.isPending && <p className="text-fg-muted" role="status">{t('common.loading')}</p>}
      {vigente.isError && !sinEvaluar && (
        <div className="space-y-3">
          <Alert tipo="error" referencia={mensajeRiesgo(vigente.error, t).referencia}>{t('risk.panel.loadError')} {mensajeRiesgo(vigente.error, t).texto}</Alert>
          <Button variante="secondary" onClick={() => void vigente.refetch()} cargando={vigente.isFetching}>{t('common.retry')}</Button>
        </div>
      )}
      {sinEvaluar && <p className="rounded-xl border border-dashed border-line py-6 text-center text-fg-muted">{t('risk.panel.notEvaluated')}</p>}
      {vigente.data && <Detalle e={vigente.data} titulo={t('risk.panel.current')} />}

      {tienePermiso('RIESGOS_EVALUAR') && <FormEvaluar incidenteId={incidenteId} sinEvaluar={sinEvaluar} onGuardado={() => setPagina(0)} />}

      {!sinEvaluar && (
        <div>
          <h3 className="text-sm font-semibold">{t('risk.panel.history')}</h3>
          {historial.isPending && <p className="mt-2 text-fg-muted" role="status">{t('common.loading')}</p>}
          {historial.isError && <div className="mt-2"><Alert tipo="error">{mensajeRiesgo(historial.error, t).texto}</Alert></div>}
          {historial.data && historial.data.contenido.length > 0 && (
            <ol className="mt-3 space-y-3">
              {historial.data.contenido.map((h) => <li key={h.id}><Detalle e={h} compacto /></li>)}
            </ol>
          )}
          {historial.data && historial.data.total > TAMANO_HISTORIAL && (
            <nav className="mt-3 flex items-center justify-between" aria-label={t('risk.panel.historyPagination')}>
              <Button variante="secondary" disabled={pagina === 0} onClick={() => setPagina(pagina - 1)}>{t('incidents.prev')}</Button>
              <span className="text-sm text-fg-muted">{t('incidents.pageOf', { page: pagina + 1, total: paginas })}</span>
              <Button variante="secondary" disabled={pagina + 1 >= paginas} onClick={() => setPagina(pagina + 1)}>{t('incidents.next')}</Button>
            </nav>
          )}
        </div>
      )}
    </section>
  )
}

function Detalle({ e, titulo, compacto }: { e: Evaluacion; titulo?: string; compacto?: boolean }) {
  const { t } = useTranslation()
  return (
    <article className="space-y-2 rounded-xl border border-line bg-surface p-4" aria-label={titulo}>
      <div className="flex flex-wrap items-center gap-3">
        <NivelBadge nivel={e.nivel} />
        <span className="text-sm">{t('risk.panel.pi', { p: e.probabilidad, i: e.impacto, v: e.valor })}</span>
      </div>
      <p className="text-xs text-fg-muted">
        {t('risk.panel.model', { code: e.modeloCodigo, version: e.versionModelo })} · {t('risk.panel.by', { id: e.evaluadorId.slice(0, 8) })} · {fechaHora(e.evaluadaAt)}
      </p>
      {!compacto && <p className="text-xs text-fg-muted">{t('risk.panel.serverNote')}</p>}
      <p className="whitespace-pre-wrap text-sm">{e.justificacion}</p>
    </article>
  )
}

/** Preferencia de interfaz NO sensible: la persona autorizo una vez que Nexo (Ollama local) proponga la evaluacion inicial con el incidente y el resumen del cuestionario. */
const CLAVE_AUTORIZACION = 'incidesec.nexo.riesgo.auto'
const leerAutorizacion = () => {
  try { return localStorage.getItem(CLAVE_AUTORIZACION) === '1' } catch { return false }
}
function FormEvaluar({ incidenteId, sinEvaluar, onGuardado }: { incidenteId: string; sinEvaluar: boolean; onGuardado: () => void }) {
  const { t, i18n } = useTranslation()
  const { tienePermiso } = useAuth()
  const matriz = useMatriz()
  const [sug, setSug] = useState<EvaluacionNexo | null>(null)
  const [revision, setRevision] = useState<RevisionJustificacion | null>(null)
  const perfil = useQuery({ queryKey: ['riesgos', 'perfil-estado'], queryFn: perfilOrgApi.estado, retry: false })
  // Sin cuestionario finalizado no se ofrece evaluar (el servidor tambien lo exige): el incidente sigue gestionandose con normalidad.
  const sinCuestionario = !!perfil.data && perfil.data.exigido && !perfil.data.finalizado
  const puedeNexo = tienePermiso('IA_USAR') && tienePermiso('INCIDENTES_LEER')
  const modelo = useModelo()
  const evaluar = useEvaluar(incidenteId)
  const [fallo, setFallo] = useState<unknown>(null)
  const [ok, setOk] = useState(false)
  const { register, handleSubmit, reset, control, setValue, getValues, formState: { errors, dirtyFields } } = useForm<EvaluacionForm>({
    resolver: zodResolver(evaluacionSchema),
    defaultValues: { probabilidad: '', impacto: '', justificacion: '' },
  })
  const largo = (useWatch({ control, name: 'justificacion' }) ?? '').length
  const pSel = useWatch({ control, name: 'probabilidad' })
  const iSel = useWatch({ control, name: 'impacto' })
  // La sugerencia solo RELLENA el formulario (editable): no se guarda nada hasta «Registrar evaluación». Valor y nivel oficiales: los calcula el servidor al registrar.
  // Aplica la sugerencia SOLO a campos que la persona no ha tocado (nunca pisa lo editado). Un valor nulo = no hay evidencia suficiente: el campo queda vacio (nunca un valor por defecto).
  const aplicar = (r: EvaluacionNexo) => {
    setSug(r)
    setRevision(null)
    if (!dirtyFields.probabilidad) setValue('probabilidad', r.probabilidad === null ? '' : String(r.probabilidad), { shouldValidate: r.probabilidad !== null })
    if (!dirtyFields.impacto) setValue('impacto', r.impacto === null ? '' : String(r.impacto), { shouldValidate: r.impacto !== null })
    if (!dirtyFields.justificacion && getValues('justificacion').trim() === '') setValue('justificacion', r.justificacion, { shouldValidate: true })
  }
  const proponer = useMutation({
    mutationFn: () => registroExtra.evaluacionNexo(incidenteId, i18n.language.startsWith('en') ? 'en' : 'es'),
    onSuccess: (r) => {
      sugerencias.set(incidenteId, r)
      aplicar(r)
    },
    onError: () => solicitadas.delete(incidenteId), // permite el reintento manual
  })
  const [autorizada, setAutorizada] = useState(leerAutorizacion)
  const pedirAuto = () => {
    if (solicitadas.has(incidenteId)) return
    solicitadas.add(incidenteId)
    proponer.mutate()
  }
  // Evaluacion inicial automatica: incidente sin evaluacion oficial, cuestionario finalizado (el perfil ya cargo y no bloquea) y autorizacion unica de la persona.
  const listoParaAuto = puedeNexo && sinEvaluar && !sinCuestionario && !!perfil.data
  useEffect(() => {
    if (!listoParaAuto || !autorizada) return
    const previa = sugerencias.get(incidenteId)
    // eslint-disable-next-line react-hooks/set-state-in-effect -- reaplica en pantalla la sugerencia ya generada en esta sesion del navegador (sin nueva solicitud)
    if (previa) { if (!sug) aplicar(previa); return }
    pedirAuto()
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [listoParaAuto, autorizada, incidenteId])
  const justSel = useWatch({ control, name: 'justificacion' })
  const revisar = useMutation({
    mutationFn: () => registroExtra.revisionJustificacion({ incidenteId, probabilidad: Number(pSel), impacto: Number(iSel), justificacion: justSel ?? '' }, i18n.language.startsWith('en') ? 'en' : 'es'),
    onSuccess: setRevision,
  })
  const puedeRevisar = /^[1-5]$/.test(pSel ?? '') && /^[1-5]$/.test(iSel ?? '') && (justSel ?? '').trim() !== ''
  const celda = matriz.data?.celdas.find((c) => String(c.probabilidad) === pSel && String(c.impacto) === iSel)
  const cp = criterios(modelo.data?.criteriosProbabilidad)
  const ci = criterios(modelo.data?.criteriosImpacto)
  const opcion = (n: number, lista: ReturnType<typeof criterios>) => {
    const c = lista.find((x) => x.valor === String(n))
    return <option key={n} value={String(n)}>{c ? `${n} — ${c.texto}` : String(n)}</option>
  }

  const enviar = handleSubmit(async (v) => {
    setFallo(null)
    setOk(false)
    try {
      await evaluar.mutateAsync({ probabilidad: Number(v.probabilidad), impacto: Number(v.impacto), justificacion: v.justificacion })
      reset()
      onGuardado()
      setSug(null)
      setOk(true)
    } catch (e) {
      setFallo(e)
    }
  })

  const selector = (campo: 'probabilidad' | 'impacto', etiqueta: string, lista: ReturnType<typeof criterios>) => (
    <div>
      <label htmlFor={`riesgo-${campo}`} className="block text-sm font-medium">{etiqueta}</label>
      <select
        id={`riesgo-${campo}`}
        aria-invalid={errors[campo] ? true : undefined}
        className="mt-1 h-10 w-full rounded-lg border border-line-strong bg-surface px-3 text-sm"
        {...register(campo)}
      >
        <option value="">{t('risk.form.choose')}</option>
        {[1, 2, 3, 4, 5].map((n) => opcion(n, lista))}
      </select>
      {errors[campo]?.message && <p role="alert" className="mt-1 text-sm text-danger">{t(errors[campo].message)}</p>}
    </div>
  )

  if (sinCuestionario) {
    return (
      <section className="space-y-2 rounded-xl border border-line bg-surface p-5" aria-label={t('risk.form.title')}>
        <h3 className="font-semibold">{t('risk.form.title')}</h3>
        <Alert tipo="info">{t('risk.form.needProfile')}</Alert>
        <Link to="/riesgos/perfil" className="text-sm font-semibold text-brand hover:underline">{t('profile.title')}</Link>
        <p className="text-xs text-fg-muted">{t('risk.form.needProfileAdmin')}</p>
      </section>
    )
  }

  return (
    <form onSubmit={enviar} noValidate className="space-y-3 rounded-xl border border-line bg-surface p-5" aria-label={t('risk.form.title')}>
      <h3 className="font-semibold">{t('risk.form.title')}</h3>
      {fallo !== null && <Alert tipo="error" referencia={mensajeRiesgo(fallo, t).referencia}>{mensajeRiesgo(fallo, t).texto}</Alert>}
      {fallo instanceof ApiError && fallo.codigo === 'PERFIL_ORGANIZACIONAL_REQUERIDO' && <Link to="/riesgos/perfil" className="text-sm font-semibold text-brand hover:underline">{t('profile.title')}</Link>}
      {ok && <Alert tipo="ok">{t('risk.form.saved')}</Alert>}
      {puedeNexo && (
        <div className="space-y-2">
          {listoParaAuto && !autorizada && (
            <Alert tipo="info">
              {t('risk.form.nexo.consent')}{' '}
              <Button type="button" variante="secondary" onClick={() => { try { localStorage.setItem(CLAVE_AUTORIZACION, '1') } catch { /* sin almacenamiento: solo esta sesion */ } setAutorizada(true) }}>{t('risk.form.nexo.consentAccept')}</Button>
            </Alert>
          )}
          {proponer.isPending && <p role="status" className="text-sm text-fg-muted">{t('risk.form.nexo.asking')}</p>}
          {proponer.isError && <Alert tipo="error" referencia={mensajeRiesgo(proponer.error, t).referencia}>{mensajeRiesgo(proponer.error, t).texto}</Alert>}
          {proponer.isError && <Button type="button" variante="secondary" onClick={pedirAuto}>{t('risk.form.nexo.retry')}</Button>}
          {sug && (
            <Alert tipo="info">
              <strong>{t('risk.form.nexo.pending')}</strong> {t('risk.form.nexo.pendingNote')} {t('risk.form.nexo.model', { m: sug.modelo })}
            </Alert>
          )}
          {sug && sug.faltantes.length > 0 && (
            <Alert tipo="info">
              <strong>{t('risk.form.nexo.missing')}</strong>
              <ul className="list-disc pl-5">{sug.faltantes.map((f) => <li key={f}>{f}</li>)}</ul>
            </Alert>
          )}
        </div>
      )}
      <div className="grid gap-3 sm:grid-cols-2">
        {selector('probabilidad', t('risk.form.probability'), cp)}
        {selector('impacto', t('risk.form.impact'), ci)}
      </div>
      <div>
        <label htmlFor="riesgo-justificacion" className="block text-sm font-medium">{t('risk.form.justification')}</label>
        <textarea
          id="riesgo-justificacion"
          rows={3}
          aria-invalid={errors.justificacion ? true : undefined}
          className="mt-1 w-full rounded-lg border border-line-strong bg-surface px-3 py-2.5 hover:border-fg-muted focus:border-focus"
          {...register('justificacion')}
        />
        <p className="text-right text-xs text-fg-muted">{t('risk.form.counter', { n: largo })}</p>
        {errors.justificacion?.message && <p role="alert" className="text-sm text-danger">{t(errors.justificacion.message)}</p>}
      </div>
      {celda && (
        <p className="flex flex-wrap items-center gap-2 text-sm" aria-live="polite">
          {t('risk.form.nexo.preview', { p: celda.probabilidad, i: celda.impacto, v: celda.valor })} <NivelBadge nivel={celda.nivel} />
          <span className="text-xs text-fg-muted">{t('risk.form.nexo.previewNote')}</span>
        </p>
      )}
      {puedeNexo && (
        <div className="space-y-2">
          <Button type="button" variante="secondary" disabled={!puedeRevisar} cargando={revisar.isPending} onClick={() => revisar.mutate()}>{t('risk.form.nexo.review')}</Button>
          {revisar.isError && <Alert tipo="error" referencia={mensajeRiesgo(revisar.error, t).referencia}>{mensajeRiesgo(revisar.error, t).texto}</Alert>}
          {revision && (
            <Alert tipo={revision.veredicto === 'COHERENTE' ? 'ok' : 'info'}>
              <strong>{t(`risk.form.nexo.verdict.${revision.veredicto}`)}</strong> {t('risk.form.nexo.reviewNote')}
              {revision.faltantes.length > 0 && <ul className="list-disc pl-5"><li className="list-none font-medium">{t('risk.form.nexo.missing')}</li>{revision.faltantes.map((f) => <li key={f}>{f}</li>)}</ul>}
              {revision.contradicciones.length > 0 && <ul className="list-disc pl-5"><li className="list-none font-medium">{t('risk.form.nexo.contradictions')}</li>{revision.contradicciones.map((f) => <li key={f}>{f}</li>)}</ul>}
              {revision.propuesta && (
                <div className="mt-2 space-y-1">
                  <p className="whitespace-pre-wrap">{revision.propuesta}</p>
                  <Button type="button" variante="secondary" onClick={() => { setValue('justificacion', revision.propuesta, { shouldValidate: true }); setRevision(null) }}>{t('risk.form.nexo.useProposal')}</Button>
                </div>
              )}
            </Alert>
          )}
        </div>
      )}
      <Button type="submit" cargando={evaluar.isPending}>{t('risk.form.submit')}</Button>
    </form>
  )
}
