import { Eye, EyeOff } from 'lucide-react'
import { useState, type FormEvent } from 'react'
import { useTranslation } from 'react-i18next'
import { authApi } from '@/features/auth/api/authApi'
import { ApiError } from '@/shared/api/http'
import { mensajeDeError } from '@/shared/lib/errores'
import { Alert } from '@/shared/ui/Alert'
import { Button } from '@/shared/ui/Button'
import { Field } from '@/shared/ui/Field'

const MINIMO = 15 // minimo absoluto del sistema; la politica de la organizacion puede exigir mas y el servidor decide.
const MOTIVOS = ['LONGITUD', 'MAYUSCULA', 'MINUSCULA', 'NUMERO', 'SIMBOLO', 'PREDECIBLE', 'BYTES']

/** Motivos de PASSWORD_DEBIL que entrega el servidor (solo los conocidos; el resto se ignora). */
const motivosDe = (e: unknown): string[] => {
  const m = e instanceof ApiError && e.codigo === 'PASSWORD_DEBIL' ? e.detalle?.motivos : undefined
  return Array.isArray(m) ? m.filter((x): x is string => typeof x === 'string' && MOTIVOS.includes(x)) : []
}

/** Cambio de contrasena propia (POST /api/auth/password). Reutilizado en la cuenta y en el cambio obligatorio. */
export function CambiarPasswordForm({ alExito }: { alExito?: () => void }) {
  const { t } = useTranslation()
  const [actual, setActual] = useState('')
  const [nueva, setNueva] = useState('')
  const [confirmar, setConfirmar] = useState('')
  const [ver, setVer] = useState({ actual: false, nueva: false, confirmar: false })
  const [intento, setIntento] = useState(false)
  const [enviando, setEnviando] = useState(false)
  const [fallo, setFallo] = useState<unknown>(null)
  const [ok, setOk] = useState(false)

  const errores = {
    actual: actual ? undefined : t('validation.required'),
    nueva: nueva.length >= MINIMO ? undefined : t('validation.passwordMin'),
    confirmar: confirmar === nueva ? undefined : t('account.mismatch'),
  }
  const hayError = Object.values(errores).some(Boolean)

  const enviar = async (ev: FormEvent) => {
    ev.preventDefault()
    setIntento(true)
    setOk(false)
    if (hayError) return
    setEnviando(true)
    setFallo(null)
    try {
      await authApi.cambiarPassword(actual, nueva)
      setActual('')
      setNueva('')
      setConfirmar('')
      setIntento(false)
      setOk(true)
      alExito?.()
    } catch (e) {
      setFallo(e)
    } finally {
      setEnviando(false)
    }
  }

  const campo = (clave: 'actual' | 'nueva' | 'confirmar', etiqueta: string, valor: string, poner: (v: string) => void, auto: string) => (
    <Field
      etiqueta={etiqueta}
      type={ver[clave] ? 'text' : 'password'}
      autoComplete={auto}
      value={valor}
      onChange={(e) => poner(e.target.value)}
      error={intento ? errores[clave] : undefined}
      disabled={enviando}
      derecha={
        <button type="button" onClick={() => setVer((v) => ({ ...v, [clave]: !v[clave] }))} aria-pressed={ver[clave]}
          aria-label={t('account.toggle', { field: etiqueta })} className="grid size-9 place-items-center rounded-md text-fg-muted hover:text-fg">
          {ver[clave] ? <EyeOff className="size-4" aria-hidden /> : <Eye className="size-4" aria-hidden />}
        </button>
      }
    />
  )

  const motivos = motivosDe(fallo)
  const detalle = fallo ? mensajeDeError(fallo, t) : null

  return (
    <form onSubmit={(e) => void enviar(e)} noValidate className="space-y-4">
      {ok && <Alert tipo="ok">{t('account.changed')}</Alert>}
      {detalle && (
        <div className="space-y-2">
          <Alert tipo="error" referencia={detalle.referencia}>{detalle.texto}</Alert>
          {motivos.length > 0 && (
            <ul className="list-disc space-y-0.5 pl-9 text-sm text-danger">
              {motivos.map((m) => <li key={m}>{t(`account.reasons.${m}`)}</li>)}
            </ul>
          )}
        </div>
      )}
      {campo('actual', t('account.current'), actual, setActual, 'current-password')}
      {campo('nueva', t('account.new'), nueva, setNueva, 'new-password')}
      {campo('confirmar', t('account.confirm'), confirmar, setConfirmar, 'new-password')}
      <div className="rounded-lg border border-line bg-surface-2 p-3 text-sm">
        <p className="font-medium">{t('account.rulesTitle')}</p>
        <ul className="mt-1 list-disc space-y-0.5 pl-5 text-fg-muted">
          {(['min', 'bytes', 'obvious', 'reuse', 'org'] as const).map((r) => <li key={r}>{t(`account.rules.${r}`)}</li>)}
        </ul>
      </div>
      <Button type="submit" cargando={enviando}>{enviando ? t('account.saving') : t('account.submit')}</Button>
    </form>
  )
}
