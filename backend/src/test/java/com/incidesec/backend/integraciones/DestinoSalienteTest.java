package com.incidesec.backend.integraciones;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.net.InetAddress;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.Test;

import com.incidesec.backend.integraciones.servicio.DestinoSaliente;
import com.incidesec.backend.integraciones.servicio.DestinoSaliente.Confiable;
import com.incidesec.backend.integraciones.servicio.DestinoSaliente.Rechazado;
import com.incidesec.backend.integraciones.servicio.DestinoSaliente.Validado;

/** SSRF: resolutor SIMULADO (sin red real). Ninguna prueba hace peticiones ni consultas DNS. */
class DestinoSalienteTest {

    private static InetAddress ip(String literal) {
        try {
            return InetAddress.getByName(literal); // solo literales: no hay DNS
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private static final Map<String, List<InetAddress>> DNS = Map.ofEntries(
            Map.entry("wazuh.publico.example", List.of(ip("93.184.216.34"))),
            Map.entry("loop.example", List.of(ip("127.0.0.1"))),
            Map.entry("privada.example", List.of(ip("10.1.2.3"))),
            Map.entry("privada2.example", List.of(ip("192.168.1.10"))),
            Map.entry("privada3.example", List.of(ip("172.16.5.5"))),
            Map.entry("metadatos.example", List.of(ip("169.254.169.254"))),
            Map.entry("cgnat.example", List.of(ip("100.64.0.1"))),
            Map.entry("ula.example", List.of(ip("fd00::1"))),
            Map.entry("loop6.example", List.of(ip("::1"))),
            Map.entry("mapeada.example", List.of(ip("::ffff:127.0.0.1"))),
            Map.entry("mapeada-meta.example", List.of(ip("::ffff:169.254.169.254"))),
            Map.entry("cero.example", List.of(ip("0.0.0.0"))),
            Map.entry("multicast.example", List.of(ip("224.0.0.1"))),
            Map.entry("mixto.example", List.of(ip("93.184.216.34"), ip("10.0.0.5"))), // rebinding/respuestas mixtas
            Map.entry("lab.interno", List.of(ip("10.20.30.40"))),
            Map.entry("publica6.example", List.of(ip("2606:2800:220:1:248:1893:25c8:1946"))),
            Map.entry("seis4.example", List.of(ip("2002:a00:1::1"))), // 6to4 con 10.0.0.1 embebida
            Map.entry("teredo.example", List.of(ip("2001:0:4136:e378::1"))),
            Map.entry("compat.example", List.of(ip("::7f00:1"))), // IPv4-compatible ::127.0.0.1
            Map.entry("nat64local.example", List.of(ip("64:ff9b:1::a00:1"))),
            Map.entry("nat64.example", List.of(ip("64:ff9b::a00:1"))), // NAT64 con 10.0.0.1
            Map.entry("relay6to4.example", List.of(ip("192.88.99.1"))),
            Map.entry("reservada.example", List.of(ip("240.0.0.1"))),
            Map.entry("difusion.example", List.of(ip("255.255.255.255"))),
            Map.entry("sitelocal6.example", List.of(ip("fec0::1"))),
            Map.entry("descarte6.example", List.of(ip("100::1"))),
            Map.entry("meta-y-publica.example", List.of(ip("93.184.216.34"), ip("169.254.169.254"))));

    private final DestinoSaliente seguro = new DestinoSaliente(Set.of(443, 9200, 55000), Set.of(), h -> DNS.getOrDefault(h, List.of()));
    private final DestinoSaliente conLab = new DestinoSaliente(Set.of(443, 9200, 55000), Set.of(new Confiable("lab.interno", 9200)),
            h -> DNS.getOrDefault(h, List.of()));

    private static String codigo(DestinoSaliente d, String url) {
        return assertThrows(Rechazado.class, () -> d.validar(url), url).codigo();
    }

    @Test
    void aceptaUnDestinoPublicoHttpsConPuertoPermitidoYDevuelveLaDireccionFijada() {
        Validado v = seguro.validar("https://wazuh.publico.example:9200/ruta");
        assertEquals(9200, v.puerto());
        assertEquals("93.184.216.34", v.direccion().getHostAddress());
        assertFalse(v.confiableAdministrado());
        assertEquals(443, seguro.validar("https://wazuh.publico.example").puerto());
        assertEquals(443, seguro.validar("https://publica6.example").puerto());
    }

    @Test
    void rechazaEsquemasCredencialesConsultaYPuertosNoPermitidos() {
        for (String u : new String[] {"http://wazuh.publico.example", "ftp://wazuh.publico.example", "file:///etc/passwd", "javascript:alert(1)",
                "https://u:p@wazuh.publico.example", "https://token@wazuh.publico.example", "https://wazuh.publico.example/?k=v",
                "https://wazuh.publico.example/#x", "no es url", "", "https:///sin-host", "//wazuh.publico.example"}) {
            assertEquals("DESTINO_INVALIDO", codigo(seguro, u), u);
        }
        assertEquals("PUERTO_NO_PERMITIDO", codigo(seguro, "https://wazuh.publico.example:22"));
        assertEquals("PUERTO_NO_PERMITIDO", codigo(seguro, "https://wazuh.publico.example:8080"));
        assertEquals("DESTINO_INVALIDO", assertThrows(Rechazado.class, () -> seguro.validar(null)).codigo());
    }

    @Test
    void rechazaDireccionesInternasMetadatosYFormasEngananosas() {
        for (String h : new String[] {"loop.example", "privada.example", "privada2.example", "privada3.example", "metadatos.example", "cgnat.example",
                "ula.example", "loop6.example", "mapeada.example", "mapeada-meta.example", "cero.example", "multicast.example", "mixto.example"}) {
            assertEquals("DESTINO_INTERNO", codigo(seguro, "https://" + h), h);
        }
        // literales de IP directamente en la URL
        for (String u : new String[] {"https://127.0.0.1", "https://10.0.0.1:9200", "https://169.254.169.254", "https://[::1]", "https://[fd00::1]:9200",
                "https://[::ffff:10.0.0.1]"}) {
            assertEquals("DESTINO_INTERNO", assertThrows(Rechazado.class, () -> new DestinoSaliente(Set.of(443, 9200), Set.of(), DestinoSaliente::resolutorSistema)
                    .validar(u), u).codigo(), u);
        }
        assertEquals("DESTINO_NO_RESUELVE", codigo(seguro, "https://no-existe.example"));
    }

    @Test
    void unRecursoConfiableAdministradoSoloAbreEseParHostPuerto() {
        Validado v = conLab.validar("https://lab.interno:9200");
        assertTrue(v.confiableAdministrado());
        assertEquals("10.20.30.40", v.direccion().getHostAddress());
        assertEquals("DESTINO_INTERNO", codigo(conLab, "https://lab.interno:55000")); // otro puerto
        assertEquals("DESTINO_INTERNO", codigo(conLab, "https://privada.example:9200")); // otro host interno
        assertEquals("DESTINO_INVALIDO", codigo(conLab, "http://lab.interno:9200")); // la excepcion no relaja https
        assertEquals("PUERTO_NO_PERMITIDO", codigo(conLab, "https://lab.interno:22"));
        assertEquals("DESTINO_INTERNO", codigo(seguro, "https://lab.interno:9200")); // sin la lista no hay excepcion
    }

    @Test
    void prefijosIpv6EIpv4ReservadosSeRechazanComoFormasEngananosas() {
        for (String h : new String[] {"seis4.example", "teredo.example", "compat.example", "nat64local.example", "nat64.example", "relay6to4.example",
                "reservada.example", "difusion.example", "sitelocal6.example", "descarte6.example", "meta-y-publica.example"}) {
            assertEquals("DESTINO_INTERNO", codigo(seguro, "https://" + h), h);
        }
    }

    /** Map.of admite como maximo 10 pares: se construye por pares clave, valor, clave, valor... */
    @SuppressWarnings("unchecked")
    private static Map<String, List<InetAddress>> mapa(Object... kv) {
        Map<String, List<InetAddress>> m = new java.util.HashMap<>();
        for (int i = 0; i < kv.length; i += 2) m.put((String) kv[i], (List<InetAddress>) kv[i + 1]);
        return m;
    }

    @Test
    void laExcepcionConfiableSoloRelajaDireccionPrivadaYNoLoopbackMetadatosMulticastOMixtas() {
        Map<String, List<InetAddress>> dns = mapa(
                "a.lab", List.of(ip("169.254.169.254")), "b.lab", List.of(ip("127.0.0.1")), "c.lab", List.of(ip("0.0.0.0")),
                "d.lab", List.of(ip("224.0.0.1")), "e.lab", List.of(ip("93.184.216.34"), ip("169.254.169.254")), "f.lab", List.of(ip("10.20.30.40"), ip("127.0.0.1")),
                "g.lab", List.of(ip("::1")), "h.lab", List.of(ip("::7f00:1")), "i.lab", List.of(ip("fd00::5")), "j.lab", List.of(ip("192.168.1.5")),
                "k.lab", List.of(ip("100.64.0.9")), "l.lab", List.of(ip("192.0.2.5")), "m.lab", List.of(ip("198.18.0.1")), "n.lab", List.of(ip("192.88.99.2")),
                "o.lab", List.of(ip("172.16.0.1")), "p.lab", List.of(ip("172.32.0.1")));
        Set<Confiable> todos = new java.util.HashSet<>();
        for (String h : dns.keySet()) todos.add(new Confiable(h, 9200));
        DestinoSaliente d = new DestinoSaliente(Set.of(9200), todos, h -> dns.getOrDefault(h, List.of()));
        for (String h : new String[] {"a.lab", "b.lab", "c.lab", "d.lab", "e.lab", "f.lab", "g.lab", "h.lab", "k.lab", "l.lab", "m.lab", "n.lab"}) {
            assertEquals("DESTINO_INTERNO", codigo(d, "https://" + h + ":9200"), h);
        }
        assertTrue(d.validar("https://i.lab:9200").confiableAdministrado()); // ULA del laboratorio
        assertTrue(d.validar("https://j.lab:9200").confiableAdministrado()); // RFC1918
        assertTrue(d.validar("https://o.lab:9200").confiableAdministrado()); // 172.16/12
        assertTrue(d.validar("https://p.lab:9200").confiableAdministrado()); // 172.32.0.1 es publica
    }

    @Test
    void puertoVacioYHostConPuntoFinalYMayusculas() {
        assertEquals("DESTINO_INVALIDO", codigo(seguro, "https://wazuh.publico.example:"));
        assertEquals(443, seguro.validar("https://WAZUH.Publico.Example./x").puerto());
        assertEquals("DESTINO_INTERNO", codigo(seguro, "https://LOOP.example./"));
        assertTrue(conLab.validar("https://LAB.interno.:9200").confiableAdministrado()); // normaliza punto final y mayusculas
    }

    @Test
    void formasNumericasDeIpv4NoSeAceptanComoHost() {
        for (String u : new String[] {"https://2130706433", "https://0x7f.1", "https://127.1", "https://0177.0.0.1", "https://0x7f000001"}) {
            String c = assertThrows(Rechazado.class, () -> new DestinoSaliente(Set.of(443), Set.of(), DestinoSaliente::resolutorSistema).validar(u), u).codigo();
            assertTrue(c.equals("DESTINO_INVALIDO") || c.equals("DESTINO_INTERNO") || c.equals("DESTINO_NO_RESUELVE"), u + " -> " + c);
        }
    }

    @Test
    void unaRedireccionSeValidaComoDestinoNuevo() {
        assertEquals("DESTINO_INTERNO", assertThrows(Rechazado.class, () -> seguro.validarRedireccion("https://metadatos.example/latest")).codigo());
        assertEquals("DESTINO_INVALIDO", assertThrows(Rechazado.class, () -> seguro.validarRedireccion("http://wazuh.publico.example")).codigo());
        assertEquals(443, seguro.validarRedireccion("https://wazuh.publico.example/otra").puerto());
    }

    // --------------------------------------------------- destino administrado con IP fijada (Wazuh por Tailscale, D-WZ-01)

    /** Literales si (no son DNS); cualquier nombre hace fallar la prueba: con IP fijada no se consulta DNS. */
    private static final java.util.function.Function<String, List<InetAddress>> SIN_DNS = h -> {
        if (h.matches("[0-9.]+|.*:.*")) return List.of(ip(h));
        throw new AssertionError("con IP fijada no se consulta DNS: " + h);
    };

    private static DestinoSaliente tailscale() {
        return new DestinoSaliente(Set.of(443, 9200, 55000), Set.of(Confiable.de("wazuh-lab.incidesec.internal:9200=100.90.235.64"),
                Confiable.de("100.90.235.64:55000")), SIN_DNS);
    }

    @Test
    void unDestinoConIpFijadaCgnatSeAdmiteSinDnsYVerificaTlsContraElNombre() {
        Validado v = tailscale().validar("https://wazuh-lab.incidesec.internal:9200");
        assertEquals("100.90.235.64", v.direccion().getHostAddress(), "se conecta a la IP fijada por el operador");
        assertEquals("wazuh-lab.incidesec.internal", v.uri().getHost(), "el nombre original es el que verifica TLS");
        assertTrue(v.confiableAdministrado());
        Validado m = tailscale().validar("https://100.90.235.64:55000");
        assertEquals("100.90.235.64", m.direccion().getHostAddress(), "una IP literal configurada equivale a fijarla");
    }

    @Test
    void cgnatSoloParaLaDireccionYElPuertoExactosConfigurados() {
        DestinoSaliente d = tailscale();
        assertEquals("DESTINO_INTERNO", codigo(d, "https://100.90.235.65:9200"), "otra IP de Tailscale no configurada");
        assertEquals("DESTINO_INTERNO", codigo(d, "https://100.90.235.64:9200"), "la IP literal no esta configurada para :9200");
        assertEquals("DESTINO_INTERNO", codigo(d, "https://100.90.235.64:443"), "mismo host, par host:puerto no configurado");
        assertEquals("PUERTO_NO_PERMITIDO", codigo(d, "https://wazuh-lab.incidesec.internal:9300"));
        assertEquals("DESTINO_INVALIDO", codigo(d, "http://wazuh-lab.incidesec.internal:9200"));
        assertEquals("DESTINO_INVALIDO", codigo(d, "https://u:p@wazuh-lab.incidesec.internal:9200"));
        // Un nombre confiable SIN fijar que resuelve a CGNAT sigue rechazado (no se confia en el rango 100.64/10).
        DestinoSaliente porDns = new DestinoSaliente(Set.of(9200), Set.of(new Confiable("ts.lab", 9200)), h -> List.of(ip("100.90.235.64")));
        assertEquals("DESTINO_INTERNO", codigo(porDns, "https://ts.lab:9200"));
        // Ni siquiera fijada se admite loopback, metadatos, any, multicast o reservadas.
        for (String fija : new String[] {"127.0.0.1", "169.254.169.254", "0.0.0.0", "224.0.0.1", "192.0.2.10", "::1"}) {
            DestinoSaliente x = new DestinoSaliente(Set.of(9200), Set.of(Confiable.de("x.lab:9200=" + fija)), SIN_DNS);
            assertEquals("DESTINO_INTERNO", codigo(x, "https://x.lab:9200"), fija);
        }
    }

    @Test
    void laConfiguracionDeDestinosFijadosEsEstricta() {
        assertEquals("10.0.0.5", Confiable.de(" wazuh.lab:9200 = 10.0.0.5 ").fijada().getHostAddress());
        assertEquals(null, Confiable.de("wazuh.lab:9200").fijada());
        for (String malo : new String[] {"wazuh.lab:9200=otro.nombre", "wazuh.lab:9200=0100.90.235.64", "wazuh.lab:9200=", "wazuh.lab=1.2.3.4"}) {
            assertThrows(IllegalStateException.class, () -> Confiable.de(malo), malo);
        }
        assertThrows(IllegalStateException.class, () -> new DestinoSaliente(Set.of(9200),
                Set.of(Confiable.de("w.lab:9200=10.0.0.1"), Confiable.de("w.lab:9200=10.0.0.2")), SIN_DNS), "par duplicado ambiguo");
    }

    // --- Loopback administrado (D-WZ-15): unica via para 127.0.0.1, solo pares exactos host:puerto del operador (Indexer: 127.0.0.1:9200 por su SAN IP; API: localhost:55000 por su SAN DNS) ---
    private final DestinoSaliente conTunel = new DestinoSaliente(Set.of(443, 9200, 55000), Set.of(), h -> DNS.getOrDefault(h, List.of()), Set.of("127.0.0.1:9200", "localhost:55000"));

    @Test
    void elLoopbackAdministradoAdmiteSoloLosParesExactosYSiempreEn127001() {
        for (String u : new String[] {"https://127.0.0.1:9200/_search", "https://localhost:55000/security/user/authenticate", "https://LOCALHOST.:55000"}) {
            Validado v = conTunel.validar(u);
            assertEquals("127.0.0.1", v.direccion().getHostAddress(), u);
            assertTrue(v.confiableAdministrado(), u);
        }
        assertEquals("127.0.0.1", conTunel.validarRedireccion("https://127.0.0.1:9200/otra").direccion().getHostAddress(), "una redireccion al par declarado es valida");
        assertEquals("PUERTO_NO_PERMITIDO", codigo(conTunel, "https://127.0.0.1:22"));
        // cada par vale SOLO con su puerto; otros hosts/formas del loopback; destinos que resuelven a loopback; redirecciones a destinos no declarados
        String[][] malos = {{"https://127.0.0.1:55000", "DESTINO_INTERNO"}, {"https://localhost:9200", "DESTINO_NO_RESUELVE"}, {"https://127.0.0.1:443", "DESTINO_INTERNO"},
                {"https://127.0.0.2:9200", "DESTINO_INTERNO"}, {"https://127.1:9200", "DESTINO_INVALIDO"}, {"https://2130706433:9200", "DESTINO_INVALIDO"}, {"https://0.0.0.0:9200", "DESTINO_INTERNO"},
                {"https://[::1]:9200", "DESTINO_NO_RESUELVE"}, {"https://[::ffff:127.0.0.1]:9200", "DESTINO_NO_RESUELVE"}, {"https://loop.example:9200", "DESTINO_INTERNO"},
                {"https://loop6.example:55000", "DESTINO_INTERNO"}, {"https://mapeada.example:9200", "DESTINO_INTERNO"}, {"https://wazuh-indexer:9200", "DESTINO_NO_RESUELVE"},
                {"https://127.0.0.1:9200@evil.example", "DESTINO_INVALIDO"}, {"https://user@127.0.0.1:9200", "DESTINO_INVALIDO"}, {"https://127.0.0.1:9200/?x=1", "DESTINO_INVALIDO"}, {"http://127.0.0.1:9200", "DESTINO_INVALIDO"}};
        // El codigo exacto depende de si el resolutor (simulado aqui, real en produccion) conoce el nombre; lo que importa es que SIEMPRE se rechaza, nunca se admite.
        java.util.Set<String> rechazos = java.util.Set.of("DESTINO_INTERNO", "DESTINO_NO_RESUELVE", "DESTINO_INVALIDO");
        for (String[] m : malos) assertTrue(rechazos.contains(codigo(conTunel, m[0])), m[0]);
        assertTrue(rechazos.contains(codigo(conTunel, "https://127.0.0.1:55000/redirigido")), "redireccion a un puerto no declarado");
        assertThrows(Rechazado.class, () -> conTunel.validarRedireccion("https://localhost:9200/x"), "redireccion a otro par no declarado");
        // sin configuracion del operador no hay excepcion alguna
        assertTrue(rechazos.contains(codigo(seguro, "https://127.0.0.1:9200")));
        assertTrue(rechazos.contains(codigo(seguro, "https://localhost:55000")));
    }

    @Test
    void laConfiguracionDelLoopbackAdministradoEsEstricta() {
        for (String bueno : new String[] {"127.0.0.1:9200", "localhost:9200", "wazuh-indexer:9200", "LOCALHOST:9200"}) {
            new DestinoSaliente(Set.of(9200), Set.of(), SIN_DNS, Set.of(bueno));
        }
        for (String malo : new String[] {"10.0.0.1:9200", "[::1]:9200", "127.0.0.2:9200", "127.1:9200", "0.0.0.0:9200", "wazuh-indexer", "indexer.localhost:9200", "localhost:22", "-x:9200", "a b:9200",
                "1.2.3.4:9200", "localhost:abc", "*:9200", ":9200", "localhost:"}) {
            assertThrows(IllegalStateException.class, () -> new DestinoSaliente(Set.of(9200), Set.of(), SIN_DNS, Set.of(malo)), malo);
        }
        assertThrows(IllegalStateException.class, () -> new DestinoSaliente(Set.of(9200), Set.of(new Confiable("localhost", 9200)), SIN_DNS, Set.of("localhost:9200")), "no puede ser confiable y loopback");
        assertThrows(IllegalStateException.class, () -> new DestinoSaliente(Set.of(9200), Set.of(), SIN_DNS, Set.of("a-b:9200", "A-B:9200")), "duplicado");
    }
}
