import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { evidenciasApi } from '../api/evidenciasApi'
import type { EstadoEvidencia } from '../types'

const clave = (incidenteId: string) => ['evidencias', incidenteId] as const

/** `habilitado` evita consultar sin EVIDENCIAS_LEER (el backend respondera 403 de todos modos). */
export const useEvidencias = (incidenteId: string, habilitado: boolean) =>
  useQuery({ queryKey: clave(incidenteId), queryFn: () => evidenciasApi.listar(incidenteId), enabled: habilitado })

/** Tras alta o cambio de estado se relee la lista y el historial del incidente (el backend escribe una accion de seguimiento). */
function useMut<A, R>(incidenteId: string, fn: (a: A) => Promise<R>) {
  const qc = useQueryClient()
  return useMutation({
    mutationFn: fn,
    onSuccess: () => {
      void qc.invalidateQueries({ queryKey: clave(incidenteId) })
      void qc.invalidateQueries({ queryKey: ['incidentes', 'acciones', incidenteId] })
    },
  })
}

export const useSubirEvidencia = (incidenteId: string) => useMut(incidenteId, (f: File) => evidenciasApi.subir(incidenteId, f))
export const useEstadoEvidencia = (incidenteId: string) =>
  useMut(incidenteId, (v: { id: string; estado: EstadoEvidencia; retencionHasta?: string }) =>
    evidenciasApi.cambiarEstado(incidenteId, v.id, v.estado, v.retencionHasta))
