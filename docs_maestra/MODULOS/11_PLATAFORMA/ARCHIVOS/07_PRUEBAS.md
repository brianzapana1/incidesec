# 11_PLATAFORMA — Pruebas del módulo

> **Estado:** las pruebas EXISTEN y constan como aprobadas en las cifras históricas de `docs/estado/ESTADO_ACTUAL.md`:
> - `PlataformaBdTemporalIT` 6/6 en las reconstrucciones de la BD y en la corrida de integración del 2026-11-13;
> - `PlataformaUnitariasTest`, dentro de las unitarias.
>
> **NO ejecutadas en esta tarea** (2026-11-24), porque no se cambió código.

Código: `backend/src/test/java/com/incidesec/backend/plataforma/`.

## 1. `PlataformaUnitariasTest` (90 líneas, 3 pruebas)

| Prueba | Qué demuestra | Método cubierto |
|---|---|---|
| `postSinOrigenOSinCabeceraPropiaSeRechazaAntesDeTocarLaSesion` | Un `POST` sin `Origin` permitido o sin `X-Incidesec-Plataforma: 1` da `403` **sin** consultar la sesión | `PlataformaSesionFilter.doFilterInternal` |
| `cookieValidaAutenticaSoloComoPlataformaYNoAplicaFueraDeSusRutas` | Una cookie válida produce la autoridad `PLATAFORMA_SUPERADMIN`; fuera de `/api/plataforma/**` el filtro no actúa | `shouldNotFilter` y `doFilterInternal` |
| `laUrlPublicaEsUnOrigenHttpsConfiguradoNoLaCabeceraHost` | Reglas de `validarUrl` | `PlataformaConfig.validarUrl` |

## 2. `PlataformaBdTemporalIT` (275 líneas, 6 pruebas, `@Tag("integration")`)

**Base:** PostgreSQL **temporal**, `incidesec_plataforma_tmp` (41 tablas más la V6), creada por `backend/scripts/ensayo-plataforma.ps1 Crear`.
- Comprueba `current_database()` y **no** toca `Incidesec_test` ni `incidesec_dev`.
- Se omite si no existe `INCIDESEC_PLATAFORMA_TMP_URL`.
- **No usa Spring:** construye los servicios **reales** con `new`.
- `MfaCripto` y `LimitadorLogin` son **dobles** (Mockito). El AES real se prueba en `MfaCriptoTest`.

| Prueba | Qué demuestra | Flujo |
|---|---|---|
| `elAltaVencidaNoSeCompletaConLaTemporalYSoloLaRenuevaElBootstrap` | Pasados 60 min, la temporal no sirve; solo `renovarAltaVencida` la reabre | P-01 |
| `superadminExigeTotpNoReutilizaCodigosYLaTemporalDejaDeServir` | Contraseña más TOTP; un código no se reutiliza; la temporal queda inválida tras confirmar | P-02 y P-03 |
| `altaDeOrganizacionInvitacionYActivacionDeUnSoloUso` | Organización y ADMIN inactivos; una invitación de un solo uso; activación | P-05 y P-07 |
| `reenvioInvalidaElEnlaceAnteriorVencidoNoSirveYSmtpCaidoNoPierdeLaOrganizacion` | El reenvío revoca el enlace anterior; uno vencido no sirve; con el SMTP caído, el alta se conserva con `FALLIDO` | P-06 |
| `dosActivacionesSimultaneasDelMismoEnlaceSoloUnaGana` | Concurrencia real: dos hilos, un ganador | P-07 |
| `noSePuedeSuspenderNiBorrarAlUltimoSuperadminActivo` | El trigger `trg_proteger_ultimo_superadmin` | V6 |

## 3. Lo que no cubren

- **El limitador real:** es un doble, así que el bloqueo tras 5 éxitos (H-PLA-04) no se ejercita.
- **`PlataformaWazuhService`:** sin prueba en este paquete.
- **`fijarEstado`:** sin prueba directa en las listadas.
- **La cadena completa de Spring Security** con la plataforma **habilitada**: no hay una prueba de integración de Spring con `habilitada=true` en este paquete. `AuthIT` (Seguridad) prueba el caso **apagado**.
- **El frontend** (`plataforma.test.tsx`): fuera del alcance de este bloque.

## 4. Cómo ejecutarlas (no ejecutado en esta tarea)

Desde `backend/`:

```powershell
mvn -B -ntp test "-Dtest=PlataformaUnitariasTest"
```

```powershell
.\scripts\ensayo-plataforma.ps1 Crear
mvn -B -ntp verify -Pintegracion "-Dit.test=PlataformaBdTemporalIT"
```
Exige `INCIDESEC_PLATAFORMA_TMP_URL`. Después, borra la base temporal con el mismo script.

La propiedad `it.test` de Failsafe y la orden exacta de borrado del script quedan POR_VERIFICAR.
