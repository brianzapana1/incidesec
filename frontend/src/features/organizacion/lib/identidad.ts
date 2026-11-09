import type { Idioma } from '@/i18n/types'
import { normalizarTema, type PreferenciaTema } from '@/shared/theme/themeContext'

/** #RRGGBB estricto (mismo formato que valida el servidor y el CHECK de la BD). Nada de CSS libre. */
export const COLOR_HEX = /^#[0-9a-fA-F]{6}$/

const canal = (v: number) => {
  const c = v / 255
  return c <= 0.03928 ? c / 12.92 : ((c + 0.055) / 1.055) ** 2.4
}

function luminancia(hex: string) {
  const n = parseInt(hex.slice(1), 16)
  return 0.2126 * canal((n >> 16) & 255) + 0.7152 * canal((n >> 8) & 255) + 0.0722 * canal(n & 255)
}

/** Relacion de contraste WCAG 2.x entre dos colores #RRGGBB (1 a 21). */
export function contraste(a: string, b: string) {
  const [x, y] = [luminancia(a), luminancia(b)]
  return (Math.max(x, y) + 0.05) / (Math.min(x, y) + 0.05)
}

/** Fondos sobre los que puede aparecer el color de marca (--bg, --surface, --surface-2 de tokens.css en cada tema). */
export const FONDOS: Record<PreferenciaTema, string[]> = {
  light: ['#f6f8fc', '#ffffff', '#eef2f9'],
  dark: ['#0b1220', '#111a2c', '#17233a'],
}
export const TEXTO_OSCURO = '#04201c'
const TEXTO_CLARO = '#ffffff'
export const MINIMO_CONTRASTE = 4.5

/** Peor contraste del color contra los fondos del tema. */
export const contrasteSobreFondos = (hex: string, tema: PreferenciaTema) => Math.min(...FONDOS[tema].map((f) => contraste(hex, f)))

/** Texto (blanco u oscuro) legible sobre el color; null si ninguno alcanza AA (4.5:1). */
export function textoSobre(hex: string): string | null {
  const mejor = contraste(hex, TEXTO_CLARO) >= contraste(hex, TEXTO_OSCURO) ? TEXTO_CLARO : TEXTO_OSCURO
  return contraste(hex, mejor) >= MINIMO_CONTRASTE ? mejor : null
}

/**
 * Un color de marca solo se aplica si es legible como texto/icono sobre los fondos del tema ACTUAL y admite texto encima
 * (botones). Si no, la interfaz conserva los tokens base de IncideSec.
 */
export function colorAplicable(hex: string, tema: PreferenciaTema): boolean {
  return COLOR_HEX.test(hex) && contrasteSobreFondos(hex, tema) >= MINIMO_CONTRASTE && textoSobre(hex) !== null
}

/** Conversion explicita BD -> recurso i18next: se usa el subtag principal; lo desconocido cae en espanol. */
export function idiomaDeOrg(codigo: string | null | undefined): Idioma {
  const principal = (codigo ?? '').toLowerCase().split(/[-_]/)[0]
  return principal === 'en' ? 'en' : 'es'
}

/** modo_interfaz de la BD -> tema de la interfaz. SISTEMA (historico) se resuelve una vez; lo desconocido es claro. */
export const temaDeOrg = (modo: string | null | undefined): PreferenciaTema => normalizarTema(modo)

/** Identificador de idioma de la BD para cada idioma de la interfaz (inverso de idiomaDeOrg, para el selector). */
export const IDIOMAS_ORG: { valor: string; idioma: Idioma }[] = [
  { valor: 'es-BO', idioma: 'es' },
  { valor: 'en-US', idioma: 'en' },
]

export const ZONAS_ORG = ['America/La_Paz', 'America/Lima', 'America/Bogota', 'America/Santiago', 'America/Argentina/Buenos_Aires', 'America/Sao_Paulo', 'UTC']
