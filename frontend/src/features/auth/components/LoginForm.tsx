import { zodResolver } from '@hookform/resolvers/zod'
import { Eye, EyeOff } from 'lucide-react'
import { useState } from 'react'
import { useForm } from 'react-hook-form'
import { useTranslation } from 'react-i18next'
import { mensajeDeError } from '@/shared/lib/errores'
import { useEspera } from '@/shared/lib/useEspera'
import { Alert } from '@/shared/ui/Alert'
import { Button } from '@/shared/ui/Button'
import { Field } from '@/shared/ui/Field'
import type { DesafioMfa } from '../types'
import { loginSchema, type LoginForm as Datos } from '../schemas/loginSchema'
import { useAuth } from '../state/authContext'

interface Props {
  alIniciar: () => void
  alRequerirMfa: (desafio: DesafioMfa) => void
}

export function LoginForm({ alIniciar, alRequerirMfa }: Props) {
  const { t } = useTranslation()
  const { iniciarSesion } = useAuth()
  const [verClave, setVerClave] = useState(false)
  const [fallo, setFallo] = useState<unknown>(null)
  const {
    register,
    handleSubmit,
    formState: { errors, isSubmitting },
  } = useForm<Datos>({ resolver: zodResolver(loginSchema), defaultValues: { dominio: '', correo: '', password: '' } })

  // Los errores de validacion guardan una CLAVE i18n; se traducen al renderizar, asi siguen el idioma activo.
  const msg = (e?: { message?: string }) => (e?.message ? t(e.message) : undefined)

  const restante = useEspera(fallo)
  const bloqueado = restante !== null && restante > 0

  const enviar = handleSubmit(async (datos) => {
    if (bloqueado) return
    setFallo(null)
    try {
      const desafio = await iniciarSesion({ dominio: datos.dominio.trim(), correo: datos.correo.trim(), password: datos.password })
      if (desafio) alRequerirMfa(desafio)
      else alIniciar()
    } catch (e) {
      setFallo(e)
    }
  })

  // Vencida la espera el aviso desaparece y la accion vuelve a estar disponible.
  const detalle = fallo && restante !== 0 ? mensajeDeError(fallo, t, restante ?? undefined) : null

  return (
    <form onSubmit={enviar} noValidate className="space-y-5">
      {detalle && <Alert tipo="error" referencia={detalle.referencia ? t('errors.reference', { id: detalle.referencia }) : undefined}>{detalle.texto}</Alert>}
      <Field
        etiqueta={t('auth.domain')}
        placeholder={t('auth.domainPlaceholder')}
        autoComplete="organization"
        autoCapitalize="none"
        spellCheck={false}
        error={msg(errors.dominio)}
        {...register('dominio')}
      />
      <Field
        etiqueta={t('auth.email')}
        type="email"
        placeholder={t('auth.emailPlaceholder')}
        autoComplete="username"
        autoCapitalize="none"
        spellCheck={false}
        error={msg(errors.correo)}
        {...register('correo')}
      />
      <Field
        etiqueta={t('auth.password')}
        type={verClave ? 'text' : 'password'}
        autoComplete="current-password"
        error={msg(errors.password)}
        derecha={
          <button
            type="button"
            onClick={() => setVerClave((v) => !v)}
            aria-label={t('auth.showPassword')}
            aria-pressed={verClave}
            className="grid size-9 place-items-center rounded-md text-fg-muted hover:text-fg"
          >
            {verClave ? <EyeOff className="size-4" aria-hidden /> : <Eye className="size-4" aria-hidden />}
          </button>
        }
        {...register('password')}
      />
      <Button type="submit" cargando={isSubmitting} disabled={bloqueado} className="h-11 w-full">
        {isSubmitting ? t('auth.submitting') : t('auth.submit')}
      </Button>
    </form>
  )
}
