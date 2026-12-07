import { peticion } from '@/shared/api/http'
import type { AmbitoCredencial, CredencialGateway, CredencialGatewayCreada, ActualizarFuente, Capacidades, CandidataSimulacion, ConflictoPolitica, MensajeEjemplo, Simulacion, CrearFuente, CredencialSaliente, DatosPolitica, DesplieguePolitica, Fuente, PoliticaCorreo, PropositoCredencial, Sondeo, VerificacionGateway, VerificacionWazuh } from '../types'

const base = '/api/integraciones/fuentes'
const ruta = (id: string) => `${base}/${encodeURIComponent(id)}`

/** Solo endpoints existentes en FuenteController (credenciales de colector y agentes tienen sus propias APIs). */
export const fuentesApi = {
  listar: () => peticion<Fuente[]>(base),
  crear: (d: CrearFuente) => peticion<Fuente>(base, { metodo: 'POST', cuerpo: d }),
  actualizar: (id: string, d: ActualizarFuente) => peticion<Fuente>(ruta(id), { metodo: 'PUT', cuerpo: d }),
  /** Intervalo del sondeo automatico e incidentes automaticos (Wazuh); no descarta la confirmacion ni las credenciales y vale con la fuente activa. */
  ajustarSondeo: (id: string, d: { intervaloSegundos: number; incidentesAutomaticos: boolean; severidadMinima?: number }) =>
    peticion<Fuente>(`${ruta(id)}/sondeo`, { metodo: 'PATCH', cuerpo: d }),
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
  /** Identidades de servicio cifradas (V7): solo metadatos; registrar otra del mismo proposito la rota. */
  credenciales: (id: string) => peticion<CredencialSaliente[]>(`${ruta(id)}/credenciales-salientes`),
  registrarCredencial: (id: string, d: { proposito: PropositoCredencial; usuario: string; secreto: string; passwordActual: string }) =>
    peticion<CredencialSaliente[]>(`${ruta(id)}/credenciales-salientes`, { metodo: 'POST', cuerpo: d }),
  revocarCredencial: (id: string, proposito: PropositoCredencial, passwordActual: string) =>
    peticion<CredencialSaliente[]>(`${ruta(id)}/credenciales-salientes/${proposito}/revocar`, { metodo: 'POST', cuerpo: { passwordActual } }),
  /** Claves tecnicas del gateway (INGESTA, POLITICAS, ORDENES; CredencialFuenteController). La clave completa solo vuelve al crear o rotar. */
  credencialesGateway: (id: string) => peticion<CredencialGateway[]>(`${ruta(id)}/credenciales`),
  crearCredencialGateway: (id: string, d: { passwordActual: string; ambito: AmbitoCredencial; expiraEnDias?: number }) =>
    peticion<CredencialGatewayCreada>(`${ruta(id)}/credenciales`, { metodo: 'POST', cuerpo: d }),
  rotarCredencialGateway: (id: string, cid: string, d: { passwordActual: string; solapamientoHoras: number; expiraEnDias?: number }) =>
    peticion<CredencialGatewayCreada>(`${ruta(id)}/credenciales/${encodeURIComponent(cid)}/rotar`, { metodo: 'POST', cuerpo: d }),
  revocarCredencialGateway: (id: string, cid: string, passwordActual: string) =>
    peticion<CredencialGateway>(`${ruta(id)}/credenciales/${encodeURIComponent(cid)}/revocar`, { metodo: 'POST', cuerpo: { passwordActual } }),
  /** Politicas de correo de una fuente CORREO (PoliticaCorreoController). */
  politicas: (id: string) => peticion<PoliticaCorreo[]>(`${ruta(id)}/politicas-correo`),
  crearPolitica: (id: string, d: DatosPolitica & { codigo: string }) => peticion<PoliticaCorreo>(`${ruta(id)}/politicas-correo`, { metodo: 'POST', cuerpo: d }),
  actualizarPolitica: (id: string, pid: string, d: DatosPolitica) =>
    peticion<PoliticaCorreo>(`${ruta(id)}/politicas-correo/${encodeURIComponent(pid)}`, { metodo: 'PUT', cuerpo: d }),
  publicarPolitica: (id: string, pid: string) => peticion<PoliticaCorreo>(`${ruta(id)}/politicas-correo/${encodeURIComponent(pid)}/publicar`, { metodo: 'POST' }),
  desactivarPolitica: (id: string, pid: string) => peticion<PoliticaCorreo>(`${ruta(id)}/politicas-correo/${encodeURIComponent(pid)}/desactivar`, { metodo: 'POST' }),
  simularPolitica: (id: string, d: { mensaje: MensajeEjemplo; candidata?: CandidataSimulacion }) =>
    peticion<Simulacion>(`${ruta(id)}/politicas-correo/simular`, { metodo: 'POST', cuerpo: d }),
  conflictosPoliticas: (id: string) => peticion<ConflictoPolitica[]>(`${ruta(id)}/politicas-correo/conflictos`),
  desplieguesPolitica: (id: string, pid: string) => peticion<DesplieguePolitica[]>(`${ruta(id)}/politicas-correo/${encodeURIComponent(pid)}/despliegues`),
}
