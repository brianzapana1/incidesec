import { useEffect, useState, type FormEvent } from 'react'
import { useTranslation } from 'react-i18next'
import { Link } from 'react-router-dom'
import { mensajeDeError } from '@/shared/lib/errores'
import { Alert } from '@/shared/ui/Alert'
import { Button } from '@/shared/ui/Button'
import { Field } from '@/shared/ui/Field'
import { invitacionApi, type DatosInvitacion } from '../api/plataformaApi'

/** Lee el token del fragmento (#t=...) sin efectos: StrictMode puede llamar dos veces al inicializador de useState. */
function leerToken(): string {
  const m = /(?:^|[#&])t=([A-Za-z0-9_-]{43})(?:&|$)/.exec(window.location.hash)
  return m ? m[1] : ''
}

/**
 * Activacion del ADMIN inicial invitado por la plataforma. Abrir el enlace NO activa nada: la persona elige su contrasena y confirma
 * (POST). No inicia sesion: despues entra por /login con dominio, correo y contrasena, y el MFA sigue la politica de su organizacion.
 */
export default function ActivarPage() {
  const { t } = useTranslation()
  const [token] = useState(leerToken)
  const [datos, setDatos] = useState<DatosInvitacion | null>(null)
  const [error, setError] = useState<unknown>(token ? null : 'sin-token')
  const [password, setPassword] = useState('')
  const [repetir, setRepetir] = useState('')
  const [enviando, setEnviando] = useState(false)
  const [activada, setActivada] = useState<DatosInvitacion | null>(null)
  const [errorAceptar, setErrorAceptar] = useState<unknown>(null)

  useEffect(() => {
    // El token sale de la barra de direcciones (no queda en historial ni en capturas); ya esta en el estado.
    if (window.location.hash) window.history.replaceState(null, '', window.location.pathname)
    if (!token) return
    let vigente = true
    invitacionApi.validar(token).then((d) => { if (vigente) setDatos(d) }, (e: unknown) => { if (vigente) setError(e) })
    return () => { vigente = false }
  }, [token])

  const enviar = (e: FormEvent) => {
    e.preventDefault()
    if (password !== repetir) return
    setEnviando(true)
    setErrorAceptar(null)
    invitacionApi.aceptar(token, password).then((d) => { setActivada(d); setPassword(''); setRepetir('') }, setErrorAceptar).finally(() => setEnviando(false))
  }

  return (
    <main className="mx-auto max-w-md space-y-5 px-4 py-12">
      <h1 className="text-2xl font-semibold tracking-tight">{t('activar.title')}</h1>
      {activada ? (
        <>
          <Alert tipo="ok">{t('activar.done', { organizacion: activada.organizacion })}</Alert>
          <p className="text-sm text-fg-muted">{t('activar.nextSteps', { dominio: activada.dominio, correo: activada.correo })}</p>
          <Link to="/login" className="font-semibold text-brand underline-offset-2 hover:underline">{t('activar.goLogin')}</Link>
        </>
      ) : error ? (
        <Alert tipo="error">{error === 'sin-token' ? t('activar.noToken') : mensajeDeError(error, t).texto}</Alert>
      ) : !datos ? (
        <p className="text-sm text-fg-muted">{t('activar.checking')}</p>
      ) : (
        <form onSubmit={enviar} className="space-y-4">
          <p className="text-sm">{t('activar.intro', { organizacion: datos.organizacion, dominio: datos.dominio, correo: datos.correo })}</p>
          <Field etiqueta={t('activar.password')} type="password" autoComplete="new-password" required maxLength={128} value={password}
            onChange={(e) => setPassword(e.target.value)} ayuda={t('activar.rules')} />
          <Field etiqueta={t('activar.repeat')} type="password" autoComplete="new-password" required maxLength={128} value={repetir}
            onChange={(e) => setRepetir(e.target.value)} error={repetir && repetir !== password ? t('activar.mismatch') : undefined} />
          {errorAceptar != null && <Alert tipo="error">{mensajeDeError(errorAceptar, t).texto}</Alert>}
          <Button type="submit" cargando={enviando} disabled={!password || password !== repetir}>{t('activar.submit')}</Button>
        </form>
      )}
    </main>
  )
}
