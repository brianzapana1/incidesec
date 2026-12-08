import { existsSync, readFileSync } from 'node:fs'
import { expect, test, type Browser, type Page } from '@playwright/test'

/**
 * E2E REAL del registro de riesgos (S98): navegador -> Vite -> Spring (perfil test, Incidesec_test con V13) -> Ollama/Qwen real. Sin mocks de /api.
 * Cuentas efimeras sembradas por RiesgosE2ESemillaIT en un JSON FUERA del repositorio (INCIDESEC_E2E_CUENTAS). Se omite si no existe.
 * Recorrido: Nexo sugiere -> la persona revisa y registra -> otra persona aprueba -> control con selectores de responsable y evidencia -> verifica otra persona
 * -> residual y objetivo -> informe consolidado -> historial -> aislamiento entre organizaciones.
 */
test.use({ trace: 'off', screenshot: 'off', video: 'off' })
test.setTimeout(420_000)

const RUTA = process.env.INCIDESEC_E2E_CUENTAS ?? ''
type Cuenta = { dominio: string; correo: string; clave: string; nombre: string }
const C = existsSync(RUTA) ? (JSON.parse(readFileSync(RUTA, 'utf8')) as Record<string, Cuenta & { id: string; evidenciaNombre?: string }>) : {}
const CAPTURAS = process.env.INCIDESEC_E2E_CAPTURAS ?? ''

async function entrar(browser: Browser, cuenta: Cuenta): Promise<Page> {
  const ctx = await browser.newContext({ locale: 'es-BO' })
  const page = await ctx.newPage()
  await page.goto('/login')
  await page.getByLabel('Dominio de la organización').fill(cuenta.dominio)
  await page.getByLabel('Correo electrónico').fill(cuenta.correo)
  await page.getByLabel('Contraseña', { exact: true }).fill(cuenta.clave)
  await page.getByRole('button', { name: 'Iniciar sesión' }).click()
  await expect(page.getByRole('heading', { name: /Hola/ })).toBeVisible({ timeout: 30_000 })
  await page.goto('/riesgos')
  return page
}
const foto = async (p: Page, nombre: string) => { if (CAPTURAS) await p.screenshot({ path: `${CAPTURAS}/${nombre}.png`, fullPage: true }) }

test('registro de riesgos: Nexo, aprobacion por otra persona, control, evidencia, verificacion, residual, informe y aislamiento', async ({ browser }) => {
  test.skip(!C.ana, 'cuentas efimeras no sembradas (INCIDESEC_E2E_CUENTAS)')
  const ana = await entrar(browser, C.ana)
  // 1. Nexo sugiere a partir del incidente autorizado; la persona revisa y registra (el servidor calcula P x I)
  await expect(ana.getByRole('heading', { name: 'Registro de riesgos' })).toBeVisible({ timeout: 20_000 })
  await ana.getByRole('button', { name: 'Proponer riesgo' }).click()
  const form = ana.getByRole('form', { name: 'Proponer riesgo' })
  const selInc = form.getByLabel('Incidente relacionado (opcional)')
  await selInc.selectOption(await selInc.locator('option', { hasText: 'Servidor de archivos' }).first().getAttribute('value') as string)
  await form.getByRole('button', { name: 'Pedir sugerencia a Nexo' }).click()
  await expect(ana.getByText(/Nexo sugiere probabilidad \d e impacto \d/)).toBeVisible({ timeout: 240_000 })
  await foto(ana, '01-sugerencia-nexo')
  const titulo = await ana.getByRole('form', { name: 'Proponer riesgo' }).getByLabel('Título').inputValue()
  expect(titulo.length).toBeGreaterThan(3)
  await ana.getByRole('form', { name: 'Proponer riesgo' }).getByRole('button', { name: 'Guardar propuesta' }).click()
  await expect(ana.getByText('Riesgo propuesto: otra persona debe aprobarlo.')).toBeVisible({ timeout: 30_000 })
  const tarjeta = ana.locator('li', { hasText: titulo }).first()
  await expect(tarjeta.getByText('Propuesto')).toBeVisible({ timeout: 30_000 })
  await expect(tarjeta.getByText(/\d×\d=\d+/).first()).toBeVisible() // el valor lo calculo el servidor
  // 2. quien lo propuso no puede aprobarlo
  await tarjeta.getByRole('button', { name: 'Ver detalle' }).click()
  await expect(ana.getByRole('button', { name: 'Aprobar riesgo' })).toBeDisabled()
  await expect(ana.getByText('Lo aprueba otra persona, no quien lo propuso.')).toBeVisible()
  await foto(ana, '02-detalle-propuesto')

  // 3. otra persona lo aprueba
  const beto = await entrar(browser, C.beto)
  const tb = beto.locator('li', { hasText: titulo }).first()
  await tb.getByRole('button', { name: 'Ver detalle' }).click()
  await beto.getByRole('button', { name: 'Aprobar riesgo' }).click()
  await expect(beto.getByText('Riesgo aprobado.')).toBeVisible({ timeout: 30_000 })

  // 4. control manual con responsable (selector, sin IDs) y evidencia (selector del incidente vinculado)
  await ana.reload()
  const ta = ana.locator('li', { hasText: titulo }).first()
  await expect(ta.getByText('Aprobado').first()).toBeVisible({ timeout: 30_000 })
  await ta.getByRole('button', { name: 'Ver detalle' }).click()
  await ana.getByLabel('Descripción del control').fill('Copias fuera de línea semanales (manual)')
  await ana.getByRole('button', { name: 'Agregar control' }).click()
  await expect(ana.getByText('Control registrado.')).toBeVisible({ timeout: 30_000 })
  const control = ana.locator('li:not(:has(li))', { hasText: 'Copias fuera de línea semanales (manual)' }).first()
  await control.getByRole('button', { name: 'Cambiar estado' }).click()
  await control.getByLabel('Buscar responsable por nombre o correo').fill('Carla')
  await expect(control.getByLabel('Responsable', { exact: true }).locator('option', { hasText: 'Carla Responsable' })).toHaveCount(1, { timeout: 15_000 })
  const valCarla = await control.getByLabel('Responsable', { exact: true }).locator('option', { hasText: 'Carla Responsable' }).getAttribute('value')
  await control.getByLabel('Responsable', { exact: true }).selectOption(valCarla!)
  const fecha = new Date(Date.now() + 30 * 86_400_000).toISOString().slice(0, 10)
  await control.getByLabel('Fecha objetivo', { exact: true }).fill(fecha)
  await control.getByLabel('Estado del control').selectOption('PLANIFICADO')
  await control.getByRole('button', { name: 'Aplicar' }).click()
  await expect(ana.getByText('Control actualizado.')).toBeVisible({ timeout: 30_000 })
  // sin evidencia no se puede implementar
  await control.getByRole('button', { name: 'Cambiar estado' }).click()
  await control.getByLabel('Estado del control').selectOption('IMPLEMENTADO')
  await control.getByRole('button', { name: 'Aplicar' }).click()
  await expect(ana.getByText(/exige una evidencia/)).toBeVisible({ timeout: 30_000 })
  // el selector de evidencia ofrece solo la del incidente vinculado
  await control.getByRole('button', { name: 'Cambiar estado' }).click()
  const evid = control.getByLabel('Evidencia', { exact: true })
  await expect(evid.locator('option', { hasText: 'captura-copias-restauradas.png' })).toHaveCount(1, { timeout: 15_000 })
  await evid.selectOption(await evid.locator('option', { hasText: 'captura-copias-restauradas.png' }).getAttribute('value') as string)
  await control.getByLabel('Estado del control').selectOption('IMPLEMENTADO')
  await control.getByRole('button', { name: 'Aplicar' }).click()
  await expect(control.getByText('Implementado')).toBeVisible({ timeout: 30_000 })
  await foto(ana, '03-control-implementado')

  // 5. el residual NO baja con un control solo implementado
  await expect(ana.getByText(/exige al menos un control VERIFICADO/).first()).toBeVisible()
  // 6. lo verifica otra persona (Beto); la responsable (Carla) nunca podria
  await beto.reload()
  const tb2 = beto.locator('li', { hasText: titulo }).first()
  await tb2.getByRole('button', { name: 'Ver detalle' }).click()
  const cb = beto.locator('li:not(:has(li))', { hasText: 'Copias fuera de línea semanales (manual)' }).first()
  await cb.getByRole('button', { name: 'Cambiar estado' }).click()
  await cb.getByLabel('Estado del control').selectOption('VERIFICADO')
  await cb.getByRole('button', { name: 'Aplicar' }).click()
  await expect(cb.getByText('Verificado')).toBeVisible({ timeout: 30_000 })

  // 7. residual y objetivo (ahora si)
  await ana.reload()
  const ta2 = ana.locator('li', { hasText: titulo }).first()
  await ta2.getByRole('button', { name: 'Ver detalle' }).click()
  const bloque = ana.getByText('Fijar riesgo residual').locator('xpath=..')
  await bloque.getByLabel('Probabilidad (1 a 5)').selectOption('1')
  await bloque.getByLabel('Impacto (1 a 5)').selectOption('2')
  await bloque.getByRole('button', { name: 'Aplicar' }).click()
  await expect(ana.getByText('Riesgo residual registrado.')).toBeVisible({ timeout: 30_000 })
  const obj = ana.getByText('Fijar riesgo objetivo').locator('xpath=..')
  await obj.getByLabel('Probabilidad (1 a 5)').selectOption('1')
  await obj.getByLabel('Impacto (1 a 5)').selectOption('1')
  await obj.getByRole('button', { name: 'Aplicar' }).click()
  await expect(ana.getByText('Riesgo objetivo registrado.')).toBeVisible({ timeout: 30_000 })

  // 8. informe consolidado con nombres, evidencia, aprobacion e historial
  await ana.getByRole('button', { name: 'Informe consolidado' }).click()
  const informe = ana.getByRole('article', { name: 'Informe del riesgo' })
  await expect(informe.getByText(/Aprobado por Beto Aprobador/)).toBeVisible({ timeout: 30_000 })
  await expect(informe.getByText(/Propuesto por Ana Autora/)).toBeVisible()
  await expect(informe.getByText(/Responsable: Carla Responsable/)).toBeVisible()
  await expect(informe.getByText(/evidencia: captura-copias-restauradas.png/)).toBeVisible()
  await expect(informe.getByText(/verificado por Beto Aprobador/)).toBeVisible()
  await expect(informe.getByText(/RIESGO_APROBADO/)).toBeVisible()
  await expect(informe.getByText(/RIESGO_RESIDUAL_FIJADO/)).toBeVisible()
  await expect(informe.getByText(/CONTROL_RIESGO_ESTADO/).first()).toBeVisible()
  await foto(ana, '04-informe-consolidado')

  // 8b. informe gerencial automatico (S105): Nexo (Qwen real) redacta el borrador seccion por seccion y se genera el PDF del navegador
  // el informe necesita incidentes con evaluacion vigente: se evaluan hasta 2 incidentes de la organizacion de prueba por la API (con el CSRF de la sesion)
  await ana.evaluate(async () => {
    const csrf = decodeURIComponent((document.cookie.split('; ').find((c) => c.startsWith('XSRF-TOKEN=')) ?? '').split('=')[1] ?? '')
    const lista = (await (await fetch('/api/incidentes?pagina=0&tamano=5', { credentials: 'include' })).json()) as { contenido: { id: string }[] }
    let n = 0
    for (const i of lista.contenido.slice(0, 2)) {
      await fetch(`/api/riesgos/incidentes/${i.id}/evaluaciones`, { method: 'POST', credentials: 'include', headers: { 'Content-Type': 'application/json', 'X-XSRF-TOKEN': csrf },
        body: JSON.stringify({ probabilidad: 4 - n, impacto: 4, justificacion: 'Evaluacion E2E para el informe gerencial' }) })
      n++
    }
  })
  await ana.goto('/riesgos/consolidado')
  const cajas = ana.getByRole('checkbox')
  await ana.waitForTimeout(1500)
  if ((await cajas.count()) > 0) {
    for (let i = 0; i < Math.min(2, await cajas.count()); i++) await cajas.nth(i).check()
    const informeG = ana.getByRole('article', { name: 'Informe de riesgos de incidentes' })
    await expect(informeG).toContainText(/INF-\d{8}-[0-9A-F]{6}/, { timeout: 30_000 })
    await ana.getByRole('button', { name: 'Generar borrador con Nexo' }).click()
    const estadoGen = ana.getByRole('status').filter({ hasText: /secciones/ })
    await expect.poll(async () => { const m = (await estadoGen.textContent())?.match(/(\d+) de (\d+)/); return !!m && m[1] === m[2] }, { timeout: 360_000, intervals: [2000] }).toBe(true)
    await expect(informeG.getByText(/^4\. Desarrollo por incidente/)).toBeVisible()
    await foto(ana, '06-informe-gerencial')
    if (CAPTURAS) {
      await ana.emulateMedia({ media: 'print' })
      await ana.setViewportSize({ width: 794, height: 1123 }) // ancho de una pagina A4: la captura del articulo muestra la maquetacion impresa
      await informeG.screenshot({ path: `${CAPTURAS}/07-informe-articulo-impresion.png` })
      await ana.pdf({ path: `${CAPTURAS}/informe-gerencial.pdf`, format: 'A4', printBackground: true, margin: { top: '16mm', bottom: '16mm', left: '14mm', right: '14mm' } })
      await ana.emulateMedia({ media: 'screen' })
    }
  } else test.info().annotations.push({ type: 'omitido', description: 'sin incidentes evaluados en la semilla: informe gerencial no recorrido' })

  // 9. aislamiento multiempresa: otra organizacion no ve ni consulta este riesgo
  const idRiesgo = await ana.evaluate(async () => {
    const r = await fetch('/api/riesgos/registro?pagina=0&tamano=50', { credentials: 'include' })
    return ((await r.json()) as { contenido: { id: string }[] }).contenido[0].id
  })
  const ext = await entrar(browser, C.externo)
  await expect(ext.getByText('Aún no hay riesgos registrados.')).toBeVisible({ timeout: 20_000 })
  const estado = await ext.evaluate(async (id) => (await fetch(`/api/riesgos/registro/${id}/informe`, { credentials: 'include' })).status, idRiesgo)
  expect(estado).toBe(404)
  await foto(ext, '05-aislamiento-otra-organizacion')
})
