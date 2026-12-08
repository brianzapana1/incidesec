// Genera los PDF de los manuales de frontend/public/manuales/*.html con el Chromium de Playwright (sin servicios externos). Uso: node scripts/generar-manuales-pdf.mjs
import { chromium } from '@playwright/test'
import { readdirSync } from 'node:fs'
import { dirname, join } from 'node:path'
import { fileURLToPath, pathToFileURL } from 'node:url'

const dir = join(dirname(fileURLToPath(import.meta.url)), '..', 'public', 'manuales')
const navegador = await chromium.launch()
try {
  for (const f of readdirSync(dir).filter((x) => x.endsWith('.html'))) {
    const pagina = await navegador.newPage()
    await pagina.goto(pathToFileURL(join(dir, f)).href)
    await pagina.emulateMedia({ media: 'print', colorScheme: 'light' })
    const pdf = join(dir, f.replace(/\.html$/, '.pdf'))
    await pagina.pdf({ path: pdf, format: 'A4', printBackground: true, margin: { top: '18mm', bottom: '18mm', left: '16mm', right: '16mm' }, displayHeaderFooter: true,
      headerTemplate: '<span></span>', footerTemplate: '<div style="font-size:8px;width:100%;text-align:center;color:#555"><span class="pageNumber"></span> / <span class="totalPages"></span></div>' })
    const n = (await pagina.evaluate(() => document.querySelectorAll('h2').length))
    console.log(`${f} -> ${pdf} (${n} h2)`)
    await pagina.close()
  }
} finally { await navegador.close() }
