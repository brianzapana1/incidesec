import { useId, useState } from 'react'
import { useTranslation } from 'react-i18next'
import { NexoIcono } from '@/features/ia/components/NexoIcono'

// eslint-disable-next-line react-refresh/only-export-components -- lista usada por la prueba
export const CAMPOS_AYUDA = ['accion', 'ia', 'iaNiveles', 'remitentes', 'destinos', 'spf', 'dkim', 'dmarc', 'resultadoAuth', 'avanzada', 'prioridad', 'simbolos', 'condiciones', 'publicar', 'sincronizacion'] as const
export type CampoAyuda = (typeof CAMPOS_AYUDA)[number]
const PARTES = ['what', 'how', 'on', 'off', 'effect', 'limits', 'example'] as const

/**
 * Ayuda de Nexo para UN campo del formulario de politicas. Es texto revisado contra el comportamiento real del motor (sin consultar al modelo): no abre ninguna conversacion, no
 * envia datos del formulario y funciona sin conexion con Nexo. Cada ayuda explica que significa, como funciona, que pasa al seleccionarlo y al dejarlo sin seleccionar, su efecto,
 * sus limites y un ejemplo.
 */
export function AyudaCampo({ campo }: { campo: CampoAyuda }) {
  const { t } = useTranslation()
  const [abierto, setAbierto] = useState(false)
  const id = useId()
  const titulo = t(`sources.fieldHelp.${campo}.title`)
  return (
    <span className="inline-flex flex-col align-middle">
      <button type="button" aria-expanded={abierto} aria-controls={id} aria-label={t('sources.fieldHelp.open', { campo: titulo })} title={t('sources.fieldHelp.hint')}
        onClick={() => setAbierto((v) => !v)} className="inline-flex size-6 items-center justify-center rounded-full border border-line-strong text-brand hover:bg-surface-2 focus-visible:outline-2">
        <NexoIcono className="size-4" />
      </button>
      {abierto && (
        <div id={id} role="note" className="mt-2 w-[min(32rem,85vw)] space-y-1.5 rounded-lg border border-line bg-surface-2 p-3 text-left text-xs font-normal text-fg">
          <p className="flex items-center justify-between gap-2 text-sm font-semibold">{titulo}
            <button type="button" onClick={() => setAbierto(false)} className="rounded px-1 text-fg-muted hover:bg-surface" aria-label={t('sources.fieldHelp.close')}>×</button>
          </p>
          <dl className="space-y-1.5">
            {PARTES.map((p) => (
              <div key={p}><dt className="font-semibold">{t(`sources.fieldHelp.parts.${p}`)}</dt><dd className="text-fg-muted">{t(`sources.fieldHelp.${campo}.${p}`)}</dd></div>
            ))}
          </dl>
        </div>
      )}
    </span>
  )
}
