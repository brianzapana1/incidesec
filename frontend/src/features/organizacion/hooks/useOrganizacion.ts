import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { organizacionApi } from '../api/organizacionApi'
import type { Configuracion } from '../types'

const CLAVE = ['organizacion', 'configuracion'] as const

/** Lectura abierta a cualquier sesion de la organizacion. Sin reintento propio: si falla, se usa la apariencia estandar. */
export const useConfiguracionOrg = (habilitado = true) =>
  useQuery({ queryKey: CLAVE, queryFn: organizacionApi.configuracion, enabled: habilitado, staleTime: 5 * 60_000, retry: false })

/**
 * El logotipo se vuelve a pedir solo cuando cambia su SHA-256 (logoVersion). Devuelve una URL de objeto local (blob:).
 * La URL se revoca cuando la consulta sale de la cache (queryClient.ts), no en efectos de montaje (rompe con StrictMode).
 */
export const useLogoOrg = (version: string | null | undefined) =>
  useQuery({
    queryKey: ['organizacion', 'logo', version],
    queryFn: async () => URL.createObjectURL(await organizacionApi.logo()),
    enabled: !!version,
    staleTime: Infinity,
    retry: false,
  })

/** Cada mutacion responde la configuracion vigente: se escribe en cache (sin recargar la pagina ni cerrar la sesion). */
function useMut<A>(fn: (a: A) => Promise<Configuracion>) {
  const qc = useQueryClient()
  return useMutation({ mutationFn: fn, onSuccess: (c) => qc.setQueryData(CLAVE, c) })
}

export const useGuardarConfiguracion = () => useMut(organizacionApi.actualizar)
export const useSubirLogo = () => useMut(organizacionApi.subirLogo)
export const useQuitarLogo = () => useMut(() => organizacionApi.quitarLogo())
