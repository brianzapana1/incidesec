# Copie este archivo a local.psd1 (ignorado por Git) y ajuste. SOLO valores no sensibles: nunca contrasenas ni claves.
@{
    DbHost   = 'localhost'
    DbPort   = 5432
    DbName   = 'Incidesec_test'   # el script rechaza cualquier otro valor (incluida incidesec_dev)
    DbUser   = 'postgres'         # usuario de PostgreSQL; la contrasena se pide una vez y se guarda cifrada
    Puerto   = 8080
    DominioA = 'lab-a.example'
    DominioB = 'lab-b.example'
}
