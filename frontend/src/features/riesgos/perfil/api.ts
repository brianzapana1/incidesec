import { peticion } from '@/shared/api/http'
import type { Recorrido, RespuestasPerfil, ResumenPerfil } from './types'

/**
 * Asistente TEMPORAL: las respuestas viajan en el cuerpo de cada POST y el servidor no las guarda. Se usa `peticion` directo (sin TanStack Query) para que
 * no queden en la cache de consultas.
 */
export const perfilApi = {
  recorrido: (respuestas: RespuestasPerfil) => peticion<Recorrido>('/api/riesgos/perfil/recorrido', { metodo: 'POST', cuerpo: { respuestas } }),
  resumen: (respuestas: RespuestasPerfil) => peticion<ResumenPerfil>('/api/riesgos/perfil/resumen', { metodo: 'POST', cuerpo: { respuestas } }),
}
