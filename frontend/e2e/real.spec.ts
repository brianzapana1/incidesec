import { readFileSync, existsSync } from 'node:fs'
import { join } from 'node:path'
import { expect, test, type Page } from '@playwright/test'

/**
 * E2E REAL contra el backend de laboratorio (Incidesec_test, perfil test, http://localhost:8080) y el frontend de Vite.
 * Cuentas: las crea a pedido backend/src/test/java/com/incidesec/backend/e2e/SemillaE2E.java en organizaciones nuevas it-*.example y las
 * deja en %LOCALAPPDATA%\IncideSec\e2e\cuentas.json (fuera del repo). Si el archivo o el backend faltan, el spec se omite.
 * Sin capturas ni trazas (pueden mostrar datos); contrasenas escritas con el teclado, nunca impresas.
 */
test.use({ trace: 'off', screenshot: 'off', video: 'off' })

type Cuenta = { dominio: string; correo: string; password: string; usuarioId: string }
const RUTA = process.env.INCIDESEC_E2E_CUENTAS ?? join(process.env.LOCALAPPDATA ?? '', 'IncideSec', 'e2e', 'cuentas.json')
const CUENTAS: Record<string, Cuenta> | null = existsSync(RUTA) ? JSON.parse(readFileSync(RUTA, 'utf8')) : null
const BACKEND = process.env.INCIDESEC_E2E_URL_BACKEND ?? 'http://localhost:8080'

test.beforeAll(async () => {
  test.skip(!CUENTAS, `sin cuentas E2E (${RUTA}); ejecute SemillaE2E`)
  const ok = await fetch(`${BACKEND}/api/auth/me`).then((r) => r.status === 401).catch(() => false)
  test.skip(!ok, 'backend de laboratorio no disponible')
})

async function entrar(page: Page, c: Cuenta) {
  await page.goto('/login')
  await page.getByLabel('Dominio de la organización').pressSequentially(c.dominio)
  await page.getByLabel('Correo electrónico').pressSequentially(c.correo)
  await page.getByLabel('Contraseña', { exact: true }).pressSequentially(c.password)
  await page.getByRole('button', { name: 'Iniciar sesión' }).click()
  const omitir = page.getByRole('button', { name: 'Omitir por ahora' })
  await expect(page.getByRole('heading', { name: /Hola/ }).or(omitir).first()).toBeVisible({ timeout: 15_000 })
  if (await omitir.isVisible()) await omitir.click()
  await expect(page.getByRole('heading', { name: /Hola/ })).toBeVisible()
}

test.describe.serial('flujo real del prototipo', () => {
  let incidenteUrl = ''

  test('login, restauracion de sesion al recargar y cookie HttpOnly invisible para JS', async ({ page, context }) => {
    await entrar(page, CUENTAS!.adminA)
    await page.reload()
    await expect(page.getByRole('heading', { name: /Hola/ })).toBeVisible()
    const cookies = await context.cookies()
    expect(cookies.some((k) => k.httpOnly && /sid/i.test(k.name))).toBe(true)
    expect(await page.evaluate(() => document.cookie)).not.toMatch(/sid=/)
  })

  test('registrar un incidente, ver su detalle y registrar una accion', async ({ page }) => {
    await entrar(page, CUENTAS!.adminA)
    await page.goto('/incidentes/nuevo')
    await page.getByLabel('Título').fill('E2E prueba: correo sospechoso')
    await page.getByLabel('Descripción').fill('Dato de PRUEBA generado por Playwright. Un usuario recibio un enlace extrano.')
    await page.getByRole('button', { name: 'Registrar incidente' }).click()
    await expect(page.getByRole('heading', { name: 'E2E prueba: correo sospechoso' })).toBeVisible()
    await expect(page.getByText(/Incidente INC-\d+ registrado/)).toBeVisible()
    incidenteUrl = new URL(page.url()).pathname
    await page.getByLabel('Detalle de la acción').fill('Se aislo el equipo (prueba E2E).')
    await page.getByRole('button', { name: 'Agregar al historial' }).click()
    await expect(page.getByText('Acción registrada.')).toBeVisible()
    await expect(page.getByText('Se aislo el equipo (prueba E2E).').first()).toBeVisible()
  })

  test('evidencia: se sube un archivo de texto y queda con su huella SHA-256', async ({ page }) => {
    await entrar(page, CUENTAS!.adminA)
    await page.goto(incidenteUrl)
    await page.getByTestId('evid-input').setInputFiles({ name: 'registro-prueba-e2e.txt', mimeType: 'text/plain', buffer: Buffer.from('linea de PRUEBA E2E\n') })
    await expect(page.getByText('Evidencia registrada.')).toBeVisible()
    await expect(page.getByText('registro-prueba-e2e.txt').first()).toBeVisible()
    await expect(page.getByText('Huella SHA-256').first()).toBeVisible()
  })

  test('bandeja de senales vacia en una organizacion nueva', async ({ page }) => {
    await entrar(page, CUENTAS!.adminA)
    await page.goto('/senales')
    await expect(page.getByText('Aún no hay señales')).toBeVisible()
  })

  test('panel de IA: sin servicio habilitado lo dice y no inventa predicciones', async ({ page }) => {
    await entrar(page, CUENTAS!.adminA)
    await page.goto(incidenteUrl)
    await expect(page.getByRole('heading', { name: 'Asistencia de IA' })).toBeVisible()
    await expect(page.getByText('La asistencia de IA no está habilitada en este servidor.')).toBeVisible()
    await expect(page.getByRole('button', { name: 'Sugerir categoría' })).toHaveCount(0)
  })

  test('auditoria muestra nombre y correo del actor', async ({ page }) => {
    await entrar(page, CUENTAS!.adminA)
    await page.goto('/auditoria')
    await expect(page.getByRole('heading', { name: 'Auditoría', level: 1 })).toBeVisible()
    await expect(page.getByText(CUENTAS!.adminA.correo).first()).toBeVisible()
  })

  test('otra organizacion no ve el incidente (404 sin revelar datos)', async ({ page }) => {
    await entrar(page, CUENTAS!.adminB)
    await page.goto(incidenteUrl)
    await expect(page.getByText('No se pudo cargar el incidente.', { exact: false }).first()).toBeVisible()
    await expect(page.getByText('E2E prueba: correo sospechoso')).toHaveCount(0)
  })

  test('usuario con permisos minimos: sin menu de administracion y 403 en rutas ajenas', async ({ page }) => {
    await entrar(page, CUENTAS!.lectorA)
    await expect(page.getByRole('link', { name: 'Usuarios' })).toHaveCount(0)
    await page.goto('/auditoria')
    await expect(page.getByText('No tiene acceso a esta sección')).toBeVisible()
    await page.goto(incidenteUrl)
    await expect(page.getByRole('heading', { name: 'E2E prueba: correo sospechoso' })).toBeVisible()
    await expect(page.getByRole('heading', { name: 'Asistencia de IA' })).toHaveCount(0) // sin IA_USAR
  })

  test('ruta inexistente y navegacion movil', async ({ page }) => {
    await page.setViewportSize({ width: 390, height: 844 })
    await entrar(page, CUENTAS!.adminA)
    await page.goto('/no-existe-esta-ruta')
    await expect(page.getByText(/no existe|no encontrada|404/i).first()).toBeVisible()
    const ancho = await page.evaluate(() => document.documentElement.scrollWidth)
    expect(ancho).toBeLessThanOrEqual(392) // sin desplazamiento horizontal
  })

  test('logout revoca la sesion: volver atras exige iniciar sesion', async ({ page }) => {
    await entrar(page, CUENTAS!.adminA)
    await page.getByRole('button', { name: /Cerrar sesión/ }).first().click()
    await expect(page).toHaveURL(/\/login/)
    await page.goto('/incidentes')
    await expect(page).toHaveURL(/\/login/)
    expect((await page.request.get(`${BACKEND}/api/auth/me`)).status()).toBe(401)
  })
})
