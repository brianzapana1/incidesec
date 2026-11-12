import { peticion } from '@/shared/api/http'

/** Contrato real de AgenteController (agentes/web/dto/AgenteDtos.java). */
export type EstadoVinculacion = 'SOLICITADO' | 'APROBADO' | 'RECHAZADO' | 'REVOCADO'
export const ESTADOS_VINCULACION: EstadoVinculacion[] = ['SOLICITADO', 'APROBADO', 'RECHAZADO', 'REVOCADO']

export interface Agente {
  id: string
  fuenteId: string
  activoId: string | null
  wazuhAgentId: string | null
  nombreEquipo: string
  estadoVinculacion: EstadoVinculacion
  estadoConexion: 'DESCONOCIDO' | 'NUNCA_CONECTADO' | 'CONECTADO' | 'DESCONECTADO'
  solicitadoAt: string
  aprobadoAt: string | null
  revocadoAt: string | null
  motivoRevocacion: string | null
}

export interface PaginaAgentes { contenido: Agente[]; pagina: number; tamano: number; total: number }

const base = '/api/integraciones/agentes-wazuh'
const ruta = (id: string) => `${base}/${encodeURIComponent(id)}`

export const agentesApi = {
  listar: (estado?: string) => peticion<PaginaAgentes>(estado ? `${base}?estado=${encodeURIComponent(estado)}&tamano=100` : `${base}?tamano=100`),
  solicitar: (d: { fuenteId: string; nombreEquipo: string; wazuhAgentId?: string }) => peticion<Agente>(base, { metodo: 'POST', cuerpo: d }),
  aprobar: (id: string, d: { passwordActual: string; wazuhAgentId?: string }) => peticion<Agente>(`${ruta(id)}/aprobar`, { metodo: 'POST', cuerpo: d }),
  rechazar: (id: string, motivo: string) => peticion<Agente>(`${ruta(id)}/rechazar`, { metodo: 'POST', cuerpo: { motivo } }),
  revocar: (id: string, d: { passwordActual: string; motivo: string }) => peticion<Agente>(`${ruta(id)}/revocar`, { metodo: 'POST', cuerpo: d }),
}
