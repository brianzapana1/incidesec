import clsx from 'clsx'
import { MessageSquarePlus } from 'lucide-react'
import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { useSearchParams } from 'react-router-dom'
import { fechaHora } from '@/shared/lib/format'
import { mensajeDeError } from '@/shared/lib/errores'
import { Alert } from '@/shared/ui/Alert'
import { Button } from '@/shared/ui/Button'
import { HiloChat } from '../components/HiloChat'
import { NexoIcono } from '../components/NexoIcono'
import { useCerrarConversacion, useConversaciones, useEstadoChat } from '../hooks/useChat'

const PAGINA = { tipo: 'ASISTENTE' } as const

/**
 * Nexo (LLM + RAG). Solo muestra lo que devuelve ChatController: el backend decide que datos ve el modelo.
 * La conversacion seleccionada vive en la URL (?c=), nunca en el almacenamiento del navegador. "Nueva conversacion" no crea nada en el
 * servidor hasta la primera pregunta. Altura acotada al viewport: historial y mensajes tienen su propio scroll y el campo queda visible.
 */
export default function ChatPage() {
  const { t } = useTranslation()
  const [params, setParams] = useSearchParams()
  const actual = params.get('c')
  const nueva = params.get('nueva') !== null
  const estado = useEstadoChat()
  const convs = useConversaciones()
  const cerrar = useCerrarConversacion(actual)
  const seleccionada = convs.data?.find((c) => c.id === actual)
  const cerrada = seleccionada !== undefined && seleccionada.estado !== 'ACTIVA'
  const deshabilitado = !!estado.data && !estado.data.habilitado

  const elegir = (id: string) => setParams({ c: id })
  // La conversacion nueva se crea al enviar la primera pregunta: el hilo conserva su clave para no abortar esa primera respuesta.
  const [nuevas, setNuevas] = useState(0)
  const [creadaAqui, setCreadaAqui] = useState<string | null>(null)
  const clave = actual && actual !== creadaAqui ? actual : `nueva-${nuevas}`
  const empezar = () => {
    setCreadaAqui(null)
    setNuevas((n) => n + 1)
    setParams({ nueva: '' })
  }
  const alCrear = (id: string) => {
    setCreadaAqui(id)
    elegir(id)
  }

  return (
    // 8rem = cabecera (4rem) + relleno vertical del <main> (2 x 2rem): la pagina no crece con la conversacion.
    <div className="flex h-[calc(100dvh-8rem)] min-h-[28rem] flex-col gap-3 sm:gap-4">
      <header className="flex shrink-0 items-start gap-3">
        <NexoIcono className="mt-1 size-8 shrink-0 text-brand" />
        <div className="min-w-0">
          <h1 className="text-2xl font-semibold tracking-tight">{t('chat.title')}</h1>
          <p className="mt-1 hidden text-sm text-fg-muted sm:block">{t('chat.subtitle')}</p>
        </div>
      </header>

      {estado.isError && <Alert tipo="error">{mensajeDeError(estado.error, t).texto}</Alert>}
      {deshabilitado && <Alert>{t('chat.disabled')}</Alert>}
      {estado.data?.habilitado && <p className="line-clamp-2 shrink-0 text-xs text-fg-muted sm:line-clamp-none">{t('chat.model')} {t('chat.caution')} {t('chat.audit')}</p>}

      <div className="grid min-h-0 flex-1 grid-rows-[auto_minmax(0,1fr)] gap-4 lg:grid-cols-[18rem_minmax(0,1fr)] lg:grid-rows-1">
        <nav aria-labelledby="chat-convs" className="flex max-h-32 min-h-0 flex-col gap-2 sm:max-h-48 sm:gap-3 rounded-xl border border-line bg-surface p-3 lg:max-h-none">
          <div className="flex shrink-0 items-center justify-between gap-2">
            <h2 id="chat-convs" className="text-sm font-semibold">{t('chat.conversations')}</h2>
            <Button variante="secondary" className="h-9 px-3" onClick={empezar} disabled={deshabilitado}>
              <MessageSquarePlus className="size-4" aria-hidden />
              {t('chat.new')}
            </Button>
          </div>
          {convs.isError && <Alert tipo="error">{mensajeDeError(convs.error, t).texto}</Alert>}
          {convs.data?.length === 0 && <p className="text-sm text-fg-muted">{t('chat.none')}</p>}
          <ul className="min-h-0 flex-1 space-y-1 overflow-y-auto">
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

        <section aria-labelledby="chat-hilo" className="flex min-h-0 flex-col overflow-hidden rounded-xl border border-line bg-surface">
          <h2 id="chat-hilo" className="sr-only">{seleccionada?.titulo ?? t('chat.title')}</h2>
          {actual || nueva ? (
            // key: al cambiar de conversacion se reinicia el estado del hilo (texto, ultima respuesta, error) y se aborta lo que estuviera en curso
            <HiloChat key={clave} conversacionId={actual} onCreada={alCrear} cerrada={cerrada} deshabilitado={deshabilitado} pagina={PAGINA}
              onCerrar={actual ? () => cerrar.mutate() : undefined} cerrando={cerrar.isPending} preguntaInicial={!actual ? params.get('q') ?? undefined : undefined} />
          ) : (
            <div className="space-y-3 overflow-y-auto p-4 text-sm text-fg-muted">
              <p>{t('chat.selectOrCreate')}</p>
              <p className="font-medium text-fg">{t('chat.examplesTitle')}</p>
              <ul className="list-disc space-y-1 pl-5">
                <li>{t('chat.examples.pending')}</li>
                <li>{t('chat.examples.critical')}</li>
                <li>{t('chat.examples.summary')}</li>
              </ul>
            </div>
          )}
        </section>
      </div>
    </div>
  )
}
