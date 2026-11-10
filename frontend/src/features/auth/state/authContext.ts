import { createContext, useContext } from 'react'
import type { DesafioMfa, LoginRequest, Perfil } from '../types'

export interface AuthContextValue {
  /** null mientras no hay sesion. */
  perfil: Perfil | null
  /** true mientras se restaura la sesion con GET /api/auth/me al cargar la pagina (evita el parpadeo del login). */
  cargando: boolean
  /** true si la sesion termino porque el backend respondio 401 (vencida o revocada), no por logout voluntario. */
  sesionVencida: boolean
  /** true tras un logout voluntario: el siguiente login entra a la pagina principal, no a la ultima ruta visitada. */
  cierreVoluntario: boolean
  /** Devuelve el desafio (id y metodo) si el backend exige segundo factor; null si el login quedo completo. */
  iniciarSesion: (datos: LoginRequest) => Promise<DesafioMfa | null>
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
