import { useState } from 'react'
import { useForm } from 'react-hook-form'
import { useTranslation } from 'react-i18next'
import { authApi } from '../api/authApi'
import { mensajeDeError } from '@/shared/lib/errores'
import { useEspera } from '@/shared/lib/useEspera'
import { Alert } from '@/shared/ui/Alert'
import { Button } from '@/shared/ui/Button'
import { Field } from '@/shared/ui/Field'
import { CODIGO_6, CODIGO_RECUPERACION } from '../schemas/loginSchema'
import { useAuth } from '../state/authContext'
import type { DesafioMfa } from '../types'

/**
 * Segundo factor (MfaController: /api/auth/mfa/verificar y /reenviar). TOTP: 6 digitos o codigo de recuperacion XXXXX-XXXXX.
 * CORREO: 6 digitos y reenvio acotado por el servidor. El codigo solo vive en el estado del formulario; nunca en el navegador.
 */
export function MfaStep({ desafio, alCompletar, alCancelar }: { desafio: DesafioMfa; alCompletar: () => void; alCancelar: () => void }) {
  const { t } = useTranslation()
  const { completarMfa } = useAuth()
  const [fallo, setFallo] = useState<unknown>(null)
  const [reenviado, setReenviado] = useState(false)
  const [recuperacion, setRecuperacion] = useState(false)
  const {
    register,
    handleSubmit,
    reset,
    formState: { errors, isSubmitting },
  } = useForm<{ codigo: string }>({ defaultValues: { codigo: '' } })

  const restante = useEspera(fallo)
  const bloqueado = restante !== null && restante > 0

  const enviar = handleSubmit(async ({ codigo }) => {
    if (bloqueado) return
    setFallo(null)
    try {
      await completarMfa(desafio.desafioId, codigo.trim())
      alCompletar()
    } catch (e) {
      setFallo(e)
    }
  })

  const reenviar = async () => {
    if (bloqueado) return
    setFallo(null)
    try {
      await authApi.reenviarMfa(desafio.desafioId)
      setReenviado(true)
    } catch (e) {
      setFallo(e)
    }
  }

  const alternar = () => {
    setRecuperacion((v) => !v)
    setFallo(null)
    reset({ codigo: '' })
  }

  const totp = desafio.metodo === 'TOTP'
  // Vencida la espera el aviso desaparece y la accion vuelve a estar disponible.
  const detalle = fallo && restante !== 0 ? mensajeDeError(fallo, t, restante ?? undefined) : null
  const patron = recuperacion ? CODIGO_RECUPERACION : CODIGO_6
  return (
    <form onSubmit={enviar} noValidate className="space-y-5">
      <p className="text-fg-muted">{t(recuperacion ? 'auth.mfaRecoveryText' : totp ? 'auth.mfaTotpText' : 'auth.mfaText')}</p>
      <div aria-live="polite" className="space-y-3 empty:hidden">
        {detalle && <Alert tipo="error" referencia={detalle.referencia}>{detalle.texto}</Alert>}
        {!totp && desafio.correoLocal && <Alert>{t('auth.mfaLocalCapture')}</Alert>}
        {reenviado && <Alert tipo="ok">{t('auth.mfaResent')}</Alert>}
      </div>
      <Field
        key={recuperacion ? 'rec' : 'cod'}
        etiqueta={recuperacion ? t('auth.mfaRecoveryCode') : t('auth.mfaCode')}
        inputMode={recuperacion ? 'text' : 'numeric'}
        autoComplete="one-time-code"
        autoFocus
        autoCapitalize="characters"
        spellCheck={false}
        maxLength={recuperacion ? 11 : 6}
        placeholder={recuperacion ? 'XXXXX-XXXXX' : undefined}
        className="font-mono tracking-[0.4em]"
        error={errors.codigo ? t(recuperacion ? 'validation.recoveryCode' : 'validation.code') : undefined}
        {...register('codigo', { validate: (v) => patron.test(v.trim()) })}
      />
      <Button type="submit" cargando={isSubmitting} disabled={bloqueado} className="h-11 w-full">
        {t('auth.mfaSubmit')}
      </Button>
      <div className="flex flex-wrap justify-between gap-x-4 gap-y-2 text-sm">
        {totp ? (
          <button type="button" onClick={alternar} className="text-accent underline-offset-2 hover:underline">
            {t(recuperacion ? 'auth.mfaUseApp' : 'auth.mfaUseRecovery')}
          </button>
        ) : (
          <button type="button" onClick={() => void reenviar()} disabled={bloqueado} className="text-accent underline-offset-2 hover:underline disabled:opacity-55">
            {t('auth.mfaResend')}
          </button>
        )}
        <button type="button" onClick={alCancelar} className="text-fg-muted underline-offset-2 hover:underline">
          {t('auth.mfaCancel')}
        </button>
      </div>
    </form>
  )
}
