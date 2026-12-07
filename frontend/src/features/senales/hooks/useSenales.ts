import { keepPreviousData, useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { senalesApi } from '../api/senalesApi'
import type { FiltroSenales } from '../types'

export const TAMANO_SENALES = 20
/** Relectura automatica del listado mientras la pestana esta visible (TanStack no sondea en segundo plano). 15 s: una fuente Wazuh de 30 s importa cada ~30-35 s en el backend; con 60 s la pantalla tardaba hasta 1 min mas. Es solo lectura de la BD: la importacion la hace el backend, nunca el navegador. */
export const REFRESCO_MS = 15_000

export const useSenales = (f: FiltroSenales) =>
  useQuery({ queryKey: ['senales', 'lista', f], queryFn: () => senalesApi.listar(f), placeholderData: keepPreviousData, refetchInterval: REFRESCO_MS })

export const useSenal = (id: string) => useQuery({ queryKey: ['senales', 'detalle', id], queryFn: () => senalesApi.detalle(id) })

/** Tras cada mutacion se invalida todo 'senales' (y los incidentes): la pantalla relee del servidor, nunca asume el resultado. */
function useMut<A, R>(fn: (a: A) => Promise<R>) {
  const qc = useQueryClient()
  return useMutation({
    mutationFn: fn,
    onSuccess: async () => {
      await qc.invalidateQueries({ queryKey: ['senales'] })
      await qc.invalidateQueries({ queryKey: ['incidentes'] })
    },
  })
}

export const useRevisar = () => useMut((v: { id: string; nota?: string }) => senalesApi.revisar(v.id, v.nota))
export const useDescartar = () => useMut((v: { id: string; motivo: string }) => senalesApi.descartar(v.id, v.motivo))
export const useFalsoPositivo = () => useMut((v: { id: string; motivo: string }) => senalesApi.falsoPositivo(v.id, v.motivo))
export const useReabrir = () => useMut((v: { id: string; motivo: string }) => senalesApi.reabrir(v.id, v.motivo))
export const useAsociar = () => useMut((v: { id: string; incidenteId: string; motivo: string }) => senalesApi.asociar(v.id, v.incidenteId, v.motivo))
export const useDesasociar = () => useMut((v: { id: string; incidenteId: string; motivo: string }) => senalesApi.desasociar(v.id, v.incidenteId, v.motivo))
