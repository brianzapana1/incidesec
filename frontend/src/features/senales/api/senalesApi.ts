import { peticion } from '@/shared/api/http'
import type { FiltroSenales, Pagina, SenalDetalle, SenalResumen } from '../types'

const base = '/api/senales'
// Los ids llegan de la URL: se codifican para que un valor con "/" o ".." no cambie la ruta de la peticion.
const ruta = (id: string) => `${base}/${encodeURIComponent(id)}`

/** Solo endpoints existentes en SenalController. La organizacion sale de la sesion en el servidor, nunca de aqui. */
export const senalesApi = {
  listar: (f: FiltroSenales) => peticion<Pagina<SenalResumen>>(base, { query: { ...f } }),
  detalle: (id: string) => peticion<SenalDetalle>(ruta(id)),
  revisar: (id: string, nota?: string) => peticion<SenalResumen>(`${ruta(id)}/revisar`, { metodo: 'POST', cuerpo: nota ? { nota } : undefined }),
  descartar: (id: string, motivo: string) => peticion<SenalResumen>(`${ruta(id)}/descartar`, { metodo: 'POST', cuerpo: { motivo } }),
  falsoPositivo: (id: string, motivo: string) => peticion<SenalResumen>(`${ruta(id)}/falso-positivo`, { metodo: 'POST', cuerpo: { motivo } }),
  reabrir: (id: string, motivo: string) => peticion<SenalResumen>(`${ruta(id)}/reabrir`, { metodo: 'POST', cuerpo: { motivo } }),
  asociar: (id: string, incidenteId: string, motivo: string) =>
    peticion<SenalResumen>(`${ruta(id)}/asociaciones`, { metodo: 'POST', cuerpo: { incidenteId, motivo } }),
  desasociar: (id: string, incidenteId: string, motivo: string) =>
    peticion<SenalResumen>(`${ruta(id)}/asociaciones/${encodeURIComponent(incidenteId)}/desasociar`, { metodo: 'POST', cuerpo: { motivo } }),
}
