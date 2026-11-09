import { Copy, Download } from 'lucide-react'
import { useId, useState } from 'react'
import { useTranslation } from 'react-i18next'
import { Alert } from '@/shared/ui/Alert'
import { Button } from '@/shared/ui/Button'

/**
 * Muestra los codigos de recuperacion UNA vez. Solo existen en las props/estado de este arbol: no van a storage ni a la cache de consultas.
 * No se puede continuar sin confirmar que se guardaron; al cerrar, el padre descarta el arreglo.
 */
export function CodigosRecuperacion({ codigos, alCerrar }: { codigos: string[]; alCerrar: () => void }) {
  const { t } = useTranslation()
  const casilla = useId()
  const [guardados, setGuardados] = useState(false)
  const [aviso, setAviso] = useState<'copiado' | 'fallo' | null>(null)
  const texto = codigos.join('\n')

  const copiar = async () => {
    try {
      await navigator.clipboard.writeText(texto)
      setAviso('copiado')
    } catch {
      setAviso('fallo')
    }
  }
  const descargar = () => {
    const url = URL.createObjectURL(new Blob([`${t('mfa.codes.fileHeader')}\n\n${texto}\n`], { type: 'text/plain' }))
    const a = document.createElement('a')
    a.href = url
    a.download = 'incidesec-codigos-recuperacion.txt'
    a.click()
    URL.revokeObjectURL(url)
  }

  return (
    <div className="space-y-4">
      <Alert tipo="info">{t('mfa.codes.once')}</Alert>
      <ul className="grid grid-cols-2 gap-2 rounded-lg border border-line bg-surface-2 p-3 font-mono text-sm sm:grid-cols-2" aria-label={t('mfa.codes.listLabel')}>
        {codigos.map((c) => <li key={c} className="select-all">{c}</li>)}
      </ul>
      <div className="flex flex-wrap gap-2">
        <Button type="button" variante="secondary" onClick={() => void copiar()}><Copy className="size-4" aria-hidden />{t('mfa.copy')}</Button>
        <Button type="button" variante="secondary" onClick={descargar}><Download className="size-4" aria-hidden />{t('mfa.codes.download')}</Button>
      </div>
      <p className="text-sm text-fg-muted" role="status">{aviso === 'copiado' ? t('mfa.copied') : aviso === 'fallo' ? t('mfa.copyFailed') : ''}</p>
      <label htmlFor={casilla} className="flex items-start gap-2 text-sm">
        <input id={casilla} type="checkbox" className="mt-0.5 size-4 accent-brand" checked={guardados} onChange={(e) => setGuardados(e.target.checked)} />
        {t('mfa.codes.saved')}
      </label>
      <Button type="button" disabled={!guardados} onClick={alCerrar}>{t('mfa.codes.done')}</Button>
    </div>
  )
}
