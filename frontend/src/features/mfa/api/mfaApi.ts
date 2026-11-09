import { peticion } from '@/shared/api/http'
import type { Factores, InscripcionCorreo, InscripcionTotp } from '../types'

const base = '/api/auth/mfa'

/** Solo endpoints existentes en MfaController (con sesion). La verificacion del login esta en features/auth. */
export const mfaApi = {
  factores: () => peticion<Factores>(`${base}/factores`),
  inscribirTotp: (passwordActual: string) => peticion<InscripcionTotp>(`${base}/totp/inscribir`, { metodo: 'POST', cuerpo: { passwordActual } }),
  confirmarTotp: (factorId: string, codigo: string) =>
    peticion<{ codigosRecuperacion: string[] }>(`${base}/totp/confirmar`, { metodo: 'POST', cuerpo: { factorId, codigo } }),
  inscribirCorreo: (passwordActual: string) => peticion<InscripcionCorreo>(`${base}/correo/inscribir`, { metodo: 'POST', cuerpo: { passwordActual } }),
  confirmarCorreo: (desafioId: string, codigo: string) => peticion<void>(`${base}/correo/confirmar`, { metodo: 'POST', cuerpo: { desafioId, codigo } }),
  regenerarCodigos: (passwordActual: string, codigo: string) =>
    peticion<{ codigosRecuperacion: string[] }>(`${base}/codigos-recuperacion/regenerar`, { metodo: 'POST', cuerpo: { passwordActual, codigo } }),
  revocar: (id: string, passwordActual: string, codigo?: string) =>
    peticion<void>(`${base}/factores/${encodeURIComponent(id)}/revocar`, { metodo: 'POST', cuerpo: { passwordActual, ...(codigo ? { codigo } : {}) } }),
}
