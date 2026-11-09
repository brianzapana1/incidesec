import { zodResolver } from '@hookform/resolvers/zod'
import { Lock, Plus } from 'lucide-react'
import { useState } from 'react'
import { useForm } from 'react-hook-form'
import { useTranslation } from 'react-i18next'
import { useAuth } from '@/features/auth/state/authContext'
import { mensajeDeError } from '@/shared/lib/errores'
import { Alert } from '@/shared/ui/Alert'
import { Button } from '@/shared/ui/Button'
import { Field } from '@/shared/ui/Field'
import { PermisosPicker } from '../components/PermisosPicker'
import { etiquetaConModulo } from '../permisosEtiquetas'
import { useCrearRol, usePermisos, usePermisosDelRol, useRenombrarRol, useRoles } from '../hooks/useAdmin'
import { rolSchema, nombreRolSchema, type RolForm } from '../schemas/adminSchemas'
import type { Permiso, Rol } from '../types'

/** Codigo reservado: el servidor responde ROL_PROTEGIDO si se intenta modificar; aqui solo se evita ofrecer la accion. */
const PROTEGIDO = 'ADMIN'

export default function RolesPage() {
  const { t } = useTranslation()
  const { tienePermiso } = useAuth()
  const gestiona = tienePermiso('ROLES_GESTIONAR')
  const roles = useRoles()
  const catalogo = usePermisos()
  const [nuevo, setNuevo] = useState(false)

  return (
    <div className="space-y-6">
      <div className="flex flex-wrap items-end justify-between gap-4">
        <div>
          <h1 className="text-2xl font-semibold tracking-tight">{t('admin.roles.title')}</h1>
          <p className="mt-1 text-fg-muted">{t('admin.roles.subtitle')}</p>
        </div>
        {gestiona && !nuevo && catalogo.data && <Button onClick={() => setNuevo(true)}><Plus className="size-4" aria-hidden />{t('admin.roles.new')}</Button>}
      </div>

      {nuevo && catalogo.data && <NuevoRol catalogo={catalogo.data} alTerminar={() => setNuevo(false)} />}

      {(roles.isPending || catalogo.isPending) && <p className="text-fg-muted" role="status">{t('common.loading')}</p>}
      {(roles.isError || catalogo.isError) && (
        <div className="space-y-3">
          <Alert tipo="error" referencia={mensajeDeError(roles.error ?? catalogo.error, t).referencia}>{mensajeDeError(roles.error ?? catalogo.error, t).texto}</Alert>
          <Button variante="secondary" onClick={() => { void roles.refetch(); void catalogo.refetch() }}>{t('common.retry')}</Button>
        </div>
      )}
      {roles.data?.length === 0 && <p className="rounded-xl border border-dashed border-line py-12 text-center text-fg-muted">{t('admin.roles.empty')}</p>}
      {roles.data && catalogo.data && (
        <ul className="space-y-4">
          {roles.data.map((r) => (
            <li key={r.id}><TarjetaRol rol={r} catalogo={catalogo.data} gestiona={gestiona} /></li>
          ))}
        </ul>
      )}
    </div>
  )
}

function TarjetaRol({ rol, catalogo, gestiona }: { rol: Rol; catalogo: Permiso[]; gestiona: boolean }) {
  const { t } = useTranslation()
  const { tienePermiso } = useAuth()
  const [editando, setEditando] = useState(false)
  const protegido = rol.codigo.toUpperCase() === PROTEGIDO
  return (
    <section aria-labelledby={`rol-${rol.id}`} className="rounded-xl border border-line bg-surface p-5">
      <div className="flex flex-wrap items-start justify-between gap-3">
        <div>
          <h2 id={`rol-${rol.id}`} className="font-semibold">{rol.nombre}</h2>
          <p className="font-mono text-xs text-fg-muted">{rol.codigo}</p>
        </div>
        {gestiona && !protegido && !editando && (
          <Button variante="secondary" className="h-9" onClick={() => setEditando(true)} aria-label={`${t('admin.roles.edit')}: ${rol.nombre}`}>{t('admin.roles.edit')}</Button>
        )}
        {protegido && <span className="inline-flex items-center gap-1 text-sm text-fg-muted"><Lock className="size-3.5" aria-hidden />{t('admin.roles.protected')}</span>}
      </div>
      {protegido && <p className="mt-2 text-sm text-fg-muted">{t('admin.roles.protectedHelp')}</p>}
      {editando ? (
        <EditarRol rol={rol} catalogo={catalogo} alTerminar={() => setEditando(false)} otorgables={(c) => tienePermiso(c)} />
      ) : rol.permisos.length === 0 ? (
        <p className="mt-3 text-sm text-fg-muted">{t('admin.roles.noPermissions')}</p>
      ) : (
        <ul className="mt-3 flex flex-wrap gap-1.5" aria-label={t('admin.roles.permissions')}>
          {rol.permisos.map((p) => <li key={p} title={p} className="rounded-md border border-line bg-surface-2 px-2 py-0.5 text-xs">{etiquetaConModulo(t, p)}</li>)}
        </ul>
      )}
    </section>
  )
}

function EditarRol({ rol, catalogo, alTerminar, otorgables }: { rol: Rol; catalogo: Permiso[]; alTerminar: () => void; otorgables: (c: string) => boolean }) {
  const { t } = useTranslation()
  const renombrar = useRenombrarRol()
  const permisos = usePermisosDelRol()
  const [sel, setSel] = useState(rol.permisos)
  const [fallo, setFallo] = useState<unknown>(null)
  const { register, handleSubmit, formState: { errors } } = useForm<{ nombre: string }>({ resolver: zodResolver(nombreRolSchema), defaultValues: { nombre: rol.nombre } })

  const guardar = handleSubmit(async ({ nombre }) => {
    setFallo(null)
    try {
      if (nombre !== rol.nombre) await renombrar.mutateAsync({ id: rol.id, nombre })
      const igual = sel.length === rol.permisos.length && sel.every((p) => rol.permisos.includes(p))
      if (!igual) await permisos.mutateAsync({ id: rol.id, permisos: sel })
      alTerminar()
    } catch (e) {
      setFallo(e)
    }
  })
  return (
    <form onSubmit={guardar} noValidate className="mt-4 space-y-4">
      {fallo !== null && <Alert tipo="error">{mensajeDeError(fallo, t).texto}</Alert>}
      <Field etiqueta={t('admin.roles.name')} ayuda={t('admin.roles.nameHelp')} placeholder={t('admin.roles.namePlaceholder')} autoComplete="off" error={errors.nombre?.message ? t(errors.nombre.message) : undefined} {...register('nombre')} />
      <PermisosPicker catalogo={catalogo} seleccion={sel} alCambiar={setSel} otorgables={otorgables} />
      <div className="flex gap-2">
        <Button type="submit" cargando={renombrar.isPending || permisos.isPending}>{t('common.save')}</Button>
        <Button type="button" variante="secondary" onClick={alTerminar}>{t('common.cancel')}</Button>
      </div>
    </form>
  )
}

function NuevoRol({ catalogo, alTerminar }: { catalogo: Permiso[]; alTerminar: () => void }) {
  const { t } = useTranslation()
  const { tienePermiso } = useAuth()
  const crear = useCrearRol()
  const [sel, setSel] = useState<string[]>([])
  const [fallo, setFallo] = useState<unknown>(null)
  const { register, handleSubmit, formState: { errors } } = useForm<RolForm>({ resolver: zodResolver(rolSchema), defaultValues: { codigo: '', nombre: '' } })
  const msg = (e?: { message?: string }) => (e?.message ? t(e.message) : undefined)
  const enviar = handleSubmit(async (d) => {
    setFallo(null)
    try {
      await crear.mutateAsync({ ...d, permisos: sel })
      alTerminar()
    } catch (e) {
      setFallo(e)
    }
  })
  return (
    <form onSubmit={enviar} noValidate aria-labelledby="nr-titulo" className="space-y-4 rounded-xl border border-line bg-surface p-5">
      <h2 id="nr-titulo" className="font-semibold">{t('admin.roles.new')}</h2>
      {fallo !== null && <Alert tipo="error">{mensajeDeError(fallo, t).texto}</Alert>}
      <div className="grid gap-4 sm:grid-cols-2">
        <Field etiqueta={t('admin.roles.code')} ayuda={t('admin.roles.codeHelp')} placeholder={t('admin.roles.codePlaceholder')} autoCapitalize="characters" autoComplete="off" spellCheck={false} error={msg(errors.codigo)} {...register('codigo')} />
        <Field etiqueta={t('admin.roles.name')} ayuda={t('admin.roles.nameHelp')} placeholder={t('admin.roles.namePlaceholder')} autoComplete="off" error={msg(errors.nombre)} {...register('nombre')} />
      </div>
      <PermisosPicker catalogo={catalogo} seleccion={sel} alCambiar={setSel} otorgables={(c) => tienePermiso(c)} />
      <div className="flex gap-2">
        <Button type="submit" cargando={crear.isPending}>{t('admin.roles.create')}</Button>
        <Button type="button" variante="secondary" onClick={alTerminar}>{t('common.cancel')}</Button>
      </div>
    </form>
  )
}
