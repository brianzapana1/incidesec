import { useTranslation } from 'react-i18next'
import { Link, useSearchParams } from 'react-router-dom'
import { fechaHora } from '@/shared/lib/format'
import { mensajeDeError } from '@/shared/lib/errores'
import { Alert } from '@/shared/ui/Alert'
import { Actualizar } from '@/shared/ui/Actualizar'
import { Button } from '@/shared/ui/Button'
import { textoDeAviso } from '../lib/plantillas'
import { TAMANO_NOTIFICACIONES, useLeerNotificacion, useLeerTodas, useNotificaciones } from '../hooks/useNotificaciones'

/** Notificaciones del usuario autenticado. Un aviso no es un incidente: enlaza a lo que una persona debe revisar. */
export default function NotificacionesPage() {
  const { t } = useTranslation()
  const [params, setParams] = useSearchParams()
  const pagina = Math.min(1000, Math.max(0, Math.trunc(Number(params.get('pagina'))) || 0))
  const { data, isPending, isError, error, refetch, isFetching, dataUpdatedAt } = useNotificaciones(pagina)
  const leer = useLeerNotificacion()
  const leerTodas = useLeerTodas()
  const paginas = data ? Math.max(1, Math.ceil(data.total / TAMANO_NOTIFICACIONES)) : 1
  const hayNoLeidas = data?.contenido.some((n) => !n.leida) ?? false
  const fallo = leer.error ?? leerTodas.error

  return (
    <div className="space-y-6">
      <div className="flex flex-wrap items-end justify-between gap-4">
        <div>
          <h1 className="text-2xl font-semibold tracking-tight">{t('notif.title')}</h1>
          <p className="mt-1 text-fg-muted">{t('notif.subtitle')}</p>
        </div>
        <div className="flex items-center gap-2">
          <Button variante="secondary" onClick={() => leerTodas.mutate(undefined)} disabled={!hayNoLeidas} cargando={leerTodas.isPending}>{t('notif.markAll')}</Button>
          <Actualizar alPulsar={() => void refetch()} cargando={isFetching} actualizadoEn={dataUpdatedAt} />
        </div>
      </div>

      {isError && (
        <div className="space-y-3">
          <Alert tipo="error" referencia={mensajeDeError(error, t).referencia}>{t('notif.loadError')} {mensajeDeError(error, t).texto}</Alert>
          <Button variante="secondary" onClick={() => void refetch()} cargando={isFetching}>{t('common.retry')}</Button>
        </div>
      )}
      {fallo && <Alert tipo="error" referencia={mensajeDeError(fallo, t).referencia}>{mensajeDeError(fallo, t).texto}</Alert>}
      {isPending && <p className="text-fg-muted" role="status">{t('common.loading')}</p>}

      {data && data.total === 0 && (
        <div className="rounded-xl border border-dashed border-line py-14 text-center">
          <p className="font-medium">{t('notif.emptyTitle')}</p>
          <p className="mt-1 text-fg-muted">{t('notif.emptyText')}</p>
        </div>
      )}

      {data && data.contenido.length > 0 && (
        <ul className="divide-y divide-line overflow-hidden rounded-xl border border-line bg-surface">
          {data.contenido.map((n) => {
            const aviso = n.titulo ? null : textoDeAviso(n, t)
            const titulo = n.titulo ?? aviso?.titulo ?? t(`notif.events.${n.subtipo ?? ''}`, { defaultValue: t('notif.untitled') })
            return (
            <li key={n.id} className="flex flex-wrap items-center gap-x-4 gap-y-2 px-4 py-3">
              <div className="min-w-0 flex-1">
                <p className={n.leida ? 'truncate text-fg-muted' : 'truncate font-semibold'}>
                  {/* El enlace lo escribe el servidor; solo se sigue si es una ruta interna. */}
                  {n.enlace && /^\/(?![/\\])/.test(n.enlace)
                    ? <Link to={n.enlace} className="text-accent hover:underline" onClick={() => { if (!n.leida) leer.mutate(n.id) }}>{titulo}</Link>
                    : titulo}
                </p>
                {aviso && <p className="text-sm text-fg" data-testid="detalle-aviso">{aviso.detalle}</p>}
                <p className="text-xs text-fg-muted">
                  {t(`notif.kinds.${n.subtipo ?? 'OTRA'}`, { defaultValue: t('notif.kinds.OTRA') })}
                  {n.prioridad && <> · {t('notif.priority')}: {t(`notif.priorities.${n.prioridad}`, { defaultValue: n.prioridad })}</>}
                  {n.equipo && <> · {t('notif.host')}: {n.equipo}</>}
                  {' · '}{fechaHora(n.creadaAt)}
                </p>
              </div>
              {n.leida
                ? <span className="text-sm text-fg-muted">{t('notif.read')}</span>
                : <Button variante="secondary" onClick={() => leer.mutate(n.id)} disabled={leer.isPending}>{t('notif.markRead')}</Button>}
            </li>
            )
          })}
        </ul>
      )}

      {data && data.total > TAMANO_NOTIFICACIONES && (
        <nav className="flex items-center justify-between" aria-label={t('notif.pagination')}>
          <Button variante="secondary" disabled={pagina === 0} onClick={() => setParams({ pagina: String(pagina - 1) })}>{t('senales.prev')}</Button>
          <span className="text-sm text-fg-muted">{t('senales.pageOf', { page: pagina + 1, total: paginas })}</span>
          <Button variante="secondary" disabled={pagina + 1 >= paginas} onClick={() => setParams({ pagina: String(pagina + 1) })}>{t('senales.next')}</Button>
        </nav>
      )}
    </div>
  )
}
