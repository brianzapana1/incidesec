import { Globe } from 'lucide-react'
import { useTranslation } from 'react-i18next'
import { cambiarIdioma } from '@/i18n'
import { IDIOMAS, type Idioma } from '@/i18n/types'
import { MenuSelector } from './MenuSelector'

/** ES / EN sin recarga: cambia i18n en memoria; formularios, sesion y consultas no se tocan. */
export function LanguageSwitcher() {
  const { t, i18n } = useTranslation()
  // Los nombres de idioma van en su propio idioma ("Espanol", "English"), no traducidos.
  const opciones = IDIOMAS.map((l: Idioma) => ({ valor: l, lang: l, etiqueta: l === 'es' ? t('prefs.spanish') : t('prefs.english') }))
  return (
    <MenuSelector
      nombre={t('prefs.language')}
      icono={Globe}
      valor={(i18n.language === 'en' ? 'en' : 'es') as Idioma}
      opciones={opciones}
      alElegir={(l) => void cambiarIdioma(l)}
      ancho="w-[8.5rem]"
    />
  )
}
