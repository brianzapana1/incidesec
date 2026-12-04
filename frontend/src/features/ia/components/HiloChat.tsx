import clsx from 'clsx'
import { User } from 'lucide-react'
import { useEffect, useRef, useState, type FormEvent } from 'react'
import { useTranslation } from 'react-i18next'
import { Link } from 'react-router-dom'
import { useAuth } from '@/features/auth/state/authContext'
import { fechaHora } from '@/shared/lib/format'
import { mensajeDeError } from '@/shared/lib/errores'
import { Alert } from '@/shared/ui/Alert'
import { Button } from '@/shared/ui/Button'
import type { MensajeChat, PaginaContexto } from '../api/chatApi'
import { useMensajes, usePreguntar } from '../hooks/useChat'
import { NexoIcono } from './NexoIcono'
import { TextoMarkdown } from './TextoMarkdown'

const MAX = 2000

interface Props {
  /** null: conversacion nueva que aun no existe; se crea al enviar la primera pregunta (onCreada recibe su id). */
  conversacionId: string | null
  onCreada?: (id: string) => void
  cerrada: boolean
  deshabilitado: boolean
  /** Pantalla actual que se informa a Nexo con cada pregunta (solo orienta; el servidor no confia en ella). */
  pagina?: PaginaContexto
  /** Panel flotante: menos alto y sin boton de cerrar conversacion. */
  compacto?: boolean
  onCerrar?: () => void
  cerrando?: boolean
  autoFocus?: boolean
  /** Pregunta que se envia UNA vez al montar un hilo nuevo (sugerencias de Inicio). Nunca se ejecuta sola en conversaciones existentes. */
  preguntaInicial?: string
}

/**
 * Hilo de una conversacion (mensajes + formulario). Lo usan la pagina /asistente y el panel flotante: misma API, mismos hooks, mismo
 * render. El area de mensajes tiene su propio scroll (min-h-0 + overflow-y-auto): la pagina no crece con la conversacion. El texto del
 * modelo se pinta con un Markdown minimo hecho de elementos React (nunca HTML crudo). Nada se guarda en el navegador.
 * Enter envia y Mayus+Enter salta de linea; si el envio falla, el texto escrito se conserva.
 */
export function HiloChat({ conversacionId, onCreada, cerrada, deshabilitado, pagina, compacto, onCerrar, cerrando, autoFocus, preguntaInicial }: Props) {
  const { t, i18n } = useTranslation()
  const { tienePermiso } = useAuth()
  const mensajes = useMensajes(conversacionId)
  const preguntar = usePreguntar(conversacionId, onCreada)
  const [texto, setTexto] = useState('')
  const [ultima, setUltima] = useState<{ advertencias: string[]; generado: boolean } | null>(null)
  const finRef = useRef<HTMLDivElement>(null)
  // Desplazamiento inteligente: solo se sigue el final si el usuario no subio a leer mensajes anteriores.
  const pegado = useRef(true)

  // Cuerpo de bloque: el efecto no debe DEVOLVER el valor de scrollIntoView (Chrome puede devolver una Promise y React la trataria
  // como funcion de limpieza: "destroy is not a function"). Ver chat.test.tsx "regresion: scrollIntoView...".
  // Durante la respuesta en vivo el salto es inmediato (suave se retrasaria respecto del texto); al final, suave.
  useEffect(() => {
    if (pegado.current) finRef.current?.scrollIntoView?.({ block: 'end', behavior: preguntar.isPending ? 'auto' : 'smooth' })
  }, [mensajes.data, preguntar.isPending, preguntar.parcial])

  const preguntarTexto = (p: string) => {
    pegado.current = true
    setUltima(null)
    preguntar.mutate({ pregunta: p, idioma: i18n.language.startsWith('en') ? 'en' : 'es', pagina }, {
      onSuccess: (r) => {
        setTexto('')
        setUltima({ advertencias: r.advertencias, generado: r.generado })
      },
    })
  }
  // Sugerencia de Inicio: se envia una sola vez. El temporizador evita el doble disparo de StrictMode (montar, desmontar y montar de nuevo) y su cancelacion.
  useEffect(() => {
    if (!preguntaInicial || conversacionId !== null || deshabilitado) return undefined
    const id = setTimeout(() => preguntarTexto(preguntaInicial.slice(0, MAX)), 0)
    return () => clearTimeout(id)
    // eslint-disable-next-line react-hooks/exhaustive-deps -- solo al montar
  }, [])
  const enviar = (e: FormEvent) => {
    e.preventDefault()
    const p = texto.trim()
    if (p) preguntarTexto(p)
  }
  const detenida = preguntar.error instanceof DOMException && preguntar.error.name === 'AbortError'
  const idCampo = `chat-pregunta-${compacto ? 'flotante' : 'pagina'}`

  return (
    <>
      <div className={clsx('min-h-0 flex-1 space-y-4 overflow-y-auto overscroll-contain p-4', compacto && 'max-h-[50vh] sm:max-h-96')} aria-live="polite"
        aria-busy={preguntar.isPending || undefined}
        onScroll={(e) => { const d = e.currentTarget; pegado.current = d.scrollHeight - d.scrollTop - d.clientHeight < 80 }}>
        {mensajes.isError && <Alert tipo="error">{mensajeDeError(mensajes.error, t).texto}</Alert>}
        {(conversacionId === null || mensajes.data?.length === 0) && !preguntar.isPending && <p className="text-sm text-fg-muted">{t('chat.empty')}</p>}
        {mensajes.data?.map((m) => <Burbuja key={m.id} m={m} puedeAbrir={tienePermiso('INCIDENTES_LEER')} />)}
        {preguntar.isPending && (
          <>
            <article className="flex flex-row-reverse gap-3"><div className="max-w-[85%] rounded-xl border border-line bg-surface-2 px-3.5 py-2.5 text-sm whitespace-pre-wrap break-words opacity-70">{preguntar.variables?.pregunta}</div></article>
            {preguntar.parcial ? (
              <article className="flex gap-3">
                <NexoIcono className="mt-1 size-5 shrink-0 text-brand" />
                <div className="min-w-0 max-w-[85%] rounded-xl border border-line bg-surface px-3.5 py-2.5 text-sm">
                  <p className="mb-1 text-xs font-medium text-fg-muted">{t('chat.assistant')} · {t('chat.live')}</p>
                  <TextoMarkdown texto={preguntar.parcial} />
                </div>
              </article>
            ) : <p className="text-sm text-fg-muted" role="status">{t('chat.sending')}</p>}
          </>
        )}
        {detenida && (
          <Alert>
            {t('chat.stopped')}{' '}
            {preguntar.variables && <Button type="button" variante="ghost" onClick={() => preguntarTexto(preguntar.variables!.pregunta)}>{t('chat.retry')}</Button>}
          </Alert>
        )}
        {ultima && (
          <div className="space-y-2">
            <p className="text-xs text-fg-muted">{ultima.generado ? t('chat.generated') : t('chat.fixed')}</p>
            {ultima.advertencias.map((a) => (
              <Alert key={a}>{t(`chat.warnings.${a}`, { defaultValue: a })}</Alert>
            ))}
          </div>
        )}
        {preguntar.isError && !detenida && (
          <Alert tipo="error" referencia={mensajeDeError(preguntar.error, t).referencia}>
            {mensajeDeError(preguntar.error, t).texto}{' '}
            {preguntar.variables && <Button type="button" variante="ghost" onClick={() => preguntarTexto(preguntar.variables!.pregunta)}>{t('chat.retry')}</Button>}
          </Alert>
        )}
        <div ref={finRef} />
      </div>
      {cerrada ? (
        <p className="shrink-0 border-t border-line p-4 text-sm text-fg-muted">{t('chat.closedNote')}</p>
      ) : (
        <form onSubmit={enviar} className="shrink-0 space-y-2 border-t border-line p-4">
          <label htmlFor={idCampo} className={clsx('block text-sm font-medium', compacto && 'sr-only')}>{t('chat.question')}</label>
          <textarea
            id={idCampo}
            rows={compacto ? 2 : 3}
            maxLength={MAX}
            value={texto}
            onChange={(e) => setTexto(e.target.value)}
            onKeyDown={(e) => {
              if (e.key === 'Enter' && !e.shiftKey && !e.nativeEvent.isComposing) { e.preventDefault(); e.currentTarget.form?.requestSubmit() }
            }}
            placeholder={t('chat.placeholder')}
            className="w-full resize-none rounded-lg border border-line-strong bg-surface px-3 py-2 text-sm"
            disabled={deshabilitado}
            autoFocus={autoFocus}
          />
          <div className="flex flex-wrap items-center justify-between gap-2">
            <span className="text-xs text-fg-muted" aria-live="polite">{texto.length}/{MAX}</span>
            <div className="flex gap-2">
              {onCerrar && <Button type="button" variante="ghost" onClick={onCerrar} cargando={cerrando}>{t('chat.close')}</Button>}
              {preguntar.isPending
                ? <Button type="button" variante="ghost" onClick={preguntar.detener}>{t('chat.stop')}</Button>
                : <Button type="submit" disabled={!texto.trim() || deshabilitado}>{t('chat.send')}</Button>}
            </div>
          </div>
        </form>
      )}
    </>
  )
}

function Burbuja({ m, puedeAbrir }: { m: MensajeChat; puedeAbrir: boolean }) {
  const { t } = useTranslation()
  const usuario = m.rol === 'USUARIO'
  // Solo las referencias que verifico el servidor se vuelven enlaces (ruta construida aqui, nunca por el modelo).
  const enlaces = puedeAbrir ? Object.fromEntries(m.referencias.map((r) => [r.codigo, r.id])) : undefined
  return (
    <article className={clsx('flex gap-3', usuario && 'flex-row-reverse')}>
      {usuario ? <User className="mt-1 size-5 shrink-0 text-fg-muted" aria-hidden /> : <NexoIcono className="mt-1 size-5 shrink-0 text-brand" />}
      <div className={clsx('min-w-0 max-w-[85%] rounded-xl border px-3.5 py-2.5 text-sm', usuario ? 'border-line bg-surface-2' : 'border-line bg-surface')}>
        <p className="mb-1 text-xs font-medium text-fg-muted">
          {usuario ? t('chat.you') : t('chat.assistant')} · {fechaHora(m.creadaAt)}
        </p>
        {m.oculto ? <p className="italic text-fg-muted">{t('chat.hidden')}</p> : usuario ? <p className="whitespace-pre-wrap break-words">{m.contenido}</p> : <TextoMarkdown texto={m.contenido ?? ''} enlaces={enlaces} />}
        {m.referencias.length > 0 && (
          <div className="mt-2 flex flex-wrap items-center gap-1.5 text-xs">
            <span className="text-fg-muted">{t('chat.references')}:</span>
            {m.referencias.map((r) =>
              puedeAbrir ? (
                <Link key={r.id} to={`/incidentes/${r.id}`} className="rounded border border-line px-1.5 py-0.5 font-mono underline-offset-2 hover:underline">
                  {r.codigo}
                </Link>
              ) : (
                <span key={r.id} className="rounded border border-line px-1.5 py-0.5 font-mono">{r.codigo}</span>
              ),
            )}
          </div>
        )}
      </div>
    </article>
  )
}
