import { useEffect, useId, useRef, useState } from 'react'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { Check, Copy, Eye, EyeOff } from 'lucide-react'
import { useTranslation } from 'react-i18next'
import { fechaHora } from '@/shared/lib/format'
import { mensajeDeError } from '@/shared/lib/errores'
import { Alert } from '@/shared/ui/Alert'
import { Button } from '@/shared/ui/Button'
import { Field } from '@/shared/ui/Field'
import { fuentesApi } from '../api/fuentesApi'
import type { AmbitoCredencial, CredencialGateway, CredencialGatewayCreada, Fuente } from '../types'

const AMBITOS: AmbitoCredencial[] = ['INGESTA', 'POLITICAS', 'ORDENES']
const select = 'h-11 w-full rounded-lg border border-line-strong bg-surface px-3 text-[15px]'
type Accion = { tipo: 'generar' | 'rotar' | 'revocar'; ambito: AmbitoCredencial; cred?: CredencialGateway }

/**
 * Claves tecnicas del GATEWAY de una fuente CORREO (INGESTA, POLITICAS, ORDENES). No es CredencialesDialog (identidades salientes de Wazuh).
 * La clave completa llega una sola vez en la respuesta de crear o rotar y vive solo en el estado de este dialogo: nunca en
 * localStorage, URL, cache de consultas ni registros. La contrasena actual se pide para cada operacion y se borra al terminar.
 */
export function CredencialesGatewayDialog({ fuente, puedeGestionar, puedePublicar, puedeAprobar, alCerrar }:
  { fuente: Fuente; puedeGestionar: boolean; puedePublicar: boolean; puedeAprobar: boolean; alCerrar: () => void }) {
  const { t } = useTranslation()
  const ref = useRef<HTMLDialogElement>(null)
  const idTitulo = useId()
  const qc = useQueryClient()
  const clave = ['fuentes', fuente.id, 'credenciales-gateway']
  const lista = useQuery({ queryKey: clave, queryFn: () => fuentesApi.credencialesGateway(fuente.id), retry: false })
  const [accion, setAccion] = useState<Accion | null>(null)
  const [password, setPassword] = useState('')
  const [dias, setDias] = useState('90')
  const [solapamiento, setSolapamiento] = useState('0')
  const [nueva, setNueva] = useState<CredencialGatewayCreada | null>(null)
  const [visible, setVisible] = useState(false)
  const [copiada, setCopiada] = useState<'no' | 'si' | 'fallo'>('no')
  const [aviso, setAviso] = useState<string | null>(null)
  useEffect(() => { const previo = document.activeElement as HTMLElement | null; ref.current?.showModal(); return () => previo?.focus?.() }, [])

  const alTerminar = () => { setPassword(''); setAccion(null); void qc.invalidateQueries({ queryKey: clave }) }
  const alCrear = (r: CredencialGatewayCreada) => { setNueva(r); setVisible(false); setCopiada('no'); setAviso(null) }
  const diasN = dias ? Number(dias) : undefined
  const generar = useMutation({
    mutationFn: (a: AmbitoCredencial) => fuentesApi.crearCredencialGateway(fuente.id, { passwordActual: password, ambito: a, expiraEnDias: diasN }),
    onSuccess: alCrear, onSettled: alTerminar,
  })
  const rotar = useMutation({
    mutationFn: (c: CredencialGateway) => fuentesApi.rotarCredencialGateway(fuente.id, c.id, { passwordActual: password, solapamientoHoras: Number(solapamiento), expiraEnDias: diasN }),
    onSuccess: alCrear, onSettled: alTerminar,
  })
  const revocar = useMutation({
    mutationFn: (c: CredencialGateway) => fuentesApi.revocarCredencialGateway(fuente.id, c.id, password),
    onSuccess: () => { setNueva(null); setAviso(t('sources.gw.revoked')) }, onSettled: alTerminar,
  })
  const ocupado = generar.isPending || rotar.isPending || revocar.isPending
  const fallo = generar.error ?? rotar.error ?? revocar.error ?? lista.error

  const permitido = (a: AmbitoCredencial) => puedeGestionar && (a === 'INGESTA' || (a === 'POLITICAS' ? puedePublicar : puedeAprobar))
  const sinPermiso = (a: AmbitoCredencial) => (a === 'INGESTA' ? t('errors.ACCESO_DENEGADO') : t(`sources.gw.needs.${a}`))
  const elegir = (a: Accion) => { generar.reset(); rotar.reset(); revocar.reset(); setAviso(null); setPassword(''); setAccion(a) }
  const confirmar = () => {
    if (!accion || !password) return
    if (accion.tipo === 'generar') generar.mutate(accion.ambito)
    else if (accion.cred) (accion.tipo === 'rotar' ? rotar : revocar).mutate(accion.cred)
  }
  const copiar = async () => {
    try { await navigator.clipboard.writeText(nueva?.claveApi ?? ''); setCopiada('si') } catch { setCopiada('fallo') }
  }
  const funcion = accion ? t(`sources.gw.scope.${accion.ambito}`) : ''

  return (
    <dialog ref={ref} aria-labelledby={idTitulo} aria-modal="true" onCancel={(e) => { e.preventDefault(); if (!ocupado) alCerrar() }} onMouseDown={(e) => { if (e.target === e.currentTarget) { if (!ocupado) alCerrar() } }}
      className="fixed inset-0 m-auto max-h-[92dvh] w-[min(44rem,calc(100%-2rem))] overflow-y-auto rounded-xl border border-line bg-surface p-0 text-fg shadow-xl backdrop:bg-scrim">
      <div className="space-y-4 p-5">
        <h2 id={idTitulo} className="text-lg font-semibold">{t('sources.gw.title', { nombre: fuente.nombre })}</h2>
        <p className="text-sm text-fg-muted">{t('sources.gw.help')}</p>
        {fallo != null && <Alert tipo="error" referencia={mensajeDeError(fallo, t).referencia}>{mensajeDeError(fallo, t).texto}</Alert>}
        {aviso && <Alert tipo="ok">{aviso}</Alert>}

        {nueva && (
          <section aria-label={t('sources.gw.newKey', { funcion: t(`sources.gw.scope.${nueva.ambito}`) })} className="space-y-2 rounded-lg border border-warn/50 bg-surface-2 p-3">
            <h3 className="text-sm font-semibold">{t('sources.gw.newKey', { funcion: t(`sources.gw.scope.${nueva.ambito}`) })}</h3>
            <p className="text-sm text-warn">{t('sources.gw.once', { variable: t(`sources.gw.variable.${nueva.ambito}`) })}</p>
            <div className="flex flex-wrap items-center gap-2">
              <input readOnly aria-label={t('sources.gw.newKey', { funcion: t(`sources.gw.scope.${nueva.ambito}`) })} type={visible ? 'text' : 'password'} value={nueva.claveApi}
                autoComplete="off" spellCheck={false} className="h-10 min-w-0 flex-1 rounded-lg border border-line-strong bg-surface px-3 font-mono text-xs" />
              <Button type="button" variante="secondary" onClick={() => setVisible((v) => !v)}>
                {visible ? <EyeOff className="size-4" aria-hidden /> : <Eye className="size-4" aria-hidden />}{visible ? t('sources.gw.hide') : t('sources.gw.show')}
              </Button>
              <Button type="button" onClick={() => void copiar()}>
                {copiada === 'si' ? <Check className="size-4" aria-hidden /> : <Copy className="size-4" aria-hidden />}{copiada === 'si' ? t('sources.gw.copied') : t('sources.gw.copy')}
              </Button>
            </div>
            {copiada === 'fallo' && <p role="alert" className="text-sm text-danger">{t('sources.gw.copyFailed')}</p>}
            <Button type="button" variante="ghost" onClick={() => setNueva(null)}>{t('sources.gw.close')}</Button>
          </section>
        )}

        <ul className="space-y-3">
          {AMBITOS.map((a) => {
            const vigentes = (lista.data ?? []).filter((c) => c.ambito === a && c.vigente).sort((x, y) => y.creadaAt.localeCompare(x.creadaAt))
            const ok = permitido(a)
            return (
              <li key={a} className="space-y-2 rounded-lg border border-line p-3">
                <div className="flex flex-wrap items-start justify-between gap-2">
                  <div>
                    <p className="font-medium">{t(`sources.gw.scope.${a}`)}</p>
                    <p className="font-mono text-xs text-fg-muted">{t(`sources.gw.variable.${a}`)}</p>
                    {!ok && <p className="text-xs text-fg-muted">{sinPermiso(a)}</p>}
                  </div>
                  {vigentes.length === 0 && (
                    <Button type="button" disabled={!ok || ocupado || lista.isPending} title={!ok ? sinPermiso(a) : undefined}
                      aria-label={`${t('sources.gw.generate')}: ${t(`sources.gw.scope.${a}`)}`} onClick={() => elegir({ tipo: 'generar', ambito: a })}>
                      {t('sources.gw.generate')}
                    </Button>
                  )}
                </div>
                {vigentes.length === 0 && !lista.isPending && <p className="text-sm text-fg-muted">{t('sources.gw.none')}</p>}
                {vigentes.map((c) => (
                  <div key={c.id} className="flex flex-wrap items-center justify-between gap-2 text-sm">
                    <span>
                      <span className="font-medium text-ok">{t('sources.gw.active')}</span>{' · '}<span className="font-mono">{c.identificadorPublico}</span>
                      <span className="block text-xs text-fg-muted">
                        {c.expiraAt ? t('sources.gw.expires', { fecha: fechaHora(c.expiraAt) }) : t('sources.gw.noExpiry')}{' · '}
                        {c.ultimoUsoAt ? t('sources.gw.lastUse', { fecha: fechaHora(c.ultimoUsoAt) }) : t('sources.gw.neverUsed')}
                      </span>
                    </span>
                    <span className="flex gap-2">
                      <Button type="button" variante="secondary" className="h-8 px-2" disabled={!ok || ocupado} aria-label={`${t('sources.gw.rotate')}: ${c.identificadorPublico}`}
                        onClick={() => elegir({ tipo: 'rotar', ambito: a, cred: c })}>{t('sources.gw.rotate')}</Button>
                      <Button type="button" variante="danger" className="h-8 px-2" disabled={!ok || ocupado} aria-label={`${t('sources.gw.revoke')}: ${c.identificadorPublico}`}
                        onClick={() => elegir({ tipo: 'revocar', ambito: a, cred: c })}>{t('sources.gw.revoke')}</Button>
                    </span>
                  </div>
                ))}
              </li>
            )
          })}
        </ul>

        {accion && (
          <form onSubmit={(e) => { e.preventDefault(); confirmar() }} noValidate aria-label={t('sources.gw.confirm')} className="space-y-3 rounded-lg border border-line-strong bg-surface-2 p-3">
            <p className="text-sm font-medium">
              {t(accion.tipo === 'generar' ? 'sources.gw.confirmGenerate' : accion.tipo === 'rotar' ? 'sources.gw.confirmRotate' : 'sources.gw.confirmRevoke', { funcion })}
            </p>
            {accion.tipo !== 'revocar' && (
              <div className="grid gap-3 sm:grid-cols-2">
                <div className="space-y-1.5">
                  <label htmlFor="gw-dias" className="block text-sm font-medium">{t('sources.gw.expiry')}</label>
                  <select id="gw-dias" className={select} value={dias} disabled={ocupado} onChange={(e) => setDias(e.target.value)}>
                    {['30', '90', '180', '365'].map((d) => <option key={d} value={d}>{t('sources.gw.expiryDays', { dias: d })}</option>)}
                  </select>
                </div>
                {accion.tipo === 'rotar' && (
                  <div className="space-y-1.5">
                    <label htmlFor="gw-solap" className="block text-sm font-medium">{t('sources.gw.overlap')}</label>
                    <select id="gw-solap" className={select} value={solapamiento} disabled={ocupado} onChange={(e) => setSolapamiento(e.target.value)}>
                      <option value="0">{t('sources.gw.overlapNow')}</option>
                      {['1', '24', '72'].map((h) => <option key={h} value={h}>{t('sources.gw.overlapHours', { horas: h })}</option>)}
                    </select>
                  </div>
                )}
              </div>
            )}
            <Field etiqueta={t('sources.gw.currentPassword')} type="password" value={password} maxLength={128} autoComplete="current-password" disabled={ocupado}
              onChange={(e) => setPassword(e.target.value)} />
            <div className="flex flex-wrap justify-end gap-2">
              <Button type="button" variante="secondary" disabled={ocupado} onClick={() => { setPassword(''); setAccion(null) }}>{t('sources.gw.cancel')}</Button>
              <Button type="submit" variante={accion.tipo === 'revocar' ? 'danger' : 'primary'} cargando={ocupado} disabled={!password}
                title={!password ? t('sources.gw.needPassword') : undefined}>{t('sources.gw.confirm')}</Button>
            </div>
          </form>
        )}

        <div className="flex justify-end">
          <Button type="button" variante="secondary" disabled={ocupado} onClick={alCerrar}>{t('sources.gw.close')}</Button>
        </div>
      </div>
    </dialog>
  )
}
