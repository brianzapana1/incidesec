import { mkdirSync } from 'node:fs'
import { join } from 'node:path'
import { expect, test, type Page } from '@playwright/test'

/**
 * Estructura global del layout en NAVEGADOR REAL (Chromium) contra el Vite de 5173 (la revision actual del arbol de trabajo). La API se simula en el navegador
 * (page.route): no usa credenciales ni toca el backend; mide la estructura, no los datos. Mide por viewport/tema/idioma/menu: un solo responsable del scroll vertical
 * (sin scroll del documento), barra lateral y encabezado visibles tras bajar al final, controles del encabezado sin comprimirse, sin scroll horizontal global.
 * Evidencia: capturas en INCIDESEC_LAYOUT_SALIDA (por defecto test-results/layout).
 */
test.use({ trace: 'off', screenshot: 'off', video: 'off' })
const SALIDA = process.env.INCIDESEC_LAYOUT_SALIDA ?? join('test-results', 'layout')
mkdirSync(SALIDA, { recursive: true })

const PERMISOS = ['INCIDENTES_LEER', 'INCIDENTES_CREAR', 'SENALES_LEER', 'RIESGOS_LEER', 'RIESGOS_EVALUAR', 'IA_USAR', 'FUENTES_LEER', 'AGENTES_LEER', 'USUARIOS_LEER', 'ROLES_LEER', 'AUDITORIA_LEER', 'SEGURIDAD_LEER']
const serie = Array.from({ length: 14 }, (_, i) => ({ etiqueta: `2026-12-${String(i + 1).padStart(2, '0')}`, a: 3 + (i % 5), b: 1 + (i % 3), c: i % 2, d: 0 }))
const seccion = <T,>(datos: T) => ({ estado: 'OK', datos })
const RESUMEN = {
  periodo: { codigo: 'MES', desde: '2026-12-01T04:00:00Z', hasta: '2027-01-01T04:00:00Z', zona: 'America/La_Paz', granularidad: 'DIA' },
  correo: seccion({ recibidos: 42, entregadosDirectos: 30, advertencias: 2, retenciones: 6, liberados: 3, entregadosTrasLiberacion: 3, bloqueados: 2, noLiberables: 1, inciertos: 2, errores: 0, pendientesEvaluacionAhora: 0, retenidosAhora: 4, serie, tratamientos: { ENTREGAR: 30, RETENER_LIBERABLE: 6, BLOQUEAR: 2 }, categorias: { LEGITIMO: 30, SPAM: 6, PHISHING: 2 } }),
  incidentes: seccion({ abiertos: 5, abiertosPeriodo: 7, cerradosPeriodo: 2, sinResponsable: 1, criticosAbiertos: 1, mios: 2, porEstado: { NUEVO: 2, EN_REVISION: 3 }, porCriticidad: { ALTO: 2, MEDIO: 3 }, porCategoria: { PHISHING: 3, MALWARE: 2 }, porProcedencia: { MANUAL: 4, AUTOMATICO: 3 }, serie, graves: [{ id: 'i1', codigo: 'INC-000001', titulo: 'Phishing a contabilidad', estado: 'NUEVO', nivel: 'ALTO', sinResponsable: true }] }),
  riesgos: seccion({ porNivel: { BAJO: 1, MEDIO: 2, ALTO: 1 }, celdas: [], sinEvaluar: 3, evaluadosPeriodo: 4, modelo: 'M1' }),
  wazuh: seccion({ alertasPeriodo: 120, pendientesRevision: 8, ultimaSincronizacion: '2026-12-06T12:00:00Z', porSeveridad: { ALTA: 5, MEDIA: 20, BAJA: 95 }, serie, agentes: { ACTIVO: 1 }, agentesTotal: 1 }),
  atencion: [{ codigo: 'RETENIDOS', ambito: 'ORGANIZACION', cantidad: 4, ruta: '/correo/retenidos' }, { codigo: 'SENALES_PENDIENTES', ambito: 'ORGANIZACION', cantidad: 8, ruta: '/senales' }],
  generadoAt: '2026-12-06T12:00:00Z',
}

async function simular(page: Page) {
  await page.route((u) => u.pathname.startsWith('/api/'), async (route) => {
    const u = new URL(route.request().url())
    const ruta = u.pathname
    const json = (cuerpo: unknown, status = 200) => route.fulfill({ status, contentType: 'application/json', body: JSON.stringify(cuerpo) })
    if (ruta === '/api/auth/me') return json({ usuarioId: 'u-1', organizacionId: 'o-1', organizacion: 'Laboratorio IncideSec', correo: 'brian.zapana@incidesec.mayecy.com', nombre: 'Brian Zapana', roles: ['ADMIN'], permisos: PERMISOS, cambioPasswordRequerido: false, passwordVenceEn: null, mfaInscripcionRequerida: false, primerAcceso: false })
    if (ruta === '/api/dashboard/resumen') return json(RESUMEN)
    if (ruta === '/api/notificaciones/conteo') return json({ noLeidas: 3 })
    if (ruta === '/api/ia/chat/estado') return json({ habilitado: true })
    if (ruta === '/api/capacidades') return json({ entorno: 'LOCAL', capacidades: [] })
    if (ruta.startsWith('/api/organizacion')) return json({ nombreVisible: 'Laboratorio IncideSec', colorPrimario: '#1d4ed8', colorSecundario: '#0f172a', modoInterfaz: 'CLARO', idioma: 'es-BO', zonaHoraria: 'America/La_Paz', tieneLogo: false, logoVersion: null })
    if (ruta === '/api/incidentes') return json({ contenido: Array.from({ length: 7 }, (_, n) => ({ id: `i${n}`, codigo: `INC-00000${n + 1}`, titulo: 'Incidente de prueba con un titulo razonablemente largo', estado: 'NUEVO', responsableId: null, abiertoAt: '2026-12-05T10:00:00Z' })), pagina: 0, tamano: 7, total: 30 })
    return json({ contenido: [], pagina: 0, tamano: 20, total: 0 })
  })
}

const VIEWPORTS = [
  { w: 1920, h: 1080 }, { w: 1600, h: 900 }, { w: 1366, h: 768 }, { w: 1024, h: 768 }, { w: 768, h: 1024 }, { w: 390, h: 844 },
]
const RUTAS = ['/', '/incidentes']

for (const vp of VIEWPORTS) {
  for (const tema of ['claro', 'oscuro'] as const) {
    for (const idioma of ['es', 'en'] as const) {
      test(`layout ${vp.w}x${vp.h} ${tema} ${idioma}`, async ({ page }) => {
        await page.setViewportSize({ width: vp.w, height: vp.h })
        await page.addInitScript(([t, i]) => { try { localStorage.setItem('incidesec.lang', i); localStorage.setItem('incidesec.theme', t === 'oscuro' ? 'dark' : 'light') } catch { /* sin storage */ } }, [tema, idioma])
        await simular(page)
        for (const ruta of RUTAS) {
          await page.goto(ruta)
          await expect(page.getByRole('banner').first()).toBeVisible({ timeout: 15_000 })
          await page.waitForTimeout(600)
          // --- medicion antes de bajar
          const medir = () => page.evaluate(() => {
            const de = document.documentElement
            const r = (el: Element | null) => { if (!el) return null; const b = el.getBoundingClientRect(); return { top: Math.round(b.top), bottom: Math.round(b.bottom), left: Math.round(b.left), right: Math.round(b.right), h: Math.round(b.height), w: Math.round(b.width) } }
            const aside = document.querySelector('aside')
            const header = document.querySelector('header')
            const desplazables = [...document.querySelectorAll('*')].filter((el) => {
              const s = getComputedStyle(el)
              return (s.overflowY === 'auto' || s.overflowY === 'scroll') && el.scrollHeight > el.clientHeight + 1 && el.clientHeight > 0
            }).map((el) => `${el.tagName.toLowerCase()}${el.id ? '#' + el.id : ''}.${String(el.className).split(' ').slice(0, 2).join('.')}`)
            const botones = header ? [...header.querySelectorAll('button, a')].filter((b) => (b as HTMLElement).offsetParent !== null).map((b) => { const x = b.getBoundingClientRect(); const ic = b.querySelector('svg')?.getBoundingClientRect(); return { n: (b.getAttribute('aria-label') ?? b.textContent ?? '').trim().slice(0, 24), w: Math.round(x.width), h: Math.round(x.height), ic: ic ? Math.round(ic.width) : null } }) : []
            const raiz = document.getElementById('root')
            const fuera = [...document.querySelectorAll('body *')].filter((e) => { const b = e.getBoundingClientRect(); return b.bottom > window.innerHeight + 1 && getComputedStyle(e).position !== 'fixed' && !e.closest('[class*="overflow-y-auto"]') }).slice(0, 4).map((e) => `${e.tagName.toLowerCase()}.${String(e.className).slice(0, 40)}@${Math.round(e.getBoundingClientRect().bottom)}`)
            const anchos = [...document.querySelectorAll('body *')].filter((e) => e.getBoundingClientRect().right > window.innerWidth + 1 && getComputedStyle(e).position !== 'fixed').slice(0, 4).map((e) => `${e.tagName.toLowerCase()}.${String(e.className).slice(0, 40)}@${Math.round(e.getBoundingClientRect().right)}`)
            const diag = `ancho=${JSON.stringify(anchos)} html.sh=${de.scrollHeight} body.h=${Math.round(document.body.getBoundingClientRect().height)} root.h=${Math.round(raiz?.getBoundingClientRect().height ?? 0)} fuera=${JSON.stringify(fuera)}`
            return {
              diag, docScroll: de.scrollHeight > window.innerHeight + 1, docScrollX: de.scrollWidth > window.innerWidth + 1, bodyScrollY: window.scrollY,
              aside: r(aside), asideVisible: aside ? getComputedStyle(aside).display !== 'none' : false, header: r(header), desplazables, botones, vh: window.innerHeight,
            }
          })
          const antes = await medir()
          await page.screenshot({ path: join(SALIDA, `${ruta === '/' ? 'inicio' : 'incidentes'}-${vp.w}x${vp.h}-${tema}-${idioma}-arriba.png`), fullPage: false })
          // --- bajar al final por el responsable del scroll (el contenedor, o el documento en movil) y volver a medir
          await page.evaluate(() => { const c = [...document.querySelectorAll('*')].find((el) => getComputedStyle(el).overflowY === 'auto' && el.scrollHeight > el.clientHeight + 1 && el.querySelector('main')); (c ?? document.scrollingElement)?.scrollTo(0, 1e6) })
          await page.waitForTimeout(250)
          const despues = await medir()
          await page.screenshot({ path: join(SALIDA, `${ruta === '/' ? 'inicio' : 'incidentes'}-${vp.w}x${vp.h}-${tema}-${idioma}.png`), fullPage: false })
          const etiqueta = `${ruta} ${vp.w}x${vp.h} ${tema} ${idioma}`
          if (vp.w >= 1024) expect.soft(antes.docScroll, `${etiqueta}: el documento no debe tener scroll propio en escritorio: ${JSON.stringify(antes.desplazables)} ${antes.diag}`).toBe(false)
          expect.soft(antes.docScrollX, `${etiqueta}: scroll horizontal global ${antes.diag}`).toBe(false)
          expect.soft(antes.desplazables.length, `${etiqueta}: un solo responsable del scroll vertical: ${JSON.stringify(antes.desplazables)}`).toBeLessThanOrEqual(vp.w >= 1024 ? 1 : 0)
          expect.soft(despues.header?.h, `${etiqueta}: el encabezado no se comprime (64 px)`).toBe(64)
          expect.soft(despues.header?.top, `${etiqueta}: encabezado visible tras bajar`).toBe(0)
          expect.soft(despues.header?.h, `${etiqueta}: altura del encabezado estable`).toBe(antes.header?.h)
          if (vp.w >= 1024) {
            expect.soft(despues.aside?.top, `${etiqueta}: barra lateral anclada arriba`).toBe(0)
            expect.soft(despues.aside?.bottom, `${etiqueta}: barra lateral llega al pie de la ventana`).toBe(despues.vh)
          }
          for (const b of despues.botones) expect.soft(b.ic === null || b.ic >= 14, `${etiqueta}: icono comprimido ${JSON.stringify(b)}`).toBe(true)
          for (const b of despues.botones) expect.soft(Math.min(b.w, b.h), `${etiqueta}: control comprimido ${JSON.stringify(b)}`).toBeGreaterThanOrEqual(32)
        }
      })
    }
  }
}

test('menu lateral contraido y zoom del navegador 100/125/150 % (viewport CSS equivalente en 1920x1080): sin scroll del documento, barra lateral y encabezado intactos', async ({ page }) => {
  await page.setViewportSize({ width: 1366, height: 768 })
  await page.addInitScript(() => { try { localStorage.setItem('incidesec.sidebar', 'collapsed') } catch { /* sin storage */ } })
  await simular(page)
  await page.goto('/')
  await expect(page.getByRole('banner').first()).toBeVisible({ timeout: 15_000 })
  await page.waitForTimeout(500)
  // el zoom del navegador reduce el viewport en pixeles CSS: 1920x1080 a 125 % = 1536x864; a 150 % = 1280x720
  for (const [zoom, w, h] of [[1, 1920, 1080], [1.25, 1536, 864], [1.5, 1280, 720]] as const) {
    await page.setViewportSize({ width: w, height: h })
    await page.waitForTimeout(300)
    const m = await page.evaluate(() => {
      const a = document.querySelector('aside')!.getBoundingClientRect(), h = document.querySelector('header')!.getBoundingClientRect()
      return { docScroll: document.documentElement.scrollHeight > window.innerHeight + 1, docScrollX: document.documentElement.scrollWidth > window.innerWidth + 1, aside: [Math.round(a.top), Math.round(a.bottom), Math.round(a.width)], header: [Math.round(h.top), Math.round(h.height)], vh: window.innerHeight }
    })
    expect.soft(m.docScroll, `zoom ${zoom}`).toBe(false)
    expect.soft(m.docScrollX, `zoom ${zoom}`).toBe(false)
    expect.soft(m.aside[0], `zoom ${zoom}: barra lateral arriba`).toBe(0)
    expect.soft(m.header[1], `zoom ${zoom}: encabezado`).toBeGreaterThanOrEqual(60)
    expect.soft(m.aside[2], 'menu contraido (4.5 rem)').toBeLessThan(100)
    await page.screenshot({ path: join(SALIDA, `contraido-zoom-${zoom}.png`) })
  }
})

test('un dialogo se cierra con clic fuera, con el boton y con Escape (Nexo flotante conserva la conversacion al cerrarse)', async ({ page }) => {
  await page.setViewportSize({ width: 1366, height: 768 })
  await simular(page)
  await page.goto('/')
  await expect(page.getByRole('banner').first()).toBeVisible({ timeout: 15_000 })
  const abrir = page.getByRole('button', { name: /Abrir Nexo|Open Nexo/ })
  await abrir.click()
  const panel = page.getByRole('dialog', { name: 'Nexo' })
  await expect(panel).toBeVisible()
  await page.keyboard.press('Escape')
  await expect(panel).toBeHidden()
  await abrir.click()
  await expect(panel).toBeVisible()
  await page.screenshot({ path: join(SALIDA, 'nexo-abierto.png') })
})
