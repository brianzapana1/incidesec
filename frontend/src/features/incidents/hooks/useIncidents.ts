import { keepPreviousData, useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { incidentsApi } from '../api/incidentsApi'
import type { EstadoIncidente } from '../types'

export const TAMANO_PAGINA = 7

const claves = {
  todos: ['incidentes'] as const,
  lista: (estado: string, q: string, pagina: number) => ['incidentes', 'lista', estado, q, pagina] as const,
  detalle: (id: string) => ['incidentes', 'detalle', id] as const,
  acciones: (id: string) => ['incidentes', 'acciones', id] as const,
}

export function useIncidentList(estado: string, q: string, pagina: number) {
  return useQuery({
    queryKey: claves.lista(estado, q, pagina),
    queryFn: () => incidentsApi.listar({ estado: estado || undefined, q: q || undefined, pagina, tamano: TAMANO_PAGINA }),
    placeholderData: keepPreviousData,
    refetchInterval: 60_000, // solo con la pestana visible
  })
}

export function useIncident(id: string) {
  return useQuery({ queryKey: claves.detalle(id), queryFn: () => incidentsApi.obtener(id) })
}

export function useIncidentActions(id: string) {
  return useQuery({ queryKey: claves.acciones(id), queryFn: () => incidentsApi.acciones(id, 0, 100) })
}

/** Tras cada mutacion se invalidan las consultas afectadas: la pantalla se refresca con datos reales del servidor. */
export function useCreateIncident() {
  const qc = useQueryClient()
  return useMutation({
    mutationFn: incidentsApi.crear,
    onSuccess: () => qc.invalidateQueries({ queryKey: claves.todos }),
  })
}

export function useChangeState(id: string) {
  const qc = useQueryClient()
  return useMutation({
    mutationFn: (v: { estado: EstadoIncidente; detalle?: string }) => incidentsApi.cambiarEstado(id, v.estado, v.detalle),
    onSuccess: () => qc.invalidateQueries({ queryKey: claves.todos }),
  })
}

export function useRegisterAction(id: string) {
  const qc = useQueryClient()
  return useMutation({
    mutationFn: (detalle: string) => incidentsApi.registrarAccion(id, detalle),
    onSuccess: () => qc.invalidateQueries({ queryKey: claves.acciones(id) }),
  })
}
