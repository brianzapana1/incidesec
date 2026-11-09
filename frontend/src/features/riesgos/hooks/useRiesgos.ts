import { keepPreviousData, useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { ApiError } from '@/shared/api/http'
import { riesgosApi } from '../api/riesgosApi'
import type { EvaluarRiesgo } from '../types'

export const TAMANO_PAGINA = 20
export const TAMANO_HISTORIAL = 5

/** Las respuestas 4xx del servidor son definitivas (modelo no configurado, 404, 403): no se reintentan. */
const retry = (n: number, e: unknown) => !(e instanceof ApiError && e.status < 500) && n < 1

export const useModelo = () => useQuery({ queryKey: ['riesgos', 'modelo'], queryFn: riesgosApi.modelo, retry })
export const useMatriz = () => useQuery({ queryKey: ['riesgos', 'matriz'], queryFn: riesgosApi.matriz, retry })

export const useRiesgosPorNivel = (nivel: string, pagina: number, habilitado: boolean) =>
  useQuery({
    queryKey: ['riesgos', 'lista', nivel, pagina],
    queryFn: () => riesgosApi.porNivel(nivel, pagina, TAMANO_PAGINA),
    placeholderData: keepPreviousData,
    enabled: habilitado,
    retry,
  })

export const useEvaluacionVigente = (id: string) =>
  useQuery({ queryKey: ['riesgos', 'vigente', id], queryFn: () => riesgosApi.vigente(id), retry })

export const useHistorialRiesgo = (id: string, pagina: number) =>
  useQuery({
    queryKey: ['riesgos', 'historial', id, pagina],
    queryFn: () => riesgosApi.historial(id, pagina, TAMANO_HISTORIAL),
    placeholderData: keepPreviousData,
    retry,
  })

/** Tras evaluar se relee todo lo de riesgos (vigente, historial, lista) y el seguimiento del incidente. */
export function useEvaluar(id: string) {
  const qc = useQueryClient()
  return useMutation({
    mutationFn: (v: EvaluarRiesgo) => riesgosApi.evaluar(id, v),
    onSuccess: () => {
      void qc.invalidateQueries({ queryKey: ['riesgos'] })
      void qc.invalidateQueries({ queryKey: ['incidentes', 'acciones', id] })
    },
  })
}
