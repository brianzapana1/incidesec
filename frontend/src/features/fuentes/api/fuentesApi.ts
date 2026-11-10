import { peticion } from '@/shared/api/http'
import type { ActualizarFuente, CrearFuente, Fuente } from '../types'

const base = '/api/integraciones/fuentes'
const ruta = (id: string) => `${base}/${encodeURIComponent(id)}`

/** Solo endpoints existentes en FuenteController. No hay credenciales de colector ni agentes: dependen de migraciones pendientes. */
export const fuentesApi = {
  listar: () => peticion<Fuente[]>(base),
  crear: (d: CrearFuente) => peticion<Fuente>(base, { metodo: 'POST', cuerpo: d }),
  actualizar: (id: string, d: ActualizarFuente) => peticion<Fuente>(ruta(id), { metodo: 'PUT', cuerpo: d }),
  activar: (id: string) => peticion<Fuente>(`${ruta(id)}/activar`, { metodo: 'POST' }),
  desactivar: (id: string) => peticion<Fuente>(`${ruta(id)}/desactivar`, { metodo: 'POST' }),
}
