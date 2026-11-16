import { Bell } from 'lucide-react'
import { useTranslation } from 'react-i18next'
import { Link } from 'react-router-dom'
import { useConteoNotificaciones } from '../hooks/useNotificaciones'

/** Acceso a las notificaciones propias con el numero de no leidas. El conteo lo calcula el servidor con la sesion. */
export function Campana() {
  const { t } = useTranslation()
  const n = useConteoNotificaciones().data?.noLeidas ?? 0
  const etiqueta = n > 0 ? t('notif.bellUnread', { count: n }) : t('notif.bell')
  return (
    <Link to="/notificaciones" aria-label={etiqueta} title={etiqueta} className="relative grid size-9 shrink-0 place-items-center rounded-md text-fg-muted hover:bg-surface-2 hover:text-fg">
      <Bell className="size-5" aria-hidden />
      {n > 0 && (
        <span aria-hidden className="absolute -right-0.5 -top-0.5 grid h-4 min-w-4 place-items-center rounded-full bg-brand px-1 text-[0.625rem] font-semibold text-brand-fg">
          {n > 99 ? '99+' : n}
        </span>
      )}
    </Link>
  )
}
