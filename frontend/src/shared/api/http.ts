/**
 * Cliente HTTP unico (Fetch API) hacia Spring Boot. Ningun componente llama a fetch directamente.
 * El token Bearer vive SOLO en memoria de este modulo (no en localStorage/sessionStorage): se pierde al recargar la pagina.
 */

export class ApiError extends Error {
  readonly status: number
  readonly codigo: string
  readonly correlacion?: string
  readonly retryAfter?: number
  /** Cuerpo JSON de error ya parseado (p. ej. `motivos` de PASSWORD_DEBIL), si existe. */
  readonly detalle?: Record<string, unknown>

  constructor(status: number, codigo: string, mensaje: string, correlacion?: string, retryAfter?: number, detalle?: Record<string, unknown>) {
    super(mensaje)
    this.name = 'ApiError'
    this.status = status
    this.codigo = codigo
    this.correlacion = correlacion
    this.retryAfter = retryAfter
    this.detalle = detalle
  }
}

/** No hubo respuesta HTTP (servidor caido, red, CORS). */
export class NetworkError extends Error {
  constructor() {
    super('network')
    this.name = 'NetworkError'
  }
}

let token: string | null = null
let alVencerSesion: (() => void) | null = null
let alDenegar: (() => void) | null = null

/** AuthProvider registra aqui que hacer cuando el backend responde 403 a una peticion autenticada (sus permisos pudieron cambiar). */
export function registrarAlDenegar(fn: (() => void) | null) {
  alDenegar = fn
}

export const sesionToken = {
  poner: (t: string | null) => {
    token = t
  },
  hay: () => token !== null,
}

/** AuthProvider registra aqui que hacer cuando el backend responde 401 con una sesion que se creia valida. */
export function registrarAlVencerSesion(fn: (() => void) | null) {
  alVencerSesion = fn
}

export interface Opciones {
  metodo?: 'GET' | 'POST' | 'PUT' | 'PATCH' | 'DELETE'
  /** FormData se envia tal cual (multipart; el navegador fija el boundary); cualquier otro valor va como JSON. */
  cuerpo?: unknown
  /** La respuesta correcta son bytes (p. ej. el logotipo autorizado): devuelve un Blob en vez de JSON. */
  blob?: boolean
  query?: Record<string, string | number | undefined>
  /** Peticion publica (login/MFA): no envia Bearer y un 401 NO se interpreta como sesion vencida. */
  publica?: boolean
  signal?: AbortSignal
}

const BASE = (import.meta.env.VITE_API_URL as string | undefined) ?? ''

export async function peticion<T>(ruta: string, op: Opciones = {}): Promise<T> {
  const url = new URL(BASE + ruta, window.location.origin)
  for (const [k, v] of Object.entries(op.query ?? {})) if (v !== undefined && v !== '') url.searchParams.set(k, String(v))
  const multipart = typeof FormData !== 'undefined' && op.cuerpo instanceof FormData
  const headers: Record<string, string> = { Accept: op.blob ? '*/*' : 'application/json' }
  if (op.cuerpo !== undefined && !multipart) headers['Content-Type'] = 'application/json'
  const tokenUsado = token // un 401 solo cierra la sesion si el token rechazado sigue siendo el vigente
  if (!op.publica && token) headers.Authorization = `Bearer ${token}`

  let res: Response
  try {
    res = await fetch(url, {
      method: op.metodo ?? 'GET',
      headers,
      body: op.cuerpo === undefined ? undefined : multipart ? (op.cuerpo as FormData) : JSON.stringify(op.cuerpo),
      signal: op.signal,
    })
  } catch (e) {
    if (e instanceof DOMException && e.name === 'AbortError') throw e
    throw new NetworkError()
  }

  if (res.ok && op.blob) return (await res.blob()) as T
  if (res.ok) {
    // 204 y 202 (reenvio MFA) llegan sin cuerpo: se lee como texto y se parsea solo si hay contenido.
    const texto = await res.text()
    return (texto ? JSON.parse(texto) : undefined) as T
  }

  let codigo = 'ERROR_INTERNO'
  let mensaje = ''
  let correlacion: string | undefined
  let detalle: Record<string, unknown> | undefined
  try {
    const cuerpo = (await res.json()) as { codigo?: string; mensaje?: string; correlacion?: string }
    if (cuerpo && typeof cuerpo === 'object') detalle = cuerpo as Record<string, unknown>
    codigo = cuerpo.codigo ?? codigo
    mensaje = cuerpo.mensaje ?? ''
    correlacion = cuerpo.correlacion
  } catch {
    /* cuerpo no JSON: se conserva el codigo generico */
  }
  const retry = Number(res.headers.get('Retry-After'))
  if (res.status === 401 && !op.publica && token && token === tokenUsado) {
    token = null
    alVencerSesion?.()
  }
  if (res.status === 403 && !op.publica && token) alDenegar?.()
  throw new ApiError(res.status, codigo, mensaje, correlacion, Number.isFinite(retry) && retry > 0 ? retry : undefined, detalle)
}
