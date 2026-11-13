import { Maximize2, X } from 'lucide-react'
import { useId, useRef, useState, type KeyboardEvent } from 'react'
import { useTranslation } from 'react-i18next'
import { Link, useLocation } from 'react-router-dom'
import { useAuth } from '@/features/auth/state/authContext'
import { mensajeDeError } from '@/shared/lib/errores'
import { Alert } from '@/shared/ui/Alert'
import { useEstadoChat } from '../hooks/useChat'
import { usePaginaActual } from '../hooks/usePaginaActual'
import { HiloChat } from './HiloChat'
import { NexoIcono } from './NexoIcono'

/**
 * Acceso rapido a Nexo desde cualquier pantalla autenticada (se monta en AppLayout, que solo existe con sesion).
 * Sin IA_USAR + INCIDENTES_LEER no se renderiza nada (y el backend lo rechazaria igual). Reutiliza HiloChat y los mismos hooks que
 * /asistente: no hay otra logica ni almacenamiento.
 * - Cada apertura es una conversacion NUEVA (las antiguas se abren desde el historial de /asistente). La conversacion se crea en el
 *   servidor solo al enviar la primera pregunta: abrir y cerrar no deja conversaciones vacias.
 * - Cerrar el panel desmonta el hilo y aborta una respuesta en curso: nada se guarda y no aparece en otra conversacion.
 * - Cada pregunta lleva la pantalla actual (tipo, id y filtro de la URL); el servidor vuelve a consultar todo con la sesion.
 * Animaciones CSS discretas que la regla global de prefers-reduced-motion anula. Escape cierra y devuelve el foco al boton.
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
  const [sesion, setSesion] = useState(0)
  const [creada, setCreada] = useState<string | null>(null)
  const botonRef = useRef<HTMLButtonElement>(null)
  const idPanel = useId()
  const idTitulo = useId()
  const estado = useEstadoChat()
  const pagina = usePaginaActual()
  const deshabilitado = !!estado.data && !estado.data.habilitado

  const abrir = () => {
    setSesion((s) => s + 1) // nueva conversacion en cada apertura
    setCreada(null)
    setAbierto(true)
  }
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

  return (
    // Escape en el contenedor (panel + boton): cierra aunque el foco siga en el boton.
    <div className="fixed bottom-4 right-4 z-40 flex flex-col items-end gap-3 print:hidden" onKeyDown={abierto ? alTeclear : undefined}>
      {abierto && (
        <section
          id={idPanel}
          role="dialog"
          aria-modal="false"
          aria-labelledby={idTitulo}
          className="panel-in flex max-h-[calc(100dvh-6rem)] w-[min(26rem,calc(100vw-2rem))] flex-col overflow-hidden rounded-xl border border-line bg-surface shadow-xl"
        >
          <header className="flex shrink-0 items-start justify-between gap-2 border-b border-line px-4 py-3">
            <div className="flex min-w-0 items-center gap-2">
              <NexoIcono className="size-6 shrink-0 text-brand" />
              <div className="min-w-0">
                <h2 id={idTitulo} className="text-sm font-semibold">{t('chat.floating.title')}</h2>
                <p className="text-xs text-fg-muted">{estado.data?.habilitado ? t('chat.floating.active') : t('chat.floating.inactive')}</p>
              </div>
            </div>
            <div className="flex shrink-0 gap-1">
              <Link
                to={creada ? `/asistente?c=${encodeURIComponent(creada)}` : '/asistente'}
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
          {!deshabilitado && (
            <HiloChat key={sesion} conversacionId={creada} onCreada={setCreada} cerrada={false} deshabilitado={deshabilitado} pagina={pagina} compacto autoFocus />
          )}
        </section>
      )}
      <div className="group relative">
        {!abierto && (
          <span role="tooltip" id={`${idPanel}-ayuda`}
            className="pointer-events-none absolute bottom-1/2 right-full mr-3 translate-y-1/2 whitespace-nowrap rounded-lg border border-line bg-surface px-3 py-1.5 text-xs font-medium text-fg opacity-0 shadow-md transition-opacity group-hover:opacity-100 group-focus-within:opacity-100 motion-reduce:transition-none">
            {t('chat.floating.tooltip')}
          </span>
        )}
        <button
          ref={botonRef}
          type="button"
          onClick={() => (abierto ? cerrar() : abrir())}
          aria-expanded={abierto}
          aria-controls={abierto ? idPanel : undefined}
          aria-describedby={abierto ? undefined : `${idPanel}-ayuda`}
          aria-label={abierto ? t('chat.floating.close') : t('chat.floating.open')}
          className="nexo-boton relative inline-flex size-14 items-center justify-center rounded-full bg-brand text-brand-fg shadow-lg transition-transform hover:scale-105 focus-visible:outline focus-visible:outline-2 focus-visible:outline-offset-2 motion-reduce:transition-none motion-reduce:hover:scale-100"
        >
          {abierto ? <X className="size-6" aria-hidden /> : <NexoIcono className="size-7" />}
        </button>
      </div>
    </div>
  )
}
