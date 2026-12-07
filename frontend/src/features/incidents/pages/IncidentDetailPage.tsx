import { zodResolver } from '@hookform/resolvers/zod'
import { AyudaNexo } from '@/features/ia/components/AyudaNexo'
import { useState } from 'react'
import { useForm } from 'react-hook-form'
import { useTranslation } from 'react-i18next'
import { useLocation, useParams } from 'react-router-dom'
import { BackButton } from '@/shared/ui/BackButton'
import { useAuth } from '@/features/auth/state/authContext'
import { ApiError } from '@/shared/api/http'
import { fechaHora } from '@/shared/lib/format'
import { mensajeDeError } from '@/shared/lib/errores'
import { Alert } from '@/shared/ui/Alert'
import { Button } from '@/shared/ui/Button'
import { EvidenciasPanel } from '@/features/evidencias/components/EvidenciasPanel'
import { RiesgoPanel } from '@/features/riesgos/components/RiesgoPanel'
import { IaPanel } from '@/features/ia/components/IaPanel'
import { PERM } from '@/features/auth/permisos'
import { StateBadge } from '../components/StateBadge'
import { useChangeState, useIncident, useIncidentActions, useRegisterAction } from '../hooks/useIncidents'
import { accionSchema, type AccionForm } from '../schemas/incidentSchemas'
import { esFinal, siguientes } from '../utils/estados'
import type { EstadoIncidente } from '../types'

export default function IncidentDetailPage() {
  const { t } = useTranslation()
  const { id = '' } = useParams()
  const { state } = useLocation()
  const { tienePermiso } = useAuth()
  const incidente = useIncident(id)
  const acciones = useIncidentActions(id)

  if (incidente.isPending) return <p className="text-fg-muted" role="status">{t('common.loading')}</p>
  if (incidente.isError) {
    const { texto, referencia } = mensajeDeError(incidente.error, t)
    return (
      <div className="space-y-4">
        <Alert tipo="error" referencia={referencia}>{t('incidents.detail.loadError')} {texto}</Alert>
        <BackButton fallback="/incidentes">{t('incidents.detail.back')}</BackButton>
      </div>
    )
  }
  const i = incidente.data
  const creado = (state as { creado?: string } | null)?.creado

  return (
    <div className="space-y-8">
      <BackButton fallback="/incidentes">{t('incidents.detail.back')}</BackButton>
      {creado && <Alert tipo="ok">{t('incidents.form.created', { code: creado })}</Alert>}

      <header className="space-y-2">
        <p className="font-mono text-sm text-fg-muted">{i.codigo}</p>
        <h1 className="text-2xl font-semibold tracking-tight">{i.titulo}</h1>
        <StateBadge estado={i.estado} />
      </header>

      <div className="grid gap-8 lg:grid-cols-[1fr_20rem]">
        <div className="space-y-8">
          <section aria-labelledby="desc">
            <h2 id="desc" className="font-semibold">{t('incidents.detail.description')}</h2>
            <p className="mt-2 whitespace-pre-wrap text-pretty">{i.descripcion}</p>
          </section>

          <section aria-labelledby="hist">
            <h2 id="hist" className="flex items-center gap-2 font-semibold">{t('incidents.detail.timeline')}<AyudaNexo tema="historial" tipoRecurso="INCIDENTE" recursoId={i.id} /></h2>
            {acciones.isPending && <p className="mt-3 text-fg-muted" role="status">{t('common.loading')}</p>}
            {acciones.isError && <div className="mt-3"><Alert tipo="error">{mensajeDeError(acciones.error, t).texto}</Alert></div>}
            {acciones.data && acciones.data.contenido.length === 0 && <p className="mt-3 text-fg-muted">{t('incidents.detail.noActions')}</p>}
            {acciones.data && acciones.data.total > acciones.data.contenido.length && (
              <p className="mt-3 text-sm text-fg-muted">{t('incidents.detail.truncated', { shown: acciones.data.contenido.length, total: acciones.data.total })}</p>
            )}
            {acciones.data && acciones.data.contenido.length > 0 && (
              <ol className="mt-4 space-y-4 border-l border-line pl-5">
                {acciones.data.contenido.map((a) => (
                  <li key={a.id} className="relative">
                    <span aria-hidden className="absolute -left-[1.62rem] top-1.5 size-2 rounded-full bg-brand" />
                    <p className="text-sm font-medium">
                      {t(`incidents.actionTypes.${a.accion}`, { defaultValue: a.accion })}
                      {a.estadoAnterior && a.estadoNuevo && (
                        <span className="font-normal text-fg-muted"> · {t(`incidents.states.${a.estadoAnterior}`)} → {t(`incidents.states.${a.estadoNuevo}`)}</span>
                      )}
                    </p>
                    {a.detalle && <p className="mt-0.5 whitespace-pre-wrap text-sm text-fg-muted">{a.detalle}</p>}
                    <p className="mt-0.5 text-xs text-fg-muted">{fechaHora(a.creadaAt)}</p>
                  </li>
                ))}
              </ol>
            )}
          </section>

          <EvidenciasPanel incidenteId={id} cerrado={esFinal(i.estado)} />

          {tienePermiso('RIESGOS_LEER') && <RiesgoPanel incidenteId={id} />}

          {tienePermiso(PERM.IA_USAR) && <IaPanel incidenteId={id} />}

          {tienePermiso('INCIDENTES_SEGUIMIENTO') && <AccionForm id={id} />}
        </div>

        <aside className="space-y-6">
          <section aria-labelledby="det" className="rounded-xl border border-line bg-surface p-5">
            <h2 id="det" className="font-semibold">{t('incidents.detail.details')}</h2>
            <dl className="mt-3 space-y-3 text-sm">
              <div><dt className="text-fg-muted">{t('incidents.openedAt')}</dt><dd>{fechaHora(i.abiertoAt)}</dd></div>
              {i.cerradoAt && <div><dt className="text-fg-muted">{t('incidents.detail.closedAt')}</dt><dd>{fechaHora(i.cerradoAt)}</dd></div>}
              <div><dt className="text-fg-muted">{t('incidents.assignee')}</dt><dd className="font-mono text-xs">{i.responsableId ?? t('incidents.unassigned')}</dd></div>
            </dl>
          </section>
          {tienePermiso('INCIDENTES_CAMBIAR_ESTADO') && <CambiarEstado id={id} actual={i.estado} />}
        </aside>
      </div>
    </div>
  )
}

function AccionForm({ id }: { id: string }) {
  const { t } = useTranslation()
  const registrar = useRegisterAction(id)
  const [fallo, setFallo] = useState<unknown>(null)
  const [ok, setOk] = useState(false)
  const { register, handleSubmit, reset, formState: { errors } } = useForm<AccionForm>({ resolver: zodResolver(accionSchema), defaultValues: { detalle: '' } })
  const enviar = handleSubmit(async ({ detalle }) => {
    setFallo(null)
    setOk(false)
    try {
      await registrar.mutateAsync(detalle)
      reset()
      setOk(true)
    } catch (e) {
      setFallo(e)
    }
  })
  return (
    <form onSubmit={enviar} noValidate className="space-y-3 rounded-xl border border-line bg-surface p-5">
      <h2 className="font-semibold">{t('incidents.detail.addAction')}</h2>
      {fallo !== null && <Alert tipo="error">{mensajeDeError(fallo, t).texto}</Alert>}
      {ok && <Alert tipo="ok">{t('incidents.detail.actionAdded')}</Alert>}
      <label htmlFor="accion-detalle" className="block text-sm font-medium">{t('incidents.detail.actionText')}</label>
      <textarea id="accion-detalle" rows={3} aria-invalid={errors.detalle ? true : undefined} className="w-full rounded-lg border border-line-strong bg-surface px-3 py-2.5 hover:border-fg-muted focus:border-focus" {...register('detalle')} />
      {errors.detalle?.message && <p role="alert" className="text-sm text-danger">{t(errors.detalle.message)}</p>}
      <Button type="submit" cargando={registrar.isPending}>{t('incidents.detail.actionAdd')}</Button>
    </form>
  )
}

function CambiarEstado({ id, actual }: { id: string; actual: EstadoIncidente }) {
  const { t } = useTranslation()
  const cambiar = useChangeState(id)
  const opciones = siguientes(actual)
  const [estado, setEstado] = useState<EstadoIncidente>(opciones[0])
  const [detalle, setDetalle] = useState('')
  const [fallo, setFallo] = useState<unknown>(null)
  const [vacio, setVacio] = useState(false)
  const [ok, setOk] = useState(false)

  const enviar = async (e: React.FormEvent) => {
    e.preventDefault()
    setFallo(null)
    setOk(false)
    // Regla de UX; el servidor la vuelve a exigir (400 al cerrar sin motivo).
    if (esFinal(estado) && !detalle.trim()) return setVacio(true)
    setVacio(false)
    try {
      await cambiar.mutateAsync({ estado, detalle: detalle.trim() })
      setDetalle('')
      setOk(true)
      setEstado(siguientes(estado)[0])
    } catch (err) {
      setFallo(err)
    }
  }
  const sinCambio = fallo instanceof ApiError && fallo.status === 409 ? mensajeDeError(fallo, t).texto : null

  return (
    <form onSubmit={enviar} noValidate className="space-y-3 rounded-xl border border-line bg-surface p-5">
      <h2 className="font-semibold">{t('incidents.detail.changeState')}</h2>
      {fallo !== null && <Alert tipo="error">{sinCambio ?? mensajeDeError(fallo, t).texto}</Alert>}
      {ok && <Alert tipo="ok">{t('incidents.detail.stateChanged')}</Alert>}
      <label htmlFor="nuevo-estado" className="block text-sm font-medium">{t('incidents.detail.newState')}</label>
      <select id="nuevo-estado" value={estado} onChange={(e) => setEstado(e.target.value as EstadoIncidente)} className="h-10 w-full rounded-lg border border-line-strong bg-surface px-3 text-sm">
        {opciones.map((o) => <option key={o} value={o}>{t(`incidents.states.${o}`)}</option>)}
      </select>
      <label htmlFor="estado-detalle" className="block text-sm font-medium">{t('incidents.detail.reason')}</label>
      <textarea id="estado-detalle" rows={3} value={detalle} onChange={(e) => setDetalle(e.target.value)} aria-invalid={vacio || undefined} className="w-full rounded-lg border border-line-strong bg-surface px-3 py-2.5 hover:border-fg-muted focus:border-focus" />
      {vacio && <p role="alert" className="text-sm text-danger">{t('incidents.detail.reasonRequired')}</p>}
      <Button type="submit" cargando={cambiar.isPending} className="w-full">{t('incidents.detail.apply')}</Button>
    </form>
  )
}
