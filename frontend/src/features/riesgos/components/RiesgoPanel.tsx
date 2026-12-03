import { zodResolver } from '@hookform/resolvers/zod'
import { useState } from 'react'
import { useForm, useWatch } from 'react-hook-form'
import { useTranslation } from 'react-i18next'
import { Link } from 'react-router-dom'
import { useAuth } from '@/features/auth/state/authContext'
import { ApiError } from '@/shared/api/http'
import { fechaHora } from '@/shared/lib/format'
import { Alert } from '@/shared/ui/Alert'
import { Button } from '@/shared/ui/Button'
import { TAMANO_HISTORIAL, useEvaluacionVigente, useEvaluar, useHistorialRiesgo, useModelo } from '../hooks/useRiesgos'
import { evaluacionSchema, type EvaluacionForm } from '../schemas/riesgoSchema'
import type { Evaluacion } from '../types'
import { criterios, mensajeRiesgo } from '../utils/riesgo'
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

      {tienePermiso('RIESGOS_EVALUAR') && <FormEvaluar incidenteId={incidenteId} onGuardado={() => setPagina(0)} />}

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

function FormEvaluar({ incidenteId, onGuardado }: { incidenteId: string; onGuardado: () => void }) {
  const { t } = useTranslation()
  const modelo = useModelo()
  const evaluar = useEvaluar(incidenteId)
  const [fallo, setFallo] = useState<unknown>(null)
  const [ok, setOk] = useState(false)
  const { register, handleSubmit, reset, control, formState: { errors } } = useForm<EvaluacionForm>({
    resolver: zodResolver(evaluacionSchema),
    defaultValues: { probabilidad: '', impacto: '', justificacion: '' },
  })
  const largo = (useWatch({ control, name: 'justificacion' }) ?? '').length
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

  return (
    <form onSubmit={enviar} noValidate className="space-y-3 rounded-xl border border-line bg-surface p-5" aria-label={t('risk.form.title')}>
      <h3 className="font-semibold">{t('risk.form.title')}</h3>
      {fallo !== null && <Alert tipo="error" referencia={mensajeRiesgo(fallo, t).referencia}>{mensajeRiesgo(fallo, t).texto}</Alert>}
      {fallo instanceof ApiError && fallo.codigo === 'PERFIL_ORGANIZACIONAL_REQUERIDO' && <Link to="/riesgos/perfil" className="text-sm font-semibold text-brand hover:underline">{t('profile.title')}</Link>}
      {ok && <Alert tipo="ok">{t('risk.form.saved')}</Alert>}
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
      <Button type="submit" cargando={evaluar.isPending}>{t('risk.form.submit')}</Button>
    </form>
  )
}
