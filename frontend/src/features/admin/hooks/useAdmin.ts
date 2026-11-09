import { keepPreviousData, useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { useAuth } from '@/features/auth/state/authContext'
import { adminApi } from '../api/adminApi'
import type { FiltroAuditoria } from '../types'

export const TAMANO_AUDITORIA = 20

/** `habilitado` evita consultar endpoints para los que la sesion no tiene permiso (el backend responderia 403). */
export const useUsuarios = () => useQuery({ queryKey: ['admin', 'usuarios'], queryFn: adminApi.usuarios })
export const useRoles = (habilitado = true) => useQuery({ queryKey: ['admin', 'roles'], queryFn: adminApi.roles, enabled: habilitado })
export const usePermisos = (habilitado = true) => useQuery({ queryKey: ['admin', 'permisos'], queryFn: adminApi.permisos, enabled: habilitado })

export const useAuditoria = (f: FiltroAuditoria) =>
  useQuery({ queryKey: ['admin', 'auditoria', f], queryFn: () => adminApi.auditoria(f), placeholderData: keepPreviousData })

/** Tras cada mutacion se invalida todo 'admin': usuarios y roles se vuelven a leer del servidor. */
function useMut<A, R>(fn: (a: A) => Promise<R>) {
  const qc = useQueryClient()
  const { refrescarPerfil } = useAuth()
  return useMutation({
    mutationFn: fn,
    onSuccess: () => {
      void refrescarPerfil() // roles y permisos pudieron cambiar los del propio usuario: se releen sus permisos efectivos
      return qc.invalidateQueries({ queryKey: ['admin'] })
    },
  })
}

export const useCrearUsuario = () => useMut(adminApi.crearUsuario)
export const useEstadoUsuario = () => useMut((v: { id: string; activo: boolean }) => adminApi.estadoUsuario(v.id, v.activo))
export const useAsignarRoles = () => useMut((v: { id: string; rolIds: string[] }) => adminApi.asignarRoles(v.id, v.rolIds))
export const useExigirCambioPassword = () => useMut((v: { id: string; passwordActual: string }) => adminApi.exigirCambioPassword(v.id, v.passwordActual))
export const useRestablecerMfa = () => useMut((v: { id: string; passwordActual: string }) => adminApi.restablecerMfa(v.id, v.passwordActual))
export const useCrearRol = () => useMut(adminApi.crearRol)
export const useRenombrarRol = () => useMut((v: { id: string; nombre: string }) => adminApi.renombrarRol(v.id, v.nombre))
export const usePermisosDelRol = () => useMut((v: { id: string; permisos: string[] }) => adminApi.permisosDelRol(v.id, v.permisos))
