import { useMemo } from 'react'
import { useLocation } from 'react-router-dom'
import type { PaginaContexto } from '../api/chatApi'

const UUID = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i
const FILTRO = /^[A-Z_]{1,30}$/
const FILTROS_SENALES = ['q', 'origen', 'estado', 'desde', 'hasta', 'sevMin', 'sevMax']
const SIMPLES: Record<string, PaginaContexto['tipo']> = {
  '/': 'INICIO', '/incidentes/nuevo': 'NUEVO_INCIDENTE', '/integraciones/fuentes': 'FUENTES',
  '/integraciones/agentes': 'AGENTES', '/asistente': 'ASISTENTE', '/usuarios': 'USUARIOS', '/roles': 'ROLES', '/organizacion': 'ORGANIZACION',
  '/auditoria': 'AUDITORIA', '/seguridad': 'SEGURIDAD', '/cuenta/seguridad': 'CUENTA', '/notificaciones': 'NOTIFICACIONES',
}

/**
 * Pantalla actual para Nexo, derivada SOLO de la ruta y de los filtros de la URL (rutas reales de app/routes.tsx). Nunca lleva el DOM,
 * cookies, tokens ni datos de la pantalla: el servidor vuelve a consultar todo con la sesion y no confia en esto para autorizar.
 */
export function paginaDe(pathname: string, query: URLSearchParams): PaginaContexto | undefined {
  const ruta = pathname.replace(/\/+$/, '') || '/'
  const pagina = Math.min(100000, Math.max(0, Math.trunc(Number(query.get('pagina'))) || 0))
  const filtro = (clave: string) => (FILTRO.test(query.get(clave) ?? '') ? (query.get(clave) as string) : undefined)
  if (ruta === '/incidentes') return { tipo: 'INCIDENTES', filtro: filtro('estado'), pagina }
  if (ruta === '/riesgos') return { tipo: 'RIESGOS', filtro: filtro('nivel'), pagina }
  if (ruta === '/senales') {
    // Los mismos filtros de la URL que usa SenalesPage; el servidor valida cada valor e ignora los que no reconoce.
    const filtros: Record<string, string> = {}
    for (const clave of FILTROS_SENALES) {
      const v = query.get(clave)?.trim().slice(0, 100)
      if (v) filtros[clave] = v
    }
    return { tipo: 'SENALES', pagina, ...(Object.keys(filtros).length ? { filtros } : {}) }
  }
  const det = /^\/(incidentes|senales)\/([^/]+)$/.exec(ruta)
  if (det && UUID.test(det[2])) return { tipo: det[1] === 'incidentes' ? 'INCIDENTE' : 'SENAL', id: det[2] }
  const tipo = SIMPLES[ruta]
  return tipo ? { tipo } : undefined
}

export function usePaginaActual(): PaginaContexto | undefined {
  const { pathname, search } = useLocation()
  return useMemo(() => paginaDe(pathname, new URLSearchParams(search)), [pathname, search])
}
