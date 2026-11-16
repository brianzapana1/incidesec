import { keepPreviousData, useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { notificacionesApi } from '../api/notificacionesApi'

export const TAMANO_NOTIFICACIONES = 20
/** Relectura mientras la pestaña esta visible; no hay canal en vivo (shortcut: sondeo de 60 s, cambiar a SSE si se necesita inmediatez). */
const REFRESCO_MS = 60_000

export const useNotificaciones = (pagina: number) =>
  useQuery({
    queryKey: ['notificaciones', 'lista', pagina], queryFn: () => notificacionesApi.listar(pagina, TAMANO_NOTIFICACIONES),
    placeholderData: keepPreviousData, refetchInterval: REFRESCO_MS,
  })

/** Sin reintentos: si el conteo falla, la campana se muestra sin numero en vez de insistir. */
export const useConteoNotificaciones = () =>
  useQuery({ queryKey: ['notificaciones', 'conteo'], queryFn: notificacionesApi.conteo, refetchInterval: REFRESCO_MS, retry: false })

function useMut<A, R>(fn: (a: A) => Promise<R>) {
  const qc = useQueryClient()
  return useMutation({ mutationFn: fn, onSuccess: () => qc.invalidateQueries({ queryKey: ['notificaciones'] }) })
}

export const useLeerNotificacion = () => useMut((id: string) => notificacionesApi.leer(id))
export const useLeerTodas = () => useMut(() => notificacionesApi.leerTodas())
