import { useEffect, useId, useRef, useState, type FormEvent } from 'react'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { useTranslation } from 'react-i18next'
import { fechaHora } from '@/shared/lib/format'
import { mensajeDeError } from '@/shared/lib/errores'
import { Alert } from '@/shared/ui/Alert'
import { Button } from '@/shared/ui/Button'
import { Field } from '@/shared/ui/Field'
import { fuentesApi } from '../api/fuentesApi'
import type { Fuente, PropositoCredencial } from '../types'

const select = 'h-11 w-full rounded-lg border border-line-strong bg-surface px-3 text-[15px]'

/**
 * Identidades de servicio de una fuente Wazuh (V7). El secreto se escribe una vez, viaja solo en el POST y NUNCA se vuelve a mostrar:
 * la lista solo trae usuario, proposito, estado y fechas. Registrar otra del mismo proposito la rota. Exige la contrasena actual.
 */
export function CredencialesDialog({ fuente, alCerrar }: { fuente: Fuente; alCerrar: () => void }) {
  const { t } = useTranslation()
  const ref = useRef<HTMLDialogElement>(null)
  const idTitulo = useId()
  const qc = useQueryClient()
  const clave = ['fuentes', fuente.id, 'credenciales']
  const lista = useQuery({ queryKey: clave, queryFn: () => fuentesApi.credenciales(fuente.id), retry: false })
  const [proposito, setProposito] = useState<PropositoCredencial>('INDEXER')
  const [usuario, setUsuario] = useState('')
  const [secreto, setSecreto] = useState('')
  const [password, setPassword] = useState('')
  const [aviso, setAviso] = useState<string | null>(null)
  const limpiar = () => { setSecreto(''); setPassword('') }
  const registrar = useMutation({
    mutationFn: () => fuentesApi.registrarCredencial(fuente.id, { proposito, usuario: usuario.trim(), secreto, passwordActual: password }),
    onSuccess: (r) => { qc.setQueryData(clave, r); setAviso(t('sources.creds.saved')); setUsuario('') },
    onSettled: limpiar,
  })
  const revocar = useMutation({
    mutationFn: (p: PropositoCredencial) => fuentesApi.revocarCredencial(fuente.id, p, password),
    onSuccess: (r) => { qc.setQueryData(clave, r); setAviso(t('sources.creds.revoked')) },
    onSettled: limpiar,
  })
  useEffect(() => { const previo = document.activeElement as HTMLElement | null; ref.current?.showModal(); return () => previo?.focus?.() }, [])
  const ocupado = registrar.isPending || revocar.isPending
  const fallo = registrar.error ?? revocar.error ?? lista.error
  const enviar = (e: FormEvent) => { e.preventDefault(); setAviso(null); registrar.mutate() }

  return (
    <dialog ref={ref} aria-labelledby={idTitulo} aria-modal="true" onCancel={(e) => { e.preventDefault(); if (!ocupado) alCerrar() }} onMouseDown={(e) => { if (e.target === e.currentTarget) { if (!ocupado) alCerrar() } }}
      className="fixed inset-0 m-auto max-h-[92dvh] w-[min(40rem,calc(100%-2rem))] overflow-y-auto rounded-xl border border-line bg-surface p-0 text-fg shadow-xl backdrop:bg-scrim">
      <form onSubmit={enviar} noValidate className="space-y-4 p-5">
        <h2 id={idTitulo} className="text-lg font-semibold">{t('sources.creds.title', { nombre: fuente.nombre })}</h2>
        <p className="text-sm text-fg-muted">{t('sources.creds.help')}</p>
        {fallo != null && <Alert tipo="error">{mensajeDeError(fallo, t).texto}</Alert>}
        {aviso && <Alert tipo="ok">{aviso}</Alert>}
        {lista.data && lista.data.length > 0 && (
          <ul className="space-y-1 text-sm">
            {lista.data.map((c) => (
              <li key={c.id} className="flex flex-wrap items-center justify-between gap-2 rounded-lg border border-line px-3 py-2">
                <span>
                  <span className="font-medium">{t(`sources.creds.purpose.${c.proposito}`)}</span>{' · '}<span className="font-mono">{c.usuario}</span>{' · '}
                  {t(`sources.creds.state.${c.estado}`)}
                  <span className="block text-xs text-fg-muted">{t('sources.creds.created', { fecha: fechaHora(c.creadaAt) })}
                    {c.ultimoUsoAt ? ` · ${t('sources.creds.used', { fecha: fechaHora(c.ultimoUsoAt) })}` : ''}</span>
                </span>
                {c.estado === 'ACTIVA' && (
                  <Button type="button" variante="danger" className="h-8 px-2" disabled={ocupado || !password}
                    title={!password ? t('sources.creds.needPassword') : undefined} onClick={() => { setAviso(null); revocar.mutate(c.proposito) }}>
                    {t('sources.creds.revoke')}
                  </Button>
                )}
              </li>
            ))}
          </ul>
        )}
        <div className="space-y-1.5">
          <label htmlFor="cr-proposito" className="block text-sm font-medium">{t('sources.creds.purposeLabel')}</label>
          <select id="cr-proposito" className={select} value={proposito} disabled={ocupado} onChange={(e) => setProposito(e.target.value as PropositoCredencial)}>
            <option value="INDEXER">{t('sources.creds.purpose.INDEXER')}</option>
            <option value="MANAGER">{t('sources.creds.purpose.MANAGER')}</option>
          </select>
        </div>
        <Field etiqueta={t('sources.creds.user')} value={usuario} maxLength={128} autoComplete="off" disabled={ocupado} onChange={(e) => setUsuario(e.target.value)} />
        <Field etiqueta={t('sources.creds.secret')} type="password" value={secreto} maxLength={1024} autoComplete="new-password" disabled={ocupado}
          onChange={(e) => setSecreto(e.target.value)} ayuda={t('sources.creds.secretHelp')} />
        <Field etiqueta={t('sources.creds.currentPassword')} type="password" value={password} maxLength={200} autoComplete="current-password" disabled={ocupado}
          onChange={(e) => setPassword(e.target.value)} />
        <div className="flex flex-wrap justify-end gap-2">
          <Button type="button" variante="secondary" disabled={ocupado} onClick={alCerrar}>{t('sources.form.cancel')}</Button>
          <Button type="submit" cargando={registrar.isPending} disabled={!usuario.trim() || !secreto || !password}>{t('sources.creds.save')}</Button>
        </div>
      </form>
    </dialog>
  )
}
