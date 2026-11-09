import '@testing-library/jest-dom/vitest'
import { cleanup } from '@testing-library/react'
import { afterEach, beforeEach, vi } from 'vitest'
import i18n from '@/i18n'
import { sesionToken } from '@/shared/api/http'

// jsdom reporta navigator.language=en-US: cada prueba arranca en espanol, el idioma por defecto del producto.
beforeEach(async () => {
  localStorage.clear()
  await i18n.changeLanguage('es')
})

afterEach(async () => {
  cleanup()
  vi.unstubAllGlobals()
  sesionToken.poner(null)
  await i18n.changeLanguage('es')
  localStorage.clear()
  document.documentElement.className = ''
})

// jsdom no implementa matchMedia: se simula un esquema de color controlable por las pruebas.
let oscuro = false
export function ponerEsquemaSistema(dark: boolean) {
  oscuro = dark
}
Object.defineProperty(window, 'matchMedia', {
  writable: true,
  value: (query: string) => ({
    matches: query.includes('dark') ? oscuro : false,
    media: query,
    addEventListener: () => {},
    removeEventListener: () => {},
    addListener: () => {},
    removeListener: () => {},
    onchange: null,
    dispatchEvent: () => false,
  }),
})
