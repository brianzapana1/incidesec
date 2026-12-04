import { existsSync, readFileSync } from 'node:fs'
import { join } from 'node:path'
import { expect, test } from '@playwright/test'

/**
 * E2E REAL (escenario real aislado: React 5173 -> Spring 18090 -> PostgreSQL desechable): Inicio muestra el dashboard con cifras del servidor, sin errores de seccion,
 * y el filtro de periodo vuelve a consultar. Cuentas: credenciales-lab.txt del escenario (nunca impresas). Se omite si el escenario no esta levantado. Un spec por corrida.
 */
test.use({ trace: 'off', screenshot: 'off', video: 'off' })
const DIR = join(process.env.LOCALAPPDATA ?? '', 'IncideSec', 'escenario-real')
const C: Record<string, { correo: string; clave: string }> = {}
if (existsSync(join(DIR, 'credenciales-lab.txt'))) for (const l of readFileSync(join(DIR, 'credenciales-lab.txt'), 'utf8').split(/\r?\n/)) { const m = l.match(/^(\S+)\s+(\S+@\S+)\s+contrasena: (\S+)/); if (m) C[m[1]] = { correo: m[2], clave: m[3] } }

test('Inicio es un dashboard real: cifras, pendientes, graficos, periodo y sugerencias de Nexo', async ({ page }) => {
  test.skip(!C['admin-a'], 'escenario no levantado')
  const a = C['admin-a']
  await page.goto('/login')
  await page.getByLabel('Dominio de la organización').pressSequentially(a.correo.split('@')[1])
  await page.getByLabel('Correo electrónico').pressSequentially(a.correo)
  await page.getByLabel('Contraseña', { exact: true }).pressSequentially(a.clave)
  await page.getByRole('button', { name: 'Iniciar sesión' }).click()
  const omitir = page.getByRole('button', { name: 'Omitir por ahora' })
  await expect(page.getByRole('heading', { name: /Hola/ }).or(omitir).first()).toBeVisible({ timeout: 15_000 })
  if (await omitir.isVisible()) await omitir.click()
  const correo = page.getByRole('region', { name: 'Correo' })
  await expect(correo).toBeVisible({ timeout: 20_000 })
  await expect(page.getByText(/No se pudo consultar esta sección/)).toHaveCount(0)
  await expect(page.getByRole('region', { name: 'Requiere tu atención' })).toBeVisible()
  await expect(page.getByRole('region', { name: 'Incidentes' })).toBeVisible()
  await expect(page.getByRole('region', { name: 'Riesgos' })).toBeVisible()
  await expect(page.getByRole('region', { name: 'Wazuh' })).toBeVisible()
  const recibidos = Number((await correo.getByText('Recibidos', { exact: true }).first().locator('xpath=following-sibling::p').textContent())?.trim())
  expect(recibidos).toBeGreaterThan(0)
  await expect(page.getByRole('link', { name: '¿Qué ocurrió con los correos este mes?' })).toBeVisible()
  await page.screenshot({ path: join(DIR, 'e2e-perfil', 'inicio-dashboard.png'), fullPage: true })
  await page.getByRole('radio', { name: 'Hoy' }).click()
  await expect(page.getByRole('radio', { name: 'Hoy', checked: true })).toBeVisible()
  await expect(page.getByText('Eventos por hora, en la zona horaria de la organización.').first()).toBeVisible({ timeout: 15_000 })
})
