import { ShieldAlert } from 'lucide-react'
import { useTranslation } from 'react-i18next'
import { Link } from 'react-router-dom'

export default function ForbiddenPage() {
  const { t } = useTranslation()
  return (
    <div className="mx-auto max-w-md py-20 text-center">
      <ShieldAlert className="mx-auto size-10 text-warn" aria-hidden />
      <h1 className="mt-4 text-2xl font-semibold tracking-tight">{t('pages.forbiddenTitle')}</h1>
      <p className="mt-2 text-fg-muted">{t('pages.forbiddenText')}</p>
      <Link to="/" className="mt-6 inline-block text-accent hover:underline">
        {t('pages.goHome')}
      </Link>
    </div>
  )
}
