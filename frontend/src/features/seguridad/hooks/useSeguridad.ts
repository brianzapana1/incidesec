import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { seguridadApi } from '../api/seguridadApi'

const CLAVE = ['seguridad', 'politica'] as const

export const usePolitica = () => useQuery({ queryKey: CLAVE, queryFn: seguridadApi.politica, retry: false })

/** El PUT responde la politica vigente: se escribe en cache (sin recargar). */
export function useGuardarPolitica() {
  const qc = useQueryClient()
  return useMutation({ mutationFn: seguridadApi.actualizar, onSuccess: (p) => qc.setQueryData(CLAVE, p) })
}
