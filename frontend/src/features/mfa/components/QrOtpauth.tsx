import { QRCodeSVG } from 'qrcode.react'
import { useTranslation } from 'react-i18next'

/** Emisor y cuenta de una URI otpauth://totp/<Emisor>:<cuenta>?secret=...&issuer=... (solo para mostrarlos; nunca se toca el secreto). */
function datosDeUri(uri: string): { emisor: string; cuenta: string } | null {
  try {
    const u = new URL(uri)
    if (u.protocol !== 'otpauth:') return null
    const etiqueta = decodeURIComponent(u.pathname.replace(/^\//, ''))
    const i = etiqueta.indexOf(':')
    const emisor = u.searchParams.get('issuer') ?? (i > 0 ? etiqueta.slice(0, i) : '')
    const cuenta = i > 0 ? etiqueta.slice(i + 1) : etiqueta
    return { emisor, cuenta }
  } catch {
    return null
  }
}

/**
 * Codigo QR generado LOCALMENTE (SVG, sin red ni servicios externos) a partir de la URI otpauth que entrega el backend.
 * El QR es un dato secreto: vive solo mientras el asistente lo muestra (estado del componente) y desaparece al desmontarse.
 * Fondo blanco fijo con margen: el contraste lo exigen los lectores de QR tambien en el tema oscuro.
 */
export function QrOtpauth({ uri }: { uri: string }) {
  const { t } = useTranslation()
  const datos = datosDeUri(uri)
  return (
    <div className="space-y-3">
      <ol className="list-decimal space-y-1 pl-5 text-sm text-fg-muted">
        <li>{t('mfa.totp.qrStep1')}</li>
        <li>{t('mfa.totp.qrStep2')}</li>
        <li>{t('mfa.totp.qrStep3')}</li>
      </ol>
      <p className="text-sm text-fg-muted">{t('mfa.totp.qrApps')}</p>
      <figure className="flex flex-col items-center gap-2">
        <div role="img" aria-label={t('mfa.totp.qrAlt')} className="rounded-lg border border-line bg-white p-3">
          <QRCodeSVG value={uri} size={192} level="M" marginSize={0} bgColor="#ffffff" fgColor="#000000" />
        </div>
        {datos && (
          <figcaption className="text-center text-sm">
            <span className="text-fg-muted">{t('mfa.totp.qrIssuer')}: </span><strong>{datos.emisor}</strong>
            <span className="mx-2 text-fg-muted" aria-hidden>·</span>
            <span className="text-fg-muted">{t('mfa.totp.qrAccount')}: </span><strong className="break-all">{datos.cuenta}</strong>
          </figcaption>
        )}
      </figure>
      <p className="text-sm text-fg-muted">{t('mfa.totp.qrOrManual')}</p>
    </div>
  )
}
