import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { useEffect, useRef, useState } from 'react'
import { ApiError } from '@/shared/api/http'
import { chatApi, type MensajeChat, type PaginaContexto, type RespuestaChat } from '../api/chatApi'

/** Errores 4xx y 503/504 del asistente son definitivos para esa accion: no se reintentan solos (cada intento cuenta en el limite). */
const retry = (n: number, e: unknown) => !(e instanceof ApiError && (e.status < 500 || e.status === 503 || e.status === 504)) && n < 1

export const useEstadoChat = () => useQuery({ queryKey: ['chat', 'estado'], queryFn: chatApi.estado, retry, staleTime: 30_000 })
export const useConversaciones = (enabled = true) =>
  useQuery({ queryKey: ['chat', 'conversaciones'], queryFn: chatApi.conversaciones, retry, enabled })
export const useMensajes = (id: string | null) =>
  useQuery({ queryKey: ['chat', 'mensajes', id], queryFn: () => chatApi.mensajes(id as string), enabled: !!id, retry })

/**
 * Pregunta con respuesta EN VIVO: `parcial` crece con cada fragmento que llega del servidor (texto real del modelo, ya filtrado), sin
 * animacion simulada. `detener` corta la conexion (el servidor deja de generar y no guarda nada). Al desmontar el hilo (cambio de
 * conversacion, cierre de sesion) la peticion en curso se aborta: una respuesta nunca aparece en otra conversacion.
 */
export function usePreguntar(id: string | null, alCrear?: (id: string) => void) {
  const qc = useQueryClient()
  const [parcial, setParcial] = useState('')
  const control = useRef<AbortController | null>(null)
  // Sin conversacion (panel flotante nuevo): se crea al enviar la PRIMERA pregunta, no al abrir; asi no quedan conversaciones vacias.
  const actual = useRef(id)
  useEffect(() => {
    actual.current = id
  }, [id])
  useEffect(() => () => control.current?.abort(), [])
  const m = useMutation<RespuestaChat & { conversacionId: string }, unknown, { pregunta: string; idioma: 'es' | 'en'; pagina?: PaginaContexto }>({
    mutationFn: async ({ pregunta, idioma, pagina }) => {
      control.current?.abort()
      const c = new AbortController()
      control.current = c
      setParcial('')
      let cid = actual.current
      if (!cid) {
        cid = (await chatApi.crear()).id
        actual.current = cid
        alCrear?.(cid)
        void qc.invalidateQueries({ queryKey: ['chat', 'conversaciones'] })
      }
      if (c.signal.aborted) throw new DOMException('Aborted', 'AbortError')
      const r = await chatApi.preguntarEnVivo(cid, pregunta, idioma, (t) => {
        if (!c.signal.aborted) setParcial((p) => p + t)
      }, c.signal, pagina)
      return { ...r, conversacionId: cid }
    },
    onSuccess: (r) => {
      // el texto final verificado reemplaza lo provisional sin parpadeo; luego se relee del servidor
      qc.setQueryData<MensajeChat[]>(['chat', 'mensajes', r.conversacionId], (previos) => [...(previos ?? []), r.pregunta, r.respuesta])
      void qc.invalidateQueries({ queryKey: ['chat', 'mensajes', r.conversacionId] })
      void qc.invalidateQueries({ queryKey: ['chat', 'conversaciones'] })
    },
    onSettled: () => setParcial(''),
  })
  return { ...m, parcial, detener: () => control.current?.abort() }
}

export function useCerrarConversacion(id: string | null) {
  const qc = useQueryClient()
  return useMutation({ mutationFn: () => chatApi.cerrar(id as string), onSuccess: () => void qc.invalidateQueries({ queryKey: ['chat'] }) })
}
