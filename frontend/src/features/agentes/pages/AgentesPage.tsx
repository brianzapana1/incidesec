import { useEffect, useMemo, useState, type FormEvent } from 'react'
import { AyudaNexo } from '@/features/ia/components/AyudaNexo'
import { useTranslation } from 'react-i18next'
import { useAuth } from '@/features/auth/state/authContext'
import { useFuentes, useVerificarWazuh } from '@/features/fuentes/hooks/useFuentes'
import { fechaHora } from '@/shared/lib/format'
import { mensajeDeError } from '@/shared/lib/errores'
import { Alert } from '@/shared/ui/Alert'
import { Button } from '@/shared/ui/Button'
import { Field } from '@/shared/ui/Field'
import { agentesApi, ESTADOS_VINCULACION, type Agente } from '../api/agentesApi'
import { useAccionAgente, useAgentes } from '../hooks/useAgentes'

const campo = 'h-10 rounded-lg border border-line-strong bg-surface px-3 text-sm'
type Accion = { tipo: 'aprobar' | 'rechazar' | 'revocar'; agente: Agente }

/**
 * Agentes Wazuh de la organizacion: SOLO la autorizacion administrativa (registro agentes_wazuh). Un agente APROBADO no esta por eso
 * instalado ni conectado: la conexion real con Wazuh (cliente PULL) aun no existe y el estado de conexion se muestra tal como esta.
 * Botones segun permisos; el backend vuelve a autorizar y exige reautenticacion para aprobar y revocar.
 */
export default function AgentesPage() {
  const { t } = useTranslation()
  const { tienePermiso } = useAuth()
  const [estado, setEstado] = useState('')
  const agentes = useAgentes(estado)
  const fuentes = useFuentes(tienePermiso('FUENTES_LEER'))
  const wazuh = (fuentes.data ?? []).filter((f) => f.tipo === 'WAZUH')
  const nombreFuente = (id: string) => fuentes.data?.find((f) => f.id === id)?.nombre ?? t('agents.sourceUnknown')
  const puedeSolicitar = tienePermiso('AGENTES_SOLICITAR')
  const puedeAprobar = tienePermiso('AGENTES_APROBAR')

  const [sol, setSol] = useState({ fuenteId: '', nombreEquipo: '', wazuhAgentId: '' })
  const solicitar = useAccionAgente(() => agentesApi.solicitar({ fuenteId: sol.fuenteId, nombreEquipo: sol.nombreEquipo.trim(),
    wazuhAgentId: sol.wazuhAgentId.trim() || undefined }))
  const enviarSolicitud = (e: FormEvent) => {
    e.preventDefault()
    solicitar.mutate(undefined, { onSuccess: () => setSol({ fuenteId: '', nombreEquipo: '', wazuhAgentId: '' }) })
  }

  // Selector automatico: los agentes que ve el Manager de la fuente (consulta de SOLO LECTURA por Spring Boot; React nunca habla con Wazuh). Elegir uno completa ID y nombre.
  // Seleccionar NO aprueba: la solicitud sigue necesitando aprobacion de otra persona con reautenticacion.
  const puedeVerificar = tienePermiso('FUENTES_GESTIONAR')
  const consulta = useVerificarWazuh()
  const [buscar, setBuscar] = useState('')
  const consultar = consulta.mutate
  useEffect(() => { if (sol.fuenteId && puedeVerificar) consultar(sol.fuenteId) }, [sol.fuenteId, puedeVerificar, consultar])
  const vinculados = useMemo(() => new Set((agentes.data?.contenido ?? []).filter((a) => a.fuenteId === sol.fuenteId && (a.estadoVinculacion === 'SOLICITADO' || a.estadoVinculacion === 'APROBADO') && a.wazuhAgentId).map((a) => a.wazuhAgentId as string)), [agentes.data, sol.fuenteId])
  const visibles = (consulta.data?.agentes ?? []).filter((a) => !buscar.trim() || `${a.id} ${a.nombre ?? ''}`.toLowerCase().includes(buscar.trim().toLowerCase()))

  const [accion, setAccion] = useState<Accion | null>(null)
  const [datos, setDatos] = useState({ password: '', motivo: '', wazuhAgentId: '' })
  const ejecutar = useAccionAgente((a: Accion) =>
    a.tipo === 'aprobar' ? agentesApi.aprobar(a.agente.id, { passwordActual: datos.password, wazuhAgentId: datos.wazuhAgentId.trim() || undefined })
      : a.tipo === 'rechazar' ? agentesApi.rechazar(a.agente.id, datos.motivo.trim())
        : agentesApi.revocar(a.agente.id, { passwordActual: datos.password, motivo: datos.motivo.trim() }))
  const abrir = (a: Accion) => {
    ejecutar.reset()
    setDatos({ password: '', motivo: '', wazuhAgentId: a.agente.wazuhAgentId ?? '' })
    setAccion(a)
  }
  const confirmar = (e: FormEvent) => {
    e.preventDefault()
    if (accion) ejecutar.mutate(accion, { onSuccess: () => { setAccion(null); setDatos({ password: '', motivo: '', wazuhAgentId: '' }) } })
  }

  return (
    <div className="space-y-6">
      <header>
        <h1 className="flex items-center gap-2 text-2xl font-semibold tracking-tight">{t('agents.title')}<AyudaNexo tema="agentes" /></h1>
        <p className="mt-1 text-fg-muted">{t('agents.subtitle')}</p>
      </header>
      <Alert>{t('agents.notConnected')}</Alert>

      {puedeSolicitar && (
        <form onSubmit={enviarSolicitud} className="grid gap-3 rounded-xl border border-line bg-surface p-4 sm:grid-cols-3" aria-labelledby="ag-sol">
          <h2 id="ag-sol" className="text-sm font-semibold sm:col-span-3">{t('agents.request')}</h2>
          {!tienePermiso('FUENTES_LEER') ? <p className="text-sm text-fg-muted sm:col-span-3">{t('agents.needSources')}</p>
            : fuentes.isSuccess && wazuh.length === 0 ? <p className="text-sm text-fg-muted sm:col-span-3">{t('agents.noWazuhSource')}</p> : (
              <>
                <div className="space-y-1.5">
                  <label htmlFor="ag-fuente" className="block text-sm font-medium">{t('agents.source')}</label>
                  <select id="ag-fuente" required value={sol.fuenteId} onChange={(e) => setSol({ ...sol, fuenteId: e.target.value })} className={`${campo} w-full`}>
                    <option value="">{t('agents.choose')}</option>
                    {wazuh.map((f) => <option key={f.id} value={f.id}>{f.nombre}</option>)}
                  </select>
                </div>
                <Field etiqueta={t('agents.hostname')} required maxLength={200} value={sol.nombreEquipo} onChange={(e) => setSol({ ...sol, nombreEquipo: e.target.value })} />
                <Field etiqueta={t('agents.agentId')} ayuda={t('agents.agentIdHelp')} maxLength={100} pattern="[A-Za-z0-9._\-]*" value={sol.wazuhAgentId}
                  onChange={(e) => setSol({ ...sol, wazuhAgentId: e.target.value })} />
                {sol.fuenteId && puedeVerificar && (
                  <fieldset className="space-y-2 rounded-lg border border-line p-3 sm:col-span-3">
                    <legend className="px-1 text-sm font-medium">{t('agents.picker.title')}</legend>
                    <div className="flex flex-wrap items-end gap-2">
                      <div className="min-w-48 flex-1"><input type="search" aria-label={t('agents.picker.search')} placeholder={t('agents.picker.search')} value={buscar} onChange={(e) => setBuscar(e.target.value)} className={`${campo} w-full`} /></div>
                      <Button type="button" variante="secondary" onClick={() => consultar(sol.fuenteId)} cargando={consulta.isPending}>{t('agents.picker.refresh')}</Button>
                    </div>
                    {consulta.isPending && <p className="text-sm text-fg-muted" role="status">{t('agents.picker.loading')}</p>}
                    {consulta.isError && <Alert tipo="error">{mensajeDeError(consulta.error, t).texto}</Alert>}
                    {consulta.isSuccess && consulta.data.agentes.length === 0 && <p className="text-sm text-fg-muted">{t('agents.picker.none')}</p>}
                    {consulta.isSuccess && consulta.data.agentesNoAutorizados > 0 && <p className="text-xs text-fg-muted">{t('agents.picker.hidden', { count: consulta.data.agentesNoAutorizados })}</p>}
                    {visibles.length > 0 && (
                      <ul className="grid gap-1.5 sm:grid-cols-2">
                        {visibles.map((a) => {
                          const yaVinculado = vinculados.has(a.id)
                          const elegido = sol.wazuhAgentId === a.id
                          return (
                            <li key={a.id}>
                              <button type="button" disabled={yaVinculado || !a.incorporable} aria-pressed={elegido}
                                onClick={() => setSol({ ...sol, wazuhAgentId: a.id, nombreEquipo: a.nombre ?? sol.nombreEquipo })}
                                className={`flex w-full flex-wrap items-center justify-between gap-2 rounded-lg border px-3 py-2 text-left text-sm disabled:cursor-not-allowed disabled:opacity-55 ${elegido ? 'border-brand bg-surface-2' : 'border-line hover:bg-surface-2'}`}>
                                <span className="min-w-0"><span className="font-mono text-xs">{a.id}</span> — {a.nombre ?? t('common.none')}{a.sistemaOperativo ? ` — ${a.sistemaOperativo}` : ''}</span>
                                <span className="text-xs text-fg-muted">{yaVinculado ? t('agents.picker.linked') : !a.incorporable ? t('agents.picker.notAllowed') : a.estado ?? ''}</span>
                              </button>
                            </li>
                          )
                        })}
                      </ul>
                    )}
                    <p className="text-xs text-fg-muted">{t('agents.picker.note')}</p>
                  </fieldset>
                )}
                <div className="sm:col-span-3">
                  <Button type="submit" cargando={solicitar.isPending} disabled={!sol.fuenteId || !sol.nombreEquipo.trim()}>{t('agents.requestButton')}</Button>
                </div>
              </>
            )}
          {solicitar.isError && <div className="sm:col-span-3"><Alert tipo="error">{mensajeDeError(solicitar.error, t).texto}</Alert></div>}
          {solicitar.isSuccess && <div className="sm:col-span-3"><Alert tipo="ok">{t('agents.requested')}</Alert></div>}
        </form>
      )}

      <section aria-labelledby="ag-lista" className="space-y-3">
        <div className="flex flex-wrap items-end justify-between gap-3">
          <h2 id="ag-lista" className="text-lg font-semibold">{t('agents.list')}</h2>
          <div className="space-y-1.5">
            <label htmlFor="ag-estado" className="block text-sm font-medium">{t('agents.filter')}</label>
            <select id="ag-estado" value={estado} onChange={(e) => setEstado(e.target.value)} className={campo}>
              <option value="">{t('agents.all')}</option>
              {ESTADOS_VINCULACION.map((s) => <option key={s} value={s}>{t(`agents.states.${s}`)}</option>)}
            </select>
          </div>
        </div>
        {agentes.isError && <Alert tipo="error">{mensajeDeError(agentes.error, t).texto}</Alert>}
        {agentes.data?.contenido.length === 0 && <p className="text-sm text-fg-muted">{t('agents.empty')}</p>}
        {!!agentes.data?.contenido.length && (
          <div className="overflow-x-auto rounded-xl border border-line">
            <table className="w-full min-w-[40rem] text-sm">
              <thead className="bg-surface-2 text-left">
                <tr>
                  <th scope="col" className="px-3 py-2">{t('agents.hostname')}</th>
                  <th scope="col" className="px-3 py-2">{t('agents.agentId')}</th>
                  <th scope="col" className="px-3 py-2">{t('agents.source')}</th>
                  <th scope="col" className="px-3 py-2">{t('agents.binding')}</th>
                  <th scope="col" className="px-3 py-2">{t('agents.connection')}</th>
                  <th scope="col" className="px-3 py-2">{t('agents.requestedAt')}</th>
                  {puedeAprobar && <th scope="col" className="px-3 py-2">{t('agents.actions')}</th>}
                </tr>
              </thead>
              <tbody>
                {agentes.data.contenido.map((a) => (
                  <tr key={a.id} className="border-t border-line">
                    <td className="px-3 py-2 break-words">{a.nombreEquipo}</td>
                    <td className="px-3 py-2 font-mono">{a.wazuhAgentId ?? '—'}</td>
                    <td className="px-3 py-2">{nombreFuente(a.fuenteId)}</td>
                    <td className="px-3 py-2">{t(`agents.states.${a.estadoVinculacion}`)}</td>
                    <td className="px-3 py-2">{t(`agents.connections.${a.estadoConexion}`)}</td>
                    <td className="px-3 py-2">{fechaHora(a.solicitadoAt)}</td>
                    {puedeAprobar && (
                      <td className="space-x-1 px-3 py-2 whitespace-nowrap">
                        {a.estadoVinculacion === 'SOLICITADO' && (
                          <>
                            <Button variante="secondary" className="h-8 px-2" onClick={() => abrir({ tipo: 'aprobar', agente: a })}>{t('agents.approve')}</Button>
                            <Button variante="ghost" className="h-8 px-2" onClick={() => abrir({ tipo: 'rechazar', agente: a })}>{t('agents.reject')}</Button>
                          </>
                        )}
                        {a.estadoVinculacion === 'APROBADO' && (
                          <Button variante="danger" className="h-8 px-2" onClick={() => abrir({ tipo: 'revocar', agente: a })}>{t('agents.revoke')}</Button>
                        )}
                      </td>
                    )}
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </section>

      {accion && (
        <form onSubmit={confirmar} className="space-y-3 rounded-xl border border-line bg-surface p-4" aria-labelledby="ag-accion">
          <h2 id="ag-accion" className="text-sm font-semibold">{t(`agents.confirm.${accion.tipo}`, { equipo: accion.agente.nombreEquipo })}</h2>
          {accion.tipo === 'aprobar' && !accion.agente.wazuhAgentId && (
            <Field etiqueta={t('agents.agentId')} ayuda={t('agents.agentIdRequired')} required maxLength={100} pattern="[A-Za-z0-9._\-]+"
              value={datos.wazuhAgentId} onChange={(e) => setDatos({ ...datos, wazuhAgentId: e.target.value })} />
          )}
          {accion.tipo !== 'aprobar' && (
            <Field etiqueta={t('agents.reason')} required maxLength={1000} value={datos.motivo} onChange={(e) => setDatos({ ...datos, motivo: e.target.value })} />
          )}
          {accion.tipo !== 'rechazar' && (
            <Field etiqueta={t('agents.password')} type="password" autoComplete="current-password" required maxLength={128} value={datos.password}
              onChange={(e) => setDatos({ ...datos, password: e.target.value })} />
          )}
          {ejecutar.isError && <Alert tipo="error">{mensajeDeError(ejecutar.error, t).texto}</Alert>}
          <div className="flex gap-2">
            <Button type="submit" variante={accion.tipo === 'aprobar' ? 'primary' : 'danger'} cargando={ejecutar.isPending}>{t(`agents.${accion.tipo === 'aprobar' ? 'approve' : accion.tipo === 'rechazar' ? 'reject' : 'revoke'}`)}</Button>
            <Button type="button" variante="ghost" onClick={() => { setAccion(null); setDatos({ password: '', motivo: '', wazuhAgentId: '' }) }}>{t('agents.cancel')}</Button>
          </div>
        </form>
      )}
    </div>
  )
}
