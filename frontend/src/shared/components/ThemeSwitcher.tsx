import { Moon, Sun } from 'lucide-react'
import { useTranslation } from 'react-i18next'
import { useTheme, type PreferenciaTema } from '@/shared/theme/themeContext'
import { MenuSelector } from './MenuSelector'

export function ThemeSwitcher() {
  const { t } = useTranslation()
  const { preferencia, setPreferencia } = useTheme()
  const opciones: { valor: PreferenciaTema; etiqueta: string }[] = [
    { valor: 'light', etiqueta: t('prefs.themeLight') },
    { valor: 'dark', etiqueta: t('prefs.themeDark') },
  ]
  return (
    <MenuSelector nombre={t('prefs.theme')} icono={preferencia === 'dark' ? Moon : Sun} valor={preferencia} opciones={opciones} alElegir={setPreferencia} ancho="w-[8rem]" />
  )
}
