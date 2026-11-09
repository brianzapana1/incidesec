import { zodResolver } from '@hookform/resolvers/zod'
import { useState } from 'react'
import { useForm } from 'react-hook-form'
import { useTranslation } from 'react-i18next'
import { authApi } from '../api/authApi'
import { mensajeDeError } from '@/shared/lib/errores'
import { Alert } from '@/shared/ui/Alert'
import { Button } from '@/shared/ui/Button'
import { Field } from '@/shared/ui/Field'
import { mfaSchema, type MfaForm } from '../schemas/loginSchema'
import { useAuth } from '../state/authContext'

/**
 * Segundo factor segun el contrato de MfaController (/api/auth/mfa/verificar y /reenviar). El backend lo trae apagado y
 * su envio de correo real NO esta validado: este paso solo aparece si el login responde mfaRequerido=true.
 */
export function MfaStep({ desafioId, alCompletar, alCancelar }: { desafioId: string; alCompletar: () => void; alCancelar: () => void }) {
  const { t } = useTranslation()
  const { completarMfa } = useAuth()
  const [fallo, setFallo] = useState<unknown>(null)
  const [reenviado, setReenviado] = useState(false)
  const {
    register,
    handleSubmit,
    formState: { errors, isSubmitting },
  } = useForm<MfaForm>({ resolver: zodResolver(mfaSchema), defaultValues: { codigo: '' } })

  const enviar = handleSubmit(async ({ codigo }) => {
    setFallo(null)
    try {
      await completarMfa(desafioId, codigo)
      alCompletar()
    } catch (e) {
      setFallo(e)
    }
  })

  const reenviar = async () => {
    setFallo(null)
    try {
      await authApi.reenviarMfa(desafioId)
      setReenviado(true)
    } catch (e) {
      setFallo(e)
    }
  }

  const detalle = fallo ? mensajeDeError(fallo, t) : null
  return (
    <form onSubmit={enviar} noValidate className="space-y-5">
      <p className="text-fg-muted">{t('auth.mfaText')}</p>
      {detalle && <Alert tipo="error">{detalle.texto}</Alert>}
      {reenviado && <Alert tipo="ok">{t('auth.mfaResent')}</Alert>}
      <Field
        etiqueta={t('auth.mfaCode')}
        inputMode="numeric"
        autoComplete="one-time-code"
        maxLength={6}
        className="font-mono tracking-[0.4em]"
        error={errors.codigo?.message ? t(errors.codigo.message) : undefined}
        {...register('codigo')}
      />
      <Button type="submit" cargando={isSubmitting} className="h-11 w-full">
        {t('auth.mfaSubmit')}
      </Button>
      <div className="flex justify-between text-sm">
        <button type="button" onClick={reenviar} className="text-accent underline-offset-2 hover:underline">
          {t('auth.mfaResend')}
        </button>
        <button type="button" onClick={alCancelar} className="text-fg-muted underline-offset-2 hover:underline">
          {t('auth.mfaCancel')}
        </button>
      </div>
    </form>
  )
}
