import type { RetenidoCorreo } from '../types'
import type { FaseLiberacion } from './faseLiberacion'

/**
 * Estado visible de un correo, derivado SOLO de lo que informa el servidor (veredicto, liberable, orden y entrega). No hay estados internos nuevos: son estados de PRESENTACION.
 * ENTREGADO = entregado directamente; SOLICITUD_PENDIENTE = alguien pidio liberarlo y falta la aprobacion de otra persona; LIBERACION_AUTORIZADA = la liberacion ya esta autorizada
 * pero el servidor de correo aun no la ejecuto (una orden aprobada NO es una entrega); LIBERADO = salio de la retencion (con `entregado` se sabe si la entrega ya esta confirmada).
 */
export type EstadoCorreo = 'ENTREGADO' | 'RETENIDO' | 'SOLICITUD_PENDIENTE' | 'LIBERACION_AUTORIZADA' | 'LIBERADO' | 'BLOQUEADO' | 'PENDIENTE_EVALUACION' | 'INCIERTA_REVISION' | 'RETENIDO_POLITICA' | 'ERROR'
export interface EstadoVisible { estado: EstadoCorreo; entregado: boolean }

/** Fase de la orden de liberar a partir de los campos que ya trae el propio retenido (sin pedir la orden): para el visor y otras vistas sin la lista de ordenes. */
export function faseDeRetenido(r: RetenidoCorreo): FaseLiberacion | null {
  if (r.ordenTipo !== 'LIBERAR') return null
  switch (r.ordenEstado) {
    case 'SOLICITADA': return 'PENDIENTE_APROBACION'
    case 'APROBADA': return 'ESPERANDO_GATEWAY'
    case 'EN_PROCESO': return 'EJECUTANDO'
    case 'FALLIDA': return 'FALLIDA'
    case 'EJECUTADA': return r.entregaConfirmada ? 'ENTREGADO' : 'LIBERADO_SIN_ENTREGA'
    default: return null
  }
}

export function estadoDeRetenido(r: RetenidoCorreo, fase: FaseLiberacion | null): EstadoVisible {
  if (fase === 'ENTREGADO') return { estado: 'LIBERADO', entregado: true }
  if (fase === 'FALLIDA' || fase === 'ENTREGA_FALLIDA') return { estado: 'ERROR', entregado: false }
  if (fase === 'LIBERADO_SIN_ENTREGA' || fase === 'DIFERIDO') return { estado: 'LIBERADO', entregado: false }
  if (fase === 'ESPERANDO_GATEWAY' || fase === 'GATEWAY_SIN_RESPUESTA' || fase === 'EJECUTANDO') return { estado: 'LIBERACION_AUTORIZADA', entregado: false }
  if (fase === 'PENDIENTE_APROBACION') return { estado: 'SOLICITUD_PENDIENTE', entregado: false }
  if (r.evaluacionVeredicto === 'BLOQUEAR' || r.evaluacionVeredicto === 'RETENER_NO_LIBERABLE') return { estado: 'BLOQUEADO', entregado: false }
  // retenido por una POLITICA concluyente (IA 1 pudo haberse abstenido): la causa principal es la politica, no la incertidumbre de la IA
  if (r.evaluacionCategoria === 'INCIERTO' && (r.evaluacionVeredicto == null || r.evaluacionVeredicto === 'RETENER_LIBERABLE') && r.liberable && (r.evaluacionMotivos ?? []).includes('POLITICA_RETENER')) return { estado: 'RETENIDO_POLITICA', entregado: false } // sin V14 (sin veredicto) o con V14 (RETENER_LIBERABLE)
  // evaluacion INCIERTA (IA 1 sin certeza) que una persona autorizada puede resolver: no se entrega sola ni se presenta como ataque
  if (r.evaluacionVeredicto == null && r.evaluacionCategoria === 'INCIERTO' && r.liberable) return { estado: 'INCIERTA_REVISION', entregado: false }
  // sin veredicto y el servidor dice que no se puede liberar = evaluacion aun sin decidir (nunca se presenta como aprobada)
  if (r.evaluacionVeredicto == null && r.liberable === false) return { estado: 'PENDIENTE_EVALUACION', entregado: false }
  return { estado: 'RETENIDO', entregado: false }
}

/** Fondo y borde de la tarjeta segun el estado (solo tokens). El texto y el icono del badge siguen diciendo el estado: el color no es la unica senal. */
export function claseTarjeta(v: EstadoVisible): string {
  switch (v.estado) {
    case 'PENDIENTE_EVALUACION': return 'border-violet/50 bg-violet/5'
    case 'INCIERTA_REVISION': return 'border-dashed border-violet bg-violet/10'
    case 'RETENIDO':
    case 'RETENIDO_POLITICA': return 'border-warn/50 bg-warn/5'
    case 'SOLICITUD_PENDIENTE': return 'border-dashed border-warn bg-warn/10'
    case 'LIBERACION_AUTORIZADA': return 'border-dashed border-accent bg-accent/5'
    case 'LIBERADO': return v.entregado ? 'border-brand/60 bg-brand/5' : 'border-accent/50 bg-accent/5'
    case 'ENTREGADO': return 'border-ok/50 bg-ok/5'
    case 'BLOQUEADO': return 'border-danger/50 bg-danger/5'
    default: return 'border-line-strong bg-surface-2'
  }
}
