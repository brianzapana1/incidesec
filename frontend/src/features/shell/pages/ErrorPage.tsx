import { TriangleAlert } from 'lucide-react'
import { useTranslation } from 'react-i18next'

/** errorElement de las rutas: un fallo de render muestra esto en lugar de dejar la pantalla en blanco. */
export default function ErrorPage() {
  const { t } = useTranslation()
  return (
    <div role="alert" className="mx-auto max-w-md px-6 py-24 text-center">
      <TriangleAlert className="mx-auto size-10 text-danger" aria-hidden />
      <h1 className="mt-4 text-2xl font-semibold tracking-tight">{t('pages.errorTitle')}</h1>
      <p className="mt-2 text-fg-muted">{t('pages.errorText')}</p>
    </div>
  )
}
