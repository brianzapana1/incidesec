import { zodResolver } from '@hookform/resolvers/zod'
import { ArrowLeft } from 'lucide-react'
import { useState } from 'react'
import { useForm } from 'react-hook-form'
import { useTranslation } from 'react-i18next'
import { Link, useNavigate } from 'react-router-dom'
import { mensajeDeError } from '@/shared/lib/errores'
import { Alert } from '@/shared/ui/Alert'
import { Button } from '@/shared/ui/Button'
import { Field } from '@/shared/ui/Field'
import { useCreateIncident } from '../hooks/useIncidents'
import { incidenteSchema, type IncidenteForm } from '../schemas/incidentSchemas'

export default function IncidentFormPage() {
  const { t } = useTranslation()
  const navigate = useNavigate()
  const crear = useCreateIncident()
  const [fallo, setFallo] = useState<unknown>(null)
  const { register, handleSubmit, formState: { errors } } = useForm<IncidenteForm>({
    resolver: zodResolver(incidenteSchema),
    defaultValues: { titulo: '', descripcion: '' },
  })
  const msg = (e?: { message?: string }) => (e?.message ? t(e.message) : undefined)

  const enviar = handleSubmit(async (datos) => {
    setFallo(null)
    try {
      const creado = await crear.mutateAsync(datos)
      navigate(`/incidentes/${creado.id}`, { replace: true, state: { creado: creado.codigo } })
    } catch (e) {
      setFallo(e)
    }
  })
  const detalle = fallo ? mensajeDeError(fallo, t) : null

  return (
    <div className="mx-auto max-w-2xl space-y-6">
      <Link to="/incidentes" className="inline-flex items-center gap-1.5 text-sm text-fg-muted hover:text-fg">
        <ArrowLeft className="size-4" aria-hidden />{t('incidents.detail.back')}
      </Link>
      <h1 className="text-2xl font-semibold tracking-tight">{t('incidents.new')}</h1>
      <form onSubmit={enviar} noValidate className="space-y-5 rounded-xl border border-line bg-surface p-6">
        {detalle && <Alert tipo="error" referencia={detalle.referencia}>{detalle.texto}</Alert>}
        <Field etiqueta={t('incidents.form.title')} ayuda={t('incidents.form.titleHelp')} error={msg(errors.titulo)} {...register('titulo')} />
        <div className="space-y-1.5">
          <label htmlFor="descripcion" className="block text-sm font-medium">{t('incidents.form.description')}</label>
          <textarea
            id="descripcion"
            rows={6}
            aria-invalid={errors.descripcion ? true : undefined}
            aria-describedby={errors.descripcion ? 'descripcion-err' : undefined}
            className="w-full rounded-lg border border-line-strong bg-surface px-3 py-2.5 text-[15px] hover:border-fg-muted focus:border-focus"
            {...register('descripcion')}
          />
          {errors.descripcion && <p id="descripcion-err" role="alert" className="text-sm text-danger">{msg(errors.descripcion)}</p>}
        </div>
        <Button type="submit" cargando={crear.isPending}>{crear.isPending ? t('incidents.form.creating') : t('incidents.form.create')}</Button>
      </form>
    </div>
  )
}
