import { useTranslation } from 'react-i18next'

/** Pantalla neutra mientras se restaura la sesion con GET /api/auth/me (evita el parpadeo del login). */
export function CargandoSesion() {
  const { t } = useTranslation()
  return <p data-sesion-cargando className="grid min-h-dvh place-items-center text-fg-muted" role="status">{t('common.loading')}</p>
}
