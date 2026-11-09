import { zodResolver } from '@hookform/resolvers/zod'
import { Plus } from 'lucide-react'
import { useState } from 'react'
import { useForm } from 'react-hook-form'
import { useTranslation } from 'react-i18next'
import { useAuth } from '@/features/auth/state/authContext'
import { mensajeDeError } from '@/shared/lib/errores'
import { Alert } from '@/shared/ui/Alert'
import { Button } from '@/shared/ui/Button'
import { PERM } from '@/features/auth/permisos'
import { ExigirCambioDialog } from '../components/ExigirCambioDialog'
import { RestablecerMfaDialog } from '../components/RestablecerMfaDialog'
import { Field } from '@/shared/ui/Field'
import { useAsignarRoles, useCrearUsuario, useEstadoUsuario, useRoles, useUsuarios } from '../hooks/useAdmin'
import { usuarioSchema, type UsuarioForm } from '../schemas/adminSchemas'
import type { Rol, Usuario } from '../types'
import type { Perfil } from '@/features/auth/types'

const MAX_ROLES = 8 // @Size(max = 8) en el backend
/** Espejo de UX del techo de privilegios (el servidor lo impone): solo roles cuyos permisos el actor posee; ADMIN solo a administradores. */
const otorgable = (r: Rol, p: Perfil | null) =>
  !!p && r.permisos.every((x) => p.permisos.includes(x)) && (r.codigo.toUpperCase() !== 'ADMIN' || p.roles.includes('ADMIN'))

export default function UsersPage() {
  const { t } = useTranslation()
  const { tienePermiso } = useAuth()
  const puedeCrear = tienePermiso('USUARIOS_CREAR')
  const puedeEditar = tienePermiso('USUARIOS_EDITAR')
  const puedeExigir = puedeEditar && tienePermiso(PERM.SEGURIDAD_CONFIGURAR) // el servidor exige ambos permisos (tambien para restablecer MFA)
  // Asignar exige conocer los roles: sin la lista cargada con exito no se ofrece (evita enviar rolIds vacios por error).
  const puedeAsignar = tienePermiso('ROLES_ASIGNAR') && tienePermiso('ROLES_LEER')
  const usuarios = useUsuarios()
  const roles = useRoles(tienePermiso('ROLES_LEER'))
  const [nuevo, setNuevo] = useState(false)
  const [busqueda, setBusqueda] = useState('')
  const [estado, setEstado] = useState<'' | 'activo' | 'inactivo'>('')

  // La API de usuarios no pagina ni filtra: se filtra aqui sobre la lista completa que entrega el servidor.
  const q = busqueda.trim().toLowerCase()
  const visibles = (usuarios.data ?? []).filter(
    (u) => (!q || u.nombre.toLowerCase().includes(q) || u.correo.toLowerCase().includes(q)) && (!estado || (estado === 'activo') === u.activo),
  )

  return (
    <div className="space-y-6">
      <div className="flex flex-wrap items-end justify-between gap-4">
        <div>
          <h1 className="text-2xl font-semibold tracking-tight">{t('admin.users.title')}</h1>
          <p className="mt-1 text-fg-muted">{t('admin.users.subtitle')}</p>
        </div>
        {puedeCrear && !nuevo && (
          <Button onClick={() => setNuevo(true)}><Plus className="size-4" aria-hidden />{t('admin.users.new')}</Button>
        )}
      </div>

      {nuevo && <NuevoUsuario roles={roles.data ?? []} alTerminar={() => setNuevo(false)} />}

      <div className="flex flex-wrap items-center gap-3">
        <label htmlFor="u-buscar" className="text-sm font-medium">{t('admin.users.search')}</label>
        <input id="u-buscar" type="search" value={busqueda} onChange={(e) => setBusqueda(e.target.value)} className="h-10 w-56 rounded-lg border border-line-strong bg-surface px-3 text-sm" />
        <label htmlFor="u-estado" className="text-sm font-medium">{t('admin.users.status')}</label>
        <select id="u-estado" value={estado} onChange={(e) => setEstado(e.target.value as typeof estado)} className="h-10 rounded-lg border border-line-strong bg-surface px-3 text-sm">
          <option value="">{t('admin.users.all')}</option>
          <option value="activo">{t('admin.users.active')}</option>
          <option value="inactivo">{t('admin.users.inactive')}</option>
        </select>
        {usuarios.data && <span className="text-sm text-fg-muted" aria-live="polite">{t('admin.users.count', { count: visibles.length })}</span>}
      </div>

      {usuarios.isPending && <p className="text-fg-muted" role="status">{t('common.loading')}</p>}
      {usuarios.isError && (
        <div className="space-y-3">
          <Alert tipo="error" referencia={mensajeDeError(usuarios.error, t).referencia}>{mensajeDeError(usuarios.error, t).texto}</Alert>
          <Button variante="secondary" onClick={() => void usuarios.refetch()}>{t('common.retry')}</Button>
        </div>
      )}
      {usuarios.data && visibles.length === 0 && (
        <p className="rounded-xl border border-dashed border-line py-12 text-center text-fg-muted">{usuarios.data.length === 0 ? t('admin.users.empty') : t('admin.users.emptyFiltered')}</p>
      )}
      {visibles.length > 0 && (
        <div className="overflow-x-auto rounded-xl border border-line bg-surface">
          <table className="w-full min-w-[42rem] text-left text-sm">
            <thead className="border-b border-line text-fg-muted">
              <tr>
                <th scope="col" className="px-4 py-3 font-medium">{t('admin.users.name')}</th>
                <th scope="col" className="px-4 py-3 font-medium">{t('admin.users.roles')}</th>
                <th scope="col" className="px-4 py-3 font-medium">{t('admin.users.status')}</th>
                {(puedeEditar || puedeAsignar) && <th scope="col" className="px-4 py-3 font-medium">{t('admin.actions')}</th>}
              </tr>
            </thead>
            <tbody className="divide-y divide-line">
              {visibles.map((u) => <FilaUsuario key={u.id} u={u} roles={roles.data ?? []} puedeEditar={puedeEditar} puedeExigir={puedeExigir} puedeAsignar={puedeAsignar} rolesListos={roles.isSuccess} />)}
            </tbody>
          </table>
        </div>
      )}
    </div>
  )
}

function FilaUsuario({ u, roles, puedeEditar, puedeExigir, puedeAsignar, rolesListos }: { u: Usuario; roles: Rol[]; puedeEditar: boolean; puedeExigir: boolean; puedeAsignar: boolean; rolesListos: boolean }) {
  const { t } = useTranslation()
  const { perfil } = useAuth()
  const propia = u.id === perfil?.usuarioId // el servidor rechaza autodesactivarse y cambiarse los propios roles
  const [confirmar, setConfirmar] = useState(false)
  const estado = useEstadoUsuario()
  const [editando, setEditando] = useState(false)
  const [exigiendo, setExigiendo] = useState(false)
  const [restableciendo, setRestableciendo] = useState(false)
  const esAdmin = u.roles.some((r) => r.toUpperCase() === 'ADMIN') // el servidor igual decide (ELEVACION_NO_PERMITIDA)
  const [fallo, setFallo] = useState<unknown>(null)
  const alternar = async () => {
    setFallo(null)
    try {
      await estado.mutateAsync({ id: u.id, activo: !u.activo })
      setConfirmar(false)
    } catch (e) {
      setFallo(e)
    }
  }
  return (
    <>
      <tr className="align-top hover:bg-surface-2">
        <td className="px-4 py-3">
          <p className="font-medium">{u.nombre}</p>
          <p className="text-fg-muted">{u.correo}</p>
        </td>
        <td className="px-4 py-3">{u.roles.length ? u.roles.join(', ') : <span className="text-fg-muted">{t('admin.users.noRoles')}</span>}</td>
        <td className="px-4 py-3">
          {/* Texto + icono de color: el estado no depende solo del tono. */}
          <span className={u.activo ? 'text-ok' : 'text-fg-muted'}>{u.activo ? t('admin.users.active') : t('admin.users.inactive')}</span>
        </td>
        {(puedeEditar || puedeAsignar) && (
          <td className="px-4 py-3">
            {propia ? <span className="text-sm text-fg-muted">{t('admin.users.ownAccount')}</span> : (
            <div className="flex flex-wrap gap-2">
              {puedeEditar && (
                <Button variante="secondary" className="h-9" cargando={estado.isPending} onClick={() => (u.activo ? setConfirmar(true) : void alternar())} aria-label={`${u.activo ? t('admin.users.deactivate') : t('admin.users.activate')}: ${u.correo}`}>
                  {u.activo ? t('admin.users.deactivate') : t('admin.users.activate')}
                </Button>
              )}
              {puedeExigir && !esAdmin && (
                <Button variante="secondary" className="h-9" onClick={() => setExigiendo(true)} aria-label={`${t('admin.users.requirePwdChange')}: ${u.correo}`}>
                  {t('admin.users.requirePwdChange')}
                </Button>
              )}
              {puedeExigir && !esAdmin && (
                <Button variante="secondary" className="h-9" onClick={() => setRestableciendo(true)} aria-label={`${t('admin.users.resetMfa')}: ${u.correo}`}>
                  {t('admin.users.resetMfa')}
                </Button>
              )}
              {puedeAsignar && (
                <Button variante="secondary" className="h-9" disabled={!rolesListos} aria-expanded={editando} onClick={() => setEditando((v) => !v)} aria-label={`${t('admin.users.editRoles')}: ${u.correo}`}>
                  {t('admin.users.editRoles')}
                </Button>
              )}
            </div>
            )}
            {confirmar && (
              <div className="mt-2 space-y-2" role="alertdialog" aria-label={t('admin.users.confirmTitle')}>
                <Alert tipo="info">{t('admin.users.confirmText', { name: u.nombre })}</Alert>
                <div className="flex gap-2">
                  <Button variante="danger" className="h-9" cargando={estado.isPending} onClick={() => void alternar()}>{t('admin.users.confirmYes')}</Button>
                  <Button variante="secondary" className="h-9" onClick={() => setConfirmar(false)}>{t('common.cancel')}</Button>
                </div>
              </div>
            )}
            {fallo !== null && <div className="mt-2"><Alert tipo="error">{mensajeDeError(fallo, t).texto}</Alert></div>}
            {exigiendo && <ExigirCambioDialog u={u} alCerrar={() => setExigiendo(false)} />}
            {restableciendo && <RestablecerMfaDialog u={u} alCerrar={() => setRestableciendo(false)} />}
          </td>
        )}
      </tr>
      {editando && (
        <tr>
          <td colSpan={4} className="bg-surface-2 px-4 py-4">
            <EditarRoles u={u} roles={roles} alTerminar={() => setEditando(false)} />
          </td>
        </tr>
      )}
    </>
  )
}

function EditarRoles({ u, roles, alTerminar }: { u: Usuario; roles: Rol[]; alTerminar: () => void }) {
  const { t } = useTranslation()
  const asignar = useAsignarRoles()
  const [sel, setSel] = useState<string[]>(() => roles.filter((r) => u.roles.includes(r.codigo)).map((r) => r.id))
  const [fallo, setFallo] = useState<unknown>(null)
  const { perfil } = useAuth()
  const guardar = async () => {
    setFallo(null)
    try {
      await asignar.mutateAsync({ id: u.id, rolIds: sel })
      alTerminar()
    } catch (e) {
      setFallo(e)
    }
  }
  return (
    <fieldset className="space-y-3">
      <legend className="text-sm font-semibold">{t('admin.users.rolesOf', { name: u.nombre })}</legend>
      {fallo !== null && <Alert tipo="error">{mensajeDeError(fallo, t).texto}</Alert>}
      <ul className="flex flex-wrap gap-x-6 gap-y-2">
        {roles.map((r) => (
          <li key={r.id}>
            <label className="flex items-center gap-2 text-sm">
              <input type="checkbox" className="size-4 accent-brand" checked={sel.includes(r.id)} disabled={!sel.includes(r.id) && (!otorgable(r, perfil) || sel.length >= MAX_ROLES)} onChange={() => setSel(sel.includes(r.id) ? sel.filter((x) => x !== r.id) : [...sel, r.id])} />
              {r.nombre} <span className="font-mono text-xs text-fg-muted">{r.codigo}</span>
            </label>
          </li>
        ))}
      </ul>
      <div className="flex gap-2">
        <Button className="h-9" cargando={asignar.isPending} onClick={() => void guardar()}>{t('common.save')}</Button>
        <Button variante="secondary" className="h-9" onClick={alTerminar}>{t('common.cancel')}</Button>
      </div>
    </fieldset>
  )
}

function NuevoUsuario({ roles, alTerminar }: { roles: Rol[]; alTerminar: () => void }) {
  const { t } = useTranslation()
  const crear = useCrearUsuario()
  const { perfil } = useAuth()
  const [fallo, setFallo] = useState<unknown>(null)
  const [rolIds, setRolIds] = useState<string[]>([])
  const { register, handleSubmit, formState: { errors } } = useForm<UsuarioForm>({
    resolver: zodResolver(usuarioSchema),
    defaultValues: { correo: '', nombre: '', password: '' },
  })
  const msg = (e?: { message?: string }) => (e?.message ? t(e.message) : undefined)
  const enviar = handleSubmit(async (d) => {
    setFallo(null)
    try {
      await crear.mutateAsync({ ...d, rolIds })
      alTerminar()
    } catch (e) {
      setFallo(e)
    }
  })
  const detalle = fallo ? mensajeDeError(fallo, t) : null
  return (
    <form onSubmit={enviar} noValidate className="space-y-4 rounded-xl border border-line bg-surface p-5" aria-labelledby="nu-titulo">
      <h2 id="nu-titulo" className="font-semibold">{t('admin.users.new')}</h2>
      {detalle && <Alert tipo="error" referencia={detalle.referencia}>{detalle.texto}</Alert>}
      <div className="grid gap-4 sm:grid-cols-2">
        <Field etiqueta={t('admin.users.email')} type="email" autoComplete="off" error={msg(errors.correo)} {...register('correo')} />
        <Field etiqueta={t('admin.users.fullName')} autoComplete="off" error={msg(errors.nombre)} {...register('nombre')} />
        <Field etiqueta={t('admin.users.password')} type="password" autoComplete="new-password" ayuda={t('admin.users.passwordHelp')} error={msg(errors.password)} {...register('password')} />
      </div>
      {roles.length > 0 && (
        <fieldset>
          <legend className="text-sm font-medium">{t('admin.users.initialRoles')}</legend>
          <ul className="mt-2 flex flex-wrap gap-x-6 gap-y-2">
            {roles.map((r) => (
              <li key={r.id}>
                <label className="flex items-center gap-2 text-sm">
                  <input type="checkbox" className="size-4 accent-brand" checked={rolIds.includes(r.id)} disabled={!rolIds.includes(r.id) && (!otorgable(r, perfil) || rolIds.length >= MAX_ROLES)} onChange={() => setRolIds(rolIds.includes(r.id) ? rolIds.filter((x) => x !== r.id) : [...rolIds, r.id])} />
                  {r.nombre}
                </label>
              </li>
            ))}
          </ul>
        </fieldset>
      )}
      <div className="flex gap-2">
        <Button type="submit" cargando={crear.isPending}>{t('admin.users.create')}</Button>
        <Button type="button" variante="secondary" onClick={alTerminar}>{t('common.cancel')}</Button>
      </div>
    </form>
  )
}
