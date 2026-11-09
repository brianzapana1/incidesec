import { useQueryClient } from '@tanstack/react-query'
import { useCallback, useEffect, useMemo, useState, type ReactNode } from 'react'
import { registrarAlVencerSesion, sesionToken } from '@/shared/api/http'
import { authApi } from '../api/authApi'
import type { LoginResponse, Perfil } from '../types'
import { AuthContext, type AuthContextValue } from './authContext'

/**
 * Estado de autenticacion. Token: solo en memoria (shared/api/http.ts). Perfil y permisos: de GET /api/auth/me.
 * Tras logout o 401 se borra el token, el perfil y TODA la cache de consultas (no queda informacion privada).
 */
export function AuthProvider({ children }: { children: ReactNode }) {
  const queryClient = useQueryClient()
  const [perfil, setPerfil] = useState<Perfil | null>(null)
  const [sesionVencida, setSesionVencida] = useState(false)

  const limpiar = useCallback(() => {
    sesionToken.poner(null)
    setPerfil(null)
    queryClient.clear()
  }, [queryClient])

  useEffect(() => {
    registrarAlVencerSesion(() => {
      limpiar()
      setSesionVencida(true)
    })
    return () => registrarAlVencerSesion(null)
  }, [limpiar])

  const abrirSesion = useCallback(async (r: LoginResponse) => {
    if (!r.accessToken) throw new Error('missing-access-token')
    sesionToken.poner(r.accessToken)
    try {
      setPerfil(await authApi.perfil())
      setSesionVencida(false)
    } catch (e) {
      sesionToken.poner(null) // login sin perfil no es una sesion usable
      throw e
    }
  }, [])

  const valor = useMemo<AuthContextValue>(
    () => ({
      perfil,
      sesionVencida,
      iniciarSesion: async (datos) => {
        const r = await authApi.login(datos)
        if (r.mfaRequerido) return r.desafioId
        await abrirSesion(r)
        return null
      },
      completarMfa: async (desafioId, codigo) => abrirSesion(await authApi.verificarMfa(desafioId, codigo)),
      cerrarSesion: async () => {
        try {
          await authApi.logout() // revoca la sesion en el servidor
        } catch {
          /* aunque falle (red, 401), la sesion local se cierra siempre */
        } finally {
          limpiar()
          setSesionVencida(false)
        }
      },
      tienePermiso: (codigo) => perfil?.permisos.includes(codigo) ?? false,
    }),
    [perfil, sesionVencida, abrirSesion, limpiar],
  )

  return <AuthContext.Provider value={valor}>{children}</AuthContext.Provider>
}
