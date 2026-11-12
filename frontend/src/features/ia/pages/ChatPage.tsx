import clsx from 'clsx'
import { MessageSquarePlus } from 'lucide-react'
import { useTranslation } from 'react-i18next'
import { useSearchParams } from 'react-router-dom'
import { fechaHora } from '@/shared/lib/format'
import { mensajeDeError } from '@/shared/lib/errores'
import { Alert } from '@/shared/ui/Alert'
import { Button } from '@/shared/ui/Button'
import { HiloChat } from '../components/HiloChat'
import { useCerrarConversacion, useConversaciones, useCrearConversacion, useEstadoChat } from '../hooks/useChat'

/**
 * Asistente conversacional (LLM + RAG). Solo muestra lo que devuelve ChatController: el backend decide que datos ve el modelo.
 * La conversacion seleccionada vive en la URL (?c=), nunca en el almacenamiento del navegador.
 */
export default function ChatPage() {
  const { t } = useTranslation()
  const [params, setParams] = useSearchParams()
  const actual = params.get('c')
  const estado = useEstadoChat()
  const convs = useConversaciones()
  const crear = useCrearConversacion()
  const cerrar = useCerrarConversacion(actual)
  const seleccionada = convs.data?.find((c) => c.id === actual)
  const cerrada = seleccionada !== undefined && seleccionada.estado !== 'ACTIVA'
  const deshabilitado = !!estado.data && !estado.data.habilitado

  const elegir = (id: string) => setParams({ c: id })
  const nueva = () => crear.mutate(undefined, { onSuccess: (c) => elegir(c.id) })

  return (
    <div className="space-y-6">
      <header>
        <h1 className="text-2xl font-semibold tracking-tight">{t('chat.title')}</h1>
        <p className="mt-1 text-fg-muted">{t('chat.subtitle')}</p>
      </header>

      {estado.isError && <Alert tipo="error">{mensajeDeError(estado.error, t).texto}</Alert>}
      {deshabilitado && <Alert>{t('chat.disabled')}</Alert>}
      {estado.data?.habilitado && (
        <div className="space-y-1">
          <Alert>
            {t('chat.model')} {t('chat.caution')}
          </Alert>
          {/* fuera del Alert: este pinta su contenido dentro de un <p> y <details> no puede ir dentro de un <p> */}
          <details className="text-xs text-fg-muted">
            <summary className="cursor-pointer">{t('chat.technical')}</summary>
            <p className="mt-1">{t('chat.technicalModel', { modelo: estado.data.modelo })}</p>
          </details>
        </div>
      )}

      <div className="grid gap-4 lg:grid-cols-[18rem_1fr]">
        <nav aria-labelledby="chat-convs" className="space-y-3 rounded-xl border border-line bg-surface p-3">
          <div className="flex items-center justify-between gap-2">
            <h2 id="chat-convs" className="text-sm font-semibold">{t('chat.conversations')}</h2>
            <Button variante="secondary" className="h-9 px-3" onClick={nueva} cargando={crear.isPending} disabled={deshabilitado}>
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
            // key: al cambiar de conversacion se reinicia el estado del hilo (texto, ultima respuesta, error)
            <HiloChat key={actual} conversacionId={actual} cerrada={cerrada} deshabilitado={deshabilitado}
              onCerrar={() => cerrar.mutate()} cerrando={cerrar.isPending} />
          )}
        </section>
      </div>
    </div>
  )
}
