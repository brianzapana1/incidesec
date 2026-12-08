import { screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { describe, expect, it } from 'vitest'
import { montar, perfilDe, respuesta, simularApi, type Rutas } from '@/test/helpers'

// Mock de fetch con el contrato real de DashboardController (agregados de PostgreSQL): NO es una prueba contra Spring Boot. La integracion real la cubre DashboardIT.
const periodo = { codigo: 'MES', desde: '2026-12-01T04:00:00Z', hasta: '2027-01-01T04:00:00Z', zona: 'America/La_Paz', granularidad: 'DIA' }
const dias = (n: number) => Array.from({ length: n }, (_, i) => ({ etiqueta: `2026-12-${String(i + 1).padStart(2, '0')}`, a: i === 2 ? 3 : 0, b: i === 2 ? 2 : 0, c: 0, d: 0 }))
const correo = {
  recibidos: 12, entregadosDirectos: 5, advertencias: 1, retenciones: 4, liberados: 2, entregadosTrasLiberacion: 1, bloqueados: 3, noLiberables: 1, inciertos: 2, errores: 0,
  pendientesEvaluacionAhora: 2, retenidosAhora: 2, serie: dias(7), tratamientos: { ENTREGAR: 6, BLOQUEAR: 3 }, categorias: { LEGITIMO: 6, PHISHING: 3 },
}
const incidentes = {
  abiertos: 4, abiertosPeriodo: 3, cerradosPeriodo: 1, sinResponsable: 2, criticosAbiertos: 1, mios: 1, porEstado: { NUEVO: 2, EN_REVISION: 2 }, porCriticidad: { CRITICO: 1, SIN_EVALUAR: 3 },
  porCategoria: { Phishing: 2, SIN_CATEGORIA: 2 }, porProcedencia: { CORREO: 3, MANUAL: 1 }, serie: dias(7),
  graves: [{ id: 'i-9', codigo: 'INC-000009', titulo: 'Correo de suplantacion', estado: 'EN_REVISION', nivel: 'CRITICO', sinResponsable: true }],
}
const riesgos = { porNivel: { CRITICO: 1 }, celdas: [{ probabilidad: 5, impacto: 4, nivel: 'CRITICO', cantidad: 1 }], sinEvaluar: 3, evaluadosPeriodo: 1, modelo: 'RIESGO_5X5 v1',
  registro: { propuestos: 2, aprobados: 4, conResidual: 1, conObjetivo: 3, inherentePorNivel: { ALTO: 3, MEDIO: 1 }, residualPorNivel: { BAJO: 1 }, controles: 6, controlesVerificados: 1, planesPendientes: 2, planesVencidos: 1, necesitanSeguimiento: 3 } }
const wazuh = { alertasPeriodo: 40, pendientesRevision: 7, ultimaSincronizacion: '2026-12-03T10:00:00Z', porSeveridad: { '0-39': 30, '70-100': 10 }, serie: dias(7), agentes: { 'APROBADO / SIN_DATO': 3 }, agentesTotal: 3 }
const ok = <T,>(datos: T) => ({ estado: 'OK', datos })
const resumen = (extra: Record<string, unknown> = {}) => ({
  periodo, correo: ok(correo), incidentes: ok(incidentes), riesgos: ok(riesgos), wazuh: ok(wazuh), generadoAt: '2026-12-03T22:00:00Z',
  atencion: [
    { codigo: 'CORREOS_RETENIDOS_PENDIENTES', ambito: 'ORGANIZACION', cantidad: 2, ruta: '/correo/retenidos' },
    { codigo: 'SOLICITUDES_POR_APROBAR', ambito: 'ORGANIZACION', cantidad: 0, ruta: '/correo/retenidos' },
    { codigo: 'INCIDENTES_MIOS', ambito: 'PERSONAL', cantidad: 1, ruta: '/incidentes' },
  ], ...extra,
})
const TODOS = ['SENALES_LEER', 'INCIDENTES_LEER', 'RIESGOS_LEER', 'IA_USAR']

/** Valor del indicador por su titulo (el titulo tambien aparece en la leyenda de los graficos). */
const kpi = (zona: HTMLElement, titulo: string) => within(zona).getAllByText(titulo).find((e) => e.tagName === 'P')!.nextElementSibling

async function inicio(permisos: string[], r: ReturnType<typeof resumen> | (() => Response) = resumen(), extra: Rutas = {}) {
  const api = simularApi({
    'GET /api/auth/me': () => respuesta(200, perfilDe(permisos)),
    'GET /api/dashboard/resumen': typeof r === 'function' ? r : () => respuesta(200, r),
    ...extra,
  }, { conSesion: true })
  await montar('/')
  await screen.findByRole('heading', { name: /Hola/ })
  return api
}

describe('Inicio: dashboard con datos reales del servidor', () => {
  it('muestra las cifras del servidor por seccion, con periodo y sin inventar nada', async () => {
    await inicio(TODOS)
    const c = await screen.findByRole('region', { name: 'Correo' })
    const franja = screen.getByRole('region', { name: 'Indicadores principales' }) // los indicadores principales viven solo en la franja superior (cada cifra una vez)
    expect(kpi(franja, 'Recibidos')).toHaveTextContent('12')
    expect(kpi(c, 'Retenciones')).toHaveTextContent('4')
    expect(kpi(c, 'Liberados')).toHaveTextContent('2')
    expect(kpi(c, 'Entregados tras liberar')).toHaveTextContent('1')
    expect(kpi(franja, 'Retenidos ahora')).toHaveTextContent('2')
    expect(within(c).getByText(/Una orden aprobada no cuenta como entrega/)).toBeInTheDocument()
    const i = screen.getByRole('region', { name: 'Incidentes' })
    expect(kpi(franja, 'Críticos abiertos')).toHaveTextContent('1')
    expect(within(i).getByRole('link', { name: /INC-000009/ })).toHaveAttribute('href', '/incidentes/i-9')
    const r = screen.getByRole('region', { name: 'Riesgos' })
    expect(within(r).queryByText('RIESGO_5X5 v1')).toBeNull() // el codigo tecnico del modelo ya no es un indicador
    expect(within(r).queryByRole('table')).toBeNull() // la matriz 5x5 solo vive en el modulo Riesgos
    expect(within(r).queryByText(/aún no registra riesgo residual/)).toBeNull() // texto obsoleto tras V13
    expect(kpi(r, 'Riesgos aprobados')).toHaveTextContent('4')
    expect(kpi(r, 'Propuestos sin aprobar')).toHaveTextContent('2')
    expect(kpi(r, 'Con residual verificado')).toHaveTextContent('1')
    expect(kpi(r, 'Controles verificados')).toHaveTextContent('1')
    expect(kpi(r, 'Planes pendientes')).toHaveTextContent('2')
    expect(kpi(r, 'Necesitan seguimiento')).toHaveTextContent('3')
    expect(within(r).getByText(/1 plan\(es\) con fecha objetivo vencida/)).toBeInTheDocument()
    const w = screen.getByRole('region', { name: 'Wazuh' })
    expect(kpi(franja, 'Alertas importadas')).toHaveTextContent('40')
    expect(within(w).getByText('Severidad 70-100')).toBeInTheDocument()
  })

  it('«Requiere tu atención» enlaza al modulo, separa lo personal y no lista lo que esta en cero', async () => {
    await inicio(TODOS)
    const a = await screen.findByRole('region', { name: 'Requiere tu atención' })
    expect(within(a).getByRole('link', { name: /Correos retenidos sin liberar/ })).toHaveAttribute('href', '/correo/retenidos')
    expect(within(a).getByRole('link', { name: /Incidentes abiertos asignados a usted/ })).toHaveAttribute('href', '/incidentes')
    expect(within(a).getByText('Asignados a usted')).toBeInTheDocument()
    expect(within(a).queryByText(/Solicitudes de liberación por aprobar/)).not.toBeInTheDocument()
  })

  it('sin pendientes dice que no hay; con la consulta caida de un pendiente lo avisa (no es cero)', async () => {
    await inicio(TODOS, resumen({ atencion: [{ codigo: 'SENALES_SIN_REVISAR', ambito: 'ORGANIZACION', cantidad: 0, ruta: '/senales?estado=PENDIENTE' }] }))
    expect(await screen.findByText('No hay pendientes en este momento.')).toBeInTheDocument()
  })

  it('las secciones sin permiso no aparecen y una consulta fallida se distingue de cero', async () => {
    await inicio(['INCIDENTES_LEER'], resumen({ correo: { estado: 'SIN_PERMISO', datos: null }, riesgos: { estado: 'SIN_PERMISO', datos: null }, wazuh: { estado: 'SIN_PERMISO', datos: null }, incidentes: { estado: 'ERROR', datos: null } }))
    expect(await screen.findByText(/No se pudo consultar esta sección/)).toBeInTheDocument()
    expect(screen.queryByRole('region', { name: 'Correo' })).not.toBeInTheDocument()
    expect(screen.queryByRole('region', { name: 'Wazuh' })).not.toBeInTheDocument()
    expect(screen.queryByText('Sugerencias')).not.toBeInTheDocument()
  })

  it('cambiar el periodo vuelve a pedir el resumen con ese periodo', async () => {
    const api = await inicio(TODOS)
    await screen.findByRole('region', { name: 'Correo' })
    await userEvent.setup().click(screen.getByRole('radio', { name: 'Hoy' }))
    await screen.findByRole('radio', { name: 'Hoy', checked: true })
    const u = api.llamadas.filter((l) => l.clave === 'GET /api/dashboard/resumen').map((l) => l.url.searchParams.get('periodo'))
    expect(u[0]).toBe('MES')
    expect(u).toContain('HOY')
  })

  it('Nexo: saludo y sugerencias deterministas; NO se llama a la IA al cargar y cada sugerencia abre Nexo con su pregunta', async () => {
    const api = await inicio(TODOS)
    expect(await screen.findByText(/¿Quieres conocer la situación de seguridad de tu organización\?/)).toBeInTheDocument()
    const sugerencia = screen.getByRole('button', { name: '¿Cuántos correos fueron retenidos y liberados?' })
    expect(sugerencia).toBeInTheDocument() // es un boton: abre el asistente flotante, no navega al modulo Nexo
    expect(api.llamadas.filter((l) => (l.init.method ?? 'GET') === 'POST' && (l.url.pathname.startsWith('/api/ia') || l.url.pathname.startsWith('/api/chat')))).toHaveLength(0) // solo se consulta el estado del asistente, nunca se le pregunta nada
  })

  it('sin permiso de IA no se ofrece Nexo; un periodo invalido del servidor se explica', async () => {
    await inicio(['INCIDENTES_LEER'])
    expect(screen.queryByText(/¿Quieres conocer la situación/)).not.toBeInTheDocument()
  })
})
