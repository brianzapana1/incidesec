import { SearchX } from 'lucide-react'
import { useTranslation } from 'react-i18next'
import { Link } from 'react-router-dom'

export default function NotFoundPage() {
  const { t } = useTranslation()
  return (
    <div className="mx-auto max-w-md px-6 py-24 text-center">
      <SearchX className="mx-auto size-10 text-fg-muted" aria-hidden />
      <h1 className="mt-4 text-2xl font-semibold tracking-tight">{t('pages.notFoundTitle')}</h1>
      <p className="mt-2 text-fg-muted">{t('pages.notFoundText')}</p>
      <Link to="/" className="mt-6 inline-block text-accent hover:underline">
        {t('pages.goHome')}
      </Link>
    </div>
  )
}
