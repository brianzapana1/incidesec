import { useEffect, useId, useRef, useState, type FormEvent } from 'react'
import { useTranslation } from 'react-i18next'
import { CODIGO_6, CODIGO_RECUPERACION } from '@/features/auth/schemas/loginSchema'
import { mensajeDeError } from '@/shared/lib/errores'
import { Alert } from '@/shared/ui/Alert'
import { Button } from '@/shared/ui/Button'
import { Field } from '@/shared/ui/Field'
import { mfaApi } from '../api/mfaApi'
import type { Factor } from '../types'
import { CodigosRecuperacion } from './CodigosRecuperacion'

export type AccionMfa = { tipo: 'regenerar' } | { tipo: 'revocar'; factor: Factor }

/**
 * Dialogo modal para regenerar los codigos de recuperacion o revocar un factor: pide la contrasena y un codigo de segundo factor
 * (obligatorio al regenerar; opcional al revocar). Contrasena, codigo y codigos nuevos solo viven en este estado y se descartan al cerrar.
 */
export function ConfirmarMfaDialog({ accion, alCerrar }: { accion: AccionMfa; alCerrar: (huboCambio: boolean) => void }) {
  const { t } = useTranslation()
  const ref = useRef<HTMLDialogElement>(null)
  const titulo = useId()
  const regenerar = accion.tipo === 'regenerar'
  const [pass, setPass] = useState('')
  const [codigo, setCodigo] = useState('')
  const [intento, setIntento] = useState(false)
  const [ocupado, setOcupado] = useState(false)
  const [fallo, setFallo] = useState<unknown>(null)
  const [hecho, setHecho] = useState(false)
  const [codigos, setCodigos] = useState<string[] | null>(null)

  useEffect(() => { ref.current?.showModal() }, [])

  const c = codigo.trim()
  const codigoValido = c === '' ? !regenerar : CODIGO_6.test(c) || CODIGO_RECUPERACION.test(c)
  const cerrar = () => { setPass(''); setCodigo(''); setCodigos(null); alCerrar(hecho) }

  const enviar = async (e: FormEvent) => {
    e.preventDefault()
    setIntento(true)
    if (!pass || !codigoValido) return
    setOcupado(true)
    setFallo(null)
    try {
      if (accion.tipo === 'regenerar') setCodigos((await mfaApi.regenerarCodigos(pass, c)).codigosRecuperacion)
      else await mfaApi.revocar(accion.factor.id, pass, c || undefined)
      setHecho(true)
      setPass('')
      setCodigo('')
    } catch (err) {
      setFallo(err)
    } finally {
      setOcupado(false)
    }
  }
  const detalle = fallo ? mensajeDeError(fallo, t) : null

  return (
    <dialog ref={ref} aria-labelledby={titulo} aria-modal="true" onCancel={(e) => { e.preventDefault(); if (!ocupado && !codigos) cerrar() }} onMouseDown={(e) => { if (e.target === e.currentTarget) { if (!ocupado && !codigos) cerrar() } }}
      className="fixed inset-0 m-auto max-h-[90dvh] w-[min(32rem,calc(100%-2rem))] overflow-y-auto rounded-xl border border-line bg-surface p-0 text-fg shadow-xl backdrop:bg-scrim">
      <div className="space-y-4 p-5">
        <h2 id={titulo} className="text-lg font-semibold">{regenerar ? t('mfa.regen.title') : t('mfa.revoke.title')}</h2>
        {codigos ? (
          <CodigosRecuperacion codigos={codigos} alCerrar={cerrar} />
        ) : hecho ? (
          <>
            <Alert tipo="ok">{t('mfa.revoke.ok')}</Alert>
            <div className="flex justify-end"><Button type="button" onClick={cerrar}>{t('common.close')}</Button></div>
          </>
        ) : (
          <form onSubmit={(e) => void enviar(e)} noValidate className="space-y-4">
            <p className="text-sm text-fg-muted">{regenerar ? t('mfa.regen.text') : t('mfa.revoke.text')}</p>
            {detalle && <div aria-live="polite"><Alert tipo="error" referencia={detalle.referencia}>{detalle.texto}</Alert></div>}
            <Field etiqueta={t('mfa.currentPassword')} type="password" autoComplete="current-password" autoFocus value={pass} disabled={ocupado}
              onChange={(e) => setPass(e.target.value)} error={intento && !pass ? t('validation.required') : undefined} />
            <Field etiqueta={regenerar ? t('mfa.codeAny') : t('mfa.codeAnyOptional')} autoComplete="one-time-code" spellCheck={false} maxLength={11}
              className="font-mono" value={codigo} disabled={ocupado} onChange={(e) => setCodigo(e.target.value)}
              ayuda={t('mfa.codeAnyHelp')} error={intento && !codigoValido ? t('validation.codeAny') : undefined} />
            <div className="flex flex-wrap justify-end gap-2">
              <Button type="button" variante="secondary" disabled={ocupado} onClick={cerrar}>{t('common.cancel')}</Button>
              <Button type="submit" variante={regenerar ? 'primary' : 'danger'} cargando={ocupado}>{regenerar ? t('mfa.regen.confirm') : t('mfa.revoke.confirm')}</Button>
            </div>
          </form>
        )}
      </div>
    </dialog>
  )
}
