import { peticion } from '@/shared/api/http'
import type { EstadoEvidencia, Evidencia } from '../types'

const base = (incidenteId: string) => `/api/incidentes/${encodeURIComponent(incidenteId)}/evidencias`

/** Solo endpoints existentes en EvidenciaController. La organizacion sale de la sesion en el servidor. */
export const evidenciasApi = {
  listar: (incidenteId: string) => peticion<Evidencia[]>(base(incidenteId)),
  subir: (incidenteId: string, archivo: File) => {
    const datos = new FormData()
    datos.append('archivo', archivo)
    return peticion<Evidencia>(base(incidenteId), { metodo: 'POST', cuerpo: datos })
  },
  /** Bytes con el Bearer (un enlace directo no puede enviarlo). */
  descargar: (incidenteId: string, id: string) => peticion<Blob>(`${base(incidenteId)}/${encodeURIComponent(id)}/archivo`, { blob: true }),
  cambiarEstado: (incidenteId: string, id: string, estado: EstadoEvidencia, retencionHasta?: string) =>
    peticion<Evidencia>(`${base(incidenteId)}/${encodeURIComponent(id)}/estado`, { metodo: 'PATCH', cuerpo: { estado, retencionHasta } }),
}
