import type { RetenidoCorreo } from '../types'
import type { FaseLiberacion } from './faseLiberacion'

/**
 * Estado visible de un correo, derivado SOLO de lo que informa el servidor (veredicto, liberable, orden y entrega). No hay estados internos nuevos.
 * ENTREGADO = entregado directamente; LIBERADO = salio de la retencion (con o sin entrega ya confirmada: ver `entregado`).
 */
export type EstadoCorreo = 'ENTREGADO' | 'RETENIDO' | 'LIBERADO' | 'BLOQUEADO' | 'PENDIENTE_EVALUACION' | 'ERROR'
export interface EstadoVisible { estado: EstadoCorreo; entregado: boolean }

const FASES_LIBERADO: FaseLiberacion[] = ['ESPERANDO_GATEWAY', 'GATEWAY_SIN_RESPUESTA', 'EJECUTANDO', 'LIBERADO_SIN_ENTREGA', 'DIFERIDO']

export function estadoDeRetenido(r: RetenidoCorreo, fase: FaseLiberacion | null): EstadoVisible {
  if (fase === 'ENTREGADO') return { estado: 'LIBERADO', entregado: true }
  if (fase === 'FALLIDA' || fase === 'ENTREGA_FALLIDA') return { estado: 'ERROR', entregado: false }
  if (fase && FASES_LIBERADO.includes(fase)) return { estado: 'LIBERADO', entregado: false }
  if (r.evaluacionVeredicto === 'BLOQUEAR' || r.evaluacionVeredicto === 'RETENER_NO_LIBERABLE') return { estado: 'BLOQUEADO', entregado: false }
  // sin veredicto y el servidor dice que no se puede liberar = evaluacion aun sin decidir (nunca se presenta como aprobada)
  if (r.evaluacionVeredicto == null && r.liberable === false) return { estado: 'PENDIENTE_EVALUACION', entregado: false }
  return { estado: 'RETENIDO', entregado: false }
}
