import '@testing-library/jest-dom/vitest'
import { cleanup } from '@testing-library/react'
import { afterEach, beforeEach, vi } from 'vitest'
import i18n from '@/i18n'
import { sesionHttp } from '@/shared/api/http'

// jsdom reporta navigator.language=en-US: cada prueba arranca en espanol, el idioma por defecto del producto.
beforeEach(async () => {
  localStorage.clear()
  await i18n.changeLanguage('es')
})

afterEach(async () => {
  cleanup()
  vi.unstubAllGlobals()
  sesionHttp.cerrar()
  await i18n.changeLanguage('es')
  localStorage.clear()
  sessionStorage.clear()
  document.cookie = 'XSRF-TOKEN=; Max-Age=0; path=/'
  document.documentElement.className = ''
})

// jsdom no implementa <dialog>.showModal/close: polyfill minimo (atributo open + evento close). El foco/inert modal nativo no se simula.
if (typeof HTMLDialogElement !== 'undefined' && !HTMLDialogElement.prototype.showModal) {
  HTMLDialogElement.prototype.showModal = function () {
    this.setAttribute('open', '')
  }
  HTMLDialogElement.prototype.close = function () {
    if (!this.hasAttribute('open')) return
    this.removeAttribute('open')
    this.dispatchEvent(new Event('close'))
  }
}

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
