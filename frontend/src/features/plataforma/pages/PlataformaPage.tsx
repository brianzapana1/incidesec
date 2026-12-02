import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { useState, type FormEvent } from 'react'
import { useTranslation } from 'react-i18next'
import { QrOtpauth } from '@/features/mfa/components/QrOtpauth'
import { ApiError } from '@/shared/api/http'
import { fechaHora } from '@/shared/lib/format'
import { mensajeDeError } from '@/shared/lib/errores'
import { Alert } from '@/shared/ui/Alert'
import { Button } from '@/shared/ui/Button'
import { Field } from '@/shared/ui/Field'
import { DedicadasWazuh } from '../components/DedicadasWazuh'
import { plataformaApi, type Inscripcion, type OrganizacionPlataforma } from '../api/plataformaApi'

const sinReintento = { retry: false } as const

/**
 * Administracion de PLATAFORMA (SUPERADMIN). Sesion propia (cookie HttpOnly distinta de la de organizacion), siempre con TOTP. Solo ve
 * organizaciones, estados y conteos; nunca incidentes, evidencias, correos ni conversaciones. Si el backend no tiene la plataforma
 * habilitada (V6 no aplicada) lo indica.
 */
export default function PlataformaPage() {
  const { t } = useTranslation()
  const yo = useQuery({ queryKey: ['plataforma', 'yo'], queryFn: plataformaApi.yo, ...sinReintento })
  const deshabilitada = yo.error instanceof ApiError && yo.error.status === 404
  return (
    <main className="mx-auto max-w-5xl space-y-6 px-4 py-10">
      <header>
        <h1 className="text-2xl font-semibold tracking-tight">{t('plat.title')}</h1>
        <p className="mt-1 text-fg-muted">{t('plat.subtitle')}</p>
      </header>
      {deshabilitada ? <Alert>{t('plat.disabled')}</Alert> : yo.isPending ? <p className="text-sm text-fg-muted">{t('plat.checking')}</p>
        : yo.data && !yo.isError ? <Panel nombre={yo.data.nombre} /> : <Acceso />}  {/* con un refetch fallido (401 tras cerrar sesion o vencer) React Query conserva `data`: sin !isError la pantalla seguiria mostrando el panel */}
    </main>
  )
}

function Acceso() {
  const { t } = useTranslation()
  const qc = useQueryClient()
  const [modo, setModo] = useState<'login' | 'activar'>('login')
  const [d, setD] = useState({ correo: '', password: '', codigo: '', nueva: '' })
  const [ins, setIns] = useState<Inscripcion | null>(null)
  const [aviso, setAviso] = useState('')
  const login = useMutation({ mutationFn: () => plataformaApi.login(d.correo, d.password, d.codigo),
    onSuccess: () => { setD({ correo: '', password: '', codigo: '', nueva: '' }); void qc.invalidateQueries({ queryKey: ['plataforma'] }) } })
  const inscribir = useMutation({ mutationFn: () => plataformaApi.inscribir(d.correo, d.password), onSuccess: setIns })
  const confirmar = useMutation({ mutationFn: () => plataformaApi.confirmar(d.correo, d.password, d.nueva, d.codigo),
    onSuccess: () => { setIns(null); setModo('login'); setD({ ...d, password: '', codigo: '', nueva: '' }); setAviso(t('plat.activated')) } })
  const error = login.error ?? inscribir.error ?? confirmar.error
  const campo = (k: keyof typeof d) => ({ value: d[k], onChange: (e: { target: { value: string } }) => setD({ ...d, [k]: e.target.value }) })
  const enviar = (e: FormEvent) => {
    e.preventDefault()
    if (modo === 'login') login.mutate()
    else if (!ins) inscribir.mutate()
    else confirmar.mutate()
  }
  return (
    <form onSubmit={enviar} className="max-w-md space-y-4 rounded-xl border border-line bg-surface p-5" aria-labelledby="plat-acceso">
      <h2 id="plat-acceso" className="text-lg font-semibold">{modo === 'login' ? t('plat.login') : t('plat.firstActivation')}</h2>
      {aviso && <Alert tipo="ok">{aviso}</Alert>}
      <Field etiqueta={t('plat.email')} type="email" autoComplete="username" required maxLength={320} {...campo('correo')} />
      <Field etiqueta={modo === 'login' ? t('plat.password') : t('plat.tempPassword')} type="password" autoComplete="current-password" required
        maxLength={128} {...campo('password')} />
      {modo === 'activar' && ins && (
        <div className="space-y-3">
          <p className="text-sm">{t('plat.scan')}</p>
          <QrOtpauth uri={ins.otpauthUri} />
          <p className="text-xs text-fg-muted">{t('plat.manualKey')} <code className="break-all font-mono">{ins.secretoBase32}</code></p>
          <Field etiqueta={t('plat.newPassword')} type="password" autoComplete="new-password" required maxLength={128} {...campo('nueva')} ayuda={t('activar.rules')} />
        </div>
      )}
      {(modo === 'login' || ins) && (
        <Field etiqueta={t('plat.code')} inputMode="numeric" autoComplete="one-time-code" required pattern="\d{6}" maxLength={6} {...campo('codigo')} />
      )}
      {error != null && <Alert tipo="error">{mensajeDeError(error, t).texto}</Alert>}
      <div className="flex flex-wrap gap-2">
        <Button type="submit" cargando={login.isPending || inscribir.isPending || confirmar.isPending}>
          {modo === 'login' ? t('plat.enter') : ins ? t('plat.confirm') : t('plat.continue')}
        </Button>
        <Button type="button" variante="ghost" onClick={() => { setModo(modo === 'login' ? 'activar' : 'login'); setIns(null); setAviso('') }}>
          {modo === 'login' ? t('plat.goActivate') : t('plat.goLogin')}
        </Button>
      </div>
    </form>
  )
}

function estado(o: OrganizacionPlataforma): 'PENDIENTE' | 'VENCIDA' | 'ACTIVA' | 'SUSPENDIDA' {
  if (o.invitacionEstado === 'USADA') return o.activa ? 'ACTIVA' : 'SUSPENDIDA'
  return o.invitacionExpira && new Date(o.invitacionExpira) < new Date() ? 'VENCIDA' : 'PENDIENTE'
}

function Panel({ nombre }: { nombre: string }) {
  const { t } = useTranslation()
  const qc = useQueryClient()
  const orgs = useQuery({ queryKey: ['plataforma', 'orgs'], queryFn: plataformaApi.organizaciones, ...sinReintento })
  const refrescar = () => void qc.invalidateQueries({ queryKey: ['plataforma'] })
  const [n, setN] = useState({ nombre: '', dominio: '', correoAdmin: '', nombreAdmin: '' })
  const [resultado, setResultado] = useState('')
  const crear = useMutation({ mutationFn: () => plataformaApi.crear(n), onSuccess: (r) => {
    setResultado(r.invitacionEnviada ? t('plat.invited') : t('plat.inviteFailed')); setN({ nombre: '', dominio: '', correoAdmin: '', nombreAdmin: '' }); refrescar()
  } })
  // Devuelve si el correo salio (siempre true para suspender/reactivar) para avisar un reenvio fallido.
  const accion = useMutation({ mutationFn: async (a: { id: string; tipo: 'reenviar' | 'suspender' | 'reactivar' }) =>
    a.tipo === 'reenviar' ? (await plataformaApi.reenviar(a.id)).invitacionEnviada : (await plataformaApi.estado(a.id, a.tipo === 'reactivar'), true),
  onSuccess: (enviado, a) => { if (a.tipo === 'reenviar') setResultado(enviado ? t('plat.invited') : t('plat.inviteFailed')); refrescar() } })
  const [sincronizado, setSincronizado] = useState('')
  const sincronizar = useMutation({ mutationFn: (id: string) => plataformaApi.sincronizarPermisos(id),
    onSuccess: (r) => setSincronizado(t('plat.syncDone', { n: r.agregados.length })) })
  const salir = useMutation({ mutationFn: plataformaApi.logout, onSettled: refrescar })
  const enviar = (e: FormEvent) => { e.preventDefault(); setResultado(''); crear.mutate() }
  return (
    <div className="space-y-6">
      <div className="flex flex-wrap items-center justify-between gap-2">
        <p className="text-sm">{t('plat.signedAs', { nombre })}</p>
        <Button variante="ghost" onClick={() => salir.mutate()}>{t('plat.logout')}</Button>
      </div>
      <Alert>{t('plat.noContent')}</Alert>
      <form onSubmit={enviar} className="grid gap-3 rounded-xl border border-line bg-surface p-4 sm:grid-cols-2" aria-labelledby="plat-nueva">
        <h2 id="plat-nueva" className="text-sm font-semibold sm:col-span-2">{t('plat.newOrg')}</h2>
        <Field etiqueta={t('plat.orgName')} required maxLength={160} value={n.nombre} onChange={(e) => setN({ ...n, nombre: e.target.value })} />
        <Field etiqueta={t('plat.domain')} required maxLength={255} value={n.dominio} onChange={(e) => setN({ ...n, dominio: e.target.value })} ayuda={t('plat.domainHelp')} />
        <Field etiqueta={t('plat.adminEmail')} type="email" required maxLength={320} value={n.correoAdmin} onChange={(e) => setN({ ...n, correoAdmin: e.target.value })} />
        <Field etiqueta={t('plat.adminName')} maxLength={160} value={n.nombreAdmin} onChange={(e) => setN({ ...n, nombreAdmin: e.target.value })} />
        <div className="space-y-2 sm:col-span-2">
          {crear.isError && <Alert tipo="error">{mensajeDeError(crear.error, t).texto}</Alert>}
          {resultado && <Alert tipo={resultado === t('plat.invited') ? 'ok' : 'error'}>{resultado}</Alert>}
          <Button type="submit" cargando={crear.isPending}>{t('plat.createAndInvite')}</Button>
        </div>
      </form>
      <DedicadasWazuh />
      <section aria-labelledby="plat-lista" className="space-y-2">
        <h2 id="plat-lista" className="text-lg font-semibold">{t('plat.orgs')}</h2>
        {orgs.isError && <Alert tipo="error">{mensajeDeError(orgs.error, t).texto}</Alert>}
        {accion.isError && <Alert tipo="error">{mensajeDeError(accion.error, t).texto}</Alert>}
        {sincronizar.isError && <Alert tipo="error">{mensajeDeError(sincronizar.error, t).texto}</Alert>}
        {sincronizado && !sincronizar.isError && <Alert tipo="ok">{sincronizado}</Alert>}
        <div className="overflow-x-auto rounded-xl border border-line">
          <table className="w-full min-w-[44rem] text-sm">
            <thead className="bg-surface-2 text-left">
              <tr>
                <th scope="col" className="px-3 py-2">{t('plat.orgName')}</th>
                <th scope="col" className="px-3 py-2">{t('plat.domain')}</th>
                <th scope="col" className="px-3 py-2">{t('plat.state')}</th>
                <th scope="col" className="px-3 py-2">{t('plat.users')}</th>
                <th scope="col" className="px-3 py-2">{t('plat.created')}</th>
                <th scope="col" className="px-3 py-2">{t('plat.actions')}</th>
              </tr>
            </thead>
            <tbody>
              {orgs.data?.map((o) => {
                const e = estado(o)
                return (
                  <tr key={o.id} className="border-t border-line">
                    <td className="px-3 py-2 break-words">{o.nombre}</td>
                    <td className="px-3 py-2 font-mono">{o.dominio}</td>
                    <td className="px-3 py-2">{t(`plat.states.${e}`)}{o.envioEstado === 'FALLIDO' && e === 'PENDIENTE' ? ` · ${t('plat.sendFailed')}` : ''}</td>
                    <td className="px-3 py-2">{o.usuarios}</td>
                    <td className="px-3 py-2">{fechaHora(o.creadaAt)}</td>
                    <td className="space-x-1 px-3 py-2 whitespace-nowrap">
                      {(e === 'PENDIENTE' || e === 'VENCIDA') && <Button variante="secondary" className="h-8 px-2" onClick={() => accion.mutate({ id: o.id, tipo: 'reenviar' })}>{t('plat.resend')}</Button>}
                      {e === 'ACTIVA' && <Button variante="danger" className="h-8 px-2" onClick={() => accion.mutate({ id: o.id, tipo: 'suspender' })}>{t('plat.suspend')}</Button>}
                      {e === 'SUSPENDIDA' && <Button variante="secondary" className="h-8 px-2" onClick={() => accion.mutate({ id: o.id, tipo: 'reactivar' })}>{t('plat.reactivate')}</Button>}
                      <Button variante="ghost" className="h-8 px-2" onClick={() => { setSincronizado(''); sincronizar.mutate(o.id) }}>{t('plat.syncPerms')}</Button>
                    </td>
                  </tr>
                )
              })}
            </tbody>
          </table>
        </div>
      </section>
    </div>
  )
}
