import { peticion } from '@/shared/api/http'

/** Contratos reales de RegistroRiesgoController (/api/riesgos/registro). La organizacion y el usuario salen de la sesion; el valor y el nivel los calcula el servidor. */
export interface Valor { probabilidad: number; impacto: number; valor: number; nivel: string }
export interface RiesgoRegistro {
  id: string; codigo: string; titulo: string; amenaza: string; vulnerabilidad: string; consecuencia: string
  inherente: Valor; residual: Valor | null; objetivo: Valor | null; origen: 'NEXO' | 'MANUAL'
  estado: 'PROPUESTO' | 'APROBADO' | 'RECHAZADO' | 'OBSOLETO'; justificacion: string | null; creadoAt: string; creadoPor: string; aprobadoAt: string | null
  controles: number; controlesVerificados: number; aprobadoPor?: string | null
}
export interface ControlRiesgo {
  id: string; codigo: string; descripcion: string; tipo: 'PREVENTIVO' | 'DETECTIVO' | 'CORRECTIVO'
  estado: 'RECOMENDADO' | 'PLANIFICADO' | 'EN_CURSO' | 'IMPLEMENTADO' | 'VERIFICADO' | 'RECHAZADO'
  responsableId: string | null; fechaObjetivo: string | null; implementadoAt: string | null; verificadoAt: string | null; evidenciaId: string | null; origen: string
}
export interface DetalleRiesgo { riesgo: RiesgoRegistro; controles: ControlRiesgo[]; incidentes: string[] }
export interface PaginaRiesgos { contenido: RiesgoRegistro[]; pagina: number; tamano: number; total: number }
export interface NuevoRiesgo { titulo: string; amenaza: string; vulnerabilidad: string; consecuencia: string; probabilidad: number; impacto: number; justificacion?: string; sugeridoPorNexo?: boolean }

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

export interface Responsable { id: string; nombre: string; correo: string }
export interface EvidenciaRef { id: string; nombre: string; estado: string; creadaAt: string; incidenteId: string; incidenteCodigo: string }
export interface ControlSugerido { descripcion: string; tipo: 'PREVENTIVO' | 'DETECTIVO' | 'CORRECTIVO' }
/** Sugerencia efimera de Nexo: no se guarda; la persona la revisa y el servidor calcula el valor y el nivel al registrar. */
export interface PropuestaNexo {
  titulo: string; amenaza: string; vulnerabilidad: string; consecuencia: string; probabilidad: number; impacto: number; justificacion: string; controles: ControlSugerido[]; modelo: string; aviso: string
}
/** Sugerencia de Nexo para evaluar UN incidente: probabilidad/impacto nulos = no hay evidencia suficiente (ver faltantes). No se guarda. */
export interface EvaluacionNexo { probabilidad: number | null; impacto: number | null; justificacion: string; faltantes: string[]; modelo: string; aviso: string }
export interface RevisionJustificacion { veredicto: 'COHERENTE' | 'INSUFICIENTE' | 'CONTRADICTORIA'; faltantes: string[]; contradicciones: string[]; propuesta: string; modelo: string; aviso: string }
export interface ControlInforme { control: ControlRiesgo; responsable: string | null; verificadoPorNombre: string | null; evidencia: string | null }
export interface EventoHistorial { at: string; accion: string; actor: string | null; detalle: string | null }
export interface Informe {
  riesgo: RiesgoRegistro; creadoPorNombre: string | null; aprobadoPorNombre: string | null; incidentes: { id: string; codigo: string; titulo: string; estado: string }[]
  controles: ControlInforme[]; evidencias: EvidenciaRef[]; historial: EventoHistorial[]; generadoAt: string
}

export const registroExtra = {
  responsables: (q: string) => peticion<Responsable[]>(`${base}/responsables`, { query: { q: q || undefined } }),
  evidencias: (id: string) => peticion<EvidenciaRef[]>(`${r(id)}/evidencias`),
  informe: (id: string) => peticion<Informe>(`${r(id)}/informe`),
  vincular: (id: string, incidenteId: string) => peticion<string[]>(`${r(id)}/incidentes/${encodeURIComponent(incidenteId)}`, { metodo: 'POST', cuerpo: {} }),
  redaccionNexo: (incidenteIds: string[], seccion: string, idioma: 'es' | 'en') =>
    peticion<{ texto: string; modelo: string; aviso: string }>(`${base}/redaccion-nexo`, { metodo: 'POST', cuerpo: { incidenteIds, seccion, autorizo: true, idioma } }),
  evaluacionNexo: (incidenteId: string, idioma: 'es' | 'en') => peticion<EvaluacionNexo>(`${base}/evaluacion-nexo`, { metodo: 'POST', cuerpo: { incidenteId, autorizo: true, idioma } }),
  revisionJustificacion: (c: { incidenteId: string; probabilidad: number; impacto: number; justificacion: string }, idioma: 'es' | 'en') =>
    peticion<RevisionJustificacion>(`${base}/revision-justificacion-nexo`, { metodo: 'POST', cuerpo: { ...c, autorizo: true, idioma } }),
  propuestaNexo: (incidenteId: string, idioma: 'es' | 'en') => peticion<PropuestaNexo>(`${base}/propuesta-nexo`, { metodo: 'POST', cuerpo: { incidenteId, autorizo: true, idioma } }),
}
