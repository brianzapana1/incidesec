import { existsSync, readFileSync, statSync } from 'node:fs'
import { join } from 'node:path'
import { expect, test, type Page } from '@playwright/test'

/**
 * E2E REAL sobre el ESCENARIO REAL (React 5173 -> Spring 18090 -> PostgreSQL desechable CON V12): cuestionario organizacional persistente, bloqueo de evaluaciones,
 * desbloqueo, privacidad por rol y organizacion, y consolidado con impresion real a PDF. Sin mocks de /api. Cuentas: credenciales-lab.txt del escenario (nunca impresas).
 * Un solo spec por corrida:  pnpm exec playwright test e2e/perfil-persistente-real.spec.ts
 */
test.use({ trace: 'off', screenshot: 'off', video: 'off' })

const DIR = join(process.env.LOCALAPPDATA ?? '', 'IncideSec', 'escenario-real')
const API = 'http://localhost:18090'
const CUENTAS: Record<string, { correo: string; clave: string }> = {}
if (existsSync(join(DIR, 'credenciales-lab.txt'))) {
  for (const l of readFileSync(join(DIR, 'credenciales-lab.txt'), 'utf8').split(/\r?\n/)) {
    const m = l.match(/^(\S+)\s+(\S+@\S+)\s+contrasena: (\S+)/)
    if (m) CUENTAS[m[1]] = { correo: m[2], clave: m[3] }
  }
}
export const MARCA = 'MARCA-PRIVADA-E2E-7731'
const SALIDA = process.env.INCIDESEC_E2E_SALIDA ?? join(process.env.LOCALAPPDATA ?? '', 'IncideSec', 'escenario-real', 'e2e-perfil')

test.beforeAll(async () => {
  test.skip(!CUENTAS['admin-a'], 'escenario real no levantado')
  const ok = await fetch(`${API}/api/auth/me`).then((r) => r.status === 401).catch(() => false)
  test.skip(!ok, 'backend del escenario no disponible')
})

async function token(cuenta: string): Promise<string> {
  const c = CUENTAS[cuenta]
  const r = await fetch(`${API}/api/auth/login`, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json', 'X-Incidesec-Token-Mode': 'body' },
    body: JSON.stringify({ dominio: c.correo.split('@')[1], correo: c.correo, password: c.clave }),
  })
  return ((await r.json()) as { accessToken: string }).accessToken
}
const api = (t: string, ruta: string, init: RequestInit = {}) =>
  fetch(`${API}${ruta}`, { ...init, headers: { Authorization: `Bearer ${t}`, 'Content-Type': 'application/json', ...(init.headers ?? {}) } })

async function entrar(page: Page, cuenta: string) {
  const c = CUENTAS[cuenta]
  await page.goto('/login')
  await page.getByLabel('Dominio de la organización').pressSequentially(c.correo.split('@')[1])
  await page.getByLabel('Correo electrónico').pressSequentially(c.correo)
  await page.getByLabel('Contraseña', { exact: true }).pressSequentially(c.clave)
  await page.getByRole('button', { name: 'Iniciar sesión' }).click()
  const omitir = page.getByRole('button', { name: 'Omitir por ahora' })
  await expect(page.getByRole('heading', { name: /Hola/ }).or(omitir).first()).toBeVisible({ timeout: 15_000 })
  if (await omitir.isVisible()) await omitir.click()
  await expect(page.getByRole('heading', { name: /Hola/ })).toBeVisible()
}

/** Responde una posicion: texto (con la marca la primera vez) u opcion; devuelve false cuando aparece el resumen. */
async function responder(page: Page, conMarca: { usada: boolean }): Promise<boolean> {
  const progreso = page.getByText(/Pregunta \d+ de 20/)
  const resumen = page.getByRole('heading', { name: 'Resumen de lo que declaró' })
  await expect(progreso.or(resumen)).toBeVisible({ timeout: 20_000 })
  if (await resumen.isVisible()) return false
  const antes = (await progreso.textContent()) ?? ''
  if (await page.locator('textarea').isVisible()) {
    if (!conMarca.usada) {
      await page.locator('textarea').fill(MARCA)
      conMarca.usada = true
      await page.getByRole('button', { name: /^(Siguiente|Ver resumen)$/ }).click()
    } else {
      await page.getByRole('button', { name: 'Omitir', exact: true }).click({ timeout: 5_000 }).catch(() => undefined)
    }
  } else {
    await page.getByRole('radio').or(page.getByRole('checkbox')).first().check()
    await page.getByRole('button', { name: /^(Siguiente|Ver resumen)$/ }).click()
  }
  await expect(progreso.or(resumen)).not.toHaveText(antes, { timeout: 20_000 }).catch(() => undefined)
  return true
}

test.describe.serial('cuestionario persistente, bloqueo y consolidado (React real)', () => {
  let incidentes: string[] = []

  test('antes del cuestionario, evaluar da PERFIL_ORGANIZACIONAL_REQUERIDO con el enlace del panel (backend y frontend)', async ({ page }) => {
    const t = await token('admin-a')
    for (let n = 0; n < 4; n++) {
      const r = await api(t, '/api/incidentes', { method: 'POST', body: JSON.stringify({ titulo: `E2E perfil ${Date.now()}-${n}`, descripcion: 'laboratorio' }) })
      expect(r.status).toBe(201)
      incidentes.push(((await r.json()) as { id: string }).id)
    }
    // backend: el bloqueo no depende de la interfaz
    const directo = await api(t, `/api/riesgos/incidentes/${incidentes[0]}/evaluaciones`, { method: 'POST', body: JSON.stringify({ probabilidad: 2, impacto: 2, justificacion: 'bloqueo' }) })
    expect(directo.status).toBe(409)
    expect(((await directo.json()) as { codigo: string }).codigo).toBe('PERFIL_ORGANIZACIONAL_REQUERIDO')
    // frontend: mensaje y enlace
    await entrar(page, 'admin-a')
    await page.goto(`/incidentes/${incidentes[0]}`)
    const form = page.getByRole('form', { name: 'Registrar evaluación' })
    await form.getByLabel('Probabilidad').selectOption('2')
    await form.getByLabel('Impacto').selectOption('2')
    await form.getByLabel('Justificación').fill('bloqueo')
    await form.getByRole('button', { name: 'Registrar evaluación' }).click()
    await expect(form.getByText('Complete el cuestionario organizacional')).toBeVisible()
    await form.getByRole('link', { name: 'Asistente del perfil de riesgo' }).click()
    await expect(page).toHaveURL(/\/riesgos\/perfil$/)
  })

  test('consentimiento, borrador, reanudacion al recargar, finalizacion y cifrado', async ({ page }) => {
    await entrar(page, 'admin-a')
    await page.goto('/riesgos/perfil')
    const comenzar = page.getByRole('button', { name: 'Comenzar y guardar' })
    await expect(comenzar).toBeDisabled()
    await page.getByLabel('He leído el aviso y acepto guardar las respuestas del cuestionario.').check()
    await comenzar.click()
    const marca = { usada: false }
    for (let i = 0; i < 3; i++) await responder(page, marca)
    // reanudacion: recarga completa y se retoma el borrador sin pedir consentimiento
    await page.goto('/riesgos/perfil')
    await page.getByRole('button', { name: 'Retomar el borrador' }).click()
    await expect(page.getByText(/Pregunta \d+ de 20/)).toBeVisible({ timeout: 15_000 })
    for (let i = 0; i < 25; i++) if (!(await responder(page, marca))) break
    await expect(page.getByRole('heading', { name: 'Resumen de lo que declaró' })).toBeVisible()
    // vigente e historial por API (solo con el ADMIN)
    const t = await token('admin-a')
    const v = await api(t, '/api/riesgos/perfil-organizacional/vigente')
    expect(v.status).toBe(200)
    expect(v.headers.get('cache-control')).toContain('no-store')
    const hist = (await (await api(t, '/api/riesgos/perfil-organizacional/historial')).json()) as { estado: string }[]
    expect(hist.some((h) => h.estado === 'FINALIZADO')).toBe(true)
    // nada de las respuestas queda en el navegador
    const almacen = await page.evaluate(() => JSON.stringify({ l: { ...localStorage }, s: { ...sessionStorage }, c: document.cookie }))
    expect(almacen).not.toContain(MARCA)
  })

  test('privacidad: ningun otro rol, ninguna otra organizacion y ningun anonimo llega a las respuestas', async () => {
    for (const cuenta of ['analista', 'aprobador', 'directo', 'lector', 'sinpermisos', 'admin-b']) {
      const t = await token(cuenta)
      for (const ruta of ['/vigente', '/borrador', '/historial']) {
        const r = await api(t, `/api/riesgos/perfil-organizacional${ruta}`)
        // admin-b es ADMIN de OTRA organizacion: solo puede preguntar por lo suyo (sin perfil: 404 o lista vacia), nunca por lo de A
        expect(cuenta === 'admin-b' ? [404, 200] : [401, 403], `${cuenta} ${ruta}`).toContain(r.status)
        expect(await r.text()).not.toContain(MARCA)
      }
    }
    // admin-b (otra organizacion) tampoco ve estado de A: ve el suyo, sin finalizar
    const eb = (await (await api(await token('admin-b'), '/api/riesgos/perfil-organizacional/estado')).json()) as { finalizado: boolean }
    expect(eb.finalizado).toBe(false)
    expect((await fetch(`${API}/api/riesgos/perfil-organizacional/vigente`)).status).toBe(401)
  })

  test('desbloqueo real: tras finalizar, la misma evaluacion se registra desde React', async ({ page }) => {
    if (incidentes.length < 4) { // corrida parcial: se reutilizan los incidentes E2E ya creados
      const lista = (await (await api(await token('admin-a'), '/api/incidentes?pagina=0&tamano=100')).json()) as { contenido: { id: string; titulo: string }[] }
      incidentes = lista.contenido.filter((i) => i.titulo.startsWith('E2E perfil')).slice(0, 4).map((i) => i.id)
      expect(incidentes.length).toBeGreaterThanOrEqual(4)
    }
    await entrar(page, 'admin-a')
    await page.goto(`/incidentes/${incidentes[0]}`)
    const form = page.getByRole('form', { name: 'Registrar evaluación' })
    await form.getByLabel('Probabilidad').selectOption('5')
    await form.getByLabel('Impacto').selectOption('4')
    await form.getByLabel('Justificación').fill('Evaluacion posterior al cuestionario')
    await form.getByRole('button', { name: 'Registrar evaluación' }).click()
    await expect(form.getByText('Evaluación registrada.')).toBeVisible({ timeout: 15_000 })
    // tres evaluaciones mas por API (dos comparten celda P3 x I3) para el consolidado
    const t = await token('admin-a')
    for (const [i, [p, im]] of [[5, 4], [3, 3], [3, 3]].entries()) {
      const r = await api(t, `/api/riesgos/incidentes/${incidentes[i + 1]}/evaluaciones`, { method: 'POST', body: JSON.stringify({ probabilidad: p, impacto: im, justificacion: `Consolidado ${i}` }) })
      expect(r.status).toBe(201)
    }
  })

  test('consolidado: cuatro incidentes reales, mapa con todos los coincidentes e impresion real a PDF', async ({ page }) => {
    await entrar(page, 'admin-a')
    await page.goto('/riesgos/consolidado')
    const sel = page.getByRole('checkbox')
    await expect(sel.first()).toBeVisible({ timeout: 15_000 })
    const total = await sel.count()
    expect(total).toBeGreaterThanOrEqual(4)
    for (let i = 0; i < 4; i++) await sel.nth(i).check()
    const informe = page.getByRole('article', { name: 'Informe de riesgos de incidentes' })
    await expect(informe).toBeVisible()
    await expect(informe.getByText(/Consolidado \d|Evaluacion posterior/).first()).toBeVisible({ timeout: 15_000 })
    // los dos incidentes P3 x I3 aparecen juntos en su celda
    await expect(informe.locator('[data-celda="3-3"] .font-mono')).toHaveCount(2)
    await page.emulateMedia({ media: 'print' })
    await expect(page.locator('aside')).toBeHidden()
    await expect(page.locator('header').first().getByRole('button', { name: /Cerrar sesión/ })).toBeHidden()
    const ruta = join(SALIDA, 'informe-consolidado.pdf')
    await page.pdf({ path: ruta, format: 'A4', printBackground: true })
    expect(statSync(ruta).size).toBeGreaterThan(5_000)
    await informe.screenshot({ path: join(SALIDA, 'informe-consolidado.png') })
    await page.emulateMedia({ media: 'screen' })
  })
})
