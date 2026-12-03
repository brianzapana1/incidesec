import { peticion } from '@/shared/api/http'
import type { ContenidoPerfilOrg, EstadoPerfilOrg, ExplicacionNexo, MetaPerfilOrg, Recorrido, RespuestasPerfil, ResumenPerfil } from './types'

/**
 * Asistente TEMPORAL: las respuestas viajan en el cuerpo de cada POST y el servidor no las guarda. Se usa `peticion` directo (sin TanStack Query) para que
 * no queden en la cache de consultas. Lo mismo vale para el cuestionario PERSISTENTE (`/perfil-organizacional`): sus respuestas nunca pasan por la cache.
 */
export const perfilApi = {
  recorrido: (respuestas: RespuestasPerfil) => peticion<Recorrido>('/api/riesgos/perfil/recorrido', { metodo: 'POST', cuerpo: { respuestas } }),
  /** Nexo explica el resumen (autorizacion expresa en el cuerpo; el servidor no guarda nada). */
  explicacion: (respuestas: RespuestasPerfil, idioma: 'es' | 'en') =>
    peticion<ExplicacionNexo>('/api/riesgos/perfil/explicacion', { metodo: 'POST', cuerpo: { perfil: { respuestas }, idioma, autorizo: true } }),
  resumen: (respuestas: RespuestasPerfil) => peticion<ResumenPerfil>('/api/riesgos/perfil/resumen', { metodo: 'POST', cuerpo: { respuestas } }),
}

const BASE = '/api/riesgos/perfil-organizacional'
export const perfilOrgApi = {
  estado: () => peticion<EstadoPerfilOrg>(`${BASE}/estado`),
  iniciar: (versionConsentimiento: string) => peticion<MetaPerfilOrg>(`${BASE}/iniciar`, { metodo: 'POST', cuerpo: { acepto: true, versionConsentimiento } }),
  borrador: () => peticion<ContenidoPerfilOrg>(`${BASE}/borrador`),
  guardar: (respuestas: RespuestasPerfil) => peticion<MetaPerfilOrg>(`${BASE}/borrador`, { metodo: 'PUT', cuerpo: { respuestas } }),
  finalizar: (respuestas: RespuestasPerfil) => peticion<MetaPerfilOrg>(`${BASE}/finalizar`, { metodo: 'POST', cuerpo: { respuestas } }),
  vigente: () => peticion<ContenidoPerfilOrg>(`${BASE}/vigente`),
  historial: () => peticion<MetaPerfilOrg[]>(`${BASE}/historial`),
}
