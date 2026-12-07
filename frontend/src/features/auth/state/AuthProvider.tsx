import { useQueryClient } from '@tanstack/react-query'
import { useCallback, useEffect, useMemo, useRef, useState, type ReactNode } from 'react'
import { registrarAlDenegar, registrarAlVencerSesion, sesionHttp } from '@/shared/api/http'
import { authApi } from '../api/authApi'
import { cacheNexo } from '@/features/ia/lib/cacheNexo'
import { descartarCacheNoAutorizada, validarPerfil } from '../permisos'
import type { Perfil } from '../types'
import { AuthContext, type AuthContextValue } from './authContext'

/**
 * Estado de autenticacion. La sesion es una cookie HttpOnly (el navegador la gestiona; aqui no hay token). Perfil y permisos: de GET /api/auth/me,
 * que tambien restaura la sesion al cargar. Tras logout o 401 se borra el perfil y TODA la cache de consultas (no queda informacion privada).
 */
export function AuthProvider({ children }: { children: ReactNode }) {
  const queryClient = useQueryClient()
  const [perfil, setPerfil] = useState<Perfil | null>(null)
  const [sesionVencida, setSesionVencida] = useState(false)
  const [cierreVoluntario, setCierreVoluntario] = useState(false)
  const [cargando, setCargando] = useState(true)

  const limpiar = useCallback(() => {
    sesionHttp.cerrar()
    cacheNexo.limpiar() // las explicaciones temporales de Nexo no sobreviven a la sesion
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
    if (!sesionHttp.activa()) return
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
            const firma = (x: Perfil) => JSON.stringify([x.permisos, x.roles, x.cambioPasswordRequerido, x.passwordVenceEn, x.mfaInscripcionRequerida])
            return firma(actual) === firma(nuevo) ? actual : nuevo
          })
          descartarCacheNoAutorizada(queryClient, nuevo.permisos)
        } catch {
          /* 401 lo maneja http.ts (cierra la sesion); otros fallos conservan el estado actual */
        }
      } while (pendiente.current && sesionHttp.activa())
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

  // Restauracion al cargar: la cookie HttpOnly decide. 401 (o cualquier fallo) = no hay sesion; sin aviso de "sesion vencida".
  useEffect(() => {
    let vigente = true
    authApi.perfil().then(
      (p) => {
        if (!vigente) return
        try {
          setPerfil(validarPerfil(p))
          sesionHttp.abrir()
          ultimoRefresco.current = Date.now()
        } catch {
          /* perfil invalido: no se abre sesion */
        }
        setCargando(false)
      },
      () => vigente && setCargando(false),
    )
    return () => {
      vigente = false
    }
  }, [])

  // Tras login o MFA correctos el servidor ya fijo las cookies: se carga el perfil y solo entonces se considera abierta la sesion.
  const abrirSesion = useCallback(async () => {
    const nuevo = validarPerfil(await authApi.perfil())
    sesionHttp.abrir()
    setPerfil(nuevo)
    ultimoRefresco.current = Date.now()
    setSesionVencida(false)
    setCierreVoluntario(false)
  }, [])

  const valor = useMemo<AuthContextValue>(
    () => ({
      perfil,
      cargando,
      sesionVencida,
      iniciarSesion: async (datos) => {
        const r = await authApi.login(datos)
        if (r.mfaRequerido && r.desafioId) return { desafioId: r.desafioId, metodo: r.metodoMfa === 'TOTP' ? 'TOTP' : 'CORREO', correoLocal: r.correoLocal === true }
        await abrirSesion()
        return null
      },
      completarMfa: async (desafioId, codigo) => {
        await authApi.verificarMfa(desafioId, codigo)
        await abrirSesion()
      },
      cerrarSesion: async () => {
        try {
          await authApi.logout() // revoca la sesion en el servidor
        } catch {
          /* aunque falle (red, 401), la sesion local se cierra siempre */
        } finally {
          setCierreVoluntario(true)
          limpiar()
          setSesionVencida(false)
        }
      },
      cierreVoluntario,
      tienePermiso: (codigo) => perfil?.permisos.includes(codigo) ?? false,
      refrescarPerfil,
    }),
    [perfil, cargando, sesionVencida, cierreVoluntario, abrirSesion, limpiar, refrescarPerfil],
  )

  return <AuthContext.Provider value={valor}>{children}</AuthContext.Provider>
}
