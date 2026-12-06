import clsx from 'clsx'
import { LogOut, Menu, UserCog, PanelLeftClose, PanelLeftOpen, X } from 'lucide-react'
import { useEffect, useRef, useState, type KeyboardEvent } from 'react'
import { useTranslation } from 'react-i18next'
import { Link, NavLink, Outlet, useNavigate } from 'react-router-dom'
import { useAuth } from '@/features/auth/state/authContext'
import { AsistenteFlotante } from '@/features/ia/components/AsistenteFlotante'
import { Campana } from '@/features/notificaciones/components/Campana'
import { LogoOrg } from '@/features/organizacion/components/LogoOrg'
import { useIdentidad } from '@/features/organizacion/hooks/useIdentidad'
import { NAVEGACION, type ItemNav } from '@/features/shell/navigation'
import { LanguageSwitcher } from '@/shared/components/LanguageSwitcher'
import { Marca } from '@/shared/components/Logo'
import { ThemeSwitcher } from '@/shared/components/ThemeSwitcher'
import { Button } from '@/shared/ui/Button'

/** Preferencia de la barra lateral: solo un booleano de interfaz (nada sensible). Storage puede fallar o estar bloqueado. */
const CLAVE_BARRA = 'incidesec.sidebar'
const leerContraida = () => {
  try {
    return localStorage.getItem(CLAVE_BARRA) === 'collapsed'
  } catch {
    return false
  }
}

export default function AppLayout() {
  const { t } = useTranslation()
  const { perfil, tienePermiso, cerrarSesion } = useAuth()
  const navigate = useNavigate()
  const [abierto, setAbierto] = useState(false)
  const [contraida, setContraida] = useState(leerContraida)
  const [saliendo, setSaliendo] = useState(false)
  // Identidad de la organizacion: aplica colores de marca (con contraste AA) y expone nombre y logo; sin configuracion = estandar.
  const identidad = useIdentidad()
  const cerrarRef = useRef<HTMLButtonElement>(null)
  const abrirRef = useRef<HTMLButtonElement>(null)
  const dialogoRef = useRef<HTMLDialogElement>(null)
  const alternar = () => {
    const nueva = !contraida
    setContraida(nueva)
    try {
      localStorage.setItem(CLAVE_BARRA, nueva ? 'collapsed' : 'expanded')
    } catch {
      /* sin storage: la preferencia dura solo la sesion */
    }
  }

  // Menu movil = <dialog> modal (APG): showModal da fondo inerte y foco contenido en navegadores; aqui se agregan
  // foco inicial, trampa de Tab (tambien para jsdom), Escape, bloqueo de scroll y retorno del foco al boton que abrio.
  useEffect(() => {
    if (!abierto) return
    const opener = abrirRef.current
    dialogoRef.current?.showModal()
    cerrarRef.current?.focus()
    const overflowPrevio = document.body.style.overflow
    document.body.style.overflow = 'hidden'
    return () => {
      document.body.style.overflow = overflowPrevio
      opener?.focus()
    }
  }, [abierto])

  const alTeclear = (e: KeyboardEvent<HTMLDialogElement>) => {
    if (e.key === 'Escape') {
      e.preventDefault()
      setAbierto(false)
    } else if (e.key === 'Tab') {
      const foco = [...e.currentTarget.querySelectorAll<HTMLElement>('a[href], button:not([disabled])')]
      const primero = foco[0]
      const ultimo = foco[foco.length - 1]
      if (e.shiftKey && document.activeElement === primero) {
        e.preventDefault()
        ultimo.focus()
      } else if (!e.shiftKey && document.activeElement === ultimo) {
        e.preventDefault()
        primero.focus()
      }
    }
  }

  // Causa real del doble scroll: los elementos `sr-only` (position:absolute) de una pantalla larga no eran descendientes posicionados del contenedor con scroll,
  // asi que su contenedor era el documento y lo alargaban (scrollHeight del html = alto del contenido). `relative` en la raiz y en la columna los contiene.
  const visibles = NAVEGACION.filter((i) => !i.permiso || tienePermiso(i.permiso))
  const salir = async () => {
    setSaliendo(true)
    await cerrarSesion()
    navigate('/login', { replace: true })
  }

  // `compacto` solo aplica a la barra de escritorio; el cajon movil siempre va expandido.
  const menu = (compacto: boolean) => (
    <nav aria-label={t('nav.main')} className={clsx('flex-1 space-y-6 overflow-y-auto py-4', compacto ? 'px-2' : 'px-3')}>
      {(['operacion', 'administracion'] as const).map((seccion) => {
        const items = visibles.filter((i) => i.seccion === seccion)
        if (items.length === 0) return null
        return (
          <div key={seccion}>
            {compacto
              ? <hr className="mx-2 mb-2 border-line" aria-hidden />
              : <p className="px-3 pb-1.5 text-xs text-fg-muted">{t(seccion === 'operacion' ? 'nav.sectionOperation' : 'nav.sectionAdmin')}</p>}
            <ul className="space-y-0.5">{items.map((i) => <Enlace key={i.ruta} item={i} compacto={compacto} alElegir={() => setAbierto(false)} />)}</ul>
          </div>
        )
      })}
    </nav>
  )

  return (
    <div className={clsx('relative min-h-dvh overflow-x-clip lg:grid lg:h-dvh lg:overflow-hidden print:block print:h-auto print:overflow-visible', contraida ? 'lg:grid-cols-[4.5rem_1fr]' : 'lg:grid-cols-[16rem_1fr]')}>
      <a href="#contenido" className="sr-only-focusable left-3 top-3 z-50 rounded bg-surface px-3 py-2 shadow">{t('nav.skip')}</a>

      <aside className="hidden print:!hidden border-r border-line bg-surface lg:flex lg:h-dvh lg:min-h-0 lg:flex-col">
        <div className={clsx('flex h-16 items-center', contraida ? 'justify-center' : 'px-6')}><Marca reducida={contraida} /></div>
        {menu(contraida)}
        <div className={clsx('border-t border-line p-2', contraida ? 'flex justify-center' : 'flex justify-end')}>
          <button
            type="button"
            onClick={alternar}
            aria-expanded={!contraida}
            aria-label={t(contraida ? 'nav.expand' : 'nav.collapse')}
            title={t(contraida ? 'nav.expand' : 'nav.collapse')}
            className="grid size-9 place-items-center rounded-md text-fg-muted hover:bg-surface-2 hover:text-fg"
          >
            {contraida ? <PanelLeftOpen className="size-5" aria-hidden /> : <PanelLeftClose className="size-5" aria-hidden />}
          </button>
        </div>
      </aside>

      {abierto && (
        <dialog
          ref={dialogoRef}
          aria-modal="true"
          aria-label={t('nav.main')}
          onKeyDown={alTeclear}
          onCancel={(e) => { e.preventDefault(); setAbierto(false) }}
          onClick={(e) => e.target === e.currentTarget && setAbierto(false)}
          className="fixed inset-0 m-0 h-dvh max-h-none w-full max-w-none bg-scrim p-0 text-fg backdrop:bg-transparent lg:hidden"
        >
          <div className="flex h-full w-72 max-w-[85%] flex-col bg-surface shadow-xl">
            <div className="flex h-16 items-center justify-between px-5">
              <Marca />
              <button ref={cerrarRef} type="button" onClick={() => setAbierto(false)} aria-label={t('nav.closeMenu')} className="grid size-9 place-items-center rounded-md text-fg-muted hover:bg-surface-2">
                <X className="size-5" aria-hidden />
              </button>
            </div>
            {menu(false)}
          </div>
        </dialog>
      )}

      <div className="relative flex min-w-0 flex-col lg:h-dvh lg:overflow-y-auto print:h-auto print:overflow-visible">
        <header className="print:hidden sticky top-0 z-30 flex h-16 shrink-0 items-center gap-3 border-b border-line bg-bg/90 px-4 backdrop-blur sm:px-6">
          <button ref={abrirRef} type="button" onClick={() => setAbierto(true)} aria-label={t('nav.open')} aria-expanded={abierto} className="grid size-9 place-items-center rounded-md text-fg-muted hover:bg-surface-2 lg:hidden">
            <Menu className="size-5" aria-hidden />
          </button>
          <LogoOrg version={identidad.logoVersion} className="size-9" />
          <div className="min-w-0 flex-1">
            <p className="truncate text-sm font-semibold">{identidad.nombre}</p>
            <p className="truncate text-xs text-fg-muted">{perfil?.nombre} · {perfil?.correo}</p>
          </div>
          <div className="hidden shrink-0 items-center gap-2 md:flex">
            <LanguageSwitcher />
            <ThemeSwitcher />
          </div>
          <Campana />
          <Link to="/cuenta/seguridad" aria-label={t('account.link')} title={t('account.link')} className="grid size-9 shrink-0 place-items-center rounded-md text-fg-muted hover:bg-surface-2 hover:text-fg">
            <UserCog className="size-5" aria-hidden />
          </Link>
          <Button variante="secondary" onClick={salir} cargando={saliendo} aria-label={t('shell.logout')} className="size-9! shrink-0 px-0! sm:w-[9.5rem]! sm:px-4!">
            <LogOut className="size-4" aria-hidden />
            <span className="hidden sm:inline">{saliendo ? t('shell.loggingOut') : t('shell.logout')}</span>
          </Button>
        </header>
        <div className="flex shrink-0 items-center justify-end gap-2 border-b border-line px-4 py-2 md:hidden print:hidden">
          <LanguageSwitcher />
          <ThemeSwitcher />
        </div>
        <main id="contenido" tabIndex={-1} className="mx-auto w-full min-w-0 max-w-[100rem] flex-1 px-4 py-8 sm:px-6">
          <Outlet />
        </main>
      </div>
      <AsistenteFlotante />
    </div>
  )
}

function Enlace({ item, compacto, alElegir }: { item: ItemNav; compacto: boolean; alElegir: () => void }) {
  const { t } = useTranslation()
  const Icono = item.icono
  return (
    <li>
      <NavLink
        to={item.ruta}
        end={item.ruta === '/'}
        onClick={alElegir}
        title={compacto ? t(`nav.${item.clave}`) : undefined}
        className={({ isActive }) =>
          clsx(
            'flex items-center gap-3 rounded-lg py-2 text-sm font-medium transition',
            compacto ? 'justify-center px-0' : 'px-3',
            isActive ? 'bg-surface-2 text-fg shadow-[inset_3px_0_0_var(--brand)]' :'text-fg-muted hover:bg-surface-2 hover:text-fg',
          )
        }
      >
        <Icono className={compacto ? 'size-5 shrink-0' : 'size-4 shrink-0'} aria-hidden />
        <span className={compacto ? 'sr-only' : 'min-w-0 truncate'}>{t(`nav.${item.clave}`)}</span>
      </NavLink>
    </li>
  )
}
