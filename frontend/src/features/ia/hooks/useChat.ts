import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { ApiError } from '@/shared/api/http'
import { chatApi, type RespuestaChat } from '../api/chatApi'

/** Errores 4xx y 503/504 del asistente son definitivos para esa accion: no se reintentan solos (cada intento cuenta en el limite). */
const retry = (n: number, e: unknown) => !(e instanceof ApiError && (e.status < 500 || e.status === 503 || e.status === 504)) && n < 1

export const useEstadoChat = () => useQuery({ queryKey: ['chat', 'estado'], queryFn: chatApi.estado, retry, staleTime: 30_000 })
export const useConversaciones = (enabled = true) =>
  useQuery({ queryKey: ['chat', 'conversaciones'], queryFn: chatApi.conversaciones, retry, enabled })
export const useMensajes = (id: string | null) =>
  useQuery({ queryKey: ['chat', 'mensajes', id], queryFn: () => chatApi.mensajes(id as string), enabled: !!id, retry })

export function useCrearConversacion() {
  const qc = useQueryClient()
  return useMutation({ mutationFn: () => chatApi.crear(), onSuccess: () => void qc.invalidateQueries({ queryKey: ['chat', 'conversaciones'] }) })
}

export function usePreguntar(id: string | null) {
  const qc = useQueryClient()
  return useMutation<RespuestaChat, unknown, { pregunta: string; idioma: 'es' | 'en' }>({
    mutationFn: ({ pregunta, idioma }) => chatApi.preguntar(id as string, pregunta, idioma),
    onSuccess: () => {
      void qc.invalidateQueries({ queryKey: ['chat', 'mensajes', id] })
      void qc.invalidateQueries({ queryKey: ['chat', 'conversaciones'] })
    },
  })
}

export function useCerrarConversacion(id: string | null) {
  const qc = useQueryClient()
  return useMutation({ mutationFn: () => chatApi.cerrar(id as string), onSuccess: () => void qc.invalidateQueries({ queryKey: ['chat'] }) })
}
