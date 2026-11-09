import type es from './locales/es'

type Hoja<T> = T extends string ? string : { [K in keyof T]: Hoja<T[K]> }

/** Forma de los recursos de traduccion, derivada de es.ts (idioma base). */
export type Recursos = Hoja<typeof es>
export type Idioma = 'es' | 'en'
export const IDIOMAS: readonly Idioma[] = ['es', 'en']
