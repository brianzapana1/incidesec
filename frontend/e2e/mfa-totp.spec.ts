import { createHmac } from 'node:crypto'
import { expect, test, type Locator, type Page } from '@playwright/test'

/**
 * MFA TOTP REAL contra un backend de laboratorio. Credenciales SOLO por entorno:
 * INCIDESEC_E2E_DOMINIO, INCIDESEC_E2E_CORREO, INCIDESEC_E2E_PASSWORD, INCIDESEC_E2E_URL_BACKEND (opcional, def. http://localhost:8080).
 * La cuenta NO debe tener MFA activo (el spec inscribe TOTP). Se omite si faltan variables o el backend no responde.
 * Nunca se imprimen ni adjuntan secretos: trace/screenshot/video desactivados aqui, valores sensibles escritos con
 * teclado (no con fill, cuyo argumento aparece en registros) y ningun mensaje de aserciones los incluye.
 */
test.use({ trace: 'off', screenshot: 'off', video: 'off', locale: 'es-BO' })

const DOMINIO = process.env.INCIDESEC_E2E_DOMINIO
const CORREO = process.env.INCIDESEC_E2E_CORREO
const PASSWORD = process.env.INCIDESEC_E2E_PASSWORD
const BACKEND = process.env.INCIDESEC_E2E_URL_BACKEND ?? 'http://localhost:8080'
const PASO = 30

// --- TOTP RFC 6238: HMAC-SHA1, 30 s, 6 digitos ---
function base32(s: string): Buffer {
  const A = 'ABCDEFGHIJKLMNOPQRSTUVWXYZ234567'
  let bits = ''
  for (const c of s.toUpperCase().replace(/[\s=-]/g, '')) bits += A.indexOf(c).toString(2).padStart(5, '0')
  const bytes = bits.match(/.{8}/g) ?? []
  return Buffer.from(bytes.map((b) => parseInt(b, 2)))
}
function totp(secreto: string, contador: number): string {
  const msg = Buffer.alloc(8)
  msg.writeBigUInt64BE(BigInt(contador))
  const h = createHmac('sha1', base32(secreto)).update(msg).digest()
  const o = h[h.length - 1] & 0xf
  const n = ((h[o] & 0x7f) << 24) | (h[o + 1] << 16) | (h[o + 2] << 8) | h[o + 3]
  return String(n % 1_000_000).padStart(6, '0')
}
const paso = () => Math.floor(Date.now() / 1000 / PASO)

// Vector RFC 6238 (secreto ASCII "12345678901234567890", T=59 s): TOTP de 8 digitos 94287082 -> 6 digitos 287082. No usa backend ni credenciales.
test('autoverificacion de la funcion TOTP (RFC 6238)', () => {
  expect(base32('GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQ').toString('ascii')).toBe('12345678901234567890')
  expect(totp('GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQ', Math.floor(59 / PASO))).toBe('287082')
})

let ultimoPaso = 0
async function esperarPasoNuevo() {
  while (paso() <= ultimoPaso) await new Promise((r) => setTimeout(r, 1000))
}
/** Escribe con el teclado: el valor no aparece como argumento de fill en errores ni reportes. */
async function escribir(campo: Locator, valor: string) {
  await campo.click()
  await campo.press('ControlOrMeta+a')
  await campo.page().keyboard.type(valor)
}
async function iniciar(page: Page) {
  await page.goto('/login')
  await escribir(page.getByLabel('Dominio de la organización'), DOMINIO!)
  await escribir(page.getByLabel('Correo electrónico'), CORREO!)
  await escribir(page.getByLabel('Contraseña', { exact: true }), PASSWORD!)
  await page.getByRole('button', { name: 'Iniciar sesión', exact: true }).click()
}
const sesionAbierta = (page: Page) => expect(page.getByRole('button', { name: 'Cerrar sesión' })).toBeVisible()
async function salir(page: Page) {
  await page.getByRole('button', { name: 'Cerrar sesión' }).click()
  await expect(page).toHaveURL(/\/login$/)
}
async function enviarMfa(page: Page, codigo: string, recuperacion = false) {
  if (recuperacion) await page.getByRole('button', { name: 'Usar un código de recuperación' }).click()
  await escribir(page.getByLabel(recuperacion ? 'Código de recuperación' : 'Código de verificación'), codigo)
  await page.getByRole('button', { name: 'Verificar', exact: true }).click()
}
const desafio = (page: Page) => expect(page.getByRole('heading', { name: 'Verificación en dos pasos', level: 1 })).toBeVisible()
const rechazado = (page: Page) => expect(page.getByRole('alert')).toBeVisible()

test.describe.serial('MFA TOTP real (laboratorio)', () => {
  let secreto = ''
  let recuperacion: string[] = []

  test.beforeAll(async () => {
    test.skip(!DOMINIO || !CORREO || !PASSWORD, 'Faltan INCIDESEC_E2E_DOMINIO, INCIDESEC_E2E_CORREO o INCIDESEC_E2E_PASSWORD: spec MFA omitido.')
    let responde = false
    try {
      await fetch(`${BACKEND}/api/auth/me`, { signal: AbortSignal.timeout(3000) }) // cualquier respuesta HTTP (401 incluido) basta
      responde = true
    } catch { /* sin backend */ }
    test.skip(!responde, `El backend no responde en ${BACKEND}: spec MFA omitido (inicie .\\scripts\\iniciar.cmd lab; TOTP viene habilitado y la organizacion debe permitirlo en su politica).`)
  })

  test('inscribe TOTP y muestra los codigos de recuperacion una sola vez', async ({ page }) => {
    await iniciar(page)
    await sesionAbierta(page) // la cuenta no debe tener MFA activo todavia
    await page.goto('/cuenta/seguridad')
    await page.getByRole('listitem').filter({ hasText: 'Aplicación autenticadora (TOTP)' }).getByRole('button', { name: 'Activar' }).click()
    const asistente = page.getByRole('group', { name: 'Aplicación autenticadora (TOTP)' })
    await escribir(asistente.getByLabel('Contraseña actual'), PASSWORD!)
    await asistente.getByRole('button', { name: 'Continuar' }).click()

    const clave = asistente.locator('code').first() // "Clave manual"; la segunda <code> es la URI otpauth
    await expect(clave).toBeVisible()
    secreto = ((await clave.textContent()) ?? '').trim()
    expect(secreto.length).toBeGreaterThan(15)

    ultimoPaso = paso()
    await escribir(asistente.getByLabel('Código de 6 dígitos'), totp(secreto, ultimoPaso))
    await asistente.getByRole('button', { name: 'Confirmar' }).click()

    const lista = page.getByRole('list', { name: 'Códigos de recuperación' })
    await expect(lista).toBeVisible()
    recuperacion = (await lista.getByRole('listitem').allTextContents()).map((s) => s.trim())
    expect(recuperacion.length).toBeGreaterThan(0)
    for (const c of recuperacion) expect(/^[A-Z0-9]{5}-[A-Z0-9]{5}$/i.test(c)).toBe(true)

    await page.getByLabel('Ya guardé mis códigos de recuperación.').check()
    await page.getByRole('button', { name: 'Listo' }).click()
    await expect(page.getByText('La verificación en dos pasos está activa en su cuenta.')).toBeVisible()
    await expect(page.getByRole('list', { name: 'Códigos de recuperación' })).toHaveCount(0) // no se vuelven a mostrar
    await salir(page)
  })

  test('login con TOTP: codigo incorrecto y repetido rechazados, correcto aceptado', async ({ page }) => {
    await esperarPasoNuevo() // el codigo de la inscripcion ya consumio su ventana
    await iniciar(page)
    await desafio(page)
    await enviarMfa(page, totp(secreto, paso() - 20)) // fuera de cualquier tolerancia de deriva
    await rechazado(page)
    await desafio(page)

    ultimoPaso = paso()
    const bueno = totp(secreto, ultimoPaso)
    await enviarMfa(page, bueno)
    await sesionAbierta(page)
    await salir(page)

    await iniciar(page) // mismo codigo otra vez: no se acepta
    await desafio(page)
    await enviarMfa(page, bueno)
    await rechazado(page)
    await desafio(page)
  })

  test('codigo de recuperacion de un solo uso', async ({ page }) => {
    const codigo = recuperacion[0]
    await iniciar(page)
    await desafio(page)
    await enviarMfa(page, codigo, true)
    await sesionAbierta(page)
    await salir(page)

    await iniciar(page)
    await desafio(page)
    await enviarMfa(page, codigo, true) // ya usado
    await rechazado(page)
    await desafio(page)
  })
})
