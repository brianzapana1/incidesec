import { Download, ExternalLink, FileText } from 'lucide-react'
import { useTranslation } from 'react-i18next'

/** Archivos reales servidos desde frontend/public/manuales (se publican con la aplicacion; sin recursos externos). */
const MANUALES = [
  { clave: 'smtp', archivo: 'manual-smtp-incidesec' },
  { clave: 'wazuh', archivo: 'manual-wazuh-incidesec' },
] as const

/** Accesos a las dos guias completas de instalacion e integracion: ver en una pestana nueva o descargar el PDF. */
export function ManualesIntegracion() {
  const { t } = useTranslation()
  return (
    <section aria-labelledby="fu-manuales" className="space-y-3 rounded-xl border border-line bg-surface p-5 text-sm">
      <div>
        <h2 id="fu-manuales" className="text-base font-semibold">{t('sources.manuals.title')}</h2>
        <p className="mt-1 text-fg-muted">{t('sources.manuals.intro')}</p>
      </div>
      <ul className="grid gap-3 md:grid-cols-2">
        {MANUALES.map(({ clave, archivo }) => (
          <li key={clave} className="space-y-3 rounded-lg border border-line p-4">
            <h3 className="flex items-center gap-2 font-medium"><FileText className="size-4 text-brand" aria-hidden />{t(`sources.manuals.${clave}.title`)}</h3>
            <p className="text-fg-muted">{t(`sources.manuals.${clave}.text`)}</p>
            <div className="flex flex-wrap gap-2">
              <a href={`/manuales/${archivo}.html`} target="_blank" rel="noopener noreferrer"
                className="inline-flex h-9 items-center gap-2 rounded-lg bg-brand px-3 text-sm font-semibold text-brand-fg hover:brightness-110">
                <ExternalLink className="size-4" aria-hidden />{t('sources.manuals.view')}<span className="sr-only"> — {t(`sources.manuals.${clave}.title`)}</span>
              </a>
              <a href={`/manuales/${archivo}.pdf`} download
                className="inline-flex h-9 items-center gap-2 rounded-lg border border-line-strong bg-surface px-3 text-sm font-semibold hover:bg-surface-2">
                <Download className="size-4" aria-hidden />{t('sources.manuals.pdf')}<span className="sr-only"> — {t(`sources.manuals.${clave}.title`)}</span>
              </a>
            </div>
          </li>
        ))}
      </ul>
      <p className="text-xs text-fg-muted">{t('sources.manuals.note')}</p>
    </section>
  )
}
