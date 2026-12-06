import { BackButton } from '@/shared/ui/BackButton'
import { useQuery, useQueryClient } from '@tanstack/react-query'
import { ClipboardList } from 'lucide-react'
import { useCallback, useEffect, useState } from 'react'
import { useTranslation } from 'react-i18next'
import { Link } from 'react-router-dom'
import { Alert } from '@/shared/ui/Alert'
import { Button } from '@/shared/ui/Button'
import { perfilApi, perfilOrgApi } from './api'
import { ApiError } from '@/shared/api/http'
import { useAuth } from '@/features/auth/state/authContext'
import { fechaHora } from '@/shared/lib/format'
import { MAX_TEXTO, type EstadoPerfilOrg, type ExplicacionNexo, type MetaPerfilOrg, type ItemRecorrido, type Recorrido, type RespuestasPerfil, type ResumenPerfil } from './types'

/**
 * Asistente temporal del perfil de riesgo. Las respuestas viven SOLO en el estado de este componente: no hay localStorage, sessionStorage, cache de
 * consultas ni borradores. El servidor decide la siguiente pregunta (una sola copia de las reglas) y no conserva nada.
 *
 * Cuando la organizacion tiene el cuestionario PERSISTENTE disponible (V12) y quien lo usa es administrador, cada respuesta se guarda cifrada como borrador,
 * se puede retomar, finalizar, ver y rehacer. Sin V12 o sin ese permiso, el comportamiento es el temporal de siempre.
 */
export default function PerfilRiesgoPage() {
  const { t, i18n } = useTranslation()
  const { tienePermiso } = useAuth()
  const [respuestas, setRespuestas] = useState<RespuestasPerfil>({})
  const [recorrido, setRecorrido] = useState<Recorrido | null>(null)
  const [resumen, setResumen] = useState<ResumenPerfil | null>(null)
  const [actual, setActual] = useState<string | null>(null)
  const [seleccion, setSeleccion] = useState<string[]>([])
  const [texto, setTexto] = useState('')
  const [cargando, setCargando] = useState(false)
  const [error, setError] = useState(false)
  const [rehacer, setRehacer] = useState(false)
  const [copiado, setCopiado] = useState(false)
  const [autorizoNexo, setAutorizoNexo] = useState(false)
  const [nexo, setNexo] = useState<ExplicacionNexo | null>(null)
  const [nexoCargando, setNexoCargando] = useState(false)
  const [nexoError, setNexoError] = useState<string | null>(null)
  const [acepto, setAcepto] = useState(false)
  const [guardado, setGuardado] = useState<'ok' | 'error' | null>(null)
  // Solo metadatos (sin respuestas): pueden pasar por la cache de consultas. Si falla, el asistente sigue siendo el temporal.
  const qc = useQueryClient()
  const estadoQ = useQuery({ queryKey: ['perfil-organizacional', 'estado'], queryFn: perfilOrgApi.estado, retry: false })
  const estadoOrg: EstadoPerfilOrg | null = estadoQ.data ?? null
  const persistente = estadoOrg?.disponible === true && tienePermiso('ORGANIZACION_CONFIGURAR')
  const historialQ = useQuery({ queryKey: ['perfil-organizacional', 'historial'], queryFn: perfilOrgApi.historial, enabled: persistente, retry: false })
  const historial: MetaPerfilOrg[] = historialQ.data ?? []
  const refrescarEstado = useCallback(() => qc.invalidateQueries({ queryKey: ['perfil-organizacional'] }), [qc])
  const enCurso = recorrido !== null && !resumen && !persistente


  // Aviso del navegador al recargar o cerrar con respuestas en memoria (el texto exacto lo decide el navegador).
  useEffect(() => {
    if (!enCurso) return
    const f = (e: BeforeUnloadEvent) => e.preventDefault()
    window.addEventListener('beforeunload', f)
    return () => window.removeEventListener('beforeunload', f)
  }, [enCurso])

  const posicionar = useCallback((r: Recorrido, pos: string | null, resp: RespuestasPerfil) => {
    setActual(pos)
    const previa = pos ? resp[pos] : undefined
    setSeleccion(previa?.codigos ?? [])
    setTexto(previa?.texto ?? '')
    setRecorrido(r)
  }, [])

  /** persistir=false al retomar o ver lo ya guardado: no hay nada nuevo que escribir. */
  const avanzar = async (nuevas: RespuestasPerfil, persistir = persistente) => {
    setCargando(true)
    setError(false)
    setGuardado(null)
    try {
      const r = await perfilApi.recorrido(nuevas)
      setRespuestas(nuevas)
      setRehacer(r.invalidadas.length > 0)
      if (r.completo) {
        if (persistir) {
          await perfilOrgApi.finalizar(nuevas)
          void refrescarEstado()
        }
        setResumen(await perfilApi.resumen(nuevas))
        setRecorrido(r)
        setActual(null)
      } else {
        posicionar(r, r.siguiente, nuevas)
        if (persistir) {
          try {
            await perfilOrgApi.guardar(nuevas)
            setGuardado('ok')
          } catch {
            setGuardado('error') // las respuestas siguen en pantalla; el siguiente paso reintenta
          }
        }
      }
    } catch {
      setError(true)
    } finally {
      setCargando(false)
    }
  }

  const item: ItemRecorrido | undefined = recorrido?.items.find((i) => i.posicion === actual)
  const orden = recorrido ? recorrido.items.findIndex((i) => i.posicion === actual) + 1 : 0

  const responder = (omitir: boolean) => {
    if (!item || !item.varianteId) return
    const r = item.tipo === 'TEXTO'
      ? { varianteId: item.varianteId, codigos: [], texto: omitir ? '' : texto.trim() }
      : { varianteId: item.varianteId, codigos: seleccion, texto: '' }
    void avanzar({ ...respuestas, [item.posicion]: r })
  }

  const alternar = (codigo: string) => {
    if (!item) return
    if (item.tipo === 'UNICA') return setSeleccion([codigo])
    const excl = item.excluyentes.includes(codigo)
    setSeleccion((s) => (s.includes(codigo) ? s.filter((c) => c !== codigo) : excl ? [codigo] : [...s.filter((c) => !item.excluyentes.includes(c)), codigo]))
  }

  const anterior = () => {
    if (!recorrido || !actual) return
    const previos = recorrido.items.filter((i) => i.estado === 'ACEPTADA' && i.posicion < actual)
    const p = previos[previos.length - 1]
    if (p) posicionar(recorrido, p.posicion, respuestas)
  }

  const reiniciar = () => {
    setRespuestas({})
    setRecorrido(null)
    setResumen(null)
    setActual(null)
    setSeleccion([])
    setTexto('')
    setRehacer(false)
    setCopiado(false)
    setAutorizoNexo(false)
    setNexo(null)
    setNexoError(null)
    setGuardado(null)
    setAcepto(false)
    void refrescarEstado()
  }

  /** Crea (o recupera) el borrador con el consentimiento vigente y empieza de cero. */
  const empezarPersistente = async () => {
    if (!estadoOrg) return
    setCargando(true)
    setError(false)
    try {
      await perfilOrgApi.iniciar(estadoOrg.versionConsentimientoActual)
    } catch {
      setError(true)
      setCargando(false)
      return
    }
    setCargando(false)
    await avanzar({}, false)
  }
  const retomar = async (cual: 'borrador' | 'vigente') => {
    setCargando(true)
    setError(false)
    try {
      const c = cual === 'borrador' ? await perfilOrgApi.borrador() : await perfilOrgApi.vigente()
      setCargando(false)
      await avanzar(c.respuestas.respuestas, false)
    } catch {
      setError(true)
      setCargando(false)
    }
  }

  const pedirNexo = async () => {
    setNexoCargando(true)
    setNexoError(null)
    try {
      setNexo(await perfilApi.explicacion(respuestas, i18n.language.startsWith('en') ? 'en' : 'es'))
    } catch (e) {
      setNexo(null)
      setNexoError(e instanceof ApiError && i18n.exists(`errors.${e.codigo}`) ? t(`errors.${e.codigo}`) : t('profile.nexo.error'))
    } finally {
      setNexoCargando(false)
    }
  }

  const textoOpcion = (pos: string, codigo: string) => t(`profile.opciones.${pos}.${codigo}`)
  const textoPregunta = (pos: string) => (respuestas[pos]?.varianteId ? t(`profile.variantes.${respuestas[pos].varianteId}`) : pos)
  const textoResumen = () => {
    if (!resumen) return ''
    const l = [t('profile.summary.copyHeader'), '']
    for (const d of resumen.dimensiones) {
      l.push(`${t(`profile.dimension.${d.dimension}`)} — ${d.evaluable ? t('profile.summary.evaluable') : t('profile.summary.notEvaluable')}`)
      for (const [pos, cods] of Object.entries(d.declarado)) {
        l.push(`  · ${textoPregunta(pos)} → ${cods.map((c) => textoOpcion(pos, c)).join('; ')}`)
      }
    }
    if (resumen.orientaciones.length) l.push('', t('profile.summary.orientTitle'), ...resumen.orientaciones.map((o) => `  · ${t(`profile.orient.${o}`)}`))
    return l.join('\n')
  }
  const copiar = async () => {
    try {
      await navigator.clipboard.writeText(textoResumen())
      setCopiado(true)
    } catch {
      setCopiado(false)
    }
  }

  return (
    <div className="mx-auto max-w-3xl space-y-6">
      <div>
        <div className="mb-3"><BackButton fallback="/riesgos">{t('risk.backToRisks')}</BackButton></div>
        <h1 className="flex items-center gap-2 text-2xl font-semibold tracking-tight"><ClipboardList className="size-6" aria-hidden />{t('profile.title')}</h1>
        <p className="mt-1 text-fg-muted">{t('profile.subtitle')}</p>
      </div>
      {persistente ? <Alert tipo="info">{t('profile.persist.notice')}</Alert> : <Alert tipo="info">{t('profile.notice')} {t('profile.noticeWhy')}</Alert>}
      {estadoOrg?.disponible && !persistente && (
        <Alert tipo="info">{t('profile.persist.readOnly', { estado: estadoOrg.finalizado ? t('profile.persist.stateDone', { v: estadoOrg.versionVigente }) : t('profile.persist.stateNone') })}</Alert>
      )}
      {persistente && estadoOrg?.bancoDesactualizado && <Alert tipo="info">{t('profile.persist.outdated')}</Alert>}
      {guardado === 'ok' && <p role="status" className="text-sm text-ok">{t('profile.persist.saved')}</p>}
      {guardado === 'error' && <Alert tipo="error">{t('profile.persist.saveError')}</Alert>}
      {error && <Alert tipo="error">{t('profile.error')}</Alert>}
      {rehacer && <Alert tipo="info">{t('profile.redo')}</Alert>}

      {!recorrido && !resumen && !persistente && <Button cargando={cargando} onClick={() => void avanzar({})}>{t('profile.start')}</Button>}

      {!recorrido && !resumen && persistente && estadoOrg && (
        <section aria-labelledby="persistente" className="space-y-4 rounded-xl border border-line p-5">
          <h2 id="persistente" className="text-lg font-semibold">{estadoOrg.finalizado ? t('profile.persist.finalizedTitle') : t('profile.persist.consentTitle')}</h2>
          {estadoOrg.finalizado && estadoOrg.finalizadoAt && <p className="text-sm text-fg-muted">{t('profile.persist.finalizedHelp', { v: estadoOrg.versionVigente, fecha: fechaHora(estadoOrg.finalizadoAt) })}</p>}
          {estadoOrg.hayBorrador ? (
            <>
              <p className="text-sm text-fg-muted">{t('profile.persist.resumeHelp')}</p>
              <Button cargando={cargando} onClick={() => void retomar('borrador')}>{t('profile.persist.resume')}</Button>
            </>
          ) : (
            <>
              {estadoOrg.finalizado && <p className="text-sm text-fg-muted">{t('profile.persist.redoHelp')}</p>}
              <p className="text-sm">{t('profile.persist.consentText')}</p>
              <label className="flex items-start gap-2 text-sm"><input type="checkbox" className="mt-1" checked={acepto} onChange={(e) => setAcepto(e.target.checked)} /><span>{t('profile.persist.consentCheck')}</span></label>
              <Button cargando={cargando} disabled={!acepto} onClick={() => void empezarPersistente()}>{estadoOrg.finalizado ? t('profile.persist.redo') : t('profile.persist.begin')}</Button>
            </>
          )}
          {estadoOrg.finalizado && <div><Button variante="secondary" cargando={cargando} onClick={() => void retomar('vigente')}>{t('profile.persist.view')}</Button></div>}
          {historial.length > 0 && (
            <div>
              <h3 className="font-semibold">{t('profile.persist.historyTitle')}</h3>
              <ul className="mt-1 list-disc pl-5 text-sm text-fg-muted">
                {historial.map((m) => <li key={m.versionPerfil}>{t('profile.persist.historyRow', { v: m.versionPerfil, estado: t(`profile.persist.estado.${m.estado}`), fecha: fechaHora(m.finalizadoAt ?? m.actualizadoAt) })}</li>)}
              </ul>
            </div>
          )}
        </section>
      )}

      {item && !resumen && (
        <section aria-labelledby="pregunta" className="space-y-4 rounded-xl border border-line p-5">
          <p className="text-sm text-fg-muted" role="status">{t('profile.progress', { n: orden, total: recorrido?.total ?? 20 })}</p>
          <h2 id="pregunta" className="text-lg font-semibold">{item.varianteId ? t(`profile.variantes.${item.varianteId}`) : ''}</h2>
          {item.tipo === 'TEXTO' ? (
            <div className="space-y-1">
              <label htmlFor="texto" className="text-sm text-fg-muted">{t('profile.optionalText')}</label>
              <textarea
                id="texto"
                className="min-h-28 w-full rounded-lg border border-line bg-surface p-3"
                maxLength={MAX_TEXTO}
                value={texto}
                placeholder={t('profile.textPlaceholder', { max: MAX_TEXTO })}
                onChange={(e) => setTexto(e.target.value)}
              />
            </div>
          ) : (
            <fieldset className="space-y-2">
              <legend className="sr-only">{item.varianteId ? t(`profile.variantes.${item.varianteId}`) : ''}</legend>
              {item.tipo === 'MULTIPLE' && <p className="text-sm text-fg-muted">{t('profile.multiHint')}</p>}
              {item.opciones.map((c) => (
                <label key={c} className="flex cursor-pointer items-center gap-3 rounded-lg border border-line px-3 py-2 hover:bg-surface-2">
                  <input type={item.tipo === 'UNICA' ? 'radio' : 'checkbox'} name={item.posicion} checked={seleccion.includes(c)} onChange={() => alternar(c)} />
                  <span>{textoOpcion(item.posicion, c)}</span>
                </label>
              ))}
            </fieldset>
          )}
          <div className="flex flex-wrap gap-2">
            <Button variante="secondary" onClick={anterior} disabled={cargando || orden <= 1}>{t('profile.back')}</Button>
            {item.tipo === 'TEXTO' && <Button variante="ghost" onClick={() => responder(true)} disabled={cargando}>{t('profile.skip')}</Button>}
            <Button onClick={() => responder(false)} cargando={cargando} disabled={item.tipo !== 'TEXTO' && seleccion.length === 0}>
              {orden >= (recorrido?.total ?? 20) ? t('profile.finish') : t('profile.next')}
            </Button>
          </div>
        </section>
      )}

      {resumen && (
        <section aria-labelledby="resumen" className="space-y-5">
          <h2 id="resumen" className="text-lg font-semibold">{t('profile.summary.title')}</h2>
          <p className="text-fg-muted">{t('profile.summary.intro')}</p>
          <Alert tipo="info">{t('profile.summary.human')}</Alert>
          <div className="grid gap-3 sm:grid-cols-2">
            {resumen.dimensiones.map((d) => (
              <article key={d.dimension} className="rounded-xl border border-line p-4">
                <h3 className="font-semibold">{t(`profile.dimension.${d.dimension}`)}</h3>
                <p className={d.evaluable ? 'text-sm text-ok' : 'text-sm text-danger'}>{d.evaluable ? t('profile.summary.evaluable') : t('profile.summary.notEvaluable')}</p>
                <ul className="mt-2 space-y-1 text-sm">
                  {Object.entries(d.declarado).map(([pos, cods]) => (
                    <li key={pos}><span className="text-fg-muted">{textoPregunta(pos)}</span><br />{cods.map((c) => textoOpcion(pos, c)).join('; ')}</li>
                  ))}
                </ul>
              </article>
            ))}
          </div>
          <div>
            <h3 className="font-semibold">{t('profile.summary.confirmTitle')}</h3>
            <p className="text-sm text-fg-muted">{resumen.aConfirmar.length ? t('profile.summary.confirmHelp') : t('profile.summary.none')}</p>
            {resumen.aConfirmar.length > 0 && <ul className="mt-1 list-disc pl-5 text-sm">{resumen.aConfirmar.map((pos) => <li key={pos}>{textoPregunta(pos)}</li>)}</ul>}
          </div>
          <div>
            <h3 className="font-semibold">{t('profile.summary.orientTitle')}</h3>
            <p className="text-sm text-fg-muted">{resumen.orientaciones.length ? t('profile.summary.orientHelp') : t('profile.summary.noOrient')}</p>
            {resumen.orientaciones.length > 0 && <ul className="mt-1 list-disc pl-5 text-sm">{resumen.orientaciones.map((o) => <li key={o}>{t(`profile.orient.${o}`)}</li>)}</ul>}
          </div>
          <p className="text-sm text-fg-muted">{t('profile.summary.usage')}</p>
          {tienePermiso('IA_USAR') && (
            <div className="space-y-3 rounded-xl border border-line p-4">
              <h3 className="font-semibold">{t('profile.nexo.title')}</h3>
              <p className="text-sm text-fg-muted">{t('profile.nexo.help')}</p>
              <label className="flex items-start gap-2 text-sm"><input type="checkbox" className="mt-1" checked={autorizoNexo} onChange={(e) => setAutorizoNexo(e.target.checked)} /><span>{t('profile.nexo.consent')}</span></label>
              <Button variante="secondary" onClick={() => void pedirNexo()} disabled={!autorizoNexo} cargando={nexoCargando}>{t('profile.nexo.ask')}</Button>
              {nexoCargando && <p role="status" className="text-sm text-fg-muted">{t('profile.nexo.loading')}</p>}
              {nexoError && <Alert tipo="error">{nexoError}</Alert>}
              {nexo && (
                <div className="space-y-2 text-sm">
                  <h4 className="font-semibold">{t('profile.nexo.result')}</h4>
                  <p className="whitespace-pre-wrap">{nexo.explicacion}</p>
                  {nexo.confirmar.length > 0 && <><h4 className="font-semibold">{t('profile.nexo.confirm')}</h4><ul className="list-disc pl-5">{nexo.confirmar.map((c) => <li key={c}>{c}</li>)}</ul></>}
                </div>
              )}
            </div>
          )}
          <div className="flex flex-wrap gap-2">
            <Button onClick={() => void copiar()}>{copiado ? t('profile.summary.copied') : t('profile.summary.copy')}</Button>
            <Link to="/riesgos" className="inline-flex h-10 items-center rounded-lg border border-line px-4 text-sm font-semibold hover:bg-surface-2">{t('profile.summary.toRisks')}</Link>
            <Button variante="ghost" onClick={reiniciar}>{t('profile.summary.restart')}</Button>
          </div>
        </section>
      )}
    </div>
  )
}
