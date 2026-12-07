import { peticion } from '@/shared/api/http'

/** Contratos reales de RegistroRiesgoController (/api/riesgos/registro). La organizacion y el usuario salen de la sesion; el valor y el nivel los calcula el servidor. */
export interface Valor { probabilidad: number; impacto: number; valor: number; nivel: string }
export interface RiesgoRegistro {
  id: string; codigo: string; titulo: string; amenaza: string; vulnerabilidad: string; consecuencia: string
  inherente: Valor; residual: Valor | null; objetivo: Valor | null; origen: 'NEXO' | 'MANUAL'
  estado: 'PROPUESTO' | 'APROBADO' | 'RECHAZADO' | 'OBSOLETO'; justificacion: string | null; creadoAt: string; creadoPor: string; aprobadoAt: string | null
  controles: number; controlesVerificados: number
}
export interface ControlRiesgo {
  id: string; codigo: string; descripcion: string; tipo: 'PREVENTIVO' | 'DETECTIVO' | 'CORRECTIVO'
  estado: 'RECOMENDADO' | 'PLANIFICADO' | 'EN_CURSO' | 'IMPLEMENTADO' | 'VERIFICADO' | 'RECHAZADO'
  responsableId: string | null; fechaObjetivo: string | null; implementadoAt: string | null; verificadoAt: string | null; evidenciaId: string | null; origen: string
}
export interface DetalleRiesgo { riesgo: RiesgoRegistro; controles: ControlRiesgo[]; incidentes: string[] }
export interface PaginaRiesgos { contenido: RiesgoRegistro[]; pagina: number; tamano: number; total: number }
export interface NuevoRiesgo { titulo: string; amenaza: string; vulnerabilidad: string; consecuencia: string; probabilidad: number; impacto: number; justificacion?: string }

const base = '/api/riesgos/registro'
const r = (id: string) => `${base}/${encodeURIComponent(id)}`

export const registroApi = {
  listar: (pagina: number, tamano = 7) => peticion<PaginaRiesgos>(base, { query: { pagina, tamano } }),
  detalle: (id: string) => peticion<DetalleRiesgo>(r(id)),
  crear: (cuerpo: NuevoRiesgo) => peticion<RiesgoRegistro>(base, { metodo: 'POST', cuerpo }),
  aprobar: (id: string) => peticion<RiesgoRegistro>(`${r(id)}/aprobar`, { metodo: 'POST', cuerpo: {} }),
  rechazar: (id: string) => peticion<RiesgoRegistro>(`${r(id)}/rechazar`, { metodo: 'POST', cuerpo: {} }),
  residual: (id: string, probabilidad: number, impacto: number) => peticion<RiesgoRegistro>(`${r(id)}/residual`, { metodo: 'PUT', cuerpo: { probabilidad, impacto } }),
  objetivo: (id: string, probabilidad: number, impacto: number) => peticion<RiesgoRegistro>(`${r(id)}/objetivo`, { metodo: 'PUT', cuerpo: { probabilidad, impacto } }),
  crearControl: (id: string, cuerpo: { descripcion: string; tipo: string }) => peticion<ControlRiesgo>(`${r(id)}/controles`, { metodo: 'POST', cuerpo }),
  estadoControl: (id: string, controlId: string, cuerpo: { estado: string; responsableId?: string; fechaObjetivo?: string; evidenciaId?: string }) =>
    peticion<ControlRiesgo>(`${r(id)}/controles/${encodeURIComponent(controlId)}/estado`, { metodo: 'PUT', cuerpo }),
}
