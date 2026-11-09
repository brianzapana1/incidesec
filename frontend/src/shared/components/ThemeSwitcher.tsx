import clsx from 'clsx'
import { Monitor, Moon, Sun } from 'lucide-react'
import { useTranslation } from 'react-i18next'
import { useTheme, type PreferenciaTema } from '@/shared/theme/themeContext'

const opciones: { valor: PreferenciaTema; icono: typeof Sun; clave: string }[] = [
  { valor: 'light', icono: Sun, clave: 'prefs.themeLight' },
  { valor: 'system', icono: Monitor, clave: 'prefs.themeSystem' },
  { valor: 'dark', icono: Moon, clave: 'prefs.themeDark' },
]

export function ThemeSwitcher() {
  const { t } = useTranslation()
  const { preferencia, setPreferencia } = useTheme()
  return (
    <div role="group" aria-label={t('prefs.theme')} className="inline-flex rounded-lg border border-line bg-surface p-0.5">
      {opciones.map(({ valor, icono: Icono, clave }) => (
        <button
          key={valor}
          type="button"
          aria-pressed={preferencia === valor}
          aria-label={t(clave)}
          title={t(clave)}
          onClick={() => setPreferencia(valor)}
          className={clsx(
            'grid size-8 place-items-center rounded-md transition',
            preferencia === valor ? 'bg-brand text-brand-fg' : 'text-fg-muted hover:text-fg',
          )}
        >
          <Icono className="size-4" aria-hidden />
        </button>
      ))}
    </div>
  )
}
