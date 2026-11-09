import type { EstadoIncidente } from '../types'

export const ESTADOS: EstadoIncidente[] = ['NUEVO', 'EN_REVISION', 'EN_TRATAMIENTO', 'CERRADO', 'FALSO_POSITIVO']

// Espejo SOLO PARA LA INTERFAZ de EstadoIncidente.siguientes() del backend: evita ofrecer cambios que se sabe invalidos.
// La validacion real es del servidor (409 TRANSICION_INVALIDA); si ambos difirieran, manda el servidor.
const SIGUIENTES: Record<EstadoIncidente, EstadoIncidente[]> = {
  NUEVO: ['EN_REVISION', 'FALSO_POSITIVO'],
  EN_REVISION: ['EN_TRATAMIENTO', 'FALSO_POSITIVO'],
  EN_TRATAMIENTO: ['CERRADO', 'EN_REVISION'],
  CERRADO: ['EN_REVISION'],
  FALSO_POSITIVO: ['EN_REVISION'],
}
export const siguientes = (e: EstadoIncidente) => SIGUIENTES[e]
/** Estados finales: el backend exige un motivo para llegar a ellos. */
export const esFinal = (e: EstadoIncidente) => e === 'CERRADO' || e === 'FALSO_POSITIVO'
