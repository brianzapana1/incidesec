/**
 * Cliente HTTP unico (Fetch API) hacia Spring Boot. Ningun componente llama a fetch directamente.
 * La sesion viaja en una cookie HttpOnly que JavaScript no puede leer: aqui no hay token ni cabecera Authorization.
 * Toda peticion no segura reenvia la cookie XSRF-TOKEN (doble envio) en X-XSRF-TOKEN. Nada sensible se guarda en el navegador.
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

let activa = false
let generacion = 0
let alVencerSesion: (() => void) | null = null
let alDenegar: (() => void) | null = null

/** AuthProvider registra aqui que hacer cuando el backend responde 403 a una peticion autenticada (sus permisos pudieron cambiar). */
export function registrarAlDenegar(fn: (() => void) | null) {
  alDenegar = fn
}

/** Estado de la sesion para decidir si un 401 significa "vencio" (activa) o "no hay sesion" (restauracion/login). Sin datos sensibles. */
export const sesionHttp = {
  abrir: () => {
    activa = true
    generacion++
  },
  cerrar: () => {
    activa = false
    generacion++
  },
  activa: () => activa,
}

/** AuthProvider registra aqui que hacer cuando el backend responde 401 con una sesion que se creia valida. */
export function registrarAlVencerSesion(fn: (() => void) | null) {
  alVencerSesion = fn
}

/** El token CSRF se relee de la cookie en cada peticion: el servidor lo rota (login, cambio de contrasena) y nunca se cachea. */
function tokenXsrf(): string | undefined {
  const par = document.cookie.split('; ').find((c) => c.startsWith('XSRF-TOKEN='))
  if (!par) return undefined
  const valor = par.slice('XSRF-TOKEN='.length)
  try {
    return decodeURIComponent(valor)
  } catch {
    return valor
  }
}

export interface Opciones {
  metodo?: 'GET' | 'POST' | 'PUT' | 'PATCH' | 'DELETE'
  /** FormData se envia tal cual (multipart; el navegador fija el boundary); cualquier otro valor va como JSON. */
  cuerpo?: unknown
  /** La respuesta correcta son bytes (p. ej. el logotipo autorizado): devuelve un Blob en vez de JSON. */
  blob?: boolean
  query?: Record<string, string | number | undefined>
  /** Peticion publica (login/MFA): un 401 NO se interpreta como sesion vencida. */
  publica?: boolean
  signal?: AbortSignal
  /** Cabeceras adicionales (p. ej. X-Incidesec-Plataforma del plano de plataforma). No se usan para secretos. */
  cabeceras?: Record<string, string>
}

const BASE = (import.meta.env.VITE_API_URL as string | undefined) ?? ''

export async function peticion<T>(ruta: string, op: Opciones = {}): Promise<T> {
  const url = new URL(BASE + ruta, window.location.origin)
  for (const [k, v] of Object.entries(op.query ?? {})) if (v !== undefined && v !== '') url.searchParams.set(k, String(v))
  const multipart = typeof FormData !== 'undefined' && op.cuerpo instanceof FormData
  const headers: Record<string, string> = { Accept: op.blob ? '*/*' : 'application/json', ...op.cabeceras }
  if (op.cuerpo !== undefined && !multipart) headers['Content-Type'] = 'application/json'
  const generacionUsada = generacion // un 401 solo cierra la sesion si no se abrio otra mientras la peticion estaba en vuelo
  const metodo = op.metodo ?? 'GET'
  if (metodo !== 'GET') {
    const xsrf = tokenXsrf()
    if (xsrf) headers['X-XSRF-TOKEN'] = xsrf
  }

  let res: Response
  try {
    res = await fetch(url, {
      method: metodo,
      headers,
      credentials: 'include',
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
  if (res.status === 401 && !op.publica && activa && generacion === generacionUsada) {
    activa = false
    alVencerSesion?.()
  }
  // CSRF/origen no son un cambio de permisos: no se relee el perfil ni se cierra la sesion; la interfaz ofrece reintentar.
  if (res.status === 403 && !op.publica && activa && codigo !== 'CSRF_INVALIDO' && codigo !== 'ORIGEN_NO_PERMITIDO') alDenegar?.()
  throw new ApiError(res.status, codigo, mensaje, correlacion, Number.isFinite(retry) && retry > 0 ? retry : undefined, detalle)
}
