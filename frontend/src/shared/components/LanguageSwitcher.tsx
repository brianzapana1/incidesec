import clsx from 'clsx'
import { useTranslation } from 'react-i18next'
import { cambiarIdioma } from '@/i18n'
import { IDIOMAS, type Idioma } from '@/i18n/types'

/** ES / EN sin recarga: cambia i18n en memoria; formularios, sesion y consultas no se tocan. */
export function LanguageSwitcher() {
  const { t, i18n } = useTranslation()
  return (
    <div role="group" aria-label={t('prefs.language')} className="inline-flex rounded-lg border border-line bg-surface p-0.5">
      {IDIOMAS.map((l: Idioma) => (
        <button
          key={l}
          type="button"
          lang={l}
          aria-pressed={i18n.language === l}
          title={l === 'es' ? t('prefs.spanish') : t('prefs.english')}
          onClick={() => void cambiarIdioma(l)}
          className={clsx(
            'h-8 rounded-md px-2.5 text-xs font-semibold transition',
            i18n.language === l ? 'bg-brand text-brand-fg' : 'text-fg-muted hover:text-fg',
          )}
        >
          {l.toUpperCase()}
        </button>
      ))}
    </div>
  )
}
