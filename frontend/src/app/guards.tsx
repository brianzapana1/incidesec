import type { ReactNode } from 'react'
import { Navigate, Outlet, useLocation } from 'react-router-dom'
import { CargandoSesion } from '@/features/auth/components/CargandoSesion'
import { useAuth } from '@/features/auth/state/authContext'
import InscripcionMfaObligatoriaPage from '@/features/mfa/pages/InscripcionMfaObligatoriaPage'
import CambioObligatorioPage from '@/features/cuenta/pages/CambioObligatorioPage'
import ForbiddenPage from '@/features/shell/pages/ForbiddenPage'

/** Sin sesion -> /login recordando el destino (solo ruta interna). Con sesion -> renderiza las rutas hijas. */
export function RequireAuth() {
  const { perfil, cargando, cierreVoluntario } = useAuth()
  const location = useLocation()
  // Restaurando la sesion con /me: ni login ni contenido hasta saber si la cookie sigue vigente.
  if (cargando) return <CargandoSesion />
  if (!perfil) return <Navigate to="/login" replace state={cierreVoluntario ? undefined : { desde: location.pathname + location.search }} />
  // Contrasena vencida o cambio exigido: ninguna otra pantalla (ni menu) hasta cambiarla.
  if (perfil.cambioPasswordRequerido) return <CambioObligatorioPage />
  // Segundo factor obligatorio y aun sin inscribir: sesion restringida, solo se ofrece la inscripcion.
  if (perfil.mfaInscripcionRequerida) return <InscripcionMfaObligatoriaPage />
  return <Outlet />
}

/**
 * Oculta la pantalla si falta el permiso (muestra 403 sin cambiar la URL). Es solo experiencia de usuario:
 * cada endpoint sigue protegido por Spring Security.
 */
export function RequirePermission({ permiso, children }: { permiso: string; children: ReactNode }) {
  const { tienePermiso } = useAuth()
  return tienePermiso(permiso) ? <>{children}</> : <ForbiddenPage />
}
