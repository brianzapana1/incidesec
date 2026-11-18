import type { OrdenCorreo } from '../types'

/**
 * Fase de una orden de LIBERAR, derivada SOLO de lo que informa el servidor (nada se infiere): «liberado de HOLD» es que Postfix acepto `postsuper -H`
 * (estado EJECUTADA); «entregado», «diferido» o «entrega fallida» salen del ULTIMO evento de entrega del registro de Postfix (campo `entrega`).
 * Liberar de HOLD nunca se presenta como entrega al buzon.
 */
export type FaseLiberacion = 'PENDIENTE_APROBACION' | 'ESPERANDO_GATEWAY' | 'GATEWAY_SIN_RESPUESTA' | 'EJECUTANDO' | 'LIBERADO_SIN_ENTREGA' | 'ENTREGADO' | 'DIFERIDO' | 'ENTREGA_FALLIDA'
  | 'FALLIDA' | 'RECHAZADA' | 'VENCIDA' | 'CANCELADA'

export function faseLiberacion(o: OrdenCorreo): FaseLiberacion | null {
  if (o.tipo !== 'LIBERAR') return null
  switch (o.estado) {
    case 'SOLICITADA': return 'PENDIENTE_APROBACION'
    // ESPERANDO_GATEWAY se muestra como «Liberando correo…» (la persona ya pulso Liberar o Aprobar); pasado un minuto sin que el gateway la tome, NO se finge nada
    case 'APROBADA': return o.gatewayRetrasado ? 'GATEWAY_SIN_RESPUESTA' : 'ESPERANDO_GATEWAY'
    case 'EN_PROCESO': return 'EJECUTANDO'
    case 'FALLIDA': return 'FALLIDA'
    case 'RECHAZADA': return 'RECHAZADA'
    case 'CANCELADA': return o.resultadoCodigo === 'EXPIRADA' ? 'VENCIDA' : 'CANCELADA'
    case 'EJECUTADA':
      if (o.entrega === 'ENTREGADO' || (o.entrega == null && o.entregaConfirmada)) return 'ENTREGADO'
      if (o.entrega === 'DIFERIDO') return 'DIFERIDO'
      if (o.entrega === 'FALLIDO') return 'ENTREGA_FALLIDA'
      return 'LIBERADO_SIN_ENTREGA'
  }
}

/** Fases en las que algo sigue pendiente: la pantalla se refresca sola mientras haya alguna. */
const ABIERTAS: FaseLiberacion[] = ['PENDIENTE_APROBACION', 'ESPERANDO_GATEWAY', 'GATEWAY_SIN_RESPUESTA', 'EJECUTANDO', 'LIBERADO_SIN_ENTREGA', 'DIFERIDO']
export const faseAbierta = (f: FaseLiberacion | null) => f != null && ABIERTAS.includes(f)

export type Tono = 'ok' | 'warn' | 'danger' | 'neutro'
export const tonoDeFase = (f: FaseLiberacion): Tono =>
  f === 'ENTREGADO' ? 'ok' : f === 'FALLIDA' || f === 'ENTREGA_FALLIDA' ? 'danger' : f === 'DIFERIDO' || f === 'LIBERADO_SIN_ENTREGA' || f === 'GATEWAY_SIN_RESPUESTA' ? 'warn' : 'neutro'
