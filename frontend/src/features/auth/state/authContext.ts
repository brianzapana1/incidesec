import { createContext, useContext } from 'react'
import type { LoginRequest, Perfil } from '../types'

export interface AuthContextValue {
  /** null mientras no hay sesion. */
  perfil: Perfil | null
  /** true si la sesion termino porque el backend respondio 401 (vencida o revocada), no por logout voluntario. */
  sesionVencida: boolean
  /** Devuelve el desafioId si el backend exige segundo factor; null si el login quedo completo. */
  iniciarSesion: (datos: LoginRequest) => Promise<string | null>
  completarMfa: (desafioId: string, codigo: string) => Promise<void>
  cerrarSesion: () => Promise<void>
  /** Solo para MOSTRAR u ocultar opciones; la autorizacion real la impone Spring Security. */
  tienePermiso: (codigo: string) => boolean
  /** Vuelve a leer GET /api/auth/me (permisos efectivos vigentes). Si falla, conserva el perfil anterior; nunca concede nada por defecto. */
  refrescarPerfil: () => Promise<void>
}

export const AuthContext = createContext<AuthContextValue | null>(null)

export function useAuth(): AuthContextValue {
  const ctx = useContext(AuthContext)
  if (!ctx) throw new Error('useAuth debe usarse dentro de AuthProvider')
  return ctx
}
