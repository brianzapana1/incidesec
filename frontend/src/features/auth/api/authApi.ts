import { peticion } from '@/shared/api/http'
import type { LoginRequest, LoginResponse, Perfil } from '../types'

/** Unicos endpoints de autenticacion que existen: /api/auth/{login,me,logout,password} y /api/auth/mfa/{verificar,reenviar} (la gestion de factores esta en features/mfa). */
export const authApi = {
  login: (datos: LoginRequest) => peticion<LoginResponse>('/api/auth/login', { metodo: 'POST', cuerpo: datos, publica: true }),
  perfil: () => peticion<Perfil>('/api/auth/me'),
  logout: () => peticion<void>('/api/auth/logout', { metodo: 'POST' }),
  /** 204. La contrasena actual se reverifica en el servidor; las demas sesiones del usuario se cierran. */
  cambiarPassword: (passwordActual: string, passwordNueva: string) =>
    peticion<void>('/api/auth/password', { metodo: 'POST', cuerpo: { passwordActual, passwordNueva } }),
  verificarMfa: (desafioId: string, codigo: string) =>
    peticion<LoginResponse>('/api/auth/mfa/verificar', { metodo: 'POST', cuerpo: { desafioId, codigo }, publica: true }),
  reenviarMfa: (desafioId: string) => peticion<void>('/api/auth/mfa/reenviar', { metodo: 'POST', cuerpo: { desafioId }, publica: true }),
}
