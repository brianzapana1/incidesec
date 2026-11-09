import { Hammer } from 'lucide-react'
import { useTranslation } from 'react-i18next'

/** Marcador honesto de un modulo cuya pantalla aun no existe: no simula datos ni capacidades. */
export default function ComingSoonPage({ clave }: { clave: string }) {
  const { t } = useTranslation()
  return (
    <div className="mx-auto max-w-md py-20 text-center">
      <Hammer className="mx-auto size-10 text-fg-muted" aria-hidden />
      <h1 className="mt-4 text-2xl font-semibold tracking-tight">{t(`nav.${clave}`)}</h1>
      <p className="mt-1 font-medium">{t('shell.comingSoonTitle')}</p>
      <p className="mt-2 text-fg-muted">{t('shell.comingSoonText')}</p>
    </div>
  )
}
