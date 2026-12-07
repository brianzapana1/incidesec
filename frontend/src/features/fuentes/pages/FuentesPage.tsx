import { CheckCircle2, MinusCircle, Plus, RefreshCw, ShieldCheck } from 'lucide-react'
import { AyudaNexo } from '@/features/ia/components/AyudaNexo'
import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { useAuth } from '@/features/auth/state/authContext'
import { fechaHora } from '@/shared/lib/format'
import { mensajeDeError } from '@/shared/lib/errores'
import { Capacidades } from '@/features/shell/components/Capacidades'
import { Alert } from '@/shared/ui/Alert'
import { Button } from '@/shared/ui/Button'
import { AjustesSondeoDialog } from '../components/AjustesSondeoDialog'
import { ProximaConsulta } from '../components/ProximaConsulta'
import { CredencialesDialog } from '../components/CredencialesDialog'
import { CredencialesGatewayDialog } from '../components/CredencialesGatewayDialog'
import { FuenteFormDialog } from '../components/FuenteFormDialog'
import { PoliticasCorreoDialog } from '../components/PoliticasCorreoDialog'
import { GuiaPreparacion, PanelGateway, PanelWazuh } from '../components/VerificacionPanel'
import { useActivarFuente, useCapacidades, useDesactivarFuente, useFuentes, useSondear, useVerificarGateway, useVerificarWazuh } from '../hooks/useFuentes'
import type { Fuente, Sondeo, VerificacionGateway, VerificacionWazuh } from '../types'

export default function FuentesPage() {
  const { t } = useTranslation()
  const { tienePermiso } = useAuth()
  const gestionar = tienePermiso('FUENTES_GESTIONAR')
  const { data, isPending, isError, error, refetch, isFetching } = useFuentes()
  const activar = useActivarFuente()
  const desactivar = useDesactivarFuente()
  const [dialogo, setDialogo] = useState<{ fuente?: Fuente } | null>(null)
  const [aviso, setAviso] = useState<string | null>(null)
  const [credenciales, setCredenciales] = useState<Fuente | null>(null)
  const [politicas, setPoliticas] = useState<Fuente | null>(null)
  const [clavesGw, setClavesGw] = useState<Fuente | null>(null)
  const [ajustes, setAjustes] = useState<Fuente | null>(null)
  const [falloAccion, setFalloAccion] = useState<unknown>(null)
  const capacidades = useCapacidades()
  const sondear = useSondear()
  const [sondeo, setSondeo] = useState<Sondeo | null>(null)
  const pullHabilitado = capacidades.data?.wazuhPullHabilitado === true
  const verificarWazuh = useVerificarWazuh()
  const verificarGateway = useVerificarGateway()
  const [verificacion, setVerificacion] = useState<{ nombre: string; wazuh?: VerificacionWazuh; gateway?: VerificacionGateway } | null>(null)

  /** Verificacion de solo lectura (asistente): Wazuh o gateway de correo segun el tipo de la fuente. */
  const verificar = async (f: Fuente) => {
    setFalloAccion(null)
    setAviso(null)
    setSondeo(null)
    setVerificacion(null)
    try {
      if (f.tipo === 'WAZUH') setVerificacion({ nombre: f.nombre, wazuh: await verificarWazuh.mutateAsync(f.id) })
      else setVerificacion({ nombre: f.nombre, gateway: await verificarGateway.mutateAsync(f.id) })
    } catch (e) {
      setFalloAccion(e)
    }
  }

  const consultar = async (f: Fuente, recuperarHoras?: number) => {
    setFalloAccion(null)
    setAviso(null)
    setSondeo(null)
    setVerificacion(null)
    try {
      setSondeo(await sondear.mutateAsync({ id: f.id, recuperarHoras }))
    } catch (e) {
      setFalloAccion(e)
    }
  }

  const cambiar = async (f: Fuente) => {
    setFalloAccion(null)
    setAviso(null)
    try {
      if (f.activa) await desactivar.mutateAsync(f.id)
      else await activar.mutateAsync(f.id)
      setAviso(t(f.activa ? 'sources.form.deactivated' : 'sources.form.activated'))
    } catch (e) {
      setFalloAccion(e) // p. ej. 409 FUENTE_INCOMPLETA: la fuente NO queda activa; se muestra el error, no un exito
    }
  }
  const pendiente = activar.isPending || desactivar.isPending || sondear.isPending || verificarWazuh.isPending || verificarGateway.isPending
  const errAccion = falloAccion ? mensajeDeError(falloAccion, t) : null

  return (
    <div className="space-y-6">
      <div className="flex flex-wrap items-end justify-between gap-4">
        <div>
          <h1 className="flex items-center gap-2 text-2xl font-semibold tracking-tight">{t('sources.title')}<AyudaNexo tema="conexiones" /></h1>
          <p className="mt-1 text-fg-muted">{t('sources.subtitle')}</p>
        </div>
        {gestionar && (
          <Button onClick={() => setDialogo({})}><Plus className="size-4" aria-hidden />{t('sources.new')}</Button>
        )}
      </div>

      <Capacidades />

      {aviso && <Alert tipo="ok">{aviso}</Alert>}
      {sondear.isPending && <p className="text-fg-muted" role="status">{t('sources.polling')}</p>}
      {sondeo && (
        <Alert tipo={sondeo.agentes === 'FALLIDO' ? 'info' : 'ok'}>
          <span className="block">{t('sources.pollResult', { ...sondeo })}</span>
          <span className="block">{t(`sources.pollAgents.${sondeo.agentes}`, { count: sondeo.agentesActualizados })}</span>
          {sondeo.hayMas && <span className="block font-medium">{t('sources.pollMore')}</span>}
          <span className="block text-fg-muted">{t('sources.pollNote')}</span>
        </Alert>
      )}
      {errAccion && <Alert tipo="error" referencia={errAccion.referencia}>{errAccion.texto}</Alert>}
      {(verificarWazuh.isPending || verificarGateway.isPending) && <p className="text-fg-muted" role="status">{t('sources.verify.running')}</p>}
      {verificacion?.wazuh && <PanelWazuh nombre={verificacion.nombre} r={verificacion.wazuh} />}
      {verificacion?.gateway && <PanelGateway nombre={verificacion.nombre} r={verificacion.gateway} />}

      {isError && (
        <div className="space-y-3">
          <Alert tipo="error" referencia={mensajeDeError(error, t).referencia}>{t('sources.loadError')} {mensajeDeError(error, t).texto}</Alert>
          <Button variante="secondary" onClick={() => void refetch()} cargando={isFetching}>{t('common.retry')}</Button>
        </div>
      )}
      {isPending && <p className="text-fg-muted" role="status">{t('common.loading')}</p>}

      {data && data.length === 0 && (
        <div className="rounded-xl border border-dashed border-line py-14 text-center">
          <p className="font-medium">{t('sources.emptyTitle')}</p>
          <p className="mt-1 text-fg-muted">{t('sources.emptyText')}</p>
        </div>
      )}

      {data && data.length > 0 && (
        <div className="overflow-x-auto rounded-xl border border-line bg-surface">
          <table className="w-full min-w-[56rem] text-left text-sm">
            <thead className="border-b border-line text-fg-muted">
              <tr>
                <th scope="col" className="px-4 py-3 font-medium">{t('sources.type')}</th>
                <th scope="col" className="px-4 py-3 font-medium">{t('sources.key')}</th>
                <th scope="col" className="px-4 py-3 font-medium">{t('sources.name')}</th>
                <th scope="col" className="px-4 py-3 font-medium">{t('sources.mode')}</th>
                <th scope="col" className="px-4 py-3 font-medium">{t('sources.secretRef')}</th>
                <th scope="col" className="px-4 py-3 font-medium">{t('sources.state')}</th>
                <th scope="col" className="px-4 py-3"><span className="sr-only">{t('senales.detail.actions')}</span></th>
              </tr>
            </thead>
            <tbody className="divide-y divide-line">
              {data.map((f) => (
                <tr key={f.id} className="hover:bg-surface-2">
                  <td className="whitespace-nowrap px-4 py-3">{t(`sources.types.${f.tipo}`)}</td>
                  <td className="px-4 py-3 font-mono text-xs">{f.clave}</td>
                  <td className="max-w-xs truncate px-4 py-3" title={f.nombre}>{f.nombre}</td>
                  <td className="whitespace-nowrap px-4 py-3">{f.modo}{f.intervaloSegundos ? ` · ${f.intervaloSegundos} s` : ''}</td>
                  <td className="px-4 py-3">{f.tieneReferenciaSecreto ? t('sources.hasSecret') : f.credencialIndexerRegistrada ? t('sources.encryptedCred') : t('sources.noSecret')}</td>
                  <td className="px-4 py-3">
                    <span className={f.activa ? 'inline-flex items-center gap-1.5 font-medium text-ok' : 'inline-flex items-center gap-1.5 font-medium text-fg-muted'}>
                      {f.activa ? <CheckCircle2 className="size-4" aria-hidden /> : <MinusCircle className="size-4" aria-hidden />}
                      {f.activa ? t('sources.active') : t('sources.inactive')}
                    </span>
                    {f.activa && f.tipo === 'WAZUH' && f.modo === 'PULL' && capacidades.data && !pullHabilitado && (
                      <span className="mt-0.5 block text-xs text-fg-muted">{t('sources.pollOff')}</span>
                    )}
                    {f.activa && f.tipo === 'WAZUH' && f.modo === 'PULL' && f.intervaloSegundos != null && (
                      <>
                        <span className="mt-0.5 block text-xs text-fg-muted">{t('sources.adjust.everyAuto', { s: f.intervaloSegundos })}</span>
                        <ProximaConsulta ultimo={f.ultimoSondeoOk ? f.ultimoSondeoAt : null} intervalo={f.intervaloSegundos} />
                        <span className="mt-0.5 block text-xs text-fg-muted">{f.configuracion.incidentesAutomaticos === true ? t('sources.adjust.autoOn') : t('sources.adjust.autoOff')}</span>
                      </>
                    )}
                    {f.ultimoSondeoAt && (
                      <span className="mt-0.5 block text-xs text-fg-muted">
                        {t(f.ultimoSondeoOk ? 'sources.lastPollOk' : 'sources.lastPollFailed', { fecha: fechaHora(f.ultimoSondeoAt) })}
                      </span>
                    )}
                    {f.tipo === 'WAZUH' && typeof (f.configuracion.verificacion as { verificadaAt?: string } | undefined)?.verificadaAt === 'string' && (
                      <span className="mt-0.5 block text-xs text-fg-muted">
                        {t('sources.verify.verifiedAt', { fecha: fechaHora((f.configuracion.verificacion as { verificadaAt: string }).verificadaAt) })}
                      </span>
                    )}
                    <span className="mt-0.5 block text-xs text-fg-muted">{fechaHora(f.updatedAt)}</span>
                  </td>
                  {!gestionar && (
                    <td className="whitespace-nowrap px-4 py-3 text-right">
                      {f.tipo === 'CORREO' && (
                        <Button variante="secondary" aria-label={`${t('sources.policies.action')}: ${f.clave}`} onClick={() => setPoliticas(f)}>{t('sources.policies.action')}</Button>
                      )}
                    </td>
                  )}
                  {gestionar && (
                    <td className="whitespace-nowrap px-4 py-3 text-right">
                      <div className="flex justify-end gap-2">
                        {f.tipo === 'CORREO' && (
                          <Button variante="secondary" aria-label={`${t('sources.policies.action')}: ${f.clave}`} disabled={pendiente} onClick={() => setPoliticas(f)}>
                            {t('sources.policies.action')}
                          </Button>
                        )}
                        <Button variante="secondary" aria-label={`${t('sources.edit')}: ${f.clave}`} disabled={f.activa || pendiente} title={f.activa ? t('sources.deactivateFirst') : undefined} onClick={() => { setAviso(null); setDialogo({ fuente: f }) }}>{t('sources.edit')}</Button>
                        <Button variante={f.activa ? 'secondary' : 'primary'} aria-label={`${f.activa ? t('sources.deactivate') : t('sources.activate')}: ${f.clave}`} disabled={pendiente} onClick={() => void cambiar(f)}>{f.activa ? t('sources.deactivate') : t('sources.activate')}</Button>
                        {(f.tipo === 'WAZUH' || f.tipo === 'CORREO') && (
                          <Button variante="secondary" aria-label={`${t('sources.verify.action')}: ${f.clave}`} disabled={pendiente || (f.tipo === 'WAZUH' && !pullHabilitado)}
                            title={f.tipo === 'WAZUH' && !pullHabilitado ? t('sources.pollDisabled') : t('sources.verify.help')} onClick={() => void verificar(f)}>
                            <ShieldCheck className="size-4" aria-hidden />{t('sources.verify.action')}
                          </Button>
                        )}
                        {f.tipo === 'CORREO' && (
                          <Button variante="secondary" aria-label={`${t('sources.gw.action')}: ${f.clave}`} disabled={pendiente} onClick={() => setClavesGw(f)}>
                            {t('sources.gw.action')}
                          </Button>
                        )}
                        {f.tipo === 'WAZUH' && (
                          <Button variante="secondary" aria-label={`${t('sources.creds.action')}: ${f.clave}`} disabled={pendiente} onClick={() => setCredenciales(f)}>
                            {t('sources.creds.action')}
                          </Button>
                        )}
                        {f.tipo === 'WAZUH' && f.modo === 'PULL' && (
                          <>
                            <Button variante="secondary" aria-label={`${t('sources.adjust.action')}: ${f.clave}`} disabled={pendiente} onClick={() => setAjustes(f)}>{t('sources.adjust.action')}</Button>
                            <Button variante="secondary" aria-label={`${t('sources.poll')}: ${f.clave}`} disabled={!pullHabilitado || !f.activa || pendiente}
                              title={!pullHabilitado ? t('sources.pollDisabled') : !f.activa ? t('sources.pollInactive') : undefined} onClick={() => void consultar(f)}>
                              <RefreshCw className="size-4" aria-hidden />{t('sources.poll')}
                            </Button>
                            <Button variante="secondary" aria-label={`${t('sources.pollRecover')}: ${f.clave}`} disabled={!pullHabilitado || !f.activa || pendiente}
                              title={t('sources.pollRecoverHelp')} onClick={() => void consultar(f, 24)}>{t('sources.pollRecover')}</Button>
                          </>
                        )}
                      </div>
                    </td>
                  )}
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}

      {capacidades.data && !pullHabilitado && data?.some((f) => f.tipo === 'WAZUH' && f.modo === 'PULL') && (
        <Alert tipo="info">{t('sources.pollDisabled')}</Alert>
      )}

      <GuiaPreparacion />

      <section className="space-y-2 rounded-xl border border-dashed border-line p-5" aria-labelledby="fu-no-disp">
        <h2 id="fu-no-disp" className="text-base font-semibold">{t('sources.unavailableTitle')}</h2>
        <ul className="list-disc space-y-1 pl-5 text-sm text-fg-muted">
          <li>{t('sources.unavailableCredentials')}</li>
          <li>{t('sources.unavailableAgents')}</li>
          <li>{t('sources.unavailableConnection')}</li>
        </ul>
      </section>

      {ajustes && <AjustesSondeoDialog fuente={ajustes} alCerrar={() => setAjustes(null)} />}
      {credenciales && <CredencialesDialog fuente={credenciales} alCerrar={() => setCredenciales(null)} />}
      {clavesGw && <CredencialesGatewayDialog fuente={clavesGw} puedeGestionar={tienePermiso('FUENTES_GESTIONAR')} puedePublicar={tienePermiso('CORREO_POLITICAS_PUBLICAR')}
        puedeAprobar={tienePermiso('CORREO_LIBERAR_APROBAR')} alCerrar={() => setClavesGw(null)} />}
      {politicas && <PoliticasCorreoDialog fuente={politicas} puedeGestionar={tienePermiso('CORREO_POLITICAS_GESTIONAR')}
        puedePublicar={tienePermiso('CORREO_POLITICAS_PUBLICAR')} alCerrar={() => setPoliticas(null)} />}
      {dialogo && <FuenteFormDialog fuente={dialogo.fuente} alCerrar={() => setDialogo(null)} alGuardar={() => setAviso(t(dialogo.fuente ? 'sources.form.updated' : 'sources.form.created'))} />}
    </div>
  )
}
