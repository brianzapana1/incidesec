import { useState } from 'react'
import { Link } from 'react-router-dom'
import { useQuery, useQueryClient } from '@tanstack/react-query'
import { useTranslation } from 'react-i18next'
import { useAuth } from '@/features/auth/state/authContext'
import { MotivoDialog } from '@/features/senales/components/MotivoDialog'
import { fechaHora } from '@/shared/lib/format'
import { mensajeDeError } from '@/shared/lib/errores'
import { Alert } from '@/shared/ui/Alert'
import { Button } from '@/shared/ui/Button'
import { correoApi } from '../api/correoApi'
import type { OrdenCorreo, RetenidoCorreo } from '../types'

type Accion = { tipo: 'liberar'; r: RetenidoCorreo } | { tipo: 'aprobar' | 'rechazar' | 'cancelar'; o: OrdenCorreo }

/**
 * Correos retenidos por el gateway y ordenes de liberacion o retencion (H-13). El estado mostrado es el del servidor: una orden EJECUTADA
 * dice que Postfix acepto `postsuper`; solo «entrega confirmada» afirma que el correo llego. Los botones se ocultan sin permiso, pero quien
 * decide es el backend (403/409 se muestran tal cual).
 */
export default function RetenidosPage() {
  const { t } = useTranslation()
  const { tienePermiso } = useAuth()
  const qc = useQueryClient()
  const retenidos = useQuery({ queryKey: ['correo', 'retenidos'], queryFn: correoApi.retenidos })
  const ordenes = useQuery({ queryKey: ['correo', 'ordenes'], queryFn: () => correoApi.ordenes() })
  const [accion, setAccion] = useState<Accion | null>(null)
  const [aviso, setAviso] = useState<string | null>(null)
  const puedeSolicitar = tienePermiso('CORREO_LIBERAR_SOLICITAR')
  const puedeAprobar = tienePermiso('CORREO_LIBERAR_APROBAR')
  const puedeRetener = tienePermiso('CORREO_RETENER')
  const puedeCancelar = (o: OrdenCorreo) =>
    ['SOLICITADA', 'APROBADA'].includes(o.estado) && (o.tipo === 'RETENER' ? puedeRetener : puedeSolicitar || puedeAprobar)
  const refrescar = () => void qc.invalidateQueries({ queryKey: ['correo'] })
  const fallo = retenidos.error ?? ordenes.error

  const confirmar = async (motivo: string) => {
    if (!accion) return
    if (accion.tipo === 'liberar') await correoApi.liberar(accion.r.senalId, motivo)
    else if (accion.tipo === 'aprobar') await correoApi.aprobar(accion.o.id, motivo)
    else if (accion.tipo === 'cancelar') await correoApi.cancelar(accion.o.id, motivo)
    else await correoApi.rechazar(accion.o.id, motivo)
    setAviso(t(`mail.done.${accion.tipo}`))
    refrescar()
  }

  return (
    <div className="space-y-6">
      <div className="flex flex-wrap items-end justify-between gap-4">
        <div>
          <h1 className="text-2xl font-semibold tracking-tight">{t('mail.title')}</h1>
          <p className="mt-1 text-fg-muted">{t('mail.subtitle')}</p>
        </div>
        <Button variante="secondary" onClick={refrescar} cargando={retenidos.isFetching || ordenes.isFetching}>{t('mail.refresh')}</Button>
      </div>
      {aviso && <Alert tipo="ok">{aviso}</Alert>}
      {fallo != null && <Alert tipo="error" referencia={mensajeDeError(fallo, t).referencia}>{mensajeDeError(fallo, t).texto}</Alert>}

      <section aria-labelledby="rt-titulo" className="space-y-2">
        <h2 id="rt-titulo" className="text-lg font-semibold">{t('mail.held')}</h2>
        {retenidos.isPending && <p className="text-fg-muted" role="status">{t('common.loading')}</p>}
        {retenidos.data?.length === 0 && <p className="text-sm text-fg-muted">{t('mail.noHeld')}</p>}
        {retenidos.data && retenidos.data.length > 0 && (
          <div className="overflow-x-auto rounded-xl border border-line bg-surface">
            <table className="w-full min-w-[52rem] text-left text-sm">
              <thead className="border-b border-line text-fg-muted">
                <tr>
                  <th scope="col" className="px-4 py-3 font-medium">{t('mail.date')}</th>
                  <th scope="col" className="px-4 py-3 font-medium">{t('mail.queue')}</th>
                  <th scope="col" className="px-4 py-3 font-medium">{t('mail.message')}</th>
                  <th scope="col" className="px-4 py-3 font-medium">{t('mail.rspamd')}</th>
                  <th scope="col" className="px-4 py-3 font-medium">{t('mail.order')}</th>
                  <th scope="col" className="px-4 py-3"><span className="sr-only">{t('mail.actions')}</span></th>
                </tr>
              </thead>
              <tbody className="divide-y divide-line">
                {retenidos.data.map((r) => (
                  <tr key={r.senalId}>
                    <td className="whitespace-nowrap px-4 py-3">{fechaHora(r.fechaEvento)}</td>
                    <td className="px-4 py-3 font-mono text-xs">{r.smtpQueueId}{r.fuenteNombre && <span className="block font-sans text-fg-muted">{r.fuenteNombre}</span>}</td>
                    <td className="max-w-xs px-4 py-3">
                      {r.remitente || r.destinatario || r.asunto
                        ? <span className="block truncate" title={`${r.remitente ?? ''} → ${r.destinatario ?? ''}`}>{r.remitente ?? '—'} → {r.destinatario ?? '—'}<span className="block truncate text-fg-muted">{r.asunto ?? ''}</span></span>
                        : <span className="text-fg-muted">{t('mail.hiddenContent')}</span>}
                    </td>
                    <td className="px-4 py-3 text-xs">
                      <span className="block whitespace-nowrap"><span className="text-fg-muted">{t('mail.rspamdProposed')}:</span> {r.accionRspamd ?? '—'}{r.puntuacionRspamd != null ? ` · ${r.puntuacionRspamd}` : ''}</span>
                      <span className="block whitespace-nowrap"><span className="text-fg-muted">{t('mail.postfixHeld')}:</span> {t('mail.heldYes')}{r.motivoTecnico ? ` (${r.motivoTecnico})` : ''}</span>
                      {r.politica && <span className="block break-all"><span className="text-fg-muted">{t('mail.policyApplied')}:</span> {r.politica.replace(/^POLITICA /, '')}</span>}
                    </td>
                    <td className="px-4 py-3">
                      {r.ordenEstado ? t(`mail.states.${r.ordenEstado}`) : t('mail.noOrder')}
                      {r.entregaConfirmada && <span className="block text-xs font-medium text-ok">{t('mail.delivered')}</span>}
                    </td>
                    <td className="whitespace-nowrap px-4 py-3 text-right">
                      <div className="flex justify-end gap-2">
                        <Link className="text-sm underline" to={`/senales/${r.senalId}`}>{t('mail.signal')}</Link>
                        {puedeSolicitar && !r.entregaConfirmada && !(r.ordenTipo === 'LIBERAR' && ['SOLICITADA', 'APROBADA', 'EN_PROCESO', 'EJECUTADA'].includes(r.ordenEstado ?? '')) && (
                          <Button variante="secondary" className="h-8 px-2" onClick={() => { setAviso(null); setAccion({ tipo: 'liberar', r }) }}>{t('mail.requestRelease')}</Button>
                        )}
                      </div>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </section>

      <section aria-labelledby="or-titulo" className="space-y-2">
        <h2 id="or-titulo" className="text-lg font-semibold">{t('mail.orders')}</h2>
        <p className="text-sm text-fg-muted">{t('mail.ordersHelp')}</p>
        {ordenes.data?.length === 0 && <p className="text-sm text-fg-muted">{t('mail.noOrders')}</p>}
        <ul className="space-y-2 text-sm">
          {ordenes.data?.map((o) => (
            <li key={o.id} className="flex flex-wrap items-start justify-between gap-2 rounded-lg border border-line px-3 py-2">
              <span>
                <span className="font-medium">{t(`mail.types.${o.tipo}`)}</span>{' · '}<span className="font-mono text-xs">{o.smtpQueueId}</span>{' · '}
                {t(`mail.states.${o.estado}`)}
                {o.estado === 'EJECUTADA' && o.tipo === 'LIBERAR' && (
                  <span className={o.entregaConfirmada ? 'block text-xs font-medium text-ok' : 'block text-xs text-fg-muted'}>
                    {o.entregaConfirmada ? t('mail.delivered') : t('mail.deliveryPending')}
                  </span>
                )}
                <span className="block text-xs text-fg-muted">
                  {t('mail.requestedAt', { fecha: fechaHora(o.solicitadaAt) })} · {o.motivo}
                  {o.resultadoCodigo ? ` · ${t('mail.result', { codigo: o.resultadoCodigo })}` : ''}
                  {o.motivoDecision ? ` · ${o.motivoDecision}` : ''}
                </span>
              </span>
              {puedeCancelar(o) && (
                <Button variante="danger" className="h-8 px-2" aria-label={t('mail.cancelOrderFor', { cola: o.smtpQueueId })}
                  onClick={() => { setAviso(null); setAccion({ tipo: 'cancelar', o }) }}>{t('mail.cancelOrder')}</Button>
              )}
              {puedeAprobar && o.tipo === 'LIBERAR' && o.estado === 'SOLICITADA' && (
                <span className="flex gap-2">
                  <Button className="h-8 px-2" onClick={() => { setAviso(null); setAccion({ tipo: 'aprobar', o }) }}>{t('mail.approve')}</Button>
                  <Button variante="danger" className="h-8 px-2" onClick={() => { setAviso(null); setAccion({ tipo: 'rechazar', o }) }}>{t('mail.reject')}</Button>
                </span>
              )}
            </li>
          ))}
        </ul>
      </section>

      {accion && (
        <MotivoDialog titulo={t(`mail.dialog.${accion.tipo}`)} etiqueta={t('mail.reason')} obligatorio={accion.tipo !== 'aprobar'}
          confirmar={t('mail.confirm')} onConfirmar={confirmar} alCerrar={() => setAccion(null)} />
      )}
    </div>
  )
}
