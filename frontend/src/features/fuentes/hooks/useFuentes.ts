import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { fuentesApi } from '../api/fuentesApi'
import type { ActualizarFuente, CrearFuente } from '../types'

export const useFuentes = (habilitado = true) => useQuery({ queryKey: ['fuentes'], queryFn: fuentesApi.listar, enabled: habilitado })

/** Tras cada mutacion se relee la lista del servidor: el estado mostrado es siempre el real. */
function useMut<A, R>(fn: (a: A) => Promise<R>) {
  const qc = useQueryClient()
  return useMutation({ mutationFn: fn, onSuccess: () => qc.invalidateQueries({ queryKey: ['fuentes'] }) })
}

export const useCrearFuente = () => useMut((d: CrearFuente) => fuentesApi.crear(d))
export const useActualizarFuente = () => useMut((v: { id: string; datos: ActualizarFuente }) => fuentesApi.actualizar(v.id, v.datos))
export const useActivarFuente = () => useMut((id: string) => fuentesApi.activar(id))
export const useDesactivarFuente = () => useMut((id: string) => fuentesApi.desactivar(id))
