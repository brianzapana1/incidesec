import { useEffect, useId, useRef, useState, type FormEvent } from 'react'
import { useTranslation } from 'react-i18next'
import { mensajeDeError } from '@/shared/lib/errores'
import { Alert } from '@/shared/ui/Alert'
import { Button } from '@/shared/ui/Button'
import { Field } from '@/shared/ui/Field'
import { useRestablecerMfa } from '../hooks/useAdmin'
import type { Usuario } from '../types'

/** Dialogo modal: explica el efecto (revoca factores y codigos, cierra sesiones, queda auditado) y pide la contrasena del operador. La clave vive solo en este estado y se descarta al cerrar. */
export function RestablecerMfaDialog({ u, alCerrar }: { u: Usuario; alCerrar: () => void }) {
  const { t } = useTranslation()
  const ref = useRef<HTMLDialogElement>(null)
  const titulo = useId()
  const restablecer = useRestablecerMfa()
  const [pass, setPass] = useState('')
  const [intento, setIntento] = useState(false)
  const [fallo, setFallo] = useState<unknown>(null)
  const [hecho, setHecho] = useState(false)

  useEffect(() => { ref.current?.showModal() }, [])

  const cerrar = () => { setPass(''); alCerrar() }
  const enviar = async (e: FormEvent) => {
    e.preventDefault()
    setIntento(true)
    if (!pass) return
    setFallo(null)
    try {
      await restablecer.mutateAsync({ id: u.id, passwordActual: pass })
      setPass('')
      setHecho(true)
    } catch (err) {
      setFallo(err) // el dialogo sigue abierto para corregir la contrasena
    }
  }
  const detalle = fallo ? mensajeDeError(fallo, t) : null

  return (
    <dialog ref={ref} aria-labelledby={titulo} aria-modal="true" onCancel={(e) => { e.preventDefault(); if (!restablecer.isPending) cerrar() }} onMouseDown={(e) => { if (e.target === e.currentTarget) { if (!restablecer.isPending) cerrar() } }}
      className="fixed inset-0 m-auto max-h-[90dvh] w-[min(32rem,calc(100%-2rem))] overflow-y-auto rounded-xl border border-line bg-surface p-0 text-fg shadow-xl backdrop:bg-scrim">
      <form onSubmit={(e) => void enviar(e)} noValidate className="space-y-4 p-5">
        <h2 id={titulo} className="text-lg font-semibold">{t('admin.users.resetMfaTitle', { name: u.nombre })}</h2>
        {hecho ? (
          <>
            <Alert tipo="ok">{t('admin.users.resetMfaOk', { name: u.nombre })}</Alert>
            <div className="flex justify-end"><Button type="button" onClick={cerrar}>{t('common.close')}</Button></div>
          </>
        ) : (
          <>
            <p className="text-sm text-fg-muted">{t('admin.users.resetMfaText')}</p>
            {detalle && <Alert tipo="error" referencia={detalle.referencia}>{detalle.texto}</Alert>}
            <Field etiqueta={t('admin.users.operatorPassword')} type="password" autoComplete="current-password" autoFocus value={pass}
              onChange={(e) => setPass(e.target.value)} disabled={restablecer.isPending} error={intento && !pass ? t('validation.required') : undefined} />
            <div className="flex flex-wrap justify-end gap-2">
              <Button type="button" variante="secondary" disabled={restablecer.isPending} onClick={cerrar}>{t('common.cancel')}</Button>
              <Button type="submit" cargando={restablecer.isPending}>{t('admin.users.resetMfaConfirm')}</Button>
            </div>
          </>
        )}
      </form>
    </dialog>
  )
}
