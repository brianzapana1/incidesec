import { useEffect, useId, useRef, useState } from 'react'
import { useTranslation } from 'react-i18next'
import { preguntarANexo } from '../lib/preguntarNexo'
import { NexoIcono } from './NexoIcono'

/**
 * Ayuda contextual de Nexo junto al titulo de una seccion. El popover muestra una explicacion de GLOSARIO revisada (fija, en el idioma activo): abrirlo no llama al
 * modelo. «Preguntar a Nexo» abre el asistente flotante con una pregunta sobre esta seccion y el contexto que pase la pantalla (p. ej. el titulo de la senal); solo
 * entonces se consulta a Ollama, con los datos que el usuario ya puede ver. Escape y el clic exterior lo cierran.
 */
export function AyudaNexo({ tema, contexto }: { tema: string; contexto?: string }) {
  const { t } = useTranslation()
  const [abierto, setAbierto] = useState(false)
  const raiz = useRef<HTMLSpanElement>(null)
  const id = useId()
  const titulo = t(`nexoHelp.topics.${tema}.title`)

  useEffect(() => {
    if (!abierto) return
    const fuera = (e: PointerEvent) => { if (raiz.current && !raiz.current.contains(e.target as Node)) setAbierto(false) }
    const tecla = (e: KeyboardEvent) => { if (e.key === 'Escape') setAbierto(false) }
    document.addEventListener('pointerdown', fuera)
    document.addEventListener('keydown', tecla)
    return () => { document.removeEventListener('pointerdown', fuera); document.removeEventListener('keydown', tecla) }
  }, [abierto])

  return (
    <span ref={raiz} className="relative inline-flex align-middle">
      <button type="button" aria-expanded={abierto} aria-controls={abierto ? id : undefined} aria-label={t('nexoHelp.ui.open', { tema: titulo })} title={t('nexoHelp.ui.hint')}
        onClick={() => setAbierto((a) => !a)}
        className="nexo-ayuda inline-flex size-6 items-center justify-center rounded-full border border-line bg-surface text-brand transition-transform duration-200 hover:scale-110 hover:border-brand focus-visible:outline focus-visible:outline-2 focus-visible:outline-offset-2 motion-reduce:transition-none motion-reduce:hover:scale-100">
        <NexoIcono className="size-4" />
      </button>
      {abierto && (
        <div id={id} role="dialog" aria-label={titulo} className="absolute left-0 top-full z-30 mt-2 w-72 max-w-[85vw] space-y-2 rounded-xl border border-line bg-surface p-3 text-left text-sm font-normal shadow-lg">
          <p className="flex items-center gap-1.5 font-semibold"><NexoIcono className="size-4 text-brand" />{titulo}</p>
          <p className="text-fg-muted">{t(`nexoHelp.topics.${tema}.text`)}</p>
          <p className="text-xs text-fg-muted">{t('nexoHelp.ui.note')}</p>
          <button type="button" onClick={() => { preguntarANexo(t('nexoHelp.ui.question', { tema: titulo, contexto: contexto ? ` (${contexto})` : '' })); setAbierto(false) }}
            className="inline-flex h-8 items-center rounded-lg bg-brand px-3 text-xs font-medium text-brand-fg hover:opacity-90">
            {t('nexoHelp.ui.ask')}
          </button>
        </div>
      )}
    </span>
  )
}
