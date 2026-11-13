/** Contratos reales de Spring Boot (integraciones/web/dto/FuentesDtos.java). La referencia al secreto NO se devuelve: solo si existe. */
export type TipoFuenteConfig = 'CORREO' | 'WAZUH' | 'API'
export type ModoFuente = 'PUSH' | 'PULL'

export const TIPOS: TipoFuenteConfig[] = ['CORREO', 'WAZUH', 'API']
/** Modos permitidos por tipo (mismas reglas que FuenteValidador.MODOS_POR_TIPO en el backend; el servidor sigue validando). */
export const MODOS_POR_TIPO: Record<TipoFuenteConfig, ModoFuente[]> = { CORREO: ['PUSH'], WAZUH: ['PULL'], API: ['PUSH', 'PULL'] }
/**
 * Campos de configuracion no secreta por tipo (esquema permitido en el backend). WAZUH: managerUrl/managerReferencia son el Wazuh
 * Manager API (estado de agentes). verificarTls ya no se ofrece: el backend lo ignora y SIEMPRE verifica TLS.
 */
export const CONFIG_POR_TIPO: Record<TipoFuenteConfig, { clave: string; booleano?: boolean }[]> = {
  CORREO: [{ clave: 'gateway' }, { clave: 'etiqueta' }],
  WAZUH: [{ clave: 'indice' }, { clave: 'managerUrl' }, { clave: 'managerReferencia' }, { clave: 'etiqueta' }],
  API: [{ clave: 'version' }, { clave: 'etiqueta' }],
}

export interface Fuente {
  id: string
  tipo: TipoFuenteConfig
  clave: string
  nombre: string
  modo: ModoFuente
  endpointPublico: string | null
  configuracion: Record<string, string | boolean>
  tieneReferenciaSecreto: boolean
  activa: boolean
  intervaloSegundos: number | null
  creadaAt: string
  updatedAt: string
}

export interface CrearFuente {
  tipo: TipoFuenteConfig
  clave: string
  nombre: string
  modo: ModoFuente
  endpointPublico?: string
  configuracion: Record<string, string | boolean>
  referenciaSecreto?: string
  intervaloSegundos?: number
}

export type ActualizarFuente = Omit<CrearFuente, 'tipo' | 'clave'>

/** Resultado de POST /api/integraciones/fuentes/{id}/sondear (FuentesDtos.SondeoResponse): solo conteos, sin cursores ni datos. */
export interface Sondeo {
  paginas: number
  recibidas: number
  registradas: number
  duplicadas: number
  rechazadas: number
  hayMas: boolean
  agentes: 'NO_CONFIGURADO' | 'SIN_AGENTES' | 'ACTUALIZADO' | 'FALLIDO'
  agentesActualizados: number
  recuperadas: number
}

/** GET /api/integraciones/fuentes/capacidades */
export interface Capacidades {
  wazuhPullHabilitado: boolean
}
