import { peticion } from '@/shared/api/http'
import type { EvaluacionCorreo, OrdenCorreo, PoliticaLiberacion, RetenidoCorreo, SolicitudContenido } from '../types'

const ruta = (id: string) => encodeURIComponent(id)

/** Solo endpoints de OrdenCorreoController. La organizacion sale de la sesion; los permisos los vuelve a comprobar el servidor. */
export const correoApi = {
  retenidos: () => peticion<RetenidoCorreo[]>('/api/correo/retenidos'),
  /** 404 si la senal no tiene evaluacion (o es de otra organizacion). */
  evaluacion: (senalId: string) => peticion<EvaluacionCorreo>(`/api/correo/senales/${ruta(senalId)}/evaluacion`),
  ordenes: (senalId?: string) => peticion<OrdenCorreo[]>('/api/correo/ordenes', { query: senalId ? { senalId } : {} }),
  /** Ordenes paginadas en el servidor (7 por pagina). `contiene` = id de una orden: devuelve la pagina que la contiene. */
  ordenesPagina: (pagina: number, tamano = 7, contiene?: string) => peticion<{ contenido: OrdenCorreo[]; pagina: number; tamano: number; total: number }>('/api/correo/ordenes/pagina', { query: { pagina, tamano, ...(contiene ? { contiene } : {}) } }),
  liberar: (senalId: string, motivo: string, delegar = false) => peticion<OrdenCorreo>(`/api/correo/senales/${ruta(senalId)}/liberar`, { metodo: 'POST', cuerpo: delegar ? { motivo, delegar: true } : { motivo } }),
  retener: (senalId: string, motivo: string) => peticion<OrdenCorreo>(`/api/correo/senales/${ruta(senalId)}/retener`, { metodo: 'POST', cuerpo: { motivo } }),
  aprobar: (id: string, motivo: string) => peticion<OrdenCorreo>(`/api/correo/ordenes/${ruta(id)}/aprobar`, { metodo: 'POST', cuerpo: motivo ? { motivo } : {} }),
  cancelar: (id: string, motivo: string) => peticion<OrdenCorreo>(`/api/correo/ordenes/${ruta(id)}/cancelar`, { metodo: 'POST', cuerpo: { motivo } }),
  solicitarContenido: (senalId: string) => peticion<SolicitudContenido>(`/api/correo/senales/${ruta(senalId)}/contenido`, { metodo: 'POST' }),
  contenido: (id: string) => peticion<SolicitudContenido>(`/api/correo/contenido/${ruta(id)}`),
  politica: () => peticion<PoliticaLiberacion>('/api/correo/liberacion/politica'),
  fijarPolitica: (modo: PoliticaLiberacion['modo'], maxPuntuacion: number | null) =>
    peticion<PoliticaLiberacion>('/api/correo/liberacion/politica', { metodo: 'PUT',
      // un tope ausente nunca significa «sin tope»: en DIRECTA se pide explicito (sinTope); en DOBLE el servidor conserva el que habia
      cuerpo: modo === 'DOBLE' ? { modo } : maxPuntuacion == null ? { modo, sinTope: true } : { modo, maxPuntuacion } }),
  rechazar: (id: string, motivo: string) => peticion<OrdenCorreo>(`/api/correo/ordenes/${ruta(id)}/rechazar`, { metodo: 'POST', cuerpo: { motivo } }),
}
