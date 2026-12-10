import { mkdirSync } from 'node:fs'
import { join } from 'node:path'
import { expect, test, type Page } from '@playwright/test'

/**
 * Impresion REAL (Chromium, @media print, A4) del informe consolidado de riesgos en modo claro y oscuro. La API se simula en el navegador (page.route): no usa credenciales ni toca el backend.
 * Genera PDF en INCIDESEC_INFORME_SALIDA (por defecto test-results/informe-impresion) y comprueba: fondo blanco y texto oscuro, sin barras de desplazamiento ni recortes, 25 celdas, codigos legibles.
 */
test.use({ trace: 'off', screenshot: 'off', video: 'off' })
const SALIDA = process.env.INCIDESEC_INFORME_SALIDA ?? join('test-results', 'informe-impresion')
mkdirSync(SALIDA, { recursive: true })

const PERMISOS = ['INCIDENTES_LEER', 'RIESGOS_LEER', 'RIESGOS_EVALUAR', 'IA_USAR']
const NIVELES = ['BAJO', 'MEDIO', 'ALTO', 'CRITICO']
const nivelDe = (v: number) => (v <= 4 ? 'BAJO' : v <= 9 ? 'MEDIO' : v <= 16 ? 'ALTO' : 'CRITICO')
const CELDAS = Array.from({ length: 25 }, (_, n) => { const p = Math.floor(n / 5) + 1, i = (n % 5) + 1; return { probabilidad: p, impacto: i, valor: p * i, nivel: nivelDe(p * i), prioridad: 1 } })
const FILAS = [
  { n: 1, p: 5, i: 4, estado: 'NUEVO' }, { n: 2, p: 5, i: 4, estado: 'EN_REVISION' }, { n: 3, p: 3, i: 3, estado: 'FALSO_POSITIVO' }, { n: 4, p: 2, i: 2, estado: 'NUEVO' },
].map((f) => ({ incidenteId: `i-${f.n}`, codigo: `INC-00000${f.n}`, titulo: `Incidente de prueba ${f.n}`, estado: f.estado, probabilidad: f.p, impacto: f.i, valor: f.p * f.i, nivel: nivelDe(f.p * f.i), evaluadaAt: '2026-12-09T22:00:00Z' }))
const PNG = Buffer.from('iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mNkYPhfDwAChwGA60e6kgAAAABJRU5ErkJggg==', 'base64')

async function simular(page: Page) {
  await page.route((u) => u.pathname.startsWith('/api/'), async (route) => {
    const u = new URL(route.request().url())
    const ruta = u.pathname
    const json = (cuerpo: unknown, status = 200) => route.fulfill({ status, contentType: 'application/json', body: JSON.stringify(cuerpo) })
    if (ruta === '/api/auth/me') return json({ usuarioId: 'u-1', organizacionId: 'o-1', organizacion: 'Mayecy', correo: 'brian.zapana@mayecy.com', nombre: 'Brian Zapana', roles: ['ADMIN'], permisos: PERMISOS, cambioPasswordRequerido: false, passwordVenceEn: null, mfaInscripcionRequerida: false, primerAcceso: false })
    if (ruta === '/api/organizacion/logo') return route.fulfill({ status: 200, contentType: 'image/png', body: PNG })
    if (ruta.startsWith('/api/organizacion')) return json({ nombreVisible: 'Mayecy', colorPrimario: '#0b7a70', colorSecundario: '#0f172a', modoInterfaz: 'CLARO', idioma: 'es-BO', zonaHoraria: 'America/La_Paz', logoVersion: 1 })
    if (ruta === '/api/riesgos/matriz') return json({ modelo: { id: 'm', codigo: 'MAYECY', version: 1, descripcion: null, criteriosProbabilidad: {}, criteriosImpacto: {}, vigenteDesde: '2026-12-01T00:00:00Z' }, celdas: CELDAS })
    if (ruta === '/api/riesgos/incidentes') { const nivel = u.searchParams.get('nivel'); const c = FILAS.filter((f) => f.nivel === nivel); return json({ contenido: c, pagina: 0, tamano: 20, total: c.length }) }
    const vig = ruta.match(/^\/api\/riesgos\/incidentes\/(i-\d)\/evaluacion-vigente$/)
    if (vig) { const f = FILAS.find((x) => x.incidenteId === vig[1])!; return json({ id: `e-${f.codigo}`, incidenteId: f.incidenteId, modeloId: 'm', modeloCodigo: 'MAYECY', versionModelo: 1, evaluadorId: 'u-1', probabilidad: f.probabilidad, impacto: f.impacto, valor: f.valor, nivel: f.nivel, justificacion: `Justificacion de ${f.codigo}: hechos del incidente y del cuestionario.`, evaluadaAt: f.evaluadaAt }) }
    const inc = ruta.match(/^\/api\/incidentes\/(i-\d)$/)
    if (inc) { const f = FILAS.find((x) => x.incidenteId === inc[1])!; return json({ id: f.incidenteId, codigo: f.codigo, titulo: f.titulo, estado: f.estado, abiertoAt: '2026-12-09T21:00:00Z' }) }
    if (ruta === '/api/riesgos/registro/redaccion-nexo') {
      const sec = (JSON.parse(route.request().postData() ?? '{}') as { seccion?: string }).seccion ?? ''
      return json({ texto: `Texto redactado por Nexo para ${sec}: describe unicamente los incidentes elegidos, distingue los hechos registrados de las recomendaciones propuestas y no afirma medidas ya ejecutadas. `.repeat(2), modelo: 'qwen2.5:7b-instruct', aviso: 'x' })
    }
    return json({ contenido: [], pagina: 0, tamano: 20, total: 0 })
  })
}

for (const tema of ['claro', 'oscuro'] as const) {
  test(`impresion A4 del informe consolidado en modo ${tema}`, async ({ page }) => {
    await simular(page)
    await page.addInitScript((t) => { try { localStorage.setItem('incidesec.nexo.informe.auto', '1'); localStorage.setItem('incidesec.tema', t === 'oscuro' ? 'dark' : 'light') } catch { /* sin almacenamiento */ } }, tema)
    await page.emulateMedia({ colorScheme: tema === 'oscuro' ? 'dark' : 'light' })
    await page.setViewportSize({ width: 1400, height: 1000 })
    await page.goto('/riesgos/consolidado')
    for (const n of [1, 2, 3]) await page.getByRole('checkbox', { name: new RegExp(`INC-00000${n}`) }).check()
    await expect(page.getByRole('status')).toContainText('10 de 10 secciones', { timeout: 20_000 }) // 4 apartados + 2 por incidente (3 incidentes)
    if (tema === 'oscuro') await page.evaluate(() => document.documentElement.classList.add('dark'))
    await page.emulateMedia({ media: 'print', colorScheme: tema === 'oscuro' ? 'dark' : 'light' })
    const informe = page.getByRole('article', { name: 'Informe de riesgos de incidentes' })
    const medidas = await informe.evaluate((el) => {
      const cs = getComputedStyle(el)
      const heat = el.querySelector('table.heat') as HTMLElement
      const fondos = [...el.querySelectorAll('p, h3, td')].map((n) => getComputedStyle(n).color)
      const scroll = [...el.querySelectorAll('*')].filter((n) => { const o = getComputedStyle(n).overflowX; return (o === 'auto' || o === 'scroll') && n.scrollWidth > n.clientWidth + 1 })
      return {
        fondoBody: getComputedStyle(document.body).backgroundColor, fondoInforme: cs.backgroundColor,
        textoOscuro: fondos.every((c) => { const m = c.match(/\d+/g)!.map(Number); return m[0] < 80 && m[1] < 80 && m[2] < 80 }),
        celdas: heat.querySelectorAll('td[data-celda]').length, anchoHeat: heat.getBoundingClientRect().width, anchoInforme: el.getBoundingClientRect().width,
        conBarra: scroll.length, celdasVisibles: [...heat.querySelectorAll('td[data-celda]')].every((td) => td.textContent!.trim().length > 0),
        codigos: [...heat.querySelectorAll('div.font-mono')].map((d) => d.textContent), h3: getComputedStyle(el.querySelector('h3')!).fontWeight,
      }
    })
    expect(medidas.fondoBody).toBe('rgb(255, 255, 255)')
    expect(medidas.fondoInforme).toBe('rgb(255, 255, 255)')
    expect(medidas.textoOscuro).toBe(true)
    expect(medidas.celdas).toBe(25)
    expect(medidas.celdasVisibles).toBe(true)
    expect(medidas.conBarra).toBe(0)
    expect(medidas.anchoHeat).toBeLessThanOrEqual(medidas.anchoInforme + 1)
    expect(medidas.codigos).toEqual(expect.arrayContaining(['INC-000001', 'INC-000002', 'INC-000003']))
    expect(Number(medidas.h3)).toBeGreaterThanOrEqual(700)
    await page.setViewportSize({ width: 794, height: 1123 }) // ancho de una pagina A4 a 96 dpi: vista fiel de la maquetacion impresa
    await informe.screenshot({ path: join(SALIDA, `informe-${tema}.png`) })
    await page.pdf({ path: join(SALIDA, `informe-${tema}.pdf`), format: 'A4', printBackground: true, preferCSSPageSize: true })
  })
}
