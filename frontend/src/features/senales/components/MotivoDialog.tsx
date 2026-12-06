import { useEffect, useId, useRef, useState, type FormEvent, type ReactNode } from 'react'
import { useTranslation } from 'react-i18next'
import { mensajeDeError } from '@/shared/lib/errores'
import { Alert } from '@/shared/ui/Alert'
import { Button } from '@/shared/ui/Button'

interface Props {
  titulo: string
  /** Etiqueta del campo de texto. */
  etiqueta: string
  obligatorio: boolean
  confirmar: string
  /** Contenido extra antes del campo (p. ej. selector de incidente). */
  children?: ReactNode
  /** Si rechaza, el dialogo sigue abierto y muestra el error traducido. */
  onConfirmar: (texto: string) => Promise<unknown>
  /** Validacion adicional (p. ej. incidente elegido); devuelve el mensaje de error o null. */
  validar?: () => string | null
  alCerrar: () => void
}

/** Dialogo modal con un motivo/nota. El texto vive solo en este estado y se descarta al cerrar (nada se guarda en el navegador). */
export function MotivoDialog({ titulo, etiqueta, obligatorio, confirmar, children, onConfirmar, validar, alCerrar }: Props) {
  const { t } = useTranslation()
  const ref = useRef<HTMLDialogElement>(null)
  const idTitulo = useId()
  const idCampo = useId()
  const [texto, setTexto] = useState('')
  const [intento, setIntento] = useState(false)
  const [enviando, setEnviando] = useState(false)
  const [fallo, setFallo] = useState<unknown>(null)

  // devuelve el foco al elemento que abrio el dialogo al cerrarse
  useEffect(() => { const previo = document.activeElement as HTMLElement | null; ref.current?.showModal(); return () => previo?.focus?.() }, [])

  const errorExtra = intento ? (validar?.() ?? null) : null
  const errorTexto = intento && obligatorio && !texto.trim() ? t('senales.detail.reasonRequired') : null

  const enviar = async (e: FormEvent) => {
    e.preventDefault()
    setIntento(true)
    if ((obligatorio && !texto.trim()) || validar?.()) return
    setFallo(null)
    setEnviando(true)
    try {
      await onConfirmar(texto.trim())
      alCerrar()
    } catch (err) {
      setFallo(err)
    } finally {
      setEnviando(false)
    }
  }
  const detalle = fallo ? mensajeDeError(fallo, t) : null

  return (
    <dialog ref={ref} aria-labelledby={idTitulo} aria-modal="true" onCancel={(e) => { e.preventDefault(); if (!enviando) alCerrar() }} onMouseDown={(e) => { if (e.target === e.currentTarget) { if (!enviando) alCerrar() } }}
      className="fixed inset-0 m-auto max-h-[90dvh] w-[min(32rem,calc(100%-2rem))] overflow-y-auto rounded-xl border border-line bg-surface p-0 text-fg shadow-xl backdrop:bg-scrim">
      <form onSubmit={(e) => void enviar(e)} noValidate className="space-y-4 p-5">
        <h2 id={idTitulo} className="text-lg font-semibold">{titulo}</h2>
        {detalle && <Alert tipo="error" referencia={detalle.referencia}>{detalle.texto}</Alert>}
        {children}
        {errorExtra && <p role="alert" className="text-sm text-danger">{errorExtra}</p>}
        <div className="space-y-1.5">
          <label htmlFor={idCampo} className="block text-sm font-medium">{etiqueta}</label>
          <textarea id={idCampo} rows={4} maxLength={1000} value={texto} onChange={(e) => setTexto(e.target.value)} disabled={enviando} autoFocus
            aria-invalid={errorTexto ? true : undefined} aria-describedby={errorTexto ? `${idCampo}-err` : undefined}
            className="w-full rounded-lg border border-line-strong bg-surface p-3 text-[15px] focus:border-focus" />
          {errorTexto && <p id={`${idCampo}-err`} role="alert" className="text-sm text-danger">{errorTexto}</p>}
        </div>
        <div className="flex flex-wrap justify-end gap-2">
          <Button type="button" variante="secondary" disabled={enviando} onClick={alCerrar}>{t('senales.detail.cancel')}</Button>
          <Button type="submit" cargando={enviando}>{confirmar}</Button>
        </div>
      </form>
    </dialog>
  )
}
