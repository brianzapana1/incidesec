import clsx from 'clsx'
import type { ReactNode } from 'react'
import { Link } from 'react-router-dom'
import { useTranslation } from 'react-i18next'
import { fechaHora } from '@/shared/lib/format'
import { Button } from '@/shared/ui/Button'
import { leerMotivoTecnico } from '../lib/motivoTecnico'
import type { OrdenCorreo, RetenidoCorreo } from '../types'
import { claseTarjeta, estadoDeRetenido } from '../lib/estadoCorreo'
import { faseLiberacion } from '../lib/faseLiberacion'
import { sospechaDeRetenido } from '../lib/sospechaIa'
import { textoMotivo } from '../lib/motivos'
import { EstadoCorreoBadge } from './EstadoCorreoBadge'
import { VeredictoBadge } from './VeredictoBadge'

interface Props {
  r: RetenidoCorreo
  /** Identificador del elemento (para localizarlo desde una notificacion) y si debe resaltarse. */
  elementoId?: string
  resaltado?: boolean
  /** Orden vigente del mensaje (o null). */
  orden: OrdenCorreo | null
  /** Estado de la solicitud ya redactado por la pagina (fase real de la liberacion). */
  estadoSolicitud: ReactNode
  /** Permisos de la persona: solo para MOSTRAR u ocultar; el servidor vuelve a comprobarlos. */
  puedeSolicitar: boolean
  puedeDelegar: boolean
  tieneDirecto: boolean
  puedeAprobar: boolean
  puedeVerContenido: boolean
  /** Identificador de la persona de la sesion: una solicitud propia no la aprueba ella misma. */
  miId: string | undefined
  yaPedida: boolean
  onLiberar: () => void
  onDelegar: () => void
  onVer: () => void
}

/**
 * Tarjeta de UN correo retenido: primero lo que una persona necesita para decidir (asunto, remitente y destinatario, fecha, estado, clasificacion, motivo de la
 * retencion y estado de la solicitud) y solo las acciones que sus permisos y el estado permiten. Identificadores, indicadores y demas datos tecnicos quedan en
 * «Detalles avanzados»: no se pierde ningun dato. Quien decide es el servidor (liberable, liberacionDirecta, separacion de funciones).
 */
export function RetenidoCard({ r, elementoId, resaltado, orden, estadoSolicitud, puedeSolicitar, puedeDelegar, tieneDirecto, puedeAprobar, puedeVerContenido, miId, yaPedida, onLiberar, onDelegar, onVer }: Props) {
  const { t } = useTranslation()
  const isc = leerMotivoTecnico(r.motivoTecnico)
  const porPolitica = (r.evaluacionMotivos ?? []).includes('POLITICA_RETENER') && r.evaluacionCategoria === 'INCIERTO'
  const sospecha = sospechaDeRetenido(r)
  // con una politica concluyente la causa principal es la politica; la abstencion de la IA queda en «Evaluacion automatica» y en los detalles tecnicos
  const motivos = (r.evaluacionMotivos ?? []).filter((m) => !(porPolitica && m === 'ABSTENCION')).map((m) => textoMotivo(t, 'mail.motives', m))
  const plazoVencido = r.plazoVencido === true
  const puedeOfrecerLiberar = puedeSolicitar && !r.entregaConfirmada && !yaPedida && r.liberable !== false && !plazoVencido
  const esPropia = orden?.solicitadaPor != null && orden.solicitadaPor === miId
  const esperaAprobacion = orden?.tipo === 'LIBERAR' && orden.estado === 'SOLICITADA'
  const visible = estadoDeRetenido(r, orden ? faseLiberacion(orden) : null)
  const detalleEstado = t(`mail.state.detail.${visible.estado}${visible.estado === 'LIBERADO' ? (visible.entregado ? '_ENTREGADO' : '_PENDIENTE') : ''}`, { defaultValue: '' })
  return (
    <li id={elementoId} className={clsx('min-w-0 rounded-xl border p-4', claseTarjeta(visible), resaltado && 'fila-resaltada')} data-estado-tarjeta={visible.estado}>
      <div className="flex flex-wrap items-start justify-between gap-x-4 gap-y-1">
        <div className="min-w-0">
          <p className="break-words font-medium">
            {r.asunto ?? (r.remitente || r.destinatario ? t('mail.noSubject') : t('mail.hiddenContent'))}
          </p>
          {(r.remitente || r.destinatario) && (
            <p className="break-words text-sm text-fg-muted" title={`${r.remitente ?? ''} → ${r.destinatario ?? ''}`}>{r.remitente ?? '—'} → {r.destinatario ?? '—'}</p>
          )}
        </div>
        <div className="flex flex-col items-end gap-1">
          <EstadoCorreoBadge estado={visible.estado} entregado={visible.entregado} detalle={detalleEstado || undefined} />
          {detalleEstado && <span className="max-w-[16rem] text-right text-xs text-fg-muted">{detalleEstado}</span>}
          <span className="whitespace-nowrap text-sm text-fg-muted">{fechaHora(r.fechaEvento)}</span>
        </div>
      </div>

      <dl className="mt-3 grid gap-x-6 gap-y-1 text-sm sm:grid-cols-[11rem_1fr]">
        <dt className="text-fg-muted">{t('mail.requestStatus')}</dt>
        <dd aria-live="polite">
          {orden ? estadoSolicitud : r.ordenEstado ? t(`mail.states.${r.ordenEstado}`) : <span className="text-fg-muted">{t('mail.noRequest')}</span>}
          {!orden && r.entregaConfirmada && <span className="block text-xs font-medium text-ok">{t('mail.delivered')}</span>}
        </dd>
        <dt className="text-fg-muted">{t('mail.classification')}</dt>
        <dd>
          {porPolitica ? null : sospecha ? <span data-testid="sospecha">{t(`mail.eval.suspicion.${sospecha}`)}{' '}</span> : r.evaluacionCategoria ? <>{t(`mail.eval.categories.${r.evaluacionCategoria}`, { defaultValue: r.evaluacionCategoria })}{' '}</> : <>—{' '}</>}
          <VeredictoBadge veredicto={r.evaluacionVeredicto} porPolitica={porPolitica} />
        </dd>
        <dt className="text-fg-muted">{t('mail.retentionReason')}</dt>
        <dd className="break-words">{motivos.length > 0 ? motivos.join(' ') : '—'}</dd>
      </dl>

      {r.liberableHasta && !r.entregaConfirmada && r.liberable !== false && (
        <p className={clsx('mt-3 text-sm', plazoVencido ? 'font-medium text-danger' : 'text-fg-muted')} data-testid="plazo">
          {plazoVencido ? t('mail.deadline.expired', { fecha: fechaHora(r.liberableHasta) }) : t('mail.deadline.until', { fecha: fechaHora(r.liberableHasta) })}
        </p>
      )}

      {r.liberable === false && (
        <div className="mt-3 space-y-0.5 text-sm" data-testid="no-liberable">
          <p className="text-xs text-fg-muted">{t(`mail.eval.cannotRelease.${r.evaluacionVeredicto ?? 'PENDIENTE'}`)}</p>
        </div>
      )}

      <div className="mt-3 flex flex-wrap items-center justify-between gap-3 border-t border-line pt-3">
        <div className="min-w-0 text-xs text-fg-muted">
          {esperaAprobacion && puedeAprobar && esPropia && <span className="block">{t('mail.ownRequest')}</span>}
          {puedeOfrecerLiberar && !r.liberacionDirecta && tieneDirecto && <span className="block">{t('mail.needsApproval')}</span>}
        </div>
        <div className="flex flex-wrap justify-end gap-2">
          <Link className="inline-flex h-8 items-center px-1 text-sm underline" to={`/senales/${r.senalId}`}>{t('mail.signal')}</Link>
          {puedeVerContenido && <Button variante="secondary" className="h-8 px-2" onClick={onVer}>{t('mail.viewer.open')}</Button>}
          {puedeOfrecerLiberar && r.liberacionDirecta && puedeDelegar && <Button variante="secondary" className="h-8 px-2" onClick={onDelegar}>{t('mail.delegate')}</Button>}
          {puedeOfrecerLiberar && <Button className="h-8 px-2" onClick={onLiberar}>{r.liberacionDirecta ? t('mail.requestRelease') : t('mail.requestOnly')}</Button>}
        </div>
      </div>

      <details className="mt-3 text-xs">
        <summary className="cursor-pointer text-fg-muted">{t('mail.advanced')}</summary>
        <dl className="mt-2 grid gap-x-6 gap-y-1 sm:grid-cols-[11rem_1fr]">
          <dt className="text-fg-muted">{t('mail.queue')}</dt><dd className="break-all font-mono">{r.smtpQueueId}</dd>
          {r.fuenteNombre && <><dt className="text-fg-muted">{t('mail.viewer.source')}</dt><dd className="break-words">{r.fuenteNombre}</dd></>}
          <dt className="text-fg-muted">{t('mail.postfixHeld')}</dt><dd>{t('mail.heldYes')}</dd>
          {(isc.puntuacionIsc != null || isc.indicadores.length > 0) && (
            <><dt className="text-fg-muted">{t('mail.techIndicators')}</dt>
              <dd className="break-words">{isc.puntuacionIsc != null ? `${t('mail.iscScore')} ${isc.puntuacionIsc}` : ''}{isc.indicadores.length ? ` · ${isc.indicadores.join(', ')}` : ''}</dd></>
          )}
          {r.politica && <><dt className="text-fg-muted">{t('mail.policyApplied')}</dt><dd className="break-all">{r.politica.replace(/^POLITICA /, '')}</dd></>}
          {(r.accionRspamd != null || r.puntuacionRspamd != null) && (
            <><dt className="text-fg-muted">{t('mail.rspamdProposed')}</dt><dd>{r.accionRspamd ?? '—'}{r.puntuacionRspamd != null ? ` · ${r.puntuacionRspamd}` : ''}</dd></>
          )}
          {r.motivoTecnico && <><dt className="text-fg-muted">{t('mail.techDetail')}</dt><dd className="break-all font-mono">{r.motivoTecnico}</dd></>}
        </dl>
      </details>
    </li>
  )
}
