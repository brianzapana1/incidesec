import { useTranslation } from 'react-i18next'
import { Link } from 'react-router-dom'
import { useAuth } from '@/features/auth/state/authContext'
import { Alert } from '@/shared/ui/Alert'
import { BienvenidaPrimerAcceso } from '../components/BienvenidaPrimerAcceso'
import { MODULOS_PENDIENTES, NAVEGACION } from '../navigation'

/** Inicio: solo datos reales de la sesion (GET /api/auth/me). No hay indicadores hasta que exista el modulo de reportes. */
export default function HomePage() {
  const { t } = useTranslation()
  const { perfil, tienePermiso } = useAuth()
  if (!perfil) return null

  return (
    <div className="space-y-8">
      <div>
        <h1 className="text-2xl font-semibold tracking-tight">{t('shell.welcome', { name: perfil.nombre })}</h1>
        <p className="mt-1 text-fg-muted">{t('shell.welcomeText')}</p>
      </div>

      <BienvenidaPrimerAcceso />

      {perfil.permisos.length === 0 && <Alert tipo="info">{t('shell.noPermissions')}</Alert>}

      <div className="grid gap-6 lg:grid-cols-2">
        <section aria-labelledby="sesion" className="rounded-xl border border-line bg-surface p-5">
          <h2 id="sesion" className="font-semibold">{t('shell.sessionCard')}</h2>
          <dl className="mt-4 space-y-3 text-sm">
            <Fila etiqueta={t('shell.organization')} valor={perfil.organizacion} />
            <Fila etiqueta={t('auth.email')} valor={perfil.correo} />
            <Fila etiqueta={t('shell.roles')} valor={perfil.roles.join(', ') || t('common.none')} />
            <div>
              <dt className="text-fg-muted">{t('shell.permissions')} ({perfil.permisos.length})</dt>
              <dd className="mt-1.5 flex flex-wrap gap-1.5">
                {perfil.permisos.map((p) => (
                  <code key={p} className="rounded bg-surface-2 px-1.5 py-0.5 font-mono text-xs">{p}</code>
                ))}
              </dd>
            </div>
          </dl>
        </section>

        <section aria-labelledby="modulos" className="rounded-xl border border-line bg-surface p-5">
          <h2 id="modulos" className="font-semibold">{t('shell.moduleStatus')}</h2>
          <ul className="mt-4 divide-y divide-line text-sm">
            {NAVEGACION.filter((i) => i.clave !== 'dashboard').map((i) => {
              const acceso = !i.permiso || tienePermiso(i.permiso)
              return (
                <li key={i.clave} className="flex items-center justify-between gap-3 py-2.5">
                  {acceso && i.implementado ? <Link to={i.ruta} className="font-medium text-accent hover:underline">{t(`nav.${i.clave}`)}</Link> : <span>{t(`nav.${i.clave}`)}</span>}
                  <Estado texto={!acceso ? t('shell.noAccess') : i.implementado ? t('shell.available') : t('shell.inDevelopment')} ok={acceso && i.implementado} />
                </li>
              )
            })}
            {MODULOS_PENDIENTES.map((m) => (
              <li key={m.clave} className="flex items-center justify-between gap-3 py-2.5">
                <span>{t(`nav.${m.clave}`)}</span>
                <Estado texto={t('shell.inDevelopment')} ok={false} />
              </li>
            ))}
          </ul>
        </section>
      </div>
    </div>
  )
}

function Fila({ etiqueta, valor }: { etiqueta: string; valor: string }) {
  return (
    <div>
      <dt className="text-fg-muted">{etiqueta}</dt>
      <dd className="font-medium">{valor}</dd>
    </div>
  )
}

function Estado({ texto, ok }: { texto: string; ok: boolean }) {
  return <span className={ok ? 'text-ok' : 'text-fg-muted'}>{texto}</span>
}
