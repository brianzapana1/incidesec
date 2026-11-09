import { useQueryClient } from '@tanstack/react-query'
import { useCallback, useEffect, useMemo, useRef, useState, type ReactNode } from 'react'
import { registrarAlDenegar, registrarAlVencerSesion, sesionToken } from '@/shared/api/http'
import { authApi } from '../api/authApi'
import { descartarCacheNoAutorizada, validarPerfil } from '../permisos'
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

  // Permisos vigentes: se relee /api/auth/me tras cambios de roles, al volver a la pestana y tras un 403 (con limite de frecuencia).
  // Un perfil invalido o un fallo de red NO cambia nada (ni concede permisos); lo que el perfil nuevo ya no autoriza se descarta de la cache.
  const ultimoRefresco = useRef(0)
  const ultimo403 = useRef(0)
  const enCurso = useRef(false)
  const pendiente = useRef(false) // una relectura pedida mientras otra esta en vuelo se repite al terminar (no se pierde)
  const refrescarPerfil = useCallback(async () => {
    if (!sesionToken.hay()) return
    if (enCurso.current) {
      pendiente.current = true
      return
    }
    enCurso.current = true
    try {
      do {
        pendiente.current = false
        ultimoRefresco.current = Date.now()
        try {
          const nuevo = validarPerfil(await authApi.perfil())
          setPerfil((actual) => {
            if (!actual || actual.usuarioId !== nuevo.usuarioId || actual.organizacionId !== nuevo.organizacionId) return actual // otra identidad: no se mezcla
            const firma = (x: Perfil) => JSON.stringify([x.permisos, x.roles, x.cambioPasswordRequerido, x.passwordVenceEn])
            return firma(actual) === firma(nuevo) ? actual : nuevo
          })
          descartarCacheNoAutorizada(queryClient, nuevo.permisos)
        } catch {
          /* 401 lo maneja http.ts (cierra la sesion); otros fallos conservan el estado actual */
        }
      } while (pendiente.current && sesionToken.hay())
    } finally {
      enCurso.current = false
    }
  }, [queryClient])

  useEffect(() => {
    // Un 403 relee los permisos como maximo cada 5 s (evita bucles si el usuario insiste en una accion no autorizada).
    registrarAlDenegar(() => {
      if (Date.now() - ultimo403.current < 5_000) return
      ultimo403.current = Date.now()
      void refrescarPerfil()
    })
    const alVolver = () => document.visibilityState === 'visible' && Date.now() - ultimoRefresco.current > 30_000 && void refrescarPerfil()
    document.addEventListener('visibilitychange', alVolver)
    // Con la pestana visible se relee cada 2 minutos: revocaciones hechas por otro administrador se reflejan sin accion del usuario.
    const periodico = window.setInterval(() => document.visibilityState === 'visible' && void refrescarPerfil(), 120_000)
    return () => {
      window.clearInterval(periodico)
      registrarAlDenegar(null)
      document.removeEventListener('visibilitychange', alVolver)
    }
  }, [refrescarPerfil])

  const abrirSesion = useCallback(async (r: LoginResponse) => {
    if (!r.accessToken) throw new Error('missing-access-token')
    sesionToken.poner(r.accessToken)
    try {
      setPerfil(validarPerfil(await authApi.perfil()))
      ultimoRefresco.current = Date.now()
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
      refrescarPerfil,
    }),
    [perfil, sesionVencida, abrirSesion, limpiar, refrescarPerfil],
  )

  return <AuthContext.Provider value={valor}>{children}</AuthContext.Provider>
}
