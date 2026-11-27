# Alta de organizaciones reales y capacidades (diseño, 2026-11-26)

Estado: **DISEÑO; nada implementado.** Sin Cloudflare, sin tablas ni permisos nuevos, sin tocar `incidesec_dev`/staging.

## 1. Cómo reciben capacidades hoy (comprobado en código)
| Vía | Qué hace | Qué permisos recibe el ADMIN |
|---|---|---|
| **SUPERADMIN → `PlataformaService.crearOrganizacion`** | Crea la organización y el ADMIN **inactivos (PENDIENTE)** con contraseña inutilizable y envía una invitación de un solo uso al correo del ADMIN; el invitado elige su contraseña al activar (`InvitacionService`, verificación del **correo**). | **Todo `Permisos.CATALOGO`** (37 hoy), incluido `CORREO_LIBERAR_DIRECTO`. |
| **`BootstrapService` (solo laboratorio/test/staging/reconstrucción)** | Inserta en `permisos` los códigos faltantes y asigna **todos** al ADMIN (idempotente). | Todo el catálogo **en ese momento**. |
| **Organizaciones existentes** | No reciben automáticamente los permisos que se añaden después al catálogo. | Se quedan con los que tenían (p. ej. el ADMIN de Laboratorio A: 31 de 37). |
Conclusión: una **organización nueva real** creada por SUPERADMIN ya nace con todas las capacidades de correo, riesgos, Wazuh e IA y **no requiere que un desarrollador toque PostgreSQL**. El hueco es el **cambio posterior del catálogo** (V8, V9, `RIESGOS_GESTIONAR`…): las organizaciones antiguas no reciben los permisos nuevos y, por el techo de privilegios, nadie dentro puede dárselos.

## 2. Techo de privilegios (se conserva)
`RolAdminService`: un operador solo da a un rol permisos que él mismo posee; el rol ADMIN es inmutable por la API; el catálogo global es de solo lectura; un recurso de otra organización responde 404. No hay autoescalamiento: ni ADMIN ni SUPERADMIN pueden otorgarse a sí mismos, vía React, algo que el techo no cubra. **No se propone relajar nada de esto.**

## 3. Propuesta de administración de capacidades (sin esquema nuevo)
1. **SUPERADMIN: «sincronizar permisos nuevos»** (nuevo endpoint bajo `/api/plataforma`, **no implementado**). Operación idempotente y auditada, por organización y con lista **blanca explícita** de códigos (nunca «todo el catálogo» en bloque): asigna al rol ADMIN de **esa** organización solo los códigos nuevos elegidos que falten. Es la versión controlada y repetible del script SQL de hoy: el SUPERADMIN no toca contenido de la organización (la operación solo escribe `rol_permisos` y auditoría).
2. **Permisos delicados fuera de la lista por defecto.** `CORREO_LIBERAR_DIRECTO` (liberar sin segunda persona) debería **excluirse** de la concesión inicial y del botón de sincronización, y concederse por decisión expresa (D-GW-17 lo previó así). Hoy `crearOrganizacion` lo concede con el resto: **decisión del propietario** (cambiar a una lista de «permisos base» o aceptar la política actual).
3. **Delegación dentro de la organización:** el ADMIN asigna a roles propios los permisos que posee (`PUT /api/admin/roles/{id}/permisos`), dentro del techo; los usuarios sin rol no reciben nada.
4. **Activación de módulos por organización** (p. ej. riesgos, Wazuh): con los permisos existentes, un módulo «existe» para quien tenga el permiso. Un interruptor por organización (habilitar/deshabilitar capacidades) **sí requeriría** datos nuevos y queda para la decisión de V12/capacidades; no se inventa aquí.

## 4. Lo que SUPERADMIN no obtiene (a probar cuando se implemente)
Sin acceso automático al contenido de correos, cuestionarios de riesgo, evidencias ni análisis privados: la sesión de plataforma es otra cadena de seguridad (`PlataformaSesionFilter`, autoridad `PLATAFORMA_SUPERADMIN`, solo `/api/plataforma/**`), no es una sesión de organización, y no se añade ninguna consulta de contenido a esa API. Las respuestas del perfil de riesgo irán cifradas con AAD de la organización (ver `DISENO_PERFIL_RIESGO_ORGANIZACIONAL.md`). Un operador con acceso a la base **y** a las claves podría descifrar: no se promete lo contrario.

## 5. Decisiones pendientes
1. ¿Excluir `CORREO_LIBERAR_DIRECTO` de la concesión inicial a nuevos ADMIN?
2. ¿Implementar «sincronizar permisos nuevos» en plataforma (código, sin esquema) o seguir con scripts por organización?
3. ¿Interruptor de módulos por organización (requiere datos nuevos)?
