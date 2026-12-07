import type { AccionPolitica, CondicionesPolitica, PoliticaCorreo } from '../types'

/**
 * Modelo del asistente de politicas: convierte lo que el usuario elige en el JSON que valida el backend (PoliticaCorreoValidador).
 * No decide nada: las condiciones siguen siendo las del motor (Y entre campos, O dentro de cada lista); la prioridad menor se evalua antes
 * y, en empate, el codigo menor (misma regla que el gateway). El servidor valida de nuevo todo.
 */
export interface FormPolitica {
  accion: AccionPolitica
  remitentes: string
  destinos: string
  simbolos: string
  puntuacion: string
  spf: string
  dkim: string
  dmarc: string
  prioridad: string
  prioridadManual: boolean
  nombre: string
  nombreManual: boolean
  /** Utilizar la clasificacion asistida por IA (solo RETENER o ENTREGAR): la aplica IncideSec, no el gateway. */
  usarIa: boolean
  sospechosos: boolean
  altos: boolean
}

export const RESULTADOS_AUTENTICACION = ['PASS', 'FAIL', 'SOFTFAIL', 'NEUTRAL', 'NONE', 'TEMPERROR', 'PERMERROR']
/** Prioridades por defecto (1 a 100000): primero las excepciones de entrega, luego rechazo, retencion, aplazo y aviso. */
export const PRIORIDAD_DEFECTO: Record<AccionPolitica, number> = { ENTREGAR: 50, RECHAZAR: 100, RETENER: 150, DIFERIR: 200, ADVERTIR: 300 }
const PREFIJO_CODIGO: Record<AccionPolitica, string> = { RETENER: 'retener', RECHAZAR: 'bloquear', ADVERTIR: 'advertir', ENTREGAR: 'permitir', DIFERIR: 'diferir' }

export const formularioVacio = (accion: AccionPolitica = 'RETENER'): FormPolitica => ({
  accion, remitentes: '', destinos: '', simbolos: '', puntuacion: '', spf: '', dkim: '', dmarc: '',
  prioridad: String(PRIORIDAD_DEFECTO[accion]), prioridadManual: false, nombre: '', nombreManual: false, usarIa: false, sospechosos: true, altos: true,
})

export const admiteIa = (a: AccionPolitica) => a === 'RETENER' || a === 'ENTREGAR'

export const lista = (s: string) => [...new Set(s.split(/[,;\s]+/).map((x) => x.trim()).filter(Boolean))]

/** "empresa.com" pasa a "@empresa.com" (todo el dominio); una direccion completa se conserva. El servidor valida el formato. */
export const normalizarRemitente = (v: string) => (v.includes('@') ? v.toLowerCase() : `@${v.toLowerCase()}`)

/** ENTREGAR por remitente exige DMARC PASS (regla del backend): se fija aqui para que el usuario no tenga que saberlo. */
export const exigeDmarcPass = (f: Pick<FormPolitica, 'accion' | 'remitentes'>) => f.accion === 'ENTREGAR' && lista(f.remitentes).length > 0

export function condiciones(f: FormPolitica): CondicionesPolitica {
  const c: CondicionesPolitica = {}
  if (f.usarIa && admiteIa(f.accion)) {
    // IncideSec solo comprueba sospecha, remitentes y DMARC despues de IA 1: lo demas (destinos, simbolos, SPF/DKIM, puntuacion) no se envia, para no aplicar la regla a medias.
    c.sospechaIa = f.accion === 'ENTREGAR' ? ['NORMAL'] : [...(f.sospechosos ? ['SOSPECHOSO'] : []), ...(f.altos ? ['ALTA'] : [])]
    if (lista(f.remitentes).length) c.remitentes = lista(f.remitentes).map(normalizarRemitente)
    if (f.accion === 'ENTREGAR') c.dmarc = ['PASS']
    return c
  }
  if (lista(f.remitentes).length) c.remitentes = lista(f.remitentes).map(normalizarRemitente)
  if (lista(f.destinos).length) c.dominiosDestino = lista(f.destinos).map((d) => d.toLowerCase().replace(/^@/, ''))
  if (lista(f.simbolos).length) c.simbolos = lista(f.simbolos).map((s) => s.toUpperCase())
  if (f.puntuacion.trim() && Number.isFinite(Number(f.puntuacion))) c.puntuacionMinima = Number(f.puntuacion)
  if (f.spf) c.spf = [f.spf]
  if (f.dkim) c.dkim = [f.dkim]
  c.dmarc = exigeDmarcPass(f) ? ['PASS'] : f.dmarc ? [f.dmarc] : undefined
  if (!c.dmarc) delete c.dmarc
  return c
}

export const tieneCriterios = (f: FormPolitica) => {
  const c = condiciones(f)
  if (f.usarIa && admiteIa(f.accion)) return (c.sospechaIa?.length ?? 0) > 0 && (f.accion !== 'ENTREGAR' || !!c.remitentes)
  return Object.keys(c).length > 0
}

export function aFormulario(p: PoliticaCorreo): FormPolitica {
  const c = p.condiciones
  return {
    accion: p.accion, remitentes: (c.remitentes ?? []).join(', '), destinos: (c.dominiosDestino ?? []).join(', '), simbolos: (c.simbolos ?? []).join(', '),
    puntuacion: c.puntuacionMinima == null ? '' : String(c.puntuacionMinima), spf: c.spf?.[0] ?? '', dkim: c.dkim?.[0] ?? '', dmarc: c.dmarc?.[0] ?? '',
    prioridad: String(p.prioridad), prioridadManual: true, nombre: p.nombre, nombreManual: true,
    usarIa: !!c.sospechaIa, sospechosos: !c.sospechaIa || c.sospechaIa.includes('SOSPECHOSO'), altos: !c.sospechaIa || c.sospechaIa.includes('ALTA'),
  }
}

const slug = (s: string) => s.toLowerCase().replace(/^@/, '').replace(/[^a-z0-9]+/g, '-').replace(/^-+|-+$/g, '')

/** Sujeto corto para nombres y codigos: primer remitente, si no primer dominio destino, si no "riesgo". */
export function sujeto(f: FormPolitica): string {
  return (lista(f.remitentes)[0] ?? lista(f.destinos)[0] ?? '').replace(/^@/, '').toLowerCase()
}

/** Codigo unico y legible, p. ej. "retener-gmail-com-k3f9". Valido para ^[A-Za-z0-9][A-Za-z0-9_.-]{0,79}$ y distinto de los existentes. */
export function generarCodigo(f: FormPolitica, existentes: Iterable<string>, azar: () => number = Math.random): string {
  const usados = new Set([...existentes].map((c) => c.toLowerCase()))
  const base = `${PREFIJO_CODIGO[f.accion]}-${slug(sujeto(f)) || 'riesgo'}`.slice(0, 70).replace(/-+$/, '')
  for (let i = 0; i < 50; i++) {
    const c = `${base}-${Math.floor(azar() * 36 ** 4).toString(36).padStart(4, '0')}`
    if (!usados.has(c)) return c
  }
  return `${base}-${Date.now().toString(36)}`.slice(0, 80)
}
