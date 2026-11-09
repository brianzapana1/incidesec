import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { Navigate, useLocation, useNavigate } from 'react-router-dom'
import { LanguageSwitcher } from '@/shared/components/LanguageSwitcher'
import { Marca } from '@/shared/components/Logo'
import { ThemeSwitcher } from '@/shared/components/ThemeSwitcher'
import { Alert } from '@/shared/ui/Alert'
import { CargandoSesion } from '../components/CargandoSesion'
import { LifecyclePanel } from '../components/LifecyclePanel'
import { LoginForm } from '../components/LoginForm'
import { MfaStep } from '../components/MfaStep'
import type { DesafioMfa } from '../types'
import { useAuth } from '../state/authContext'

export default function LoginPage() {
  const { t } = useTranslation()
  const { perfil, cargando, sesionVencida } = useAuth()
  const navigate = useNavigate()
  const location = useLocation()
  const [desafio, setDesafio] = useState<DesafioMfa | null>(null)

  // Solo se acepta un destino interno ("/ruta"): nunca una URL externa recibida por estado de navegacion.
  const desde = (location.state as { desde?: string } | null)?.desde
  const destino = desde && desde.startsWith('/') && !desde.startsWith('//') && !desde.includes('\\') && desde !== '/login' ? desde : '/'

  if (cargando) return <CargandoSesion />
  if (perfil) return <Navigate to={destino} replace />
  const entrar = () => navigate(destino, { replace: true })

  return (
    <div className="grid min-h-dvh lg:grid-cols-[1.05fr_1fr]">
      <LifecyclePanel />
      <main className="flex flex-col px-6 py-6 sm:px-12">
        <header className="flex items-center justify-between">
          <div className="lg:invisible">
            <Marca />
          </div>
          <div className="flex items-center gap-2">
            <LanguageSwitcher />
            <ThemeSwitcher />
          </div>
        </header>
        <div className="mx-auto flex w-full max-w-[24rem] flex-1 flex-col justify-center py-10">
          <h1 className="text-[1.75rem] font-semibold tracking-tight">{desafio ? t('auth.mfaTitle') : t('auth.title')}</h1>
          {!desafio && <p className="mb-7 mt-1.5 text-fg-muted">{t('auth.subtitle')}</p>}
          {sesionVencida && !desafio && (
            <div className="mb-5">
              <Alert tipo="info">{t('auth.sessionExpired')}</Alert>
            </div>
          )}
          {desafio ? (
            <div className="mt-6">
              <MfaStep desafio={desafio} alCompletar={entrar} alCancelar={() => setDesafio(null)} />
            </div>
          ) : (
            <LoginForm alIniciar={entrar} alRequerirMfa={setDesafio} />
          )}
        </div>
      </main>
    </div>
  )
}
