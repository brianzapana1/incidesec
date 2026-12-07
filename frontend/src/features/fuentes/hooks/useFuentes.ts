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
export const useAjustarSondeo = () => useMut((v: { id: string; datos: { intervaloSegundos: number; incidentesAutomaticos: boolean; severidadMinima?: number } }) => fuentesApi.ajustarSondeo(v.id, v.datos))
export const useActivarFuente = () => useMut((id: string) => fuentesApi.activar(id))
export const useDesactivarFuente = () => useMut((id: string) => fuentesApi.desactivar(id))

export const useCapacidades = () => useQuery({ queryKey: ['fuentes', 'capacidades'], queryFn: fuentesApi.capacidades, staleTime: 60_000 })

/** Un sondeo crea senales y puede actualizar el estado de agentes: se releen ambas listas. */
export function useSondear() {
  const qc = useQueryClient()
  return useMutation({
    mutationFn: (v: { id: string; recuperarHoras?: number }) => fuentesApi.sondear(v.id, v.recuperarHoras),
    onSuccess: () => {
      void qc.invalidateQueries({ queryKey: ['senales'] })
      void qc.invalidateQueries({ queryKey: ['agentes'] })
    },
  })
}

/** La verificacion Wazuh registra la prueba de acceso en la configuracion de la fuente: se relee la lista. */
export const useVerificarWazuh = () => useMut((id: string) => fuentesApi.verificarWazuh(id))
export const useVerificarGateway = () => useMut((id: string) => fuentesApi.verificarGateway(id))
