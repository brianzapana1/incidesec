import { readdirSync, readFileSync, statSync } from 'node:fs'
import { join, resolve } from 'node:path'
import { describe, expect, it } from 'vitest'
import en from '@/i18n/locales/en'
import es from '@/i18n/locales/es'

/**
 * Todo codigo de error de negocio que el backend puede devolver (new ApiException(..., "CODIGO", ...)) debe tener traduccion ES y EN.
 * Sin ella el usuario ve "Ocurrio un error inesperado" ante una condicion esperada (p. ej. METODO_MFA_EN_USO al retirar TOTP).
 * Lee las fuentes Java del backend (solo texto, solo en pruebas).
 */
function archivosJava(dir: string): string[] {
  return readdirSync(dir).flatMap((nombre: string) => {
    const p = join(dir, nombre)
    return statSync(p).isDirectory() ? archivosJava(p) : p.endsWith('.java') ? [p] : []
  })
}

const RAIZ = resolve(process.cwd(), '../backend/src/main/java')

describe('codigos de error del backend', () => {
  const codigos = new Set<string>()
  for (const f of archivosJava(RAIZ)) {
    for (const m of readFileSync(f, 'utf8').matchAll(/new ApiException\([^;]*?"([A-Z][A-Z_0-9]{3,})"/g)) codigos.add(m[1])
  }

  it('el analisis encuentra los codigos del backend', () => {
    expect(codigos.size).toBeGreaterThan(40)
    expect(codigos.has('METODO_MFA_EN_USO')).toBe(true)
  })

  it('cada codigo tiene mensaje en espanol e ingles', () => {
    const faltan = [...codigos].filter((c) => !(c in es.errors) || !(c in en.errors)).sort()
    expect(faltan).toEqual([])
  })

  it('METODO_MFA_EN_USO explica que hay que revocar primero y no revela usuarios', () => {
    expect(es.errors.METODO_MFA_EN_USO).toMatch(/revocar/)
    expect(es.errors.METODO_MFA_EN_USO).not.toMatch(/@/)
  })
})
