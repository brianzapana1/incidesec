import { existsSync, readFileSync, readdirSync } from 'node:fs'
import { createConnection } from 'node:net'
import { join } from 'node:path'
import { expect, test, type Page } from '@playwright/test'

/**
 * E2E REAL desde React sobre el ESCENARIO REAL aislado (backend/scripts/escenario-real.ps1 Iniciar): Vite en 5173, Spring en 18090, base desechable, FastAPI real,
 * Ollama real y servidor SMTP Java real en 127.0.0.1:2530. Los mensajes se envian por SMTP real (sin mocks) y se comprueba el Maildir del servidor.
 * Cuentas: %LOCALAPPDATA%\IncideSec\escenario-real\credenciales-lab.txt (contrasenas escritas con el teclado, nunca impresas). Sin capturas ni trazas.
 * Si el escenario no esta levantado, el spec se omite. Ejecutar un solo spec por corrida:  pnpm exec playwright test e2e/escenario-real.spec.ts
 */
test.use({ trace: 'off', screenshot: 'off', video: 'off' })

const DIR = join(process.env.LOCALAPPDATA ?? '', 'IncideSec', 'escenario-real')
const ESC = existsSync(join(DIR, 'escenario.json')) ? JSON.parse(readFileSync(join(DIR, 'escenario.json'), 'utf8').replace(/^\uFEFF/, '')) : null
const CUENTAS: Record<string, { correo: string; clave: string }> = {}
if (existsSync(join(DIR, 'credenciales-lab.txt'))) {
  for (const l of readFileSync(join(DIR, 'credenciales-lab.txt'), 'utf8').split(/\r?\n/)) {
    const m = l.match(/^(\S+)\s+(\S+@\S+)\s+contrasena: (\S+)/)
    if (m) CUENTAS[m[1]] = { correo: m[2], clave: m[3] }
  }
}
const BUZON = ESC ? join(ESC.buzones, 'buzon@lab.invalid') : ''
// Dominio FIJO: Playwright recarga este modulo en cada worker (p. ej. tras un fallo) y un sufijo por hora desincronizaria la politica y los mensajes.
const SUF = process.env.INCIDESEC_E2E_SUF ?? 'escenario'   // el lanzador fija un sufijo por corrida (los workers recargan este modulo: no puede calcularse aqui)
const DOMINIO_POLITICA = `ui-${SUF}.test`

test.beforeAll(async () => {
  test.skip(!ESC || !CUENTAS['admin-a'], 'escenario real no levantado (escenario-real.ps1 Iniciar)')
  const ok = await fetch(`${ESC.api}/api/auth/me`).then((r) => r.status === 401).catch(() => false)
  test.skip(!ok, 'backend del escenario real no disponible')
})

async function entrar(page: Page, quien: string) {
  const c = CUENTAS[quien]
  await page.goto('/login')
  await page.getByLabel('Dominio de la organización').pressSequentially(c.correo.split('@')[1])
  await page.getByLabel('Correo electrónico').pressSequentially(c.correo)
  await page.getByLabel('Contraseña', { exact: true }).pressSequentially(c.clave)
  await page.getByRole('button', { name: 'Iniciar sesión' }).click()
  const omitir = page.getByRole('button', { name: 'Omitir por ahora' })
  await expect(page.getByRole('heading', { name: /Hola/ }).or(omitir).first()).toBeVisible({ timeout: 20_000 })
  if (await omitir.isVisible()) await omitir.click()
  await expect(page.getByRole('heading', { name: /Hola/ })).toBeVisible()
}

/** Envia un mensaje SINTETICO por SMTP real y devuelve el identificador de cola (20 caracteres). */
function enviarSmtp(de: string, asunto: string, cuerpo: string): Promise<string> {
  return new Promise((resolve, reject) => {
    const s = createConnection({ host: '127.0.0.1', port: ESC.smtpPuerto })
    const pasos = [`EHLO cliente.test`, `MAIL FROM:<${de}>`, `RCPT TO:<buzon@lab.invalid>`, `DATA`,
      `From: ${de}\r\nTo: buzon@lab.invalid\r\nDate: Wed, 02 Dec 2026 10:00:00 -0400\r\nMessage-ID: <${SUF}-${Math.random().toString(36).slice(2)}@lab.invalid>\r\nSubject: ${asunto}\r\n\r\n${cuerpo}\r\n.`, 'QUIT']
    let i = -1
    let buf = ''
    let q = ''
    s.setTimeout(30_000, () => { s.destroy(); reject(new Error('timeout SMTP')) })
    s.on('data', (d) => {
      buf += d.toString()
      if (!/\r?\n$/.test(buf) || /^\d{3}-/m.test(buf.split(/\r?\n/).filter(Boolean).pop() ?? '')) return
      const m = buf.match(/queued as ([0-9A-Z]{20})/)
      if (m) q = m[1]
      buf = ''
      i++
      if (i < pasos.length) s.write(pasos[i] + '\r\n')
      else s.end()
    })
    s.on('close', () => (q ? resolve(q) : reject(new Error('sin id de cola'))))
    s.on('error', reject)
  })
}

const enBuzon = (q: string) => ['new', 'cur'].some((d) => existsSync(join(BUZON, d)) && readdirSync(join(BUZON, d)).some((f) => f.startsWith(q + '.')))

async function tarjetaRetenido(page: Page, cola: string, minutos = 4) {
  const fin = Date.now() + minutos * 60_000
  while (Date.now() < fin) {
    await page.goto('/correo/retenidos')
    const t = page.locator('li', { hasText: cola }).first()
    // la lista llega por red despues de montar la pagina: se espera a que aparezca antes de decidir que falta
    if (await t.waitFor({ state: 'visible', timeout: 10_000 }).then(() => true, () => false)) return t
    await page.waitForTimeout(4_000)
  }
  throw new Error(`el retenido ${cola} no aparecio en React`)
}

test.describe.serial('escenario real desde React: politicas, retencion, liberacion, visor, aislamiento', () => {
  test.describe.configure({ timeout: 360_000 })   // la IA real, la entrega por SMTP y la explicacion de Nexo tardan segundos o minutos
  let colaRetenida = ''
  let colaVisor = ''

  test('politica SMTP: crear con el asistente, publicar y ver su confirmacion del gateway', async ({ page }) => {
    await entrar(page, 'admin-a')
    await page.goto('/correo/politicas')
    await expect(page.getByRole('heading', { name: 'Protección del correo' })).toBeVisible()
    await page.waitForLoadState('networkidle')
    const yaExiste = await page.getByText(`Retener mensajes de ${DOMINIO_POLITICA}`).first().isVisible().catch(() => false)
    if (!yaExiste) {
    await page.getByRole('button', { name: 'Crear política' }).first().click()
    await page.locator('input[name="accion"][value="RETENER"]').check()
    await page.getByRole('button', { name: 'Siguiente' }).click()
    await page.getByLabel('Remitentes').fill(DOMINIO_POLITICA)
    await page.getByRole('button', { name: 'Siguiente' }).click()
    await expect(page.getByLabel('Nombre de la política')).toHaveValue(`Retener mensajes de ${DOMINIO_POLITICA}`)
    await page.getByRole('button', { name: 'Guardar y publicar' }).click()
    await page.getByRole('button', { name: 'Confirmar y publicar' }).click()
    await expect(page.getByText(/Política guardada y publicación solicitada/).first()).toBeVisible({ timeout: 30_000 })
    }   // si la politica ya existia (corrida anterior) se omite la creacion y se comprueba igualmente su confirmacion
    // el SMTP Java consulta las politicas cada 2 s, las aplica y confirma: la lista debe mostrar la confirmacion
    await expect(async () => {
      await page.reload()
      const fila = page.locator('li', { hasText: `Retener mensajes de ${DOMINIO_POLITICA}` }).first()
      await expect(fila).toBeVisible()
      await expect(fila.getByText(/confirmada/)).toBeVisible()   // la confirmacion es DE ESTA politica, no de otra de la lista
    }).toPass({ timeout: 90_000, intervals: [3_000] })
  })

  test('el correo que cumple la politica se retiene y aparece en React (analista)', async ({ page }) => {
    colaRetenida = await enviarSmtp(`compras@${DOMINIO_POLITICA}`, 'Solicitud de cotizacion UI', 'Buenos dias, solicitamos la cotizacion de veinte sillas de oficina para la sucursal norte. Quedamos atentos a su respuesta.')
    expect(enBuzon(colaRetenida)).toBe(false)
    await entrar(page, 'analista')
    const t = await tarjetaRetenido(page, colaRetenida)
    await expect(t.getByText('retenido').first()).toBeVisible()
    await expect(t.getByRole('button', { name: 'Liberar correo' })).toBeVisible({ timeout: 120_000 })
  })

  test('doble aprobacion: el analista solicita y otra persona aprueba; el SMTP libera y entrega', async ({ page, browser }) => {
    await entrar(page, 'analista')
    const t = await tarjetaRetenido(page, colaRetenida)
    await t.getByRole('button', { name: 'Liberar correo' }).click()
    await page.getByLabel('Motivo').fill('Cotizacion legitima revisada desde React')
    await page.getByRole('button', { name: 'Confirmar' }).click()
    await expect(page.getByText('Solicitud registrada: falta la aprobación de otra persona.')).toBeVisible()
    expect(enBuzon(colaRetenida)).toBe(false)
    // el solicitante no ve botones de aprobar en su propia orden
    await expect(page.locator('li', { hasText: colaRetenida }).getByRole('button', { name: 'Aprobar' })).toHaveCount(0)
    const otra = await browser.newContext()
    const p2 = await otra.newPage()
    await entrar(p2, 'aprobador')
    await p2.goto('/correo/retenidos')
    const orden = p2.locator('ul li', { hasText: colaRetenida }).filter({ has: p2.getByRole('button', { name: 'Aprobar' }) }).first()
    await orden.getByRole('button', { name: 'Aprobar' }).click()
    await p2.getByRole('button', { name: 'Confirmar' }).click()
    await expect(p2.getByText('Liberación aprobada: el gateway la ejecutará y confirmará.')).toBeVisible()
    await otra.close()
    await expect(async () => expect(enBuzon(colaRetenida)).toBe(true)).toPass({ timeout: 90_000, intervals: [3_000] })
  })

  test('visor: contenido del retenido, explicacion de la decision y limites de privacidad', async ({ page }) => {
    colaVisor = await enviarSmtp(`compras@${DOMINIO_POLITICA}`, 'Consulta de precios UI', 'Hola, quisiera conocer los precios de las mesas de reunion y el plazo de entrega. Gracias.')
    await entrar(page, 'analista')
    const t = await tarjetaRetenido(page, colaVisor)
    await t.getByRole('button', { name: 'Ver mensaje' }).click()
    await expect(page.getByRole('dialog').getByText(/precios de las mesas de reunion/)).toBeVisible({ timeout: 90_000 })
    await expect(page.getByText(/contenido es no confiable/i).first()).toBeVisible()
    await page.getByRole('dialog').getByRole('button', { name: 'Cerrar', exact: true }).first().click()
    await t.getByRole('link', { name: 'Ver señal' }).click()
    await expect(page.getByText(/Evaluación automática/).first()).toBeVisible({ timeout: 30_000 })
  })

  test('permisos y aislamiento en la interfaz: el lector no puede liberar y otra organizacion no ve nada', async ({ page, browser }) => {
    await entrar(page, 'lector')
    await page.goto('/correo/retenidos')
    await expect(page.locator('li', { hasText: colaVisor }).first()).toBeVisible({ timeout: 60_000 })
    await expect(page.getByRole('button', { name: 'Liberar correo' })).toHaveCount(0)
    await expect(page.getByRole('button', { name: 'Ver mensaje' })).toHaveCount(0)
    const otra = await browser.newContext()
    const p2 = await otra.newPage()
    await entrar(p2, 'admin-b')
    await p2.goto('/correo/retenidos')
    await expect(p2.getByText('El gateway no informó mensajes retenidos.')).toBeVisible({ timeout: 30_000 })
    await expect(p2.getByText(colaVisor)).toHaveCount(0)
    await otra.close()
  })

  test('correo bloqueado: aparece la senal y el incidente automatico en React', async ({ page }) => {
    const cola = await enviarSmtp('seguridad@banco-falso.test', 'Su cuenta sera suspendida hoy',
      'Estimado cliente, detectamos actividad inusual. Verifique su usuario y contrasena en las proximas 2 horas en http://banco-falso.invalid/verificar o su cuenta sera bloqueada de forma definitiva.')
    expect(enBuzon(cola)).toBe(false)
    await entrar(page, 'admin-a')
    await expect(async () => {
      await page.goto('/incidentes')
      await expect(page.getByText('Correo bloqueado: phishing').first()).toBeVisible()
    }).toPass({ timeout: 180_000, intervals: [8_000] })
    await page.getByRole('row', { name: /Correo bloqueado: phishing/ }).first().getByRole('link').click()
    await expect(page.getByRole('heading', { name: 'Correo bloqueado: phishing' })).toBeVisible()
  })
})
