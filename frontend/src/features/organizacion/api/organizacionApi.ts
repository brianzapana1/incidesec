import { peticion } from '@/shared/api/http'
import type { ActualizarConfiguracion, Configuracion } from '../types'

const base = '/api/organizacion'

/** Solo endpoints existentes en OrganizacionController. La organizacion sale de la sesion en el servidor, nunca de aqui. */
export const organizacionApi = {
  configuracion: () => peticion<Configuracion>(`${base}/configuracion`),
  actualizar: (d: ActualizarConfiguracion) => peticion<Configuracion>(`${base}/configuracion`, { metodo: 'PUT', cuerpo: d }),
  /** Bytes del logotipo con el Bearer (un <img src> no puede enviarlo): se muestran como blob local. */
  logo: () => peticion<Blob>(`${base}/logo`, { blob: true }),
  subirLogo: (archivo: File) => {
    const datos = new FormData()
    datos.append('archivo', archivo)
    return peticion<Configuracion>(`${base}/logo`, { metodo: 'POST', cuerpo: datos })
  },
  quitarLogo: () => peticion<Configuracion>(`${base}/logo`, { metodo: 'DELETE' }),
}
