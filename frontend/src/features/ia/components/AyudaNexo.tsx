import { useContext, useEffect, useId, useRef, useState } from 'react'
import { createPortal } from 'react-dom'
import { useTranslation } from 'react-i18next'
import { AuthContext } from '@/features/auth/state/authContext'
import { ApiError } from '@/shared/api/http'
import { contextualApi } from '../api/contextualApi'
import { cacheNexo, claveCacheNexo } from '../lib/cacheNexo'
import { NexoIcono } from './NexoIcono'
import { TextoMarkdown } from './TextoMarkdown'

type Estado = 'preparando' | 'escribiendo' | 'listo' | 'fallo'
interface Posicion { left: number; ancho: number; top?: number; bottom?: number; max: number }

const ANCHO = 380

/**
 * Nexo contextual junto al titulo de una seccion. Hover: animacion y tooltip (sin consultar nada). Clic: abre un popover anclado al boton y pide al servidor UNA explicacion
 * de la seccion con los datos que el usuario ya puede ver (recurso, formulario provisional); el texto aparece a medida que el modelo lo genera. No es una conversacion: no hay
 * campo de texto, no abre el asistente flotante ni crea conversaciones. Se cierra con la X, Escape o un clic exterior y detiene la generacion. Dentro de un <dialog> modal
 * el popover se monta DENTRO de ese dialog (la capa superior del navegador queda por encima de cualquier z-index). Si Nexo no esta disponible se muestra el glosario revisado
 * con un aviso explicito de que no es una explicacion personalizada.
 */
export function AyudaNexo({ tema, tipoRecurso, recursoId, formulario, datos }: { tema: string; tipoRecurso?: 'SENAL' | 'INCIDENTE'; recursoId?: string; formulario?: Record<string, string>; datos?: Record<string, unknown> }) {
  const { t, i18n } = useTranslation()
  const auth = useContext(AuthContext)
  const [abierto, setAbierto] = useState(false)
  const [estado, setEstado] = useState<Estado>('preparando')
  const [texto, setTexto] = useState('')
  const [pos, setPos] = useState<Posicion | null>(null)
  const [destino, setDestino] = useState<HTMLElement | null>(null)
  const boton = useRef<HTMLButtonElement>(null)
  const panel = useRef<HTMLDivElement>(null)
  const cerrar = useRef<HTMLButtonElement>(null)
  const control = useRef<AbortController | null>(null)
  const idTitulo = useId()
  const titulo = t(`nexoHelp.topics.${tema}.title`)
  const idioma = i18n.language?.startsWith('en') ? 'en' : 'es'

  const colocar = () => {
    const b = boton.current
    if (!b) return
    const r = b.getBoundingClientRect()
    const vw = window.innerWidth, vh = window.innerHeight
    const ancho = Math.min(ANCHO, vw - 16)
    const left = Math.min(Math.max(8, r.left), vw - ancho - 8)
    const abajo = vh - r.bottom - 16, arriba = r.top - 16
    setPos(abajo >= 240 || abajo >= arriba ? { left, ancho, top: r.bottom + 8, max: Math.max(160, Math.min(400, abajo)) } : { left, ancho, bottom: vh - r.top + 8, max: Math.max(160, Math.min(400, arriba)) })
  }

  const generar = () => {
    control.current?.abort()
    const campos = datos ? Object.keys(datos).slice(0, 40).map((k) => ({ clave: k, etiqueta: t(`senales.fields.${k}`, { defaultValue: k }) })) : undefined
    const clave = claveCacheNexo({ usuarioId: auth?.perfil?.usuarioId, organizacionId: auth?.perfil?.organizacionId, permisos: auth?.perfil?.permisos, idioma, tema, tipoRecurso, recursoId, formulario, datos })
    const guardada = cacheNexo.leer(clave) // misma seccion y mismos datos en esta sesion: se muestra la explicacion ya generada, sin volver a consultar al modelo
    if (guardada) {
      // Se revalida ANTES de mostrar (permisos vigentes y recurso existente en su organizacion) y se audita la reutilizacion; no se ejecuta el modelo.
      const c = new AbortController()
      control.current = c
      setTexto('')
      setEstado('preparando')
      contextualApi.reutilizada({ tema, tipoRecurso, recursoId, idioma, formulario, campos }).then(() => {
        if (control.current !== c) return
        setTexto(guardada)
        setEstado('listo')
      }).catch((e) => {
        if (control.current !== c) return
        // Acceso retirado, registro inexistente o solicitud invalida: la entrada se descarta y NO se regenera por cuenta propia (el usuario puede reintentar y el servidor decidira).
        if (e instanceof ApiError && (e.status === 403 || e.status === 400 || (e.status === 404 && e.codigo === 'NO_ENCONTRADO'))) { cacheNexo.borrar(clave); setEstado('fallo'); return }
        // La revalidacion no esta disponible (servidor sin el endpoint, red, 5xx): se muestra la explicacion ya generada para esta misma persona y contexto, sin consultar al modelo.
        setTexto(guardada)
        setEstado('listo')
      })
      return
    }
    const c = new AbortController()
    control.current = c
    setTexto('')
    setEstado('preparando')
    let acumulado = ''
    contextualApi.explicar({ tema, tipoRecurso, recursoId, idioma, formulario, campos }, (f) => {
      if (control.current !== c) return // respuesta tardia de una solicitud anterior: no se mezcla
      acumulado += f
      setTexto(acumulado)
      setEstado('escribiendo')
    }, c.signal).then((final) => {
      if (control.current !== c) return
      setTexto(final)
      cacheNexo.guardar(clave, final)
      setEstado('listo')
    }).catch(() => {
      if (control.current !== c || c.signal.aborted) return
      setEstado('fallo')
    })
  }

  const cierra = () => {
    control.current?.abort()
    control.current = null
    setAbierto(false)
    boton.current?.focus()
  }

  const alternar = () => {
    if (abierto) return cierra()
    setDestino((boton.current?.closest('dialog') as HTMLElement | null) ?? document.body)
    colocar()
    setAbierto(true)
    generar()
  }

  useEffect(() => {
    if (!abierto) return
    const fuera = (e: PointerEvent) => {
      const n = e.target as Node
      if (panel.current?.contains(n) || boton.current?.contains(n)) return
      control.current?.abort()
      control.current = null
      setAbierto(false)
    }
    // captura en window: Escape cierra SOLO este popover y no el formulario o dialogo que lo contiene
    const tecla = (e: KeyboardEvent) => {
      if (e.key !== 'Escape') return
      e.preventDefault()
      e.stopImmediatePropagation()
      control.current?.abort()
      control.current = null
      setAbierto(false)
      boton.current?.focus()
    }
    const mover = () => colocar()
    document.addEventListener('pointerdown', fuera)
    window.addEventListener('keydown', tecla, true)
    window.addEventListener('resize', mover)
    window.addEventListener('scroll', mover, true)
    cerrar.current?.focus()
    return () => {
      document.removeEventListener('pointerdown', fuera)
      window.removeEventListener('keydown', tecla, true)
      window.removeEventListener('resize', mover)
      window.removeEventListener('scroll', mover, true)
    }
  }, [abierto, pos !== null]) // eslint-disable-line react-hooks/exhaustive-deps

  useEffect(() => () => control.current?.abort(), [])

  if (auth && !auth.tienePermiso('IA_USAR')) return null

  const sinTexto = estado === 'preparando'
  return (
    <span className="inline-flex align-middle">
      <button ref={boton} type="button" aria-expanded={abierto} aria-haspopup="dialog" aria-label={t('nexoHelp.ui.open', { tema: titulo })} title={t('nexoHelp.ui.hint')}
        onClick={alternar}
        className="nexo-ayuda inline-flex size-6 items-center justify-center rounded-full border border-line bg-surface text-brand transition-transform duration-200 hover:scale-110 hover:border-brand focus-visible:outline focus-visible:outline-2 focus-visible:outline-offset-2 motion-reduce:transition-none motion-reduce:hover:scale-100">
        <NexoIcono className="size-4" />
      </button>
      {abierto && pos && destino && createPortal(
        <div ref={panel} role="dialog" aria-modal="false" aria-labelledby={idTitulo}
          onClick={(e) => e.stopPropagation()} onPointerDown={(e) => e.stopPropagation()} onKeyDown={(e) => e.stopPropagation()}
          style={{ position: 'fixed', left: pos.left, width: pos.ancho, top: pos.top, bottom: pos.bottom, maxHeight: pos.max, zIndex: 2147483000 }}
          className="flex flex-col rounded-xl border border-line bg-surface text-left text-sm font-normal text-fg shadow-xl">
          <div className="flex items-center gap-1.5 border-b border-line px-3 py-2">
            <NexoIcono className="size-4 shrink-0 text-brand" />
            <p id={idTitulo} className="min-w-0 flex-1 truncate font-semibold">{t('nexoHelp.ui.heading')} · <span className="font-normal text-fg-muted">{titulo}</span></p>
            <button ref={cerrar} type="button" onClick={cierra} aria-label={t('nexoHelp.ui.close')}
              className="inline-flex size-7 shrink-0 items-center justify-center rounded-md text-fg-muted hover:bg-surface-2 hover:text-fg focus-visible:outline focus-visible:outline-2">
              <span aria-hidden>✕</span>
            </button>
          </div>
          <div className="min-h-0 flex-1 space-y-2 overflow-y-auto px-3 py-2" aria-live="polite" aria-busy={estado === 'preparando' || estado === 'escribiendo'}>
            {sinTexto && (
              <p role="status" className="flex items-center gap-2 text-fg-muted">
                <span aria-hidden className="inline-flex gap-1">
                  {[0, 1, 2].map((i) => <span key={i} className="size-1.5 animate-pulse rounded-full bg-brand motion-reduce:animate-none" style={{ animationDelay: `${i * 160}ms` }} />)}
                </span>
                {t('nexoHelp.ui.preparing')}
              </p>
            )}
            {(estado === 'escribiendo' || estado === 'listo') && <TextoMarkdown texto={texto} />}
            {estado === 'fallo' && (
              <>
                <p role="alert" className="text-xs text-fg-muted">{t('nexoHelp.ui.fallback')}</p>
                <p>{t(`nexoHelp.topics.${tema}.text`)}</p>
                <button type="button" onClick={generar} className="inline-flex h-8 items-center rounded-lg border border-line px-3 text-xs font-medium hover:bg-surface-2">{t('nexoHelp.ui.retry')}</button>
              </>
            )}
          </div>
          {(estado === 'escribiendo' || estado === 'listo') && <p className="border-t border-line px-3 py-1.5 text-xs text-fg-muted">{t('nexoHelp.ui.note')}</p>}
        </div>,
        destino)}
    </span>
  )
}
