import { Copy } from 'lucide-react'
import { useState, type FormEvent } from 'react'
import { useTranslation } from 'react-i18next'
import { CODIGO_6 } from '@/features/auth/schemas/loginSchema'
import { mensajeDeError } from '@/shared/lib/errores'
import { Alert } from '@/shared/ui/Alert'
import { Button } from '@/shared/ui/Button'
import { Field } from '@/shared/ui/Field'
import { mfaApi } from '../api/mfaApi'
import type { InscripcionTotp } from '../types'
import { CodigosRecuperacion } from './CodigosRecuperacion'
import { QrOtpauth } from './QrOtpauth'

type Paso = 'password' | 'clave' | 'codigo' | 'codigos' | 'listo'

/**
 * Asistente de inscripcion TOTP (contrasena -> clave y URI + codigo -> codigos de recuperacion) o CORREO (contrasena -> codigo).
 * Secreto, URI, contrasena y codigos viven solo en el estado de este componente (sin storage ni cache de consultas) y se descartan al desmontarse.
 * El QR se genera localmente (qrcode.react, SVG) desde la URI otpauth; la clave manual y la URI quedan como alternativa.
 */
export function AsistenteInscripcion({ metodo, alTerminar, alCancelar }: { metodo: 'TOTP' | 'CORREO'; alTerminar: () => void; alCancelar: () => void }) {
  const { t } = useTranslation()
  const totp = metodo === 'TOTP'
  const [paso, setPaso] = useState<Paso>('password')
  const [pass, setPass] = useState('')
  const [codigo, setCodigo] = useState('')
  const [intento, setIntento] = useState(false)
  const [ocupado, setOcupado] = useState(false)
  const [fallo, setFallo] = useState<unknown>(null)
  const [secreto, setSecreto] = useState<InscripcionTotp | null>(null)
  const [desafioId, setDesafioId] = useState<string | null>(null)
  const [correoLocal, setCorreoLocal] = useState(false)
  const [codigos, setCodigos] = useState<string[]>([])
  const [copiado, setCopiado] = useState(false)

  const ejecutar = async (accion: () => Promise<void>) => {
    setOcupado(true)
    setFallo(null)
    try {
      await accion()
    } catch (e) {
      setFallo(e) // el paso sigue abierto para corregir el dato; ningun error de MFA cierra la sesion
    } finally {
      setOcupado(false)
    }
  }

  const enviarPassword = (ev: FormEvent) => {
    ev.preventDefault()
    setIntento(true)
    if (!pass) return
    void ejecutar(async () => {
      if (totp) {
        setSecreto(await mfaApi.inscribirTotp(pass))
        setPaso('clave')
      } else {
        const r = await mfaApi.inscribirCorreo(pass)
        setDesafioId(r.desafioId)
        setCorreoLocal(r.correoLocal === true)
        setPaso('codigo')
      }
      setPass('')
      setIntento(false)
    })
  }

  const enviarCodigo = (ev: FormEvent) => {
    ev.preventDefault()
    setIntento(true)
    if (!CODIGO_6.test(codigo)) return
    void ejecutar(async () => {
      if (totp && secreto) {
        setCodigos((await mfaApi.confirmarTotp(secreto.factorId, codigo)).codigosRecuperacion)
        setSecreto(null) // la clave ya no se necesita: se descarta
        setPaso('codigos')
      } else if (desafioId) {
        await mfaApi.confirmarCorreo(desafioId, codigo)
        setPaso('listo')
      }
      setCodigo('')
      setIntento(false)
    })
  }

  const copiar = async (valor: string) => {
    try {
      await navigator.clipboard.writeText(valor)
      setCopiado(true)
    } catch {
      setCopiado(false)
    }
  }

  const detalle = fallo ? mensajeDeError(fallo, t) : null
  const errores = detalle && (
    <div aria-live="polite"><Alert tipo="error" referencia={detalle.referencia}>{detalle.texto}</Alert></div>
  )
  const numeros: Record<Paso, number> = totp ? { password: 1, clave: 2, codigo: 2, codigos: 4, listo: 4 } : { password: 1, clave: 2, codigo: 2, codigos: 2, listo: 2 }
  const campoCodigo = (autoFocus: boolean) => (
    <Field etiqueta={t('mfa.code6')} inputMode="numeric" autoComplete="one-time-code" autoFocus={autoFocus} maxLength={6} className="font-mono tracking-[0.4em]"
      value={codigo} disabled={ocupado} onChange={(e) => setCodigo(e.target.value.trim())} error={intento && !CODIGO_6.test(codigo) ? t('validation.code') : undefined} />
  )
  const botones = (
    <div className="flex flex-wrap gap-2">
      <Button type="submit" cargando={ocupado}>{t('mfa.confirm')}</Button>
      <Button type="button" variante="secondary" disabled={ocupado} onClick={alCancelar}>{t('common.cancel')}</Button>
    </div>
  )
  const fila = (etiqueta: string, valor: string, etiquetaCopiar: string, pequeno = false) => (
    <div className="space-y-1.5">
      <p className="text-sm font-medium">{etiqueta}</p>
      <div className="flex items-center gap-2">
        <code className={`min-w-0 flex-1 select-all break-all rounded-lg border border-line bg-surface-2 px-3 py-2 font-mono ${pequeno ? 'text-xs' : 'text-sm'}`}>{valor}</code>
        <Button type="button" variante="secondary" aria-label={etiquetaCopiar} onClick={() => void copiar(valor)}><Copy className="size-4" aria-hidden /></Button>
      </div>
    </div>
  )

  return (
    <div className="space-y-4" role="group" aria-label={t(totp ? 'mfa.totp.title' : 'mfa.email.title')}>
      <p className="text-xs font-medium uppercase tracking-wide text-fg-muted">{t('mfa.stepOf', { n: numeros[paso], total: totp ? 4 : 2 })}</p>

      {paso === 'password' && (
        <form onSubmit={enviarPassword} noValidate className="space-y-4">
          <h3 className="font-semibold">{t('mfa.step.password')}</h3>
          <p className="text-sm text-fg-muted">{t(totp ? 'mfa.totp.passwordText' : 'mfa.email.passwordText')}</p>
          {errores}
          <Field etiqueta={t('mfa.currentPassword')} type="password" autoComplete="current-password" autoFocus value={pass} disabled={ocupado}
            onChange={(e) => setPass(e.target.value)} error={intento && !pass ? t('validation.required') : undefined} />
          <div className="flex flex-wrap gap-2">
            <Button type="submit" cargando={ocupado}>{t('mfa.continue')}</Button>
            <Button type="button" variante="secondary" disabled={ocupado} onClick={alCancelar}>{t('common.cancel')}</Button>
          </div>
        </form>
      )}

      {paso === 'clave' && secreto && (
        <form onSubmit={enviarCodigo} noValidate className="space-y-4">
          <h3 className="font-semibold">{t('mfa.step.key')}</h3>
          <Alert tipo="info">{t('mfa.totp.once')}</Alert>
          <QrOtpauth uri={secreto.otpauthUri} />
          <p className="text-sm text-fg-muted">{t('mfa.totp.keyText')}</p>
          {fila(t('mfa.totp.manualKey'), secreto.secreto, t('mfa.totp.copyKey'))}
          {fila(t('mfa.totp.uri'), secreto.otpauthUri, t('mfa.totp.copyUri'), true)}
          <p className="text-sm text-fg-muted" role="status">{copiado ? t('mfa.copied') : ''}</p>
          <h3 className="font-semibold">{t('mfa.step.confirm')}</h3>
          {errores}
          {campoCodigo(false)}
          {botones}
        </form>
      )}

      {paso === 'codigo' && (
        <form onSubmit={enviarCodigo} noValidate className="space-y-4">
          <h3 className="font-semibold">{t('mfa.step.emailCode')}</h3>
          <p className="text-sm text-fg-muted">{t('mfa.email.codeText')}</p>
          {correoLocal && <Alert>{t('auth.mfaLocalCapture')}</Alert>}
          {errores}
          {campoCodigo(true)}
          {botones}
        </form>
      )}

      {paso === 'codigos' && (
        <div className="space-y-4">
          <h3 className="font-semibold">{t('mfa.step.codes')}</h3>
          <Alert tipo="ok">{t('mfa.totp.active')}</Alert>
          <CodigosRecuperacion codigos={codigos} alCerrar={() => { setCodigos([]); alTerminar() }} />
        </div>
      )}

      {paso === 'listo' && (
        <div className="space-y-4">
          <Alert tipo="ok">{t('mfa.email.active')}</Alert>
          <Button type="button" onClick={alTerminar}>{t('mfa.codes.done')}</Button>
        </div>
      )}
    </div>
  )
}
