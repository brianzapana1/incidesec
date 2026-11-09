import { useTranslation } from 'react-i18next'

/** Marca de IncideSec: un escudo hecho de tres trazos que se encadenan (registro -> evaluacion -> cierre). */
export function Logo({ className = 'size-8' }: { className?: string }) {
  return (
    <svg viewBox="0 0 32 32" className={className} aria-hidden fill="none" stroke="currentColor" strokeWidth="2.2" strokeLinecap="round" strokeLinejoin="round">
      <path d="M16 3 5 7v8c0 7 4.6 11.8 11 14 6.4-2.2 11-7 11-14V7L16 3Z" />
      <path d="M11 15.5 14.5 19 21.5 11.5" />
    </svg>
  )
}

/** `reducida`: solo el escudo (barra lateral contraida); el nombre sigue disponible para lectores de pantalla. */
export function Marca({ reducida = false }: { reducida?: boolean }) {
  const { t } = useTranslation()
  return (
    <span className="inline-flex items-center gap-2.5 font-semibold tracking-tight">
      <Logo className="size-7 shrink-0 text-brand" />
      <span className={reducida ? 'sr-only' : 'text-lg'}>{t('app.name')}</span>
    </span>
  )
}
