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
import { PoliticaLiberacionPanel } from '../components/PoliticaLiberacionPanel'
import { VeredictoBadge } from '../components/VeredictoBadge'
import { VisorCorreoDialog } from '../components/VisorCorreoDialog'
import { faseAbierta, faseLiberacion, tonoDeFase } from '../lib/faseLiberacion'
import { leerMotivoTecnico } from '../lib/motivoTecnico'
import type { OrdenCorreo, RetenidoCorreo } from '../types'

type Accion = { tipo: 'liberar'; r: RetenidoCorreo } | { tipo: 'aprobar' | 'rechazar' | 'cancelar'; o: OrdenCorreo }

const COLOR = { ok: 'text-ok', warn: 'text-warn', danger: 'text-danger', neutro: 'text-fg' } as const

/**
 * Correos retenidos y ordenes de liberacion o retencion (H-13). El estado es el del servidor y se refresca solo mientras algo siga pendiente:
 * «liberado de HOLD» (Postfix acepto postsuper) NO es «entregado» (evento status=sent del registro de Postfix). Los botones se ocultan sin
 * permiso, pero quien decide es el backend (403/409 se muestran tal cual). Sin tablas anchas: tarjetas que se ajustan al ancho disponible.
 */
export default function RetenidosPage() {
  const { t } = useTranslation()
  const { tienePermiso } = useAuth()
  const qc = useQueryClient()
  const [accion, setAccion] = useState<Accion | null>(null)
  const [aviso, setAviso] = useState<string | null>(null)
  const [ver, setVer] = useState<RetenidoCorreo | null>(null)
  const ordenes = useQuery({
    queryKey: ['correo', 'ordenes'], queryFn: () => correoApi.ordenes(),
    // 4 s con algo en curso (aprobar, ejecutar, entregar); 20 s en reposo para ver mensajes nuevos
    refetchInterval: (q) => (q.state.data?.some((o) => faseAbierta(faseLiberacion(o))) ? 4000 : 20000),
  })
  const retenidos = useQuery({
    queryKey: ['correo', 'retenidos'], queryFn: correoApi.retenidos,
    refetchInterval: () => (ordenes.data?.some((o) => faseAbierta(faseLiberacion(o))) ? 4000 : 20000),
  })
  const puedeSolicitar = tienePermiso('CORREO_LIBERAR_SOLICITAR') || tienePermiso('CORREO_LIBERAR_DIRECTO')
  const puedeAprobar = tienePermiso('CORREO_LIBERAR_APROBAR')
  const puedeRetener = tienePermiso('CORREO_RETENER')
  const puedeVerContenido = tienePermiso('SENALES_LEER_CONTENIDO')
  const puedeCancelar = (o: OrdenCorreo) =>
    ['SOLICITADA', 'APROBADA'].includes(o.estado) && (o.tipo === 'RETENER' ? puedeRetener : puedeSolicitar || puedeAprobar)
  const refrescar = () => void qc.invalidateQueries({ queryKey: ['correo'] })
  const fallo = retenidos.error ?? ordenes.error
  // El servidor decide si se puede liberar; la interfaz solo lo refleja y nunca ofrece una via alternativa.
  const noLiberable = (senalId: string) => retenidos.data?.find((r) => r.senalId === senalId)?.liberable === false
  const ordenDe = (r: RetenidoCorreo) => ordenes.data?.find((o) => o.id === r.ordenId) ?? null

  const confirmar = async (motivo: string) => {
    if (!accion) return
    let hecho: string = accion.tipo
    if (accion.tipo === 'liberar') {
      const o = await correoApi.liberar(accion.r.senalId, motivo)
      if (o.aprobacion === 'DIRECTA') hecho = 'liberarDirecta'
    } else if (accion.tipo === 'aprobar') await correoApi.aprobar(accion.o.id, motivo)
    else if (accion.tipo === 'cancelar') await correoApi.cancelar(accion.o.id, motivo)
    else await correoApi.rechazar(accion.o.id, motivo)
    setAviso(t(`mail.done.${hecho}`))
    refrescar()
  }

  const fase = (o: OrdenCorreo) => {
    const f = faseLiberacion(o)
    if (!f) return <span>{t(`mail.states.${o.estado}`)}</span>
    return (
      <span className={`block font-medium ${COLOR[tonoDeFase(f)]}`}>
        {t(`mail.flow.${f}`, { codigo: o.resultadoCodigo ?? '' })}
        {o.atascada && <span className="block text-xs font-normal text-warn">{t('mail.flow.stuck')}</span>}
        {o.aprobacion === 'DIRECTA' && <span className="block text-xs font-normal text-fg-muted">{t('mail.direct')}</span>}
      </span>
    )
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
      <PoliticaLiberacionPanel />
      {aviso && <Alert tipo="ok">{aviso}</Alert>}
      {fallo != null && <Alert tipo="error" referencia={mensajeDeError(fallo, t).referencia}>{mensajeDeError(fallo, t).texto}</Alert>}

      <section aria-labelledby="rt-titulo" className="space-y-2">
        <h2 id="rt-titulo" className="text-lg font-semibold">{t('mail.held')}</h2>
        {retenidos.isPending && <p className="text-fg-muted" role="status">{t('common.loading')}</p>}
        {retenidos.data?.length === 0 && <p className="text-sm text-fg-muted">{t('mail.noHeld')}</p>}
        <ul className="grid gap-3">
          {retenidos.data?.map((r) => {
            const o = ordenDe(r)
            const f = o ? faseLiberacion(o) : null
            const isc = leerMotivoTecnico(r.motivoTecnico)
            const yaPedida = r.ordenTipo === 'LIBERAR' && ['SOLICITADA', 'APROBADA', 'EN_PROCESO', 'EJECUTADA'].includes(r.ordenEstado ?? '')
            return (
              <li key={r.senalId} className="min-w-0 rounded-xl border border-line bg-surface p-4">
                <div className="flex flex-wrap items-start justify-between gap-x-4 gap-y-1">
                  <div className="min-w-0">
                    <span className="font-mono text-sm font-semibold">{r.smtpQueueId}</span>
                    {r.fuenteNombre && <span className="ml-2 text-sm text-fg-muted">{r.fuenteNombre}</span>}
                  </div>
                  <span className="whitespace-nowrap text-sm text-fg-muted">{fechaHora(r.fechaEvento)}</span>
                </div>
                <p className="mt-2 break-words text-sm">
                  {r.remitente || r.destinatario || r.asunto
                    ? <><span title={`${r.remitente ?? ''} → ${r.destinatario ?? ''}`}>{r.remitente ?? '—'} → {r.destinatario ?? '—'}</span>
                      <span className="block text-fg-muted">{r.asunto ?? ''}</span></>
                    : <span className="text-fg-muted">{t('mail.hiddenContent')}</span>}
                </p>
                <div className="mt-3 grid gap-x-6 gap-y-1 text-xs sm:grid-cols-2">
                  <span className="block"><span className="text-fg-muted">{t('mail.postfixHeld')}:</span> {t('mail.heldYes')}</span>
                  {(isc.puntuacionIsc != null || isc.indicadores.length > 0) && <span className="block break-words"><span className="text-fg-muted">{t('mail.techIndicators')}:</span> {isc.puntuacionIsc != null ? `${t('mail.iscScore')} ${isc.puntuacionIsc}` : ''}{isc.indicadores.length ? ` · ${isc.indicadores.join(', ')}` : ''}</span>}
                  {(r.accionRspamd != null || r.puntuacionRspamd != null) && <span className="block"><span className="text-fg-muted">{t('mail.rspamdProposed')}:</span> {r.accionRspamd ?? '—'}{r.puntuacionRspamd != null ? ` · ${r.puntuacionRspamd}` : ''}</span>}
                  {r.motivoTecnico && <details className="sm:col-span-2"><summary className="cursor-pointer text-fg-muted">{t('mail.techDetail')}</summary><span className="block break-all font-mono">{r.motivoTecnico}</span></details>}
                  {r.politica && <span className="block break-all sm:col-span-2"><span className="text-fg-muted">{t('mail.policyApplied')}:</span> {r.politica.replace(/^POLITICA /, '')}</span>}
                </div>
                {r.liberable === false && (
                  <div className="mt-3 space-y-0.5 text-sm" data-testid="no-liberable">
                    <VeredictoBadge veredicto={r.evaluacionVeredicto} />
                    <p className="text-xs text-fg-muted">{t(`mail.eval.cannotRelease.${r.evaluacionVeredicto ?? 'PENDIENTE'}`)}</p>
                  </div>
                )}
                <div className="mt-3 flex flex-wrap items-center justify-between gap-3 border-t border-line pt-3">
                  <div className="min-w-0 text-sm" aria-live="polite">
                    {o ? fase(o) : r.ordenEstado ? t(`mail.states.${r.ordenEstado}`) : <span className="text-fg-muted">{t('mail.noOrder')}</span>}
                    {!o && r.entregaConfirmada && <span className="block text-xs font-medium text-ok">{t('mail.delivered')}</span>}
                    {o && faseAbierta(f) && <span className="block text-xs text-fg-muted">{t('mail.autoRefresh')}</span>}
                  </div>
                  <div className="flex flex-wrap justify-end gap-2">
                    <Link className="inline-flex h-8 items-center px-1 text-sm underline" to={`/senales/${r.senalId}`}>{t('mail.signal')}</Link>
                    {puedeVerContenido && <Button variante="secondary" className="h-8 px-2" onClick={() => setVer(r)}>{t('mail.viewer.open')}</Button>}
                    {puedeSolicitar && !r.entregaConfirmada && !yaPedida && r.liberable !== false && (
                      <Button className="h-8 px-2" onClick={() => { setAviso(null); setAccion({ tipo: 'liberar', r }) }}>{t('mail.requestRelease')}</Button>
                    )}
                  </div>
                </div>
              </li>
            )
          })}
        </ul>
      </section>

      <section aria-labelledby="or-titulo" className="space-y-2">
        <h2 id="or-titulo" className="text-lg font-semibold">{t('mail.orders')}</h2>
        <p className="text-sm text-fg-muted">{t('mail.ordersHelp')}</p>
        {ordenes.data?.length === 0 && <p className="text-sm text-fg-muted">{t('mail.noOrders')}</p>}
        <ul className="space-y-2 text-sm">
          {ordenes.data?.map((o) => (
            <li key={o.id} className="flex flex-wrap items-start justify-between gap-2 rounded-lg border border-line px-3 py-2">
              <span className="min-w-0 break-words">
                <span className="font-medium">{t(`mail.types.${o.tipo}`)}</span>{' · '}<span className="font-mono text-xs">{o.smtpQueueId}</span>{' · '}
                {fase(o)}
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
              {puedeAprobar && o.tipo === 'LIBERAR' && o.estado === 'SOLICITADA' && !noLiberable(o.senalId) && (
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
          confirmar={t('mail.confirm')} onConfirmar={confirmar} alCerrar={() => setAccion(null)}>
          {accion.tipo === 'liberar' && <Alert tipo="info">{t(accion.r.liberacionDirecta ? 'mail.releaseWarningDirect' : 'mail.releaseWarning', { cola: accion.r.smtpQueueId })}</Alert>}
        </MotivoDialog>
      )}
      {ver && <VisorCorreoDialog retenido={ver} alCerrar={() => setVer(null)} />}
    </div>
  )
}
