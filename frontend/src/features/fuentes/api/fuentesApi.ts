import { peticion } from '@/shared/api/http'
import type { ActualizarFuente, Capacidades, CrearFuente, Fuente, Sondeo, VerificacionGateway, VerificacionWazuh } from '../types'

const base = '/api/integraciones/fuentes'
const ruta = (id: string) => `${base}/${encodeURIComponent(id)}`

/** Solo endpoints existentes en FuenteController (credenciales de colector y agentes tienen sus propias APIs). */
export const fuentesApi = {
  listar: () => peticion<Fuente[]>(base),
  crear: (d: CrearFuente) => peticion<Fuente>(base, { metodo: 'POST', cuerpo: d }),
  actualizar: (id: string, d: ActualizarFuente) => peticion<Fuente>(ruta(id), { metodo: 'PUT', cuerpo: d }),
  activar: (id: string) => peticion<Fuente>(`${ruta(id)}/activar`, { metodo: 'POST' }),
  desactivar: (id: string) => peticion<Fuente>(`${ruta(id)}/desactivar`, { metodo: 'POST' }),
  capacidades: () => peticion<Capacidades>(`${base}/capacidades`),
  /** Sondeo PULL de Wazuh a pedido; recuperarHoras (1..72) relee esas horas previas al cursor. */
  sondear: (id: string, recuperarHoras?: number) =>
    peticion<Sondeo>(`${ruta(id)}/sondear${recuperarHoras ? `?recuperarHoras=${recuperarHoras}` : ''}`, { metodo: 'POST' }),
  /** Asistente Wazuh: verificacion de solo lectura (no descarga alertas ni modifica Wazuh). */
  verificarWazuh: (id: string) => peticion<VerificacionWazuh>(`${ruta(id)}/wazuh/verificar`, { metodo: 'POST' }),
  /** Asistente del gateway: DNS/MX publico, credencial del colector y eventos recibidos (solo lectura). */
  verificarGateway: (id: string) => peticion<VerificacionGateway>(`${ruta(id)}/correo/verificar`, { metodo: 'POST' }),
}
