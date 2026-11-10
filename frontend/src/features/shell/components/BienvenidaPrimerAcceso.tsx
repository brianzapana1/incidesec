import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { Link } from 'react-router-dom'
import { useAuth } from '@/features/auth/state/authContext'
import { useFactores } from '@/features/mfa/hooks/useFactores'
import { Button } from '@/shared/ui/Button'

/**
 * Bienvenida breve dentro del inicio, solo en el primer acceso (el backend lo indica con `primerAcceso`: un unico LOGIN_EXITOSO).
 * Se puede omitir. Ofrece activar el segundo factor solo si la politica y el despliegue lo permiten y aun no hay un factor activo.
 * Omitirla vale solo para esta sesion (estado del componente, sin storage): recargar la pagina durante el primer acceso la vuelve a mostrar.
 */
export function BienvenidaPrimerAcceso() {
  const { t } = useTranslation()
  const { perfil } = useAuth()
  const [omitida, setOmitida] = useState(false)
  const factores = useFactores()
  if (!perfil?.primerAcceso || omitida) return null

  const f = factores.data
  const sinFactor = !!f && !f.factores.some((x) => x.estado === 'ACTIVO')
  const puedeActivar = !!f && sinFactor && ((f.permitidos.totp && f.disponibles.totp) || (f.permitidos.correo && f.disponibles.correo))

  return (
    <section aria-labelledby="bienvenida" className="rounded-xl border border-line bg-surface-2 p-5">
      <h2 id="bienvenida" className="font-semibold">{t('shell.firstAccess.title')}</h2>
      <p className="mt-1 text-sm text-fg-muted">{t('shell.firstAccess.text')}</p>
      {puedeActivar && <p className="mt-2 text-sm text-fg-muted">{t('shell.firstAccess.mfaOffer')}</p>}
      <div className="mt-4 flex flex-wrap gap-2">
        {puedeActivar && <Link to="/cuenta/seguridad" className="inline-flex items-center rounded-lg bg-brand px-3 py-2 text-sm font-medium text-brand-fg hover:brightness-110">{t('shell.firstAccess.setup')}</Link>}
        <Button type="button" variante="secondary" onClick={() => setOmitida(true)}>{t('shell.firstAccess.skip')}</Button>
      </div>
    </section>
  )
}
