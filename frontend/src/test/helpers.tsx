import { render, waitFor } from '@testing-library/react'
import { createMemoryRouter, RouterProvider } from 'react-router-dom'
import { expect, vi } from 'vitest'
import { Providers } from '@/app/providers'
import { rutas } from '@/app/routes'
import type { Perfil } from '@/features/auth/types'

export const respuesta = (status: number, cuerpo?: unknown, headers: Record<string, string> = {}) =>
  new Response(cuerpo === undefined ? null : JSON.stringify(cuerpo), { status, headers: { 'Content-Type': 'application/json', ...headers } })

export const perfilDe = (permisos: string[], extra: Partial<Perfil> = {}): Perfil => ({
  usuarioId: 'u-1', organizacionId: 'o-1', organizacion: 'Laboratorio', correo: 'ana@lab.example', nombre: 'Ana Pérez',
  roles: ['ADMIN'], permisos, cambioPasswordRequerido: false, passwordVenceEn: null, mfaInscripcionRequerida: false, primerAcceso: false, ...extra,
})

const resumenVacio: Manejador = () => respuesta(200, { periodo: { codigo: 'MES', desde: '2026-12-01T04:00:00Z', hasta: '2027-01-01T04:00:00Z', zona: 'America/La_Paz', granularidad: 'DIA' },
  correo: { estado: 'SIN_PERMISO', datos: null }, incidentes: { estado: 'SIN_PERMISO', datos: null }, riesgos: { estado: 'SIN_PERMISO', datos: null }, wazuh: { estado: 'SIN_PERMISO', datos: null }, atencion: [], generadoAt: '2026-12-03T00:00:00Z' })

type Manejador = (req: { url: URL; init: RequestInit }) => Response | Promise<Response>
export type Rutas = Record<string, Manejador>

/** Sustituye fetch: cada clave es "METODO /ruta" (sin query). Registra las llamadas para poder verificarlas. */
export function simularApi(rutasApi: Rutas, opciones: { conSesion?: boolean } = {}) {
  const llamadas: { clave: string; url: URL; init: RequestInit }[] = []
  // Simula la cookie de sesion: GET /me responde 401 hasta que un login o una verificacion MFA correctos "fijan" la cookie.
  let sesion = opciones.conSesion ?? false
  const mock = vi.fn(async (entrada: RequestInfo | URL, init: RequestInit = {}) => {
    const url = new URL(entrada.toString(), 'http://localhost')
    const clave = `${init.method ?? 'GET'} ${url.pathname}`
    llamadas.push({ clave, url, init })
    // Inicio (dashboard): resumen sin permisos de seccion por defecto, para que pruebas ajenas al dashboard no vean un error de Inicio.
    const h = rutasApi[clave] ?? (clave === 'GET /api/dashboard/resumen' ? resumenVacio : undefined)
    if (!h) return respuesta(404, { codigo: 'NO_ENCONTRADO', mensaje: 'x' })
    if (clave === 'GET /api/auth/me' && !sesion) return respuesta(401, { codigo: 'NO_AUTENTICADO', mensaje: 'x' })
    const r = await h({ url, init })
    if (r.ok && clave === 'POST /api/auth/mfa/verificar') sesion = true
    if (r.ok && clave === 'POST /api/auth/login' && (await r.clone().json()).mfaRequerido === false) sesion = true
    if (clave === 'POST /api/auth/logout') sesion = false
    return r
  })
  vi.stubGlobal('fetch', mock)
  return { mock, llamadas, cuenta: (clave: string) => llamadas.filter((l) => l.clave === clave).length }
}

/** Espera a que termine la restauracion de sesion (GET /me) para que la pantalla ya sea la de login o la protegida. */
export async function montar(ruta: string, esperarSesion = true) {
  const router = createMemoryRouter(rutas, { initialEntries: [ruta] })
  const vista = render(
    <Providers>
      <RouterProvider router={router} />
    </Providers>,
  )
  if (esperarSesion) await waitFor(() => expect(document.querySelector('[data-sesion-cargando]')).toBeNull())
  return { router, ...vista }
}

/** El login nunca devuelve token: la sesion viaja en cookies HttpOnly. */
export const LOGIN_OK = { accessToken: null, tokenType: null, expiresIn: 28800, mfaRequerido: false, desafioId: null, metodoMfa: null }
