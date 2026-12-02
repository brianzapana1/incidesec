package com.incidesec.backend.riesgos.perfil;

import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Banco adaptativo del perfil de riesgo organizacional: 20 posiciones (17 cerradas y 3 de texto opcional: Q05, Q19, Q20) y 70 enunciados.
 * Reglas PROPIAS de IncideSec (no atribuidas a ninguna norma), deterministas y versionadas; ningun LLM elige preguntas.
 * Este banco solo guarda el texto en espanol; la traduccion al ingles vive en el frontend (i18n, claves {@code Qnn[A-Z]}) y la persistencia y la API
 * las ofrece {@code PerfilRiesgoService}, con la pantalla {@code PerfilRiesgoPage}. Pendiente: la revision metodologica con personas.
 * La adaptacion cambia solo la VARIANTE DE REDACCION de una posicion (las 20 posiciones y sus opciones se recorren siempre en orden).
 *
 * <p>Una condicion solo puede mirar posiciones anteriores. Si la respuesta que necesita aun no existe lanza
 * {@link RespuestaFaltante} (la variante no se puede decidir todavia); nunca se asume un hecho no declarado. En cada posicion las
 * condiciones se evaluan EN EL ORDEN indicado (la primera que se cumple gana) y la ultima variante es el respaldo explicito
 * («restante»), de modo que ninguna posicion queda sin variante.
 */
public final class BancoPerfil {

    public static final String VERSION = "perfil-riesgo-banco-v2";
    public static final int MAX_TEXTO = 500;

    public enum Tipo { UNICA, MULTIPLE, TEXTO }

    public record Opcion(String codigo, String es) {
    }

    @FunctionalInterface
    public interface Condicion {
        boolean prueba(Map<String, Set<String>> anteriores);
    }

    public record Variante(String id, String es, Condicion cuando) {
    }

    /** {@code excluyentes}: codigos que, si se eligen, deben ser la unica seleccion (ninguna/no aplica/no se). */
    public record Posicion(String id, int orden, Tipo tipo, List<Opcion> opciones, Set<String> excluyentes, List<Variante> variantes) {
        public boolean cerrada() {
            return tipo != Tipo.TEXTO;
        }
    }

    /** La condicion necesita la respuesta de una posicion que aun no esta respondida. */
    public static final class RespuestaFaltante extends RuntimeException {
        public RespuestaFaltante(String posicion) {
            super("Falta la respuesta de " + posicion);
        }
    }

    private BancoPerfil() {
    }

    // ---------------------------------------------------------------- condiciones

    static Condicion siempre() {
        return a -> true;
    }

    /** Verdadera si la respuesta (o alguna de las elegidas) de {@code q} esta entre {@code codigos}. */
    static Condicion es(String q, String... codigos) {
        Set<String> c = Set.of(codigos);
        return a -> {
            Set<String> r = a.get(q);
            if (r == null) {
                throw new RespuestaFaltante(q);
            }
            return !Collections.disjoint(r, c);
        };
    }

    static Condicion o(Condicion... c) {
        return a -> {
            boolean r = false;
            for (Condicion x : c) {
                r |= x.prueba(a); // se evalua todo: una respuesta faltante se detecta siempre, no segun el orden
            }
            return r;
        };
    }

    static Condicion y(Condicion... c) {
        return a -> {
            boolean r = true;
            for (Condicion x : c) {
                r &= x.prueba(a);
            }
            return r;
        };
    }

    private static Opcion op(String codigo, String es) {
        return new Opcion(codigo, es);
    }

    private static Variante v(String id, String es, Condicion cuando) {
        return new Variante(id, es, cuando);
    }

    // ---------------------------------------------------------------- banco

    private static final List<Opcion> H_TIEMPO = List.of(op("H_LT1", "Menos de 1 hora"), op("H1_4", "1–4 horas"), op("H4_24", "Más de 4 y hasta 24 horas"),
            op("H24_72", "Más de 24 y hasta 72 horas"), op("H72_MAS", "Más de 72 horas"), op("NO_APLICA", "No aplica"), op("NO_SE", "No sé"));

    public static final List<Posicion> POSICIONES = List.of(
            new Posicion("Q01", 1, Tipo.UNICA, List.of(op("COMERCIO", "Comercio"), op("SERVICIOS", "Servicios a clientes"), op("EDUCACION", "Educación"),
                    op("SALUD", "Salud"), op("PRODUCCION", "Fabricación/producción"), op("TECNOLOGIA", "Tecnología"), op("OTRA", "Otra"), op("NO_SE", "No sé")), Set.of(),
                    List.of(v("Q01A", "¿A qué se dedica principalmente su organización?", siempre()))),

            new Posicion("Q02", 2, Tipo.UNICA, List.of(op("P1_5", "1–5"), op("P6_10", "6–10"), op("P11_25", "11–25"), op("P26_50", "26–50"),
                    op("P50_MAS", "Más de 50"), op("NO_SE", "No sé")), Set.of(), List.of(
                    v("Q02A", "Si las herramientas de ventas dejaran de funcionar, ¿cuántas personas de su organización necesitarían esas herramientas para trabajar?", es("Q01", "COMERCIO")),
                    v("Q02B", "Si no pudieran consultar los registros de alumnos o pacientes, según corresponda, ¿cuántas personas de su organización necesitarían esos registros para trabajar?", es("Q01", "EDUCACION", "SALUD")),
                    v("Q02C", "Si las herramientas de producción dejaran de funcionar, ¿cuántas personas dependerían de ellas para trabajar?", es("Q01", "PRODUCCION")),
                    v("Q02D", "Si sus herramientas digitales dejaran de funcionar, ¿cuántas personas de su organización las necesitarían para trabajar?", siempre()))),

            new Posicion("Q03", 3, Tipo.UNICA, List.of(op("VENDER_COBRAR", "Vender o cobrar"), op("ATENDER", "Atender personas/prestar servicios"),
                    op("PEDIDOS_PRODUCCION", "Gestionar pedidos o producción"), op("CUENTAS_PAGOS", "Llevar cuentas y pagos"), op("DOCUMENTOS", "Acceder a documentos"),
                    op("COMUNICARSE", "Comunicarse"), op("OTRA", "Otra actividad"), op("NINGUNA", "Ninguna depende de tecnología"), op("NO_SE", "No sé")), Set.of(), List.of(
                    v("Q03A", "Si solo pudiera mantener una actividad con ayuda de la tecnología, ¿cuál elegiría?", es("Q02", "P1_5")),
                    v("Q03B", "Si parte del personal no pudiera usar sus herramientas, ¿qué actividad sería la primera que tendría que recuperar?", es("Q02", "P6_10", "P11_25")),
                    v("Q03C", "Si un problema informático afectara a varias áreas, ¿qué actividad tendría que recuperar primero?", es("Q02", "P26_50", "P50_MAS")),
                    v("Q03D", "¿Qué actividad sería más difícil continuar si no pudiera utilizar sus herramientas digitales?", siempre()))),

            new Posicion("Q04", 4, Tipo.UNICA, List.of(op("EQUIPO_TRABAJO", "Computadora o teléfono de trabajo"), op("SISTEMA_GESTION", "Sistema de ventas/gestión"),
                    op("ARCHIVOS_REGISTROS", "Archivos y registros"), op("INTERNET_RED", "Internet o red"), op("CORREO", "Correo"), op("SERVICIO_LINEA", "Servicio contratado en línea"),
                    op("EQUIPO_ESPECIALIZADO", "Equipo especializado"), op("NINGUNO", "Ninguno/no aplica"), op("NO_SE", "No sé")), Set.of(), List.of(
                    v("Q04A", "Si tuviera que volver a realizar cobros o pagos mañana, ¿qué recurso necesitaría primero?", es("Q03", "VENDER_COBRAR", "CUENTAS_PAGOS")),
                    v("Q04B", "Si mañana tuviera que atender a sus clientes o comunicarse, ¿qué recurso sería indispensable?", es("Q03", "ATENDER", "COMUNICARSE")),
                    v("Q04C", "Si debiera retomar los pedidos o la producción después de una falla, ¿qué recurso necesitaría primero?", es("Q03", "PEDIDOS_PRODUCCION")),
                    v("Q04D", "Para continuar su actividad más importante, ¿qué recurso tecnológico necesitaría primero?", siempre()))),

            new Posicion("Q05", 5, Tipo.TEXTO, List.of(), Set.of(), List.of(
                    v("Q05A", "Además del recurso que eligió, ¿hay algo más sin lo cual no podría trabajar?", siempre()))),

            new Posicion("Q06", 6, Tipo.UNICA, H_TIEMPO, Set.of(), List.of(
                    v("Q06A", "Si ese equipo dejara de funcionar, ¿cuánto tiempo podría trabajar sin él antes de sufrir un problema grave?", es("Q04", "EQUIPO_TRABAJO", "EQUIPO_ESPECIALIZADO")),
                    v("Q06B", "Si perdiera el acceso a ese servicio, ¿cuánto tiempo podría trabajar antes de sufrir un problema grave?", es("Q04", "INTERNET_RED", "CORREO", "SERVICIO_LINEA")),
                    v("Q06C", "Si no pudiera abrir su sistema o sus registros, ¿cuánto tiempo podría trabajar antes de sufrir un problema grave?", es("Q04", "SISTEMA_GESTION", "ARCHIVOS_REGISTROS")),
                    v("Q06D", "Si no pudiera realizar su actividad principal con ayuda de la tecnología, ¿cuánto tiempo podría continuar antes de sufrir un problema grave?", siempre()))),

            new Posicion("Q07", 7, Tipo.UNICA, List.of(op("ALT_LISTA", "Existe alternativa lista y casi no afecta"), op("ALT_TRABAJO", "Alternativa con trabajo adicional"),
                    op("PARTE", "Solo se puede continuar una parte"), op("SE_DETIENE", "La actividad se detiene"), op("PERDIDA_ESENCIAL", "Se pierde algo esencial sin recuperación conocida"),
                    op("NO_APLICA", "No aplica"), op("NO_SE", "No sé")), Set.of(), List.of(
                    v("Q07A", "Si el recurso se perdiera ahora mismo, ¿tendría una alternativa lista para seguir trabajando?", es("Q06", "H_LT1")),
                    v("Q07B", "Si el recurso no volviera durante la mañana o tarde, ¿cómo podría continuar?", es("Q06", "H1_4")),
                    v("Q07C", "Si el recurso no volviera durante una jornada completa, ¿cómo podría continuar?", es("Q06", "H4_24", "H24_72", "H72_MAS")),
                    v("Q07D", "Si el recurso que más usa dejara de estar disponible, ¿qué podría hacer para continuar?", siempre()))),

            new Posicion("Q08", 8, Tipo.UNICA, List.of(op("NINGUNA", "Ninguna pérdida"), op("H_LE1", "Hasta 1 hora de trabajo"), op("H1_4", "Más de 1 y hasta 4 horas"),
                    op("H4_24", "Más de 4 y hasta 24 horas"), op("H24_MAS", "Más de 24 horas"), op("NO_APLICA", "No aplica"), op("NO_SE", "No sé")), Set.of(), List.of(
                    v("Q08A", "Si pudiera seguir trabajando con una alternativa, ¿cuánta información anterior podría perder sin tener un problema grave?", es("Q07", "ALT_LISTA", "ALT_TRABAJO")),
                    v("Q08B", "Si recuperara el recurso mañana pero faltaran registros recientes, ¿cuánto trabajo perdido podría soportar sin un problema grave?", es("Q07", "PARTE", "SE_DETIENE")),
                    v("Q08C", "Si perdiera los registros de su actividad principal, ¿cuánta información podría perder antes de que el daño fuera grave?", es("Q07", "PERDIDA_ESENCIAL")),
                    v("Q08D", "Si desaparecieran sus archivos o registros de trabajo, ¿cuánto trabajo perdido podría soportar sin un problema grave?", siempre()))),

            new Posicion("Q09", 9, Tipo.UNICA, List.of(op("MENOR", "Gasto menor que puede cubrir"), op("REORGANIZAR", "Necesita reorganizar gastos"), op("AFECTA_HABITUAL", "Afecta compras o trabajo habitual"),
                    op("COMPROMETE_PAGOS", "Compromete pagos o salarios"), op("AMENAZA_CONTINUIDAD", "Amenaza la continuidad del negocio"), op("NO_APLICA", "No aplica"), op("NO_SE", "No sé")), Set.of(), List.of(
                    v("Q09A", "Si la actividad se detuviera y además tuviera que pagar para recuperarla, ¿qué nivel de pérdida económica (gasto o ingresos que dejaría de recibir) sería grave para su organización?", es("Q07", "SE_DETIENE", "PERDIDA_ESENCIAL")),
                    v("Q09B", "Si tuviera que comprar un sustituto y dedicar tiempo a recuperar su trabajo, ¿qué nivel de pérdida económica (gasto o ingresos que dejaría de recibir) sería grave?", es("Q07", "ALT_LISTA", "ALT_TRABAJO")),
                    v("Q09C", "Si una parte del negocio dejara de producir ingresos, ¿qué nivel de pérdida económica (gasto o ingresos que dejaría de recibir) sería grave?", es("Q07", "PARTE")),
                    v("Q09D", "Si un problema informático le obligara a gastar dinero inesperadamente, ¿qué nivel de pérdida económica (gasto o ingresos que dejaría de recibir) sería grave?", siempre()))),

            new Posicion("Q10", 10, Tipo.MULTIPLE, List.of(op("PUBLICA", "Información pública"), op("INTERNOS", "Documentos internos"), op("CLIENTES", "Datos de clientes/usuarios"),
                    op("TRABAJADORES", "Datos de trabajadores"), op("CUENTAS_PAGOS_CONTRATOS", "Cuentas, pagos o contratos"),
                    op("SENSIBLE", "Datos de salud u otra información especialmente delicada"), op("NINGUNA", "Ninguna/no aplica"), op("NO_SE", "No sé")),
                    Set.of("NINGUNA", "NO_SE"), List.of(
                    v("Q10A", "¿Qué tipo de información guarda al vender, cobrar o realizar pagos?", es("Q03", "VENDER_COBRAR", "CUENTAS_PAGOS")),
                    v("Q10B", "¿Qué tipo de información necesita para atender o prestar servicios a las personas?", es("Q03", "ATENDER")),
                    v("Q10C", "¿Qué tipo de información guarda para organizar pedidos, materiales o producción?", es("Q03", "PEDIDOS_PRODUCCION")),
                    v("Q10D", "¿Qué tipo de información utiliza en su trabajo habitual?", siempre()))),

            new Posicion("Q11", 11, Tipo.UNICA, List.of(op("MOLESTIA", "Molestia menor"), op("TIEMPO", "Tiempo de corrección"), op("PERJUICIO", "Perjuicio a algunas personas o al trabajo"),
                    op("PERDIDA_IMPORTANTE", "Pérdida de confianza, dinero u obligación importante"), op("GRAVE", "Daño grave o difícil de reparar"), op("NO_APLICA", "No aplica"), op("NO_SE", "No sé")), Set.of(), List.of(
                    v("Q11A", "Si otra persona viera información delicada que no debería conocer, ¿qué consecuencia tendría?", es("Q10", "SENSIBLE")),
                    v("Q11B", "Si alguien ajeno obtuviera datos de clientes o trabajadores, ¿qué consecuencia tendría?", es("Q10", "CLIENTES", "TRABAJADORES")),
                    v("Q11C", "Si alguien ajeno leyera documentos, cuentas o contratos reservados, ¿qué consecuencia tendría?", es("Q10", "CUENTAS_PAGOS_CONTRATOS", "INTERNOS")),
                    v("Q11D", "Si se compartiera por error información que su organización quisiera mantener privada, ¿qué consecuencia tendría?", siempre()))),

            new Posicion("Q12", 12, Tipo.UNICA, List.of(op("FACIL", "Se corrige fácilmente"), op("HORAS", "Requiere horas de revisión"), op("ERRORES", "Provoca errores de trabajo o decisiones"),
                    op("PERDIDAS", "Ocasiona pérdidas o incumplimientos importantes"), op("GRAVE_IRREV", "Causa daño grave o irreversible"), op("NO_APLICA", "No aplica"), op("NO_SE", "No sé")), Set.of(), List.of(
                    v("Q12A", "Si alguien cambiara un importe, pago o contrato sin permiso, ¿qué consecuencia tendría?", es("Q10", "CUENTAS_PAGOS_CONTRATOS")),
                    v("Q12B", "Si alguien cambiara los registros de una persona sin permiso, ¿qué consecuencia tendría?", es("Q10", "SENSIBLE", "CLIENTES", "TRABAJADORES")),
                    v("Q12C", "Si alguien modificara un pedido, documento o registro importante sin avisar, ¿qué consecuencia tendría?", o(es("Q10", "INTERNOS"), es("Q03", "PEDIDOS_PRODUCCION"))),
                    v("Q12D", "Si encontrara información de trabajo cambiada sin su autorización, ¿qué consecuencia tendría?", siempre()))),

            // Q13: A, B, C y D se evaluan en ese orden; A y B miran el dano mas alto entre Q11 y Q12.
            new Posicion("Q13", 13, Tipo.UNICA, List.of(op("INTERNA", "Solo una tarea interna"), op("POCAS", "Pocas personas"), op("PARTE_TERCEROS", "Parte de clientes/usuarios/proveedores"),
                    op("MUCHAS_ESENCIAL", "Muchas personas o servicio esencial"), op("GRAVE_TERCEROS", "Consecuencias graves para terceros"), op("NO_APLICA", "No aplica"), op("NO_SE", "No sé")), Set.of(), List.of(
                    v("Q13A", "Si ocurriera una de esas consecuencias graves, ¿a quiénes afectaría además de su propio equipo?", o(es("Q11", "GRAVE"), es("Q12", "GRAVE_IRREV"))),
                    v("Q13B", "Si el problema causara pérdidas o incumplimientos, ¿a quiénes afectaría además de su propio equipo?", o(es("Q11", "PERDIDA_IMPORTANTE"), es("Q12", "PERDIDAS"))),
                    v("Q13C", "Si tuviera que detener el trabajo para corregir el problema, ¿a quiénes afectaría además de su propio equipo?", o(es("Q11", "MOLESTIA", "TIEMPO", "PERJUICIO"), es("Q12", "FACIL", "HORAS", "ERRORES"))),
                    v("Q13D", "Si su actividad principal se interrumpiera, ¿a quiénes afectaría además de su propio equipo?", siempre()))),

            // Q14: A, B, C y D en ese orden (un dano de integridad se prioriza sobre uno de confidencialidad y sobre una caida).
            new Posicion("Q14", 14, Tipo.UNICA, List.of(op("NINGUN", "Ningún caso conocido"), op("UNO", "1"), op("DOS_TRES", "2–3"), op("CUATRO_ONCE", "4–11"), op("DOCE_MAS", "12 o más"),
                    op("SIN_REGISTRO_NO_SE", "No lo sé o no llevamos registros (no equivale a «ninguno»)"), op("NO_APLICA", "No aplica")), Set.of(), List.of(
                    v("Q14A", "En los últimos 12 meses, ¿cuántos incidentes de seguridad informática afectaron su trabajo (por ejemplo, datos o registros cambiados, dañados o incorrectos)?", es("Q12", "PERDIDAS", "GRAVE_IRREV")),
                    v("Q14B", "En los últimos 12 meses, ¿cuántos incidentes de seguridad informática afectaron su trabajo (por ejemplo, sospecha de que alguien obtuvo información sin permiso)?", es("Q11", "PERDIDA_IMPORTANTE", "GRAVE")),
                    v("Q14C", "En los últimos 12 meses, ¿cuántos incidentes de seguridad informática afectaron su trabajo (por ejemplo, dejaron de trabajar por una falla o incidente informático)?", es("Q07", "SE_DETIENE", "PERDIDA_ESENCIAL")),
                    v("Q14D", "En los últimos 12 meses, ¿cuántos incidentes de seguridad informática afectaron su trabajo?", siempre()))),

            // Q15: la condicion «Q14 sin registros» del borrador no cambia nada: el respaldo D ya cubre todo lo que no es A, B ni C.
            new Posicion("Q15", 15, Tipo.UNICA, List.of(op("LOCAL_AUTORIZADO", "Solo personas autorizadas desde el lugar de trabajo"), op("REMOTO_PERSONAL", "Acceso remoto con cuenta personal"),
                    op("REMOTO_COMPARTIDA", "Acceso remoto con cuenta compartida"), op("SIN_LOGIN", "Parte accesible sin iniciar sesión"), op("NO_SABEMOS", "No sabemos quién puede acceder"),
                    op("NO_APLICA", "No aplica"), op("NO_SE", "No sé")), Set.of(), List.of(
                    v("Q15A", "Si alguien quisiera entrar desde fuera a su correo o servicio en línea, ¿cómo se permite normalmente el acceso?", es("Q04", "INTERNET_RED", "CORREO", "SERVICIO_LINEA")),
                    v("Q15B", "Si alguien quisiera usar su equipo de trabajo desde fuera de la oficina, ¿cómo podría acceder normalmente?", es("Q04", "EQUIPO_TRABAJO", "EQUIPO_ESPECIALIZADO")),
                    v("Q15C", "Si alguien quisiera consultar sus sistemas o archivos desde otro lugar, ¿cómo se permite el acceso?", es("Q04", "SISTEMA_GESTION", "ARCHIVOS_REGISTROS")),
                    v("Q15D", "Si alguien que no trabaja allí quisiera acceder a sus recursos digitales, ¿qué sabe sobre la forma de acceso?", siempre()))),

            new Posicion("Q16", 16, Tipo.MULTIPLE, List.of(op("MFA", "Además de contraseña se pide código/confirmación en otro dispositivo"), op("CUENTA_PROPIA", "Cada persona usa cuenta propia"),
                    op("MINIMO_PRIVILEGIO", "Cuentas limitadas a lo necesario"), op("ALERTA_BLOQUEO", "Aviso o bloqueo ante accesos extraños"), op("NINGUNO", "Ninguno confirmado"),
                    op("NO_APLICA", "No aplica"), op("NO_SE", "No sé")), Set.of("NINGUNO", "NO_APLICA", "NO_SE"), List.of(
                    v("Q16A", "Si alguien averiguara la contraseña de una cuenta de trabajo, ¿qué protecciones adicionales a la contraseña impedirían o limitarían su acceso?", es("Q15", "REMOTO_PERSONAL")),
                    v("Q16B", "Si alguien conociera la contraseña compartida, ¿qué protecciones adicionales a la contraseña impedirían o limitarían su acceso?", es("Q15", "REMOTO_COMPARTIDA")),
                    v("Q16C", "Si alguien ajeno tuviera acceso físico a un equipo del lugar de trabajo, ¿qué protecciones adicionales a la contraseña impedirían o limitarían su acceso a la información?", es("Q15", "LOCAL_AUTORIZADO")),
                    v("Q16D", "Si alguien intentara acceder sin permiso a información reservada, ¿qué protecciones adicionales a la contraseña sabe que tiene su organización?", siempre()))),

            new Posicion("Q17", 17, Tipo.UNICA, List.of(op("COMPROBADA", "Hay copia/sustituto reciente y ya se comprobó que funciona"), op("NO_PROBADA", "Hay copia/sustituto pero no se ha probado"),
                    op("ANTIGUA_INCOMPLETA", "Hay copia antigua o incompleta"), op("NO_EXISTE", "No existe alternativa conocida"), op("NO_APLICA", "No aplica"), op("NO_SE", "No sé")), Set.of(), List.of(
                    v("Q17A", "Si hoy desaparecieran los últimos archivos de trabajo, ¿existe una copia que ya hayan probado recuperar?", es("Q08", "NINGUNA", "H_LE1")),
                    v("Q17B", "Si mañana perdiera varios días de registros, ¿qué alternativa tendría para recuperarlos?", es("Q08", "H1_4", "H4_24", "H24_MAS")),
                    v("Q17C", "Si el servicio contratado dejara de funcionar, ¿qué copia o alternativa tendría para recuperarlo?", y(es("Q08", "NO_APLICA"), es("Q04", "SERVICIO_LINEA"))),
                    v("Q17D", "Si perdiera acceso al recurso principal, ¿qué copia o alternativa de recuperación conoce?", siempre()))),

            new Posicion("Q18", 18, Tipo.UNICA, List.of(op("H_LT1", "En menos de 1 hora"), op("H1_4", "1–4 horas"), op("DIA", "Durante el día"), op("DIAS", "En días posteriores"),
                    op("SIN_RESPONSABLE", "No hay persona responsable"), op("NO_SE", "No sé")), Set.of(), List.of(
                    v("Q18A", "Si detectara una pérdida de datos ahora, ¿cuándo podría alguien empezar a atender el problema para recuperar la información?", es("Q17", "COMPROBADA")),
                    v("Q18B", "Si la copia disponible no funcionara, ¿cuándo podría alguien empezar a atender el problema?", es("Q17", "NO_PROBADA", "ANTIGUA_INCOMPLETA")),
                    v("Q18C", "Si el recurso principal dejara de funcionar sin una alternativa disponible, ¿cuándo podría alguien empezar a atender el problema?", es("Q17", "NO_EXISTE")),
                    v("Q18D", "Si apareciera una alerta importante de seguridad, ¿cuándo podría una persona responsable empezar a atender el problema?", siempre()))),

            new Posicion("Q19", 19, Tipo.TEXTO, List.of(), Set.of(), List.of(
                    v("Q19A", "Pensando en las consecuencias que indicó, ¿qué situación no estaría dispuesto a aceptar aunque ocurriera pocas veces?",
                            o(es("Q09", "COMPROMETE_PAGOS", "AMENAZA_CONTINUIDAD"), es("Q13", "MUCHAS_ESENCIAL", "GRAVE_TERCEROS"))),
                    v("Q19B", "¿Hay alguna consecuencia que considere inaceptable aunque su organización pudiera seguir trabajando?", siempre()))),

            new Posicion("Q20", 20, Tipo.TEXTO, List.of(), Set.of(), List.of(
                    v("Q20A", "¿Hay alguna ayuda externa o condición que debería tenerse en cuenta para resolver un problema informático en su organización?",
                            es("Q18", "DIAS", "SIN_RESPONSABLE", "NO_SE")),
                    v("Q20B", "¿Hay algún compromiso, servicio externo o condición especial que debería tenerse en cuenta al analizar un incidente?", siempre()))));

    public static Posicion posicion(String id) {
        for (Posicion p : POSICIONES) {
            if (p.id().equals(id)) {
                return p;
            }
        }
        throw new IllegalArgumentException("Posicion desconocida: " + id);
    }
}
