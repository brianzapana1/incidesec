import i18n from 'i18next'
import { initReactI18next } from 'react-i18next'
import en from './locales/en'
import es from './locales/es'
import { IDIOMAS, type Idioma } from './types'

export const CLAVE = 'incidesec.lang'

/** Idioma inicial: preferencia guardada -> idioma del navegador -> espanol. Solo se guarda 'es' o 'en'. */
export function idiomaInicial(): Idioma {
  try {
    const guardado = localStorage.getItem(CLAVE)
    if (guardado && (IDIOMAS as readonly string[]).includes(guardado)) return guardado as Idioma
  } catch {
    /* almacenamiento no disponible: se sigue sin persistencia */
  }
  return navigator.language?.toLowerCase().startsWith('en') ? 'en' : 'es'
}

/** Cambia el idioma SIN recargar: i18next notifica a los componentes y se actualiza <html lang>. */
export async function cambiarIdioma(idioma: Idioma) {
  await i18n.changeLanguage(idioma)
  document.documentElement.lang = idioma
  try {
    localStorage.setItem(CLAVE, idioma)
  } catch {
    /* sin persistencia */
  }
}

// Los recursos van EN el bundle y la inicializacion es sincrona: no hay carga diferida ni parpadeo al primer render.
void i18n.use(initReactI18next).init({
  resources: { es: { translation: es }, en: { translation: en } },
  lng: idiomaInicial(),
  fallbackLng: 'es',
  interpolation: { escapeValue: false }, // React ya escapa
  returnNull: false,
})
document.documentElement.lang = i18n.language

export default i18n
