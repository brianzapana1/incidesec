import { LogOut } from 'lucide-react'
import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { useAuth } from '@/features/auth/state/authContext'
import { LanguageSwitcher } from '@/shared/components/LanguageSwitcher'
import { Marca } from '@/shared/components/Logo'
import { ThemeSwitcher } from '@/shared/components/ThemeSwitcher'
import { Alert } from '@/shared/ui/Alert'
import { Button } from '@/shared/ui/Button'
import { CambiarPasswordForm } from '../components/CambiarPasswordForm'

/** Unica pantalla mientras `cambioPasswordRequerido`: el servidor ya rechaza todo lo demas (403) y devuelve permisos []. */
export default function CambioObligatorioPage() {
  const { t } = useTranslation()
  const { cerrarSesion, refrescarPerfil } = useAuth()
  const [saliendo, setSaliendo] = useState(false)
  return (
    <div className="min-h-dvh">
      <header className="flex h-16 items-center justify-between gap-3 border-b border-line px-4 sm:px-6">
        <Marca />
        <div className="flex items-center gap-2">
          <LanguageSwitcher />
          <ThemeSwitcher />
        </div>
      </header>
      <main id="contenido" className="mx-auto w-full max-w-xl space-y-5 px-4 py-10">
        <h1 className="text-2xl font-semibold tracking-tight">{t('account.forcedTitle')}</h1>
        <Alert tipo="info">{t('account.forcedText')}</Alert>
        <div className="rounded-xl border border-line bg-surface p-5">
          <CambiarPasswordForm alExito={() => void refrescarPerfil()} />
        </div>
        <Button variante="secondary" cargando={saliendo} onClick={() => { setSaliendo(true); void cerrarSesion() }}>
          <LogOut className="size-4" aria-hidden />{t('shell.logout')}
        </Button>
      </main>
    </div>
  )
}
