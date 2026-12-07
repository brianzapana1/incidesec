import { Maximize2, SquarePen, X } from 'lucide-react'
import { useEffect, useId, useRef, useState, type KeyboardEvent } from 'react'
import { useTranslation } from 'react-i18next'
import { Link, useLocation } from 'react-router-dom'
import { useAuth } from '@/features/auth/state/authContext'
import { mensajeDeError } from '@/shared/lib/errores'
import { Alert } from '@/shared/ui/Alert'
import { useEstadoChat } from '../hooks/useChat'
import { EVENTO_PREGUNTAR_NEXO } from '../lib/preguntarNexo'
import { TextoEscrito } from './TextoEscrito'
import { usePaginaActual } from '../hooks/usePaginaActual'
import { HiloChat } from './HiloChat'
import { NexoIcono } from './NexoIcono'

/**
 * Acceso rapido a Nexo desde cualquier pantalla autenticada (se monta en AppLayout, que solo existe con sesion).
 * Sin IA_USAR + INCIDENTES_LEER no se renderiza nada (y el backend lo rechazaria igual). Reutiliza HiloChat y los mismos hooks que
 * /asistente: no hay otra logica ni almacenamiento.
 * - Cerrar el panel NO desmonta el hilo (solo lo oculta): reabrirlo conserva la conversacion y una respuesta en curso sigue llegando. El boton
 *   "Nueva conversacion" y las sugerencias de Inicio (evento preguntarANexo) empiezan otra; la conversacion se crea en el servidor solo al enviar
 *   la primera pregunta, asi que abrir y cerrar no deja conversaciones vacias.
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
  const [encima, setEncima] = useState(false) // cursor o foco sobre el boton: solo anima la etiqueta, no consulta al modelo
  const [sesion, setSesion] = useState(0)
  const [creada, setCreada] = useState<string | null>(null)
  const [montado, setMontado] = useState(false)
  const [inicial, setInicial] = useState<string | undefined>(undefined)
  const botonRef = useRef<HTMLButtonElement>(null)
  const idPanel = useId()
  const idTitulo = useId()
  const estado = useEstadoChat()
  const pagina = usePaginaActual()
  const deshabilitado = !!estado.data && !estado.data.habilitado

  const abrir = () => {
    setMontado(true)
    setAbierto(true)
  }
  const nueva = (pregunta?: string) => {
    setSesion((s) => s + 1)
    setCreada(null)
    setInicial(pregunta)
    abrir()
  }
  // Las sugerencias de Inicio abren este panel y envian la pregunta una sola vez (sin navegar al modulo Nexo).
  useEffect(() => {
    const alPreguntar = (e: Event) => {
      const p = (e as CustomEvent<string>).detail
      if (typeof p === 'string' && p.trim()) nueva(p)
    }
    window.addEventListener(EVENTO_PREGUNTAR_NEXO, alPreguntar)
    return () => window.removeEventListener(EVENTO_PREGUNTAR_NEXO, alPreguntar)
  })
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
      {montado && (
        <section
          hidden={!abierto}
          id={idPanel}
          role="dialog"
          aria-modal="false"
          aria-labelledby={idTitulo}
          className="panel-in flex max-h-[calc(100dvh-6rem)] [&[hidden]]:hidden w-[min(26rem,calc(100vw-2rem))] flex-col overflow-hidden rounded-xl border border-line bg-surface shadow-xl"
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
              <button type="button" onClick={() => nueva()} aria-label={t('chat.floating.new')} title={t('chat.floating.new')}
                className="inline-flex size-8 items-center justify-center rounded-lg text-fg-muted hover:bg-surface-2 hover:text-fg">
                <SquarePen className="size-4" aria-hidden />
              </button>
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
            <HiloChat key={sesion} conversacionId={creada} onCreada={setCreada} cerrada={false} deshabilitado={deshabilitado} pagina={pagina} compacto autoFocus={abierto} preguntaInicial={inicial} />
          )}
        </section>
      )}
      <div className="group relative" onMouseEnter={() => setEncima(true)} onMouseLeave={() => setEncima(false)} onFocus={() => setEncima(true)} onBlur={() => setEncima(false)}>
        {!abierto && (
          <span role="tooltip" id={`${idPanel}-ayuda`}
            className="pointer-events-none absolute bottom-1/2 right-full mr-3 max-w-0 translate-y-1/2 overflow-hidden whitespace-nowrap rounded-full border border-line bg-surface px-0 py-2 text-sm font-semibold text-fg opacity-0 shadow-md transition-[max-width,opacity,padding] duration-300 ease-out group-hover:max-w-64 group-hover:px-4 group-hover:opacity-100 group-focus-within:max-w-64 group-focus-within:px-4 group-focus-within:opacity-100 motion-reduce:transition-none">
            <TextoEscrito texto={t('chat.floating.tooltip')} activo={encima} />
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
          className="nexo-boton relative inline-flex size-14 items-center justify-center rounded-full bg-brand text-brand-fg shadow-lg transition-transform duration-300 hover:scale-105 focus-visible:outline focus-visible:outline-2 focus-visible:outline-offset-2 motion-reduce:transition-none motion-reduce:hover:scale-100"
        >
          {abierto ? <X className="size-6" aria-hidden /> : <NexoIcono className="size-7" />}
        </button>
      </div>
    </div>
  )
}
