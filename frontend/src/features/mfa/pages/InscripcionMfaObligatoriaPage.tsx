import { LogOut } from 'lucide-react'
import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { useAuth } from '@/features/auth/state/authContext'
import { LanguageSwitcher } from '@/shared/components/LanguageSwitcher'
import { Marca } from '@/shared/components/Logo'
import { ThemeSwitcher } from '@/shared/components/ThemeSwitcher'
import { mensajeDeError } from '@/shared/lib/errores'
import { Alert } from '@/shared/ui/Alert'
import { Button } from '@/shared/ui/Button'
import { MetodosInscripcion } from '../components/MetodosInscripcion'
import { useFactores } from '../hooks/useFactores'
import { metodoOperativo } from '../metodos'

/**
 * Unica pantalla mientras `mfaInscripcionRequerida`: el servidor limita la sesion a la inscripcion, /password y /logout.
 * Al terminar se relee el perfil; la sesion deja de ser restringida y se entra a la aplicacion.
 */
export default function InscripcionMfaObligatoriaPage() {
  const { t } = useTranslation()
  const { cerrarSesion, refrescarPerfil } = useAuth()
  const factores = useFactores()
  const [saliendo, setSaliendo] = useState(false)
  const detalle = factores.isError ? mensajeDeError(factores.error, t) : null
  const sinMetodos = factores.data && !metodoOperativo(factores.data, 'totp') && !metodoOperativo(factores.data, 'correo')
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
        <h1 className="text-2xl font-semibold tracking-tight">{t('mfa.forcedTitle')}</h1>
        <Alert tipo="info">{t('mfa.forcedText')}</Alert>
        <div className="rounded-xl border border-line bg-surface p-5">
          {factores.isPending && <p className="text-sm text-fg-muted" role="status">{t('common.loading')}</p>}
          {detalle && (
            <div className="space-y-3">
              <Alert tipo="error" referencia={detalle.referencia}>{detalle.texto}</Alert>
              <Button variante="secondary" onClick={() => void factores.refetch()}>{t('common.retry')}</Button>
            </div>
          )}
          {sinMetodos && <Alert tipo="error">{t('mfa.forcedNoMethods')}</Alert>}
          {factores.data && !sinMetodos && <MetodosInscripcion datos={factores.data} alTerminar={() => void refrescarPerfil()} />}
        </div>
        <Button variante="secondary" cargando={saliendo} onClick={() => { setSaliendo(true); void cerrarSesion() }}>
          <LogOut className="size-4" aria-hidden />{t('shell.logout')}
        </Button>
      </main>
    </div>
  )
}
