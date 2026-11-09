import clsx from 'clsx'
import { LogOut, Menu, X } from 'lucide-react'
import { useEffect, useState } from 'react'
import { useTranslation } from 'react-i18next'
import { NavLink, Outlet, useNavigate } from 'react-router-dom'
import { useAuth } from '@/features/auth/state/authContext'
import { NAVEGACION, type ItemNav } from '@/features/shell/navigation'
import { LanguageSwitcher } from '@/shared/components/LanguageSwitcher'
import { Marca } from '@/shared/components/Logo'
import { ThemeSwitcher } from '@/shared/components/ThemeSwitcher'
import { Button } from '@/shared/ui/Button'

export default function AppLayout() {
  const { t } = useTranslation()
  const { perfil, tienePermiso, cerrarSesion } = useAuth()
  const navigate = useNavigate()
  const [abierto, setAbierto] = useState(false)
  const [saliendo, setSaliendo] = useState(false)

  // El menu movil se cierra con Escape y al elegir un enlace (onClick de cada Enlace).
  useEffect(() => {
    if (!abierto) return
    const alTeclear = (e: KeyboardEvent) => e.key === 'Escape' && setAbierto(false)
    window.addEventListener('keydown', alTeclear)
    return () => window.removeEventListener('keydown', alTeclear)
  }, [abierto])

  const visibles = NAVEGACION.filter((i) => !i.permiso || tienePermiso(i.permiso))
  const salir = async () => {
    setSaliendo(true)
    await cerrarSesion()
    navigate('/login', { replace: true })
  }

  const menu = (
    <nav aria-label={t('nav.main')} className="flex-1 space-y-6 overflow-y-auto px-3 py-4">
      {(['operacion', 'administracion'] as const).map((seccion) => {
        const items = visibles.filter((i) => i.seccion === seccion)
        if (items.length === 0) return null
        return (
          <div key={seccion}>
            <p className="px-3 pb-1.5 text-xs text-fg-muted">{t(seccion === 'operacion' ? 'nav.sectionOperation' : 'nav.sectionAdmin')}</p>
            <ul className="space-y-0.5">{items.map((i) => <Enlace key={i.ruta} item={i} alElegir={() => setAbierto(false)} />)}</ul>
          </div>
        )
      })}
    </nav>
  )

  return (
    <div className="min-h-dvh lg:grid lg:grid-cols-[16rem_1fr]">
      <a href="#contenido" className="sr-only-focusable left-3 top-3 z-50 rounded bg-surface px-3 py-2 shadow">{t('nav.skip')}</a>

      <aside className="hidden border-r border-line bg-surface lg:sticky lg:top-0 lg:flex lg:h-dvh lg:flex-col">
        <div className="flex h-16 items-center px-6"><Marca /></div>
        {menu}
      </aside>

      {abierto && (
        <div className="fixed inset-0 z-40 lg:hidden">
          <div className="absolute inset-0 bg-black/50" onClick={() => setAbierto(false)} aria-hidden />
          <div className="relative flex h-full w-72 max-w-[85%] flex-col bg-surface shadow-xl">
            <div className="flex h-16 items-center justify-between px-5">
              <Marca />
              <button type="button" onClick={() => setAbierto(false)} aria-label={t('nav.closeMenu')} className="grid size-9 place-items-center rounded-md text-fg-muted hover:bg-surface-2">
                <X className="size-5" aria-hidden />
              </button>
            </div>
            {menu}
          </div>
        </div>
      )}

      <div className="flex min-w-0 flex-col">
        <header className="sticky top-0 z-30 flex h-16 items-center gap-3 border-b border-line bg-bg/90 px-4 backdrop-blur sm:px-6">
          <button type="button" onClick={() => setAbierto(true)} aria-label={t('nav.open')} aria-expanded={abierto} className="grid size-9 place-items-center rounded-md text-fg-muted hover:bg-surface-2 lg:hidden">
            <Menu className="size-5" aria-hidden />
          </button>
          <div className="min-w-0 flex-1">
            <p className="truncate text-sm font-semibold">{perfil?.organizacion}</p>
            <p className="truncate text-xs text-fg-muted">{perfil?.nombre} · {perfil?.correo}</p>
          </div>
          <div className="hidden shrink-0 items-center gap-2 md:flex">
            <LanguageSwitcher />
            <ThemeSwitcher />
          </div>
          <Button variante="secondary" onClick={salir} cargando={saliendo} aria-label={t('shell.logout')} className="size-9! shrink-0 px-0 sm:w-[9.5rem]!">
            <LogOut className="size-4" aria-hidden />
            <span className="hidden sm:inline">{saliendo ? t('shell.loggingOut') : t('shell.logout')}</span>
          </Button>
        </header>
        <div className="flex items-center justify-end gap-2 border-b border-line px-4 py-2 md:hidden">
          <LanguageSwitcher />
          <ThemeSwitcher />
        </div>
        <main id="contenido" tabIndex={-1} className="mx-auto w-full max-w-6xl flex-1 px-4 py-8 sm:px-6">
          <Outlet />
        </main>
      </div>
    </div>
  )
}

function Enlace({ item, alElegir }: { item: ItemNav; alElegir: () => void }) {
  const { t } = useTranslation()
  const Icono = item.icono
  return (
    <li>
      <NavLink
        to={item.ruta}
        end={item.ruta === '/'}
        onClick={alElegir}
        className={({ isActive }) =>
          clsx(
            'flex items-center gap-3 rounded-lg px-3 py-2 text-sm font-medium transition',
            isActive ? 'bg-surface-2 text-fg' : 'text-fg-muted hover:bg-surface-2 hover:text-fg',
          )
        }
      >
        <Icono className="size-4" aria-hidden />
        {t(`nav.${item.clave}`)}
      </NavLink>
    </li>
  )
}
