import { useEffect, useId, useRef, useState, type FormEvent } from 'react'
import { useTranslation } from 'react-i18next'
import { mensajeDeError } from '@/shared/lib/errores'
import { Alert } from '@/shared/ui/Alert'
import { Button } from '@/shared/ui/Button'
import { Field } from '@/shared/ui/Field'
import { useActualizarFuente, useCrearFuente } from '../hooks/useFuentes'
import { CONFIG_POR_TIPO, MODOS_POR_TIPO, TIPOS, type Fuente, type ModoFuente, type TipoFuenteConfig } from '../types'

const select = 'h-11 w-full rounded-lg border border-line-strong bg-surface px-3 text-[15px]'

/**
 * Crear o modificar una fuente. NUNCA pide ni muestra secretos: solo el identificador de la referencia en el gestor de secretos.
 * Tipo y clave no cambian despues de crear. Una fuente activa no se modifica (el servidor responde 409 FUENTE_ACTIVA; aqui ni se ofrece).
 */
export function FuenteFormDialog({ fuente, alCerrar, alGuardar }: { fuente?: Fuente; alCerrar: () => void; alGuardar: (clave: string) => void }) {
  const { t } = useTranslation()
  const ref = useRef<HTMLDialogElement>(null)
  const idTitulo = useId()
  const crear = useCrearFuente()
  const actualizar = useActualizarFuente()
  const [tipo, setTipo] = useState<TipoFuenteConfig>(fuente?.tipo ?? 'API')
  const [clave, setClave] = useState(fuente?.clave ?? '')
  const [nombre, setNombre] = useState(fuente?.nombre ?? '')
  const [modo, setModo] = useState<ModoFuente>(fuente?.modo ?? MODOS_POR_TIPO[fuente?.tipo ?? 'API'][0])
  const [endpoint, setEndpoint] = useState(fuente?.endpointPublico ?? '')
  const [intervalo, setIntervalo] = useState(fuente?.intervaloSegundos?.toString() ?? '3600')
  const [referencia, setReferencia] = useState('') // la API no devuelve la referencia: vacio = no cambiar tampoco aqui (se reenvia solo si se escribe)
  const [config, setConfig] = useState<Record<string, unknown>>(fuente?.configuracion ?? {})
  const [intento, setIntento] = useState(false)
  const [fallo, setFallo] = useState<unknown>(null)
  const enviando = crear.isPending || actualizar.isPending

  // devuelve el foco al elemento que abrio el dialogo al cerrarse
  useEffect(() => { const previo = document.activeElement as HTMLElement | null; ref.current?.showModal(); return () => previo?.focus?.() }, [])

  const modos = MODOS_POR_TIPO[tipo]
  const pull = modo === 'PULL'
  const errClave = intento && !/^[A-Za-z0-9][A-Za-z0-9_.-]{0,99}$/.test(clave) ? t('sources.form.keyHelp') : undefined
  const errNombre = intento && !nombre.trim() ? t('sources.form.required') : undefined
  const errIntervalo = intento && pull && !(Number(intervalo) >= 30 && Number(intervalo) <= 86400) ? t('sources.form.intervalHelp') : undefined

  const cambiarTipo = (n: TipoFuenteConfig) => { setTipo(n); setModo(MODOS_POR_TIPO[n][0]); setConfig({}) }

  const enviar = async (e: FormEvent) => {
    e.preventDefault()
    setIntento(true)
    // intento aun es false en este render: se valida sin depender de el (si no, el primer envio con datos invalidos pasaba)
    const claveMal = !fuente && !/^[A-Za-z0-9][A-Za-z0-9_.-]{0,99}$/.test(clave)
    const intervaloMal = pull && !(Number(intervalo) >= 30 && Number(intervalo) <= 86400)
    if (claveMal || !nombre.trim() || intervaloMal) return
    setFallo(null)
    const cfg: Record<string, string | boolean> = {}
    for (const c of CONFIG_POR_TIPO[tipo]) {
      const v = config[c.clave]
      if (c.booleano) { if (typeof v === 'boolean') cfg[c.clave] = v } else if (typeof v === 'string' && v.trim()) cfg[c.clave] = v.trim()
    }
    const datos = {
      nombre: nombre.trim(), modo, endpointPublico: endpoint.trim() || undefined, configuracion: cfg,
      referenciaSecreto: referencia.trim() || undefined, intervaloSegundos: pull ? Number(intervalo) : undefined,
    }
    try {
      if (fuente) await actualizar.mutateAsync({ id: fuente.id, datos })
      else await crear.mutateAsync({ tipo, clave: clave.trim(), ...datos })
      alGuardar(fuente?.clave ?? clave.trim())
      alCerrar()
    } catch (err) {
      setFallo(err)
    }
  }
  const detalle = fallo ? mensajeDeError(fallo, t) : null

  return (
    <dialog ref={ref} aria-labelledby={idTitulo} aria-modal="true" onCancel={(e) => { e.preventDefault(); if (!enviando) alCerrar() }} onMouseDown={(e) => { if (e.target === e.currentTarget) { if (!enviando) alCerrar() } }}
      className="fixed inset-0 m-auto max-h-[92dvh] w-[min(36rem,calc(100%-2rem))] overflow-y-auto rounded-xl border border-line bg-surface p-0 text-fg shadow-xl backdrop:bg-scrim">
      <form onSubmit={(e) => void enviar(e)} noValidate className="space-y-4 p-5">
        <h2 id={idTitulo} className="text-lg font-semibold">{fuente ? t('sources.edit') : t('sources.new')}</h2>
        {detalle && <Alert tipo="error" referencia={detalle.referencia}>{detalle.texto}</Alert>}
        <div className="space-y-1.5">
          <label htmlFor="fu-tipo" className="block text-sm font-medium">{t('sources.type')}</label>
          <select id="fu-tipo" className={select} value={tipo} disabled={!!fuente || enviando} onChange={(e) => cambiarTipo(e.target.value as TipoFuenteConfig)}>
            {TIPOS.map((x) => <option key={x} value={x}>{t(`sources.types.${x}`)}</option>)}
          </select>
        </div>
        <Field etiqueta={t('sources.key')} value={clave} disabled={!!fuente || enviando} onChange={(e) => setClave(e.target.value)} ayuda={t('sources.form.keyHelp')} error={errClave} maxLength={100} />
        <Field etiqueta={t('sources.name')} value={nombre} disabled={enviando} onChange={(e) => setNombre(e.target.value)} error={errNombre} maxLength={160} />
        <div className="space-y-1.5">
          <label htmlFor="fu-modo" className="block text-sm font-medium">{t('sources.mode')}</label>
          <select id="fu-modo" className={select} value={modo} disabled={enviando || modos.length === 1} onChange={(e) => setModo(e.target.value as ModoFuente)}>
            {modos.map((m) => <option key={m} value={m}>{t(`sources.modes.${m}`)}</option>)}
          </select>
        </div>
        {pull && (
          <>
            <Field etiqueta={t('sources.endpoint')} type="url" value={endpoint} disabled={enviando} onChange={(e) => setEndpoint(e.target.value)} ayuda={t('sources.form.endpointHelp')} maxLength={500} />
            <Field etiqueta={t('sources.interval')} type="number" min={30} max={86400} value={intervalo} disabled={enviando} onChange={(e) => setIntervalo(e.target.value)} ayuda={t('sources.form.intervalHelp')} error={errIntervalo} />
          </>
        )}
        <Field etiqueta={t('sources.secretRef')} value={referencia} disabled={enviando} autoComplete="off" onChange={(e) => setReferencia(e.target.value)} ayuda={t('sources.form.secretHelp')} maxLength={250}
          placeholder={fuente?.tieneReferenciaSecreto ? t('sources.hasSecret') : undefined} />
        <fieldset className="space-y-3 rounded-lg border border-line p-3">
          <legend className="px-1 text-sm font-medium">{t('sources.form.configTitle')}</legend>
          {CONFIG_POR_TIPO[tipo].map((c) => c.opciones ? (
            <div key={c.clave} className="space-y-1.5">
              <label htmlFor={`fu-cfg-${c.clave}`} className="block text-sm font-medium">{t(`sources.config.${c.clave}`)}</label>
              <select id={`fu-cfg-${c.clave}`} className={select} disabled={enviando} value={typeof config[c.clave] === 'string' ? (config[c.clave] as string) : c.opciones[0]}
                onChange={(e) => setConfig({ ...config, [c.clave]: e.target.value })}>
                {c.opciones.map((o) => <option key={o} value={o}>{t(`sources.options.${o}`)}</option>)}
              </select>
            </div>
          ) : c.booleano ? (
            <label key={c.clave} className="flex items-center gap-2 text-sm">
              <input type="checkbox" checked={config[c.clave] === true} disabled={enviando} onChange={(e) => setConfig({ ...config, [c.clave]: e.target.checked })} />
              {t(`sources.config.${c.clave}`)}
            </label>
          ) : (
            <Field key={c.clave} etiqueta={t(`sources.config.${c.clave}`)} value={typeof config[c.clave] === 'string' ? (config[c.clave] as string) : ''} maxLength={200} disabled={enviando}
              onChange={(e) => setConfig({ ...config, [c.clave]: e.target.value })} />
          ))}
        </fieldset>
        <div className="flex flex-wrap justify-end gap-2">
          <Button type="button" variante="secondary" disabled={enviando} onClick={alCerrar}>{t('sources.form.cancel')}</Button>
          <Button type="submit" cargando={enviando}>{fuente ? t('sources.form.save') : t('sources.form.create')}</Button>
        </div>
      </form>
    </dialog>
  )
}
