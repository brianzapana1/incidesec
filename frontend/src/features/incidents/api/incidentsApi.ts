import { peticion } from '@/shared/api/http'
import type { Accion, CrearIncidente, EstadoIncidente, Incidente, IncidenteResumen, Pagina } from '../types'

const base = '/api/incidentes'

/** Solo endpoints existentes en IncidenteController. Asignar responsable (PUT /{id}/responsable) queda fuera: exige elegir un usuario. */
// El id llega de la URL: se codifica para que un valor con "/" o ".." no cambie la ruta de la peticion.
const ruta = (id: string) => `${base}/${encodeURIComponent(id)}`

export const incidentsApi = {
  listar: (p: { estado?: string; q?: string; pagina: number; tamano: number }) =>
    peticion<Pagina<IncidenteResumen>>(base, { query: { estado: p.estado, q: p.q, pagina: p.pagina, tamano: p.tamano } }),
  obtener: (id: string) => peticion<Incidente>(`${ruta(id)}`),
  crear: (datos: CrearIncidente) => peticion<Incidente>(base, { metodo: 'POST', cuerpo: datos }),
  cambiarEstado: (id: string, estado: EstadoIncidente, detalle?: string) =>
    peticion<Incidente>(`${ruta(id)}/estado`, { metodo: 'PATCH', cuerpo: { estado, detalle: detalle || undefined } }),
  acciones: (id: string, pagina: number, tamano: number) =>
    peticion<Pagina<Accion>>(`${ruta(id)}/acciones`, { query: { pagina, tamano } }),
  registrarAccion: (id: string, detalle: string) =>
    peticion<Accion>(`${ruta(id)}/acciones`, { metodo: 'POST', cuerpo: { detalle } }),
}
