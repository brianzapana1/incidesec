# Copie este archivo a local.psd1 (ignorado por Git) y ajuste. SOLO valores no sensibles: nunca contrasenas ni claves.
@{
    DbHost   = 'localhost'
    DbPort   = 5432
    DbName    = 'Incidesec_test'   # modo lab; el script rechaza cualquier otro valor
    DbNameDev = 'incidesec_dev'    # modo dev; el script rechaza cualquier otro valor
    DbUser   = 'postgres'         # usuario de PostgreSQL; la contrasena se pide una vez y se guarda cifrada
    Puerto   = 8080
    DominioA = 'lab-a.example'
    DominioB = 'lab-b.example'
    # SMTP REAL (iniciar.ps1 lab -SmtpReal). Solo valores no sensibles; la contrasena de aplicacion se pide oculta y se guarda cifrada (DPAPI).
    # SmtpModo: 'STARTTLS' (puerto 587, TLS tras EHLO, obligatorio) o 'SSL' (puerto 465, TLS implicito). El servidor SIEMPRE verifica identidad y certificado.
    # SmtpHost = 'smtp.proveedor.example'
    # SmtpPuerto = 587
    # SmtpModo = 'STARTTLS'
    # SmtpUsuario = 'cuenta@proveedor.example'
    # SmtpRemitente = 'cuenta@proveedor.example'   # algunos proveedores exigen que coincida con la cuenta
}
