import { useEffect, useId, useRef, useState, type FormEvent } from 'react'
import { useTranslation } from 'react-i18next'
import { Alert } from '@/shared/ui/Alert'
import { Button } from '@/shared/ui/Button'
import { Field } from '@/shared/ui/Field'
import type { Politica } from '../types'
import { Impacto } from './PoliticaPasswordTab'

/** Confirmacion modal antes de guardar: resumen de cambios, impacto y contrasena actual (reautenticacion). */
export function ConfirmarGuardado({ politica, cambios, enviando, error, alConfirmar, alCancelar }: {
  politica: Politica
  cambios: [string, string, string][]
  enviando: boolean
  error: { texto: string; referencia?: string } | null
  alConfirmar: (passwordActual: string) => void
  alCancelar: () => void
}) {
  const { t } = useTranslation()
  const ref = useRef<HTMLDialogElement>(null)
  const titulo = useId()
  const [pass, setPass] = useState('')
  const [intento, setIntento] = useState(false)

  useEffect(() => {
    ref.current?.showModal()
  }, [])

  const enviar = (e: FormEvent) => {
    e.preventDefault()
    setIntento(true)
    if (pass) alConfirmar(pass)
  }

  return (
    <dialog ref={ref} aria-labelledby={titulo} aria-modal="true" onCancel={(e) => { e.preventDefault(); if (!enviando) alCancelar() }} onMouseDown={(e) => { if (e.target === e.currentTarget) { if (!enviando) alCancelar() } }}
      className="fixed inset-0 m-auto max-h-[90dvh] w-[min(36rem,calc(100%-2rem))] overflow-y-auto rounded-xl border border-line bg-surface p-0 text-fg shadow-xl backdrop:bg-scrim">
      <form onSubmit={enviar} noValidate className="space-y-4 p-5">
        <h2 id={titulo} className="text-lg font-semibold">{t('security.confirmTitle')}</h2>
        {error && <Alert tipo="error" referencia={error.referencia}>{error.texto}</Alert>}
        <div>
          <p className="mb-1 text-sm font-medium">{t('security.changes')}</p>
          <ul className="space-y-1 text-sm">
            {cambios.map(([k, a, b]) => <li key={k}><span className="font-medium">{k}:</span> {a} → {b}</li>)}
          </ul>
        </div>
        <Impacto p={politica} />
        <Field etiqueta={t('security.currentPassword')} ayuda={t('security.currentPasswordHelp')} type="password" autoComplete="current-password" autoFocus
          value={pass} onChange={(e) => setPass(e.target.value)} disabled={enviando} error={intento && !pass ? t('validation.required') : undefined} />
        <div className="flex flex-wrap justify-end gap-2">
          <Button type="button" variante="secondary" disabled={enviando} onClick={alCancelar}>{t('common.cancel')}</Button>
          <Button type="submit" cargando={enviando}>{enviando ? t('security.saving') : t('security.confirmSave')}</Button>
        </div>
      </form>
    </dialog>
  )
}
