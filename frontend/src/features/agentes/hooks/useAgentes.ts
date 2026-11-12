import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { agentesApi } from '../api/agentesApi'

export const useAgentes = (estado: string) => useQuery({ queryKey: ['agentes', estado], queryFn: () => agentesApi.listar(estado || undefined) })

/** Tras cada accion se relee la lista del servidor: el estado mostrado es siempre el real. */
export function useAccionAgente<A>(fn: (a: A) => Promise<unknown>) {
  const qc = useQueryClient()
  return useMutation({ mutationFn: fn, onSuccess: () => void qc.invalidateQueries({ queryKey: ['agentes'] }) })
}
