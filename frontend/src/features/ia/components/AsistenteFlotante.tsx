import { Bot, Maximize2, X } from 'lucide-react'
import { useId, useRef, useState, type KeyboardEvent } from 'react'
import { useTranslation } from 'react-i18next'
import { Link, useLocation } from 'react-router-dom'
import { useAuth } from '@/features/auth/state/authContext'
import { mensajeDeError } from '@/shared/lib/errores'
import { Alert } from '@/shared/ui/Alert'
import { Button } from '@/shared/ui/Button'
import { useConversaciones, useCrearConversacion, useEstadoChat } from '../hooks/useChat'
import { HiloChat } from './HiloChat'

/**
 * Acceso rapido al asistente desde cualquier pantalla autenticada (se monta en AppLayout, que solo existe con sesion).
 * Sin IA_USAR + INCIDENTES_LEER no se renderiza nada (y el backend lo rechazaria igual). Reutiliza HiloChat y los mismos hooks que
 * /asistente: no hay otra logica ni almacenamiento. Se abre la conversacion ACTIVA mas reciente; crear una nueva es una accion explicita.
 * Animacion CSS corta (.panel-in) que la regla global de prefers-reduced-motion anula. Escape cierra y devuelve el foco al boton.
 */
export function AsistenteFlotante() {
  const { tienePermiso } = useAuth()
  const { pathname } = useLocation()
  if (!tienePermiso('IA_USAR') || !tienePermiso('INCIDENTES_LEER') || pathname.startsWith('/asistente')) return null
  return <Panel />
}

function Panel() {
  const { t } = useTranslation()
  const [abierto, setAbierto] = useState(false)
  const [elegida, setElegida] = useState<string | null>(null)
  const botonRef = useRef<HTMLButtonElement>(null)
  const idPanel = useId()
  const idTitulo = useId()
  const estado = useEstadoChat()
  const convs = useConversaciones(abierto)
  const crear = useCrearConversacion()
  const activa = convs.data?.find((c) => c.id === elegida) ?? convs.data?.find((c) => c.estado === 'ACTIVA')
  const deshabilitado = !!estado.data && !estado.data.habilitado

  const cerrar = () => {
    setAbierto(false)
    botonRef.current?.focus()
  }
  const alTeclear = (e: KeyboardEvent) => {
    if (e.key === 'Escape') {
      e.stopPropagation()
      cerrar()
    }
  }
  const nueva = () => crear.mutate(undefined, { onSuccess: (c) => setElegida(c.id) })

  return (
    // Escape en el contenedor (panel + boton): cierra aunque el foco siga en el boton mientras carga la conversacion.
    <div className="fixed bottom-4 right-4 z-40 flex flex-col items-end gap-3 print:hidden" onKeyDown={abierto ? alTeclear : undefined}>
      {abierto && (
        <section
          id={idPanel}
          role="dialog"
          aria-modal="false"
          aria-labelledby={idTitulo}
          className="panel-in flex w-[min(24rem,calc(100vw-2rem))] flex-col overflow-hidden rounded-xl border border-line bg-surface shadow-xl"
        >
          <header className="flex items-start justify-between gap-2 border-b border-line px-4 py-3">
            <div className="min-w-0">
              <h2 id={idTitulo} className="text-sm font-semibold">{t('chat.floating.title')}</h2>
              <p className="text-xs text-fg-muted">
                {estado.data?.habilitado ? t('chat.floating.active', { modelo: estado.data.modelo }) : t('chat.floating.inactive')}
              </p>
            </div>
            <div className="flex shrink-0 gap-1">
              <Link
                to={activa ? `/asistente?c=${encodeURIComponent(activa.id)}` : '/asistente'}
                onClick={() => setAbierto(false)}
                className="inline-flex size-8 items-center justify-center rounded-lg text-fg-muted hover:bg-surface-2 hover:text-fg"
                aria-label={t('chat.floating.full')}
                title={t('chat.floating.full')}
              >
                <Maximize2 className="size-4" aria-hidden />
              </Link>
              <button type="button" onClick={cerrar} aria-label={t('chat.floating.close')}
                className="inline-flex size-8 items-center justify-center rounded-lg text-fg-muted hover:bg-surface-2 hover:text-fg">
                <X className="size-4" aria-hidden />
              </button>
            </div>
          </header>
          {estado.isError && <div className="p-4"><Alert tipo="error">{mensajeDeError(estado.error, t).texto}</Alert></div>}
          {deshabilitado && <div className="p-4"><Alert>{t('chat.disabled')}</Alert></div>}
          {convs.isError && <div className="p-4"><Alert tipo="error">{mensajeDeError(convs.error, t).texto}</Alert></div>}
          {crear.isError && <div className="p-4"><Alert tipo="error">{mensajeDeError(crear.error, t).texto}</Alert></div>}
          {!deshabilitado && convs.isSuccess && !activa && (
            <div className="space-y-3 p-4 text-sm">
              <p className="text-fg-muted">{t('chat.floating.none')}</p>
              <Button onClick={nueva} cargando={crear.isPending}>{t('chat.floating.start')}</Button>
            </div>
          )}
          {activa && <HiloChat key={activa.id} conversacionId={activa.id} cerrada={activa.estado !== 'ACTIVA'} deshabilitado={deshabilitado} compacto autoFocus />}
        </section>
      )}
      <button
        ref={botonRef}
        type="button"
        onClick={() => (abierto ? cerrar() : setAbierto(true))}
        aria-expanded={abierto}
        aria-controls={abierto ? idPanel : undefined}
        aria-label={abierto ? t('chat.floating.close') : t('chat.floating.open')}
        title={abierto ? t('chat.floating.close') : t('chat.floating.open')}
        className="inline-flex size-12 items-center justify-center rounded-full bg-brand text-brand-fg shadow-lg transition hover:brightness-110 focus-visible:outline focus-visible:outline-2 focus-visible:outline-offset-2 motion-reduce:transition-none"
      >
        {abierto ? <X className="size-5" aria-hidden /> : <Bot className="size-5" aria-hidden />}
      </button>
    </div>
  )
}
