import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { ApiError } from '@/shared/api/http'
import { iaApi } from '../api/iaApi'
import type { DecisionCuerpo } from '../types'

/** 4xx y 503 de IA (deshabilitada, sin modelo) son definitivos: no se reintentan. */
const retry = (n: number, e: unknown) => !(e instanceof ApiError && (e.status < 500 || e.status === 503)) && n < 1

export const useEstadoIa = () => useQuery({ queryKey: ['ia', 'estado'], queryFn: iaApi.estado, retry, staleTime: 30_000 })

export const useSugerencias = (id: string) => useQuery({ queryKey: ['ia', 'sugerencias', id], queryFn: () => iaApi.sugerencias(id), retry })

/** Solicitar una sugerencia nueva (clasificacion, similares o resumen); despues se relee la lista. */
export function useSolicitar(id: string, tipo: 'clasificar' | 'similares' | 'resumen') {
  const qc = useQueryClient()
  return useMutation({
    mutationFn: () => iaApi[tipo](id),
    onSuccess: () => void qc.invalidateQueries({ queryKey: ['ia', 'sugerencias', id] }),
  })
}

export function useDecidir(incidenteId: string) {
  const qc = useQueryClient()
  return useMutation({
    mutationFn: ({ id, cuerpo }: { id: string; cuerpo: DecisionCuerpo }) => iaApi.decidir(id, cuerpo),
    onSuccess: () => void qc.invalidateQueries({ queryKey: ['ia', 'sugerencias', incidenteId] }),
  })
}

export const useAsistente = () => useMutation({ mutationFn: ({ consulta, incidenteId }: { consulta: string; incidenteId?: string }) => iaApi.asistente(consulta, incidenteId) })
