import { randomBytes } from 'node:crypto'
import { expect, test, type Browser, type Locator, type Page } from '@playwright/test'
import { paso, totp } from './totp'

/**
 * Plataforma SUPERADMIN -> organizacion -> invitacion por correo -> activacion -> login de la empresa, en Chromium REAL.
 * PREPARADO, NO EJECUTADO: la plataforma exige TOTP y GuardiaTotpLaboratorio solo lo permite con el perfil 'test', que PerfilTestGuard limita a
 * Incidesec_test (V6 aplicada el 2026-11-13). NO EJECUTADO: el bootstrap crea un SUPERADMIN persistente e imborrable (V6); requiere decision expresa. Entonces: iniciar.cmd lab -Correo con
 * INCIDESEC_PLATAFORMA_HABILITADA=true, INCIDESEC_PLATAFORMA_URL_PUBLICA=http://localhost:5173 y un SUPERADMIN de arranque
 * (INCIDESEC_PLATAFORMA_BOOTSTRAP=true + _CORREO + _PASSWORD). Este spec se activa con INCIDESEC_E2E_PLATAFORMA=1 y lee del entorno
 * INCIDESEC_E2E_PLAT_CORREO e INCIDESEC_E2E_PLAT_PASSWORD (la contrasena temporal de arranque) y INCIDESEC_E2E_MAILPIT (def. http://127.0.0.1:8025).
 * Nada sensible se imprime: valores escritos con teclado, sin trace ni capturas.
 */
test.use({ trace: 'off', screenshot: 'off', video: 'off', locale: 'es-BO' })
// Cada login exige un codigo TOTP de un paso DISTINTO (30 s): un solo test espera 2-3 pasos y no cabe en el limite por defecto de 30 s.
test.setTimeout(240_000)

const ACTIVO = process.env.INCIDESEC_E2E_PLATAFORMA === '1'
const cfg = { correo: process.env.INCIDESEC_E2E_PLAT_CORREO ?? '', password: process.env.INCIDESEC_E2E_PLAT_PASSWORD ?? '', mailpit: process.env.INCIDESEC_E2E_MAILPIT ?? 'http://127.0.0.1:8025' }
const clave = () => 'E2e-' + randomBytes(18).toString('base64url')
const sufijo = Date.now().toString(36)
const DOMINIO = `e2e-${sufijo}.example.bo`
const CORREO_ADMIN = `admin@${DOMINIO}`

let ultimoPaso = 0
async function codigoNuevo(secreto: string) {
  while (paso() <= ultimoPaso) await new Promise((r) => setTimeout(r, 1000))
  ultimoPaso = paso()
  return totp(secreto, ultimoPaso)
}
async function escribir(campo: Locator, valor: string) {
  await campo.click()
  await campo.press('ControlOrMeta+a')
  await campo.page().keyboard.type(valor)
}
/** Errores de pagina, de consola (salvo 4xx de recursos, esperados en casos negativos) y respuestas 5xx. */
function vigilar(page: Page) {
  const problemas: string[] = []
  page.on('pageerror', (e) => problemas.push(`pageerror: ${e.message}`))
  page.on('console', (m) => { if (m.type() === 'error' && !/status of 4\d\d/.test(m.text())) problemas.push(`console: ${m.text()}`) })
  page.on('response', (r) => { if (r.status() >= 500) problemas.push(`HTTP ${r.status()} ${new URL(r.url()).pathname}`) })
  return problemas
}
async function correoDeInvitacion(destino: string): Promise<string> {
  for (let i = 0; i < 20; i++) {
    const lista = (await (await fetch(`${cfg.mailpit}/api/v1/messages`)).json()) as { messages: { ID: string; To: { Address: string }[] }[] }
    const m = lista.messages.find((x) => x.To.some((t) => t.Address === destino))
    if (m) return ((await (await fetch(`${cfg.mailpit}/api/v1/message/${m.ID}`)).json()) as { Text: string }).Text
    await new Promise((r) => setTimeout(r, 500))
  }
  throw new Error('no llego el correo de invitacion a Mailpit')
}
async function loginEmpresa(browser: Browser, password: string) {
  const ctx = await browser.newContext({ locale: 'es-BO' })
  const p = await ctx.newPage()
  await p.goto('/login')
  await escribir(p.getByLabel('Dominio de la organización'), DOMINIO)
  await escribir(p.getByLabel('Correo electrónico'), CORREO_ADMIN)
  await escribir(p.getByLabel('Contraseña', { exact: true }), password)
  await p.getByRole('button', { name: 'Iniciar sesión', exact: true }).click()
  return { ctx, p }
}
const fila = (page: Page) => page.getByRole('row').filter({ hasText: DOMINIO })

test.describe.serial('plataforma SUPERADMIN e invitacion (requiere V6 aprobada)', () => {
  test.skip(!ACTIVO || !cfg.correo || !cfg.password, 'INCIDESEC_E2E_PLATAFORMA=1 y credenciales de arranque no definidas: spec de plataforma omitido (requiere V6 aprobada).')
  let page: Page
  let problemas: string[] = []
  let secreto = ''
  const passPlataforma = clave()
  const passAdmin = clave()
  let enlace = ''

  test.beforeAll(async ({ browser }) => {
    page = await (await browser.newContext({ locale: 'es-BO' })).newPage()
    problemas = vigilar(page)
  })

  test('SUPERADMIN: primera activacion con QR/TOTP, contrasena nueva y login con un codigo distinto', async () => {
    await page.goto('/plataforma')
    await page.getByRole('button', { name: 'Primera activación' }).click()
    await escribir(page.getByLabel('Correo'), cfg.correo)
    await escribir(page.getByLabel('Contraseña temporal'), cfg.password)
    await page.getByRole('button', { name: 'Continuar' }).click()
    const manual = page.locator('code').filter({ hasText: /^[A-Z2-7]{16,}$/ })
    await expect(manual).toBeVisible()
    await expect(page.getByRole('img').first()).toBeVisible() // QR
    secreto = (await manual.textContent())!.trim()
    await escribir(page.getByLabel('Contraseña nueva'), passPlataforma)
    await escribir(page.getByLabel('Código del autenticador (6 dígitos)'), await codigoNuevo(secreto))
    await page.getByRole('button', { name: 'Confirmar y activar' }).click()
    await expect(page.getByText('Autenticador activado.')).toBeVisible()

    // La contrasena temporal ya no sirve
    await escribir(page.getByLabel('Contraseña', { exact: true }), cfg.password)
    await escribir(page.getByLabel('Código del autenticador (6 dígitos)'), await codigoNuevo(secreto))
    await page.getByRole('button', { name: 'Ingresar' }).click()
    await expect(page.getByText('Correo, contraseña o código incorrectos.')).toBeVisible()

    await escribir(page.getByLabel('Contraseña', { exact: true }), passPlataforma)
    await escribir(page.getByLabel('Código del autenticador (6 dígitos)'), await codigoNuevo(secreto))
    await page.getByRole('button', { name: 'Ingresar' }).click()
    await expect(page.getByText(/^Sesión de plataforma:/)).toBeVisible()
    await expect(page.getByText(/no accede a incidentes, evidencias/)).toBeVisible()
  })

  test('la cookie de plataforma no abre rutas de organizacion', async () => {
    expect((await page.request.get('/api/incidentes')).status()).toBe(401)
    expect((await page.request.get('/api/plataforma/organizaciones')).status()).toBe(200)
    // Sin la cabecera propia, un POST de plataforma se rechaza aunque la cookie viaje (CSRF)
    const r = await page.request.post('/api/plataforma/organizaciones', { data: { nombre: 'x', dominio: 'x.example.bo', correoAdmin: 'a@x.example.bo' } })
    expect(r.status()).toBe(403)
  })

  test('alta de organizacion: invitacion por correo sin contrasena, enlace de un solo uso, activacion y login', async ({ browser }) => {
    await escribir(page.getByLabel('Organización', { exact: true }), `Empresa E2E ${sufijo}`)
    await escribir(page.getByLabel('Dominio'), DOMINIO)
    await escribir(page.getByLabel('Correo del administrador inicial'), CORREO_ADMIN)
    await page.getByRole('button', { name: 'Registrar y enviar invitación' }).click()
    await expect(page.getByText(/El servidor de correo aceptó la invitación/)).toBeVisible({ timeout: 45_000 }) // el primer envio SMTP (STARTTLS) tarda mas de los 5 s por defecto
    await expect(fila(page)).toContainText('Invitación pendiente')

    // Dominio duplicado
    await escribir(page.getByLabel('Organización', { exact: true }), 'Duplicada')
    await escribir(page.getByLabel('Dominio'), DOMINIO)
    await escribir(page.getByLabel('Correo del administrador inicial'), `otro@${DOMINIO}`)
    await page.getByRole('button', { name: 'Registrar y enviar invitación' }).click()
    await expect(page.getByText('Ya existe una organización registrada con ese dominio.')).toBeVisible()

    const texto = await correoDeInvitacion(CORREO_ADMIN)
    // el origen del enlace es INCIDESEC_PLATAFORMA_URL_PUBLICA: 5173 por defecto o el del Vite propio (INCIDESEC_E2E_URL_FRONT) cuando se corre aislado
    const origen = (process.env.INCIDESEC_E2E_URL_FRONT ?? 'http://localhost:5173').replace(/[.*+?^${}()|[\]\\/]/g, '\\$&')
    enlace = new RegExp(`${origen}/activar#t=[A-Za-z0-9_-]{43}`).exec(texto)?.[0] ?? ''
    expect(enlace, 'el correo trae el enlace de activacion').not.toBe('')
    expect(texto).toMatch(/nunca le enviara una contrasena/)
    expect(texto).not.toContain(passPlataforma)

    // Antes de activar, la empresa no puede iniciar sesion
    const antes = await loginEmpresa(browser, passAdmin)
    await expect(antes.p.getByRole('alert')).toBeVisible()
    await antes.ctx.close()

    const ctx = await browser.newContext({ locale: 'es-BO' })
    const inv = await ctx.newPage()
    const problemasInv = vigilar(inv)
    await inv.goto(enlace)
    await expect(inv.getByText(new RegExp(`administrador inicial de Empresa E2E ${sufijo}`))).toBeVisible()
    expect(inv.url()).not.toContain('#t=') // el token sale de la barra de direcciones
    await escribir(inv.getByLabel('Contraseña nueva'), 'corta')
    await escribir(inv.getByLabel('Repita la contraseña'), 'corta')
    await inv.getByRole('button', { name: 'Activar cuenta' }).click()
    await expect(inv.getByRole('alert')).toBeVisible() // politica de contrasena (400)
    await escribir(inv.getByLabel('Contraseña nueva'), passAdmin)
    await escribir(inv.getByLabel('Repita la contraseña'), passAdmin)
    await inv.getByRole('button', { name: 'Activar cuenta' }).click()
    await expect(inv.getByText(/quedó activada/)).toBeVisible()

    // Reutilizar el enlace en una pestana NUEVA: la SPA quito `#t=` de la barra, asi que un goto en la misma pestana seria navegacion de fragmento (sin recarga) y seguiria mostrando el exito
    const reuso = await ctx.newPage()
    const problemasReuso = vigilar(reuso)
    await reuso.goto(enlace)
    await expect(reuso.getByText(/no es válido, ya se usó o venció/)).toBeVisible()
    expect(problemasReuso).toEqual([])
    expect(problemasInv).toEqual([])
    await ctx.close()

    const ok = await loginEmpresa(browser, passAdmin)
    await expect(ok.p).not.toHaveURL(/\/login$/)
    await expect(ok.p.getByRole('button', { name: 'Cerrar sesión' })).toBeVisible()
    await ok.ctx.close()
  })

  test('suspender bloquea el login de la empresa y reactivar lo devuelve', async ({ browser }) => {
    await page.reload()
    await expect(fila(page)).toContainText('Activa')
    await fila(page).getByRole('button', { name: 'Suspender' }).click()
    await expect(fila(page)).toContainText('Suspendida')
    const bloqueado = await loginEmpresa(browser, passAdmin)
    await expect(bloqueado.p.getByRole('alert')).toBeVisible()
    await bloqueado.ctx.close()
    await fila(page).getByRole('button', { name: 'Reactivar' }).click()
    await expect(fila(page)).toContainText('Activa')
    const ok = await loginEmpresa(browser, passAdmin)
    await expect(ok.p.getByRole('button', { name: 'Cerrar sesión' })).toBeVisible()
    await ok.ctx.close()
  })

  test('cerrar sesion de plataforma y sin errores de pagina', async () => {
    await page.getByRole('button', { name: 'Cerrar sesión' }).click()
    await expect(page.getByRole('heading', { name: 'Ingreso de plataforma' })).toBeVisible({ timeout: 20_000 })
    expect((await page.request.get('/api/plataforma/auth/yo')).status()).toBe(401)
    expect(problemas).toEqual([])
  })
})
