import { render } from '@testing-library/react'
import { createMemoryRouter, RouterProvider } from 'react-router-dom'
import { vi } from 'vitest'
import { Providers } from '@/app/providers'
import { rutas } from '@/app/routes'
import type { Perfil } from '@/features/auth/types'

export const respuesta = (status: number, cuerpo?: unknown, headers: Record<string, string> = {}) =>
  new Response(cuerpo === undefined ? null : JSON.stringify(cuerpo), { status, headers: { 'Content-Type': 'application/json', ...headers } })

export const perfilDe = (permisos: string[], extra: Partial<Perfil> = {}): Perfil => ({
  usuarioId: 'u-1', organizacionId: 'o-1', organizacion: 'Laboratorio', correo: 'ana@lab.example', nombre: 'Ana Pérez',
  roles: ['ADMIN'], permisos, cambioPasswordRequerido: false, passwordVenceEn: null, ...extra,
})

type Manejador = (req: { url: URL; init: RequestInit }) => Response | Promise<Response>
export type Rutas = Record<string, Manejador>

/** Sustituye fetch: cada clave es "METODO /ruta" (sin query). Registra las llamadas para poder verificarlas. */
export function simularApi(rutasApi: Rutas) {
  const llamadas: { clave: string; url: URL; init: RequestInit }[] = []
  const mock = vi.fn(async (entrada: RequestInfo | URL, init: RequestInit = {}) => {
    const url = new URL(entrada.toString(), 'http://localhost')
    const clave = `${init.method ?? 'GET'} ${url.pathname}`
    llamadas.push({ clave, url, init })
    const h = rutasApi[clave]
    if (!h) return respuesta(404, { codigo: 'NO_ENCONTRADO', mensaje: 'x' })
    return h({ url, init })
  })
  vi.stubGlobal('fetch', mock)
  return { mock, llamadas, cuenta: (clave: string) => llamadas.filter((l) => l.clave === clave).length }
}

export function montar(ruta: string) {
  const router = createMemoryRouter(rutas, { initialEntries: [ruta] })
  const vista = render(
    <Providers>
      <RouterProvider router={router} />
    </Providers>,
  )
  return { router, ...vista }
}

export const LOGIN_OK = { accessToken: 'jwt-de-prueba', tokenType: 'Bearer', expiresIn: 28800, mfaRequerido: false, desafioId: null }
