import { useTranslation } from 'react-i18next'
import { SeccionMfa } from '@/features/mfa/components/SeccionMfa'
import { CambiarPasswordForm } from '../components/CambiarPasswordForm'

export default function CuentaSeguridadPage() {
  const { t } = useTranslation()
  return (
    <div className="max-w-2xl space-y-6">
      <div>
        <h1 className="text-2xl font-semibold tracking-tight">{t('account.title')}</h1>
        <p className="mt-1 text-fg-muted">{t('account.subtitle')}</p>
      </div>
      <section aria-labelledby="acc-pass" className="space-y-4 rounded-xl border border-line bg-surface p-5">
        <h2 id="acc-pass" className="font-semibold">{t('account.changeTitle')}</h2>
        <p className="text-sm text-fg-muted">{t('account.otherSessions')}</p>
        <CambiarPasswordForm />
      </section>
      <section aria-labelledby="acc-mfa" className="space-y-3 rounded-xl border border-line bg-surface p-5">
        <h2 id="acc-mfa" className="font-semibold">{t('account.mfaTitle')}</h2>
        <p className="text-sm text-fg-muted">{t('account.mfaText')}</p>
        <SeccionMfa />
      </section>
    </div>
  )
}
