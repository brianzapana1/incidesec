import clsx from 'clsx'
import { Bot, MessageSquarePlus, User } from 'lucide-react'
import { useEffect, useRef, useState, type FormEvent } from 'react'
import { useTranslation } from 'react-i18next'
import { Link, useSearchParams } from 'react-router-dom'
import { useAuth } from '@/features/auth/state/authContext'
import { fechaHora } from '@/shared/lib/format'
import { mensajeDeError } from '@/shared/lib/errores'
import { Alert } from '@/shared/ui/Alert'
import { Button } from '@/shared/ui/Button'
import type { MensajeChat } from '../api/chatApi'
import { useCerrarConversacion, useConversaciones, useCrearConversacion, useEstadoChat, useMensajes, usePreguntar } from '../hooks/useChat'

const MAX = 2000

/**
 * Asistente conversacional (LLM + RAG). Solo muestra lo que devuelve ChatController: el backend decide que datos ve el modelo.
 * El texto del modelo se pinta como texto plano (React escapa; nunca HTML). Las referencias enlazan al incidente: si el usuario
 * perdio el permiso, la ruta protegida y el backend lo impiden.
 */
export default function ChatPage() {
  const { t, i18n } = useTranslation()
  const { tienePermiso } = useAuth()
  const [params, setParams] = useSearchParams()
  const actual = params.get('c')
  const estado = useEstadoChat()
  const convs = useConversaciones()
  const mensajes = useMensajes(actual)
  const crear = useCrearConversacion()
  const preguntar = usePreguntar(actual)
  const cerrar = useCerrarConversacion(actual)
  const [texto, setTexto] = useState('')
  const [ultima, setUltima] = useState<{ advertencias: string[]; generado: boolean; modelo: string } | null>(null)
  const finRef = useRef<HTMLDivElement>(null)
  const seleccionada = convs.data?.find((c) => c.id === actual)
  const cerrada = seleccionada !== undefined && seleccionada.estado !== 'ACTIVA'

  useEffect(() => finRef.current?.scrollIntoView?.({ block: 'end' }), [mensajes.data, preguntar.isPending])

  const elegir = (id: string) => {
    setUltima(null)
    preguntar.reset()
    setParams({ c: id })
  }
  const nueva = () => crear.mutate(undefined, { onSuccess: (c) => elegir(c.id) })
  const enviar = (e: FormEvent) => {
    e.preventDefault()
    const p = texto.trim()
    if (!p || !actual) return
    preguntar.mutate({ pregunta: p, idioma: i18n.language.startsWith('en') ? 'en' : 'es' }, {
      onSuccess: (r) => {
        setTexto('')
        setUltima({ advertencias: r.advertencias, generado: r.generado, modelo: r.modelo })
      },
    })
  }

  const deshabilitado = estado.data && !estado.data.habilitado
  return (
    <div className="space-y-6">
      <header>
        <h1 className="text-2xl font-semibold tracking-tight">{t('chat.title')}</h1>
        <p className="mt-1 text-fg-muted">{t('chat.subtitle')}</p>
      </header>

      {estado.isError && <Alert tipo="error">{mensajeDeError(estado.error, t).texto}</Alert>}
      {deshabilitado && <Alert>{t('chat.disabled')}</Alert>}
      {estado.data?.habilitado && (
        <Alert>
          {t('chat.model', { modelo: estado.data.modelo })} {t('chat.caution')}
        </Alert>
      )}

      <div className="grid gap-4 lg:grid-cols-[18rem_1fr]">
        <nav aria-labelledby="chat-convs" className="space-y-3 rounded-xl border border-line bg-surface p-3">
          <div className="flex items-center justify-between gap-2">
            <h2 id="chat-convs" className="text-sm font-semibold">{t('chat.conversations')}</h2>
            <Button variante="secondary" className="h-9 px-3" onClick={nueva} cargando={crear.isPending} disabled={!!deshabilitado}>
              <MessageSquarePlus className="size-4" aria-hidden />
              {t('chat.new')}
            </Button>
          </div>
          {crear.isError && <Alert tipo="error">{mensajeDeError(crear.error, t).texto}</Alert>}
          {convs.isError && <Alert tipo="error">{mensajeDeError(convs.error, t).texto}</Alert>}
          {convs.data?.length === 0 && <p className="text-sm text-fg-muted">{t('chat.none')}</p>}
          <ul className="space-y-1">
            {convs.data?.map((c) => (
              <li key={c.id}>
                <button
                  type="button"
                  onClick={() => elegir(c.id)}
                  aria-current={c.id === actual ? 'true' : undefined}
                  className={clsx('w-full rounded-lg px-3 py-2 text-left text-sm hover:bg-surface-2', c.id === actual && 'bg-surface-2 font-medium')}
                >
                  <span className="line-clamp-2 break-words">{c.titulo ?? t('chat.untitled')}</span>
                  <span className="mt-0.5 block text-xs text-fg-muted">
                    {fechaHora(c.actualizadaAt)}
                    {c.estado !== 'ACTIVA' && ` · ${t('chat.closed')}`}
                  </span>
                </button>
              </li>
            ))}
          </ul>
        </nav>

        <section aria-labelledby="chat-hilo" className="flex min-h-[24rem] flex-col rounded-xl border border-line bg-surface">
          <h2 id="chat-hilo" className="sr-only">{seleccionada?.titulo ?? t('chat.title')}</h2>
          {!actual ? (
            <div className="space-y-3 p-4 text-sm text-fg-muted">
              <p>{t('chat.selectOrCreate')}</p>
              <p className="font-medium text-fg">{t('chat.examplesTitle')}</p>
              <ul className="list-disc space-y-1 pl-5">
                <li>{t('chat.examples.pending')}</li>
                <li>{t('chat.examples.critical')}</li>
                <li>{t('chat.examples.summary')}</li>
              </ul>
            </div>
          ) : (
            <>
              <div className="flex-1 space-y-4 overflow-y-auto p-4" aria-live="polite" aria-busy={preguntar.isPending || undefined}>
                {mensajes.isError && <Alert tipo="error">{mensajeDeError(mensajes.error, t).texto}</Alert>}
                {mensajes.data?.length === 0 && <p className="text-sm text-fg-muted">{t('chat.empty')}</p>}
                {mensajes.data?.map((m) => <Burbuja key={m.id} m={m} puedeAbrir={tienePermiso('INCIDENTES_LEER')} />)}
                {preguntar.isPending && <p className="text-sm text-fg-muted">{t('chat.sending')}</p>}
                {ultima && (
                  <div className="space-y-2">
                    <p className="text-xs text-fg-muted">{ultima.generado ? t('chat.generated', { modelo: ultima.modelo }) : t('chat.fixed')}</p>
                    {ultima.advertencias.map((a) => (
                      <Alert key={a}>{t(`chat.warnings.${a}`, { defaultValue: a })}</Alert>
                    ))}
                  </div>
                )}
                {preguntar.isError && <Alert tipo="error" referencia={mensajeDeError(preguntar.error, t).referencia}>{mensajeDeError(preguntar.error, t).texto}</Alert>}
                <div ref={finRef} />
              </div>
              {cerrada ? (
                <p className="border-t border-line p-4 text-sm text-fg-muted">{t('chat.closedNote')}</p>
              ) : (
                <form onSubmit={enviar} className="space-y-2 border-t border-line p-4">
                  <label htmlFor="chat-pregunta" className="block text-sm font-medium">{t('chat.question')}</label>
                  <textarea
                    id="chat-pregunta"
                    rows={3}
                    maxLength={MAX}
                    value={texto}
                    onChange={(e) => setTexto(e.target.value)}
                    placeholder={t('chat.placeholder')}
                    className="w-full rounded-lg border border-line-strong bg-surface px-3 py-2 text-sm"
                    disabled={!!deshabilitado}
                  />
                  <div className="flex flex-wrap items-center justify-between gap-2">
                    <span className="text-xs text-fg-muted" aria-live="polite">{texto.length}/{MAX}</span>
                    <div className="flex gap-2">
                      <Button type="button" variante="ghost" onClick={() => cerrar.mutate()} cargando={cerrar.isPending}>{t('chat.close')}</Button>
                      <Button type="submit" cargando={preguntar.isPending} disabled={!texto.trim() || !!deshabilitado}>{t('chat.send')}</Button>
                    </div>
                  </div>
                </form>
              )}
            </>
          )}
        </section>
      </div>
    </div>
  )
}

function Burbuja({ m, puedeAbrir }: { m: MensajeChat; puedeAbrir: boolean }) {
  const { t } = useTranslation()
  const usuario = m.rol === 'USUARIO'
  const Icono = usuario ? User : Bot
  return (
    <article className={clsx('flex gap-3', usuario && 'flex-row-reverse')}>
      <Icono className="mt-1 size-5 shrink-0 text-fg-muted" aria-hidden />
      <div className={clsx('max-w-[85%] rounded-xl border px-3.5 py-2.5 text-sm', usuario ? 'border-line bg-surface-2' : 'border-line bg-surface')}>
        <p className="mb-1 text-xs font-medium text-fg-muted">
          {usuario ? t('chat.you') : t('chat.assistant')} · {fechaHora(m.creadaAt)}
        </p>
        {m.oculto ? <p className="italic text-fg-muted">{t('chat.hidden')}</p> : <p className="whitespace-pre-wrap break-words">{m.contenido}</p>}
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
