package com.incidesec.backend.seguridad.mfa;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.test.util.ReflectionTestUtils;

import com.incidesec.backend.seguridad.PropsTest;
import com.incidesec.backend.seguridad.config.SeguridadProperties;
import com.incidesec.backend.seguridad.entidad.Organizacion;
import com.incidesec.backend.seguridad.entidad.Usuario;
import com.incidesec.backend.seguridad.repositorio.OrganizacionRepository;
import com.incidesec.backend.seguridad.repositorio.UsuarioRepository;
import com.incidesec.backend.seguridad.servicio.AuditoriaService;
import com.incidesec.backend.seguridad.servicio.EmisorSesion;
import com.incidesec.backend.seguridad.servicio.LimitadorLogin;
import com.incidesec.backend.seguridad.web.ApiException;
import com.incidesec.backend.seguridad.web.dto.Dtos.LoginResponse;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;

/**
 * Logica del segundo factor con un repositorio EN MEMORIA que reproduce la semantica de las sentencias SQL atomicas.
 * Estas pruebas validan la logica de MfaService; NO validan el SQL de JdbcDesafioRepositorio contra PostgreSQL
 * (la tabla desafios_verificacion aun no existe: migracion pendiente de aprobacion).
 */
class MfaServiceTest {

    /** Repositorio en memoria: cada metodo es atomico (synchronized) igual que su UPDATE condicional. */
    static class FakeRepo implements DesafioRepositorio {
        final Map<UUID, Desafio> datos = new ConcurrentHashMap<>();
        boolean habilitado = true;

        @Override public boolean mfaHabilitado(UUID org) { return habilitado; }
        @Override public synchronized void crear(Desafio d) { datos.put(d.id(), d); }
        @Override public Optional<Desafio> buscar(UUID id) { return Optional.ofNullable(datos.get(id)); }

        @Override public synchronized void invalidarPendientes(UUID org, UUID usuario, Instant ahora) {
            datos.replaceAll((k, d) -> d.organizacionId().equals(org) && d.usuarioId().equals(usuario) && d.consumidoAt() == null
                    && d.invalidadoAt() == null ? con(d, d.codigoHash(), d.expiraAt(), d.enviadoAt(), d.intentos(), d.reenvios(), null, ahora) : d);
        }

        @Override public synchronized void invalidar(UUID id, Instant ahora) {
            Desafio d = datos.get(id);
            if (d != null && d.consumidoAt() == null && d.invalidadoAt() == null) {
                datos.put(id, con(d, d.codigoHash(), d.expiraAt(), d.enviadoAt(), d.intentos(), d.reenvios(), null, ahora));
            }
        }

        @Override public synchronized int registrarIntento(UUID id, Instant ahora) {
            Desafio d = datos.get(id);
            if (d == null || d.consumidoAt() != null || d.invalidadoAt() != null || !d.expiraAt().isAfter(ahora) || d.intentos() >= d.maxIntentos()) return -1;
            datos.put(id, con(d, d.codigoHash(), d.expiraAt(), d.enviadoAt(), d.intentos() + 1, d.reenvios(), null, null));
            return d.intentos() + 1;
        }

        @Override public synchronized boolean consumir(UUID id, Instant ahora) {
            Desafio d = datos.get(id);
            if (d == null || d.consumidoAt() != null || d.invalidadoAt() != null || !d.expiraAt().isAfter(ahora)) return false;
            datos.put(id, con(d, d.codigoHash(), d.expiraAt(), d.enviadoAt(), d.intentos(), d.reenvios(), ahora, null));
            return true;
        }

        @Override public synchronized boolean reemplazarCodigo(UUID id, String hash, Instant exp, Instant ahora, int maxReenvios, Instant antesDe) {
            Desafio d = datos.get(id);
            if (d == null || d.consumidoAt() != null || d.invalidadoAt() != null || !d.expiraAt().isAfter(ahora)
                    || d.reenvios() >= maxReenvios || d.enviadoAt().isAfter(antesDe)) return false;
            datos.put(id, con(d, hash, exp, ahora, d.intentos(), d.reenvios() + 1, null, null));
            return true;
        }

        void vencer(UUID id) {
            Desafio d = datos.get(id);
            datos.put(id, con(d, d.codigoHash(), Instant.now().minusSeconds(1), d.enviadoAt(), d.intentos(), d.reenvios(), d.consumidoAt(), d.invalidadoAt()));
        }

        private static Desafio con(Desafio d, String hash, Instant exp, Instant env, int intentos, int reenvios, Instant consumido, Instant invalidado) {
            return new Desafio(d.id(), d.organizacionId(), d.usuarioId(), hash, d.creadoAt(), env, exp, intentos, d.maxIntentos(), reenvios,
                    consumido != null ? consumido : d.consumidoAt(), invalidado != null ? invalidado : d.invalidadoAt());
        }
    }

    /** Captura los correos y permite simular un SMTP caido. */
    static class FakeMailer implements MfaMailer {
        final List<String> codigos = new ArrayList<>();
        boolean caido;

        @Override public void enviar(String correo, String codigo, Duration vigencia) {
            if (caido) throw new MfaEnvioException("smtp caido", new RuntimeException("conexion rechazada"));
            codigos.add(codigo);
        }

        String ultimo() { return codigos.get(codigos.size() - 1); }
    }

    FakeRepo repo = new FakeRepo();
    FakeMailer mailer = new FakeMailer();
    EmisorSesion emisor = mock(EmisorSesion.class);
    OrganizacionRepository organizaciones = mock(OrganizacionRepository.class);
    UsuarioRepository usuarios = mock(UsuarioRepository.class);
    AuditoriaService auditoria = mock(AuditoriaService.class);
    MfaService mfa;
    Organizacion org;
    Usuario usuario;

    @BeforeEach
    void preparar() {
        org = new Organizacion("Org", "o.example");
        ReflectionTestUtils.setField(org, "id", UUID.randomUUID());
        usuario = new Usuario(org.getId(), "ana@o.example", "Ana", "h");
        ReflectionTestUtils.setField(usuario, "id", UUID.randomUUID());
        when(organizaciones.findByIdAndDeletedAtIsNull(org.getId())).thenReturn(Optional.of(org));
        when(usuarios.findByIdAndOrganizacionIdAndDeletedAtIsNull(usuario.getId(), org.getId())).thenReturn(Optional.of(usuario));
        when(emisor.emitir(any(), any())).thenReturn(LoginResponse.completo("jwt.completo.valor", 1800));
        mfa = nuevo(PropsTest.props());
    }

    private MfaService nuevo(SeguridadProperties props) {
        return new MfaService(repo, mailer, emisor, organizaciones, usuarios, auditoria, new LimitadorLogin(props), props);
    }

    private UUID iniciar() {
        return mfa.iniciar(org, usuario).desafioId();
    }

    private static String codigoErrado(String correcto) {
        return correcto.equals("000000") ? "000001" : "000000";
    }

    @Test
    void iniciarEnviaElCodigoGuardaSoloElHashYNoEmiteToken() {
        LoginResponse r = mfa.iniciar(org, usuario);
        assertTrue(r.mfaRequerido());
        assertNull(r.accessToken());
        assertNotNull(r.desafioId());
        assertEquals(1, mailer.codigos.size());
        String codigo = mailer.ultimo();
        assertTrue(codigo.matches("\\d{6}"));
        Desafio d = repo.buscar(r.desafioId()).orElseThrow();
        assertNotEquals(codigo, d.codigoHash());
        assertEquals(64, d.codigoHash().length());
        assertFalse(d.codigoHash().contains(codigo));
        verify(emisor, never()).emitir(any(), any());
    }

    @Test
    void elCodigoCorrectoEmiteElTokenCompletoUnaSolaVez() {
        UUID id = iniciar();
        LoginResponse r = mfa.verificar(id, mailer.ultimo(), "10.0.0.1");
        assertEquals("jwt.completo.valor", r.accessToken());
        verify(emisor, times(1)).emitir(org, usuario);
        // reutilizar el mismo codigo -> rechazado, sin segundo token
        ApiException e = assertThrows(ApiException.class, () -> mfa.verificar(id, mailer.ultimo(), "10.0.0.1"));
        assertEquals("MFA_INVALIDO", e.getCodigo());
        verify(emisor, times(1)).emitir(org, usuario);
    }

    @Test
    void codigoIncorrectoDa401GenericoYAgotaIntentosAunqueDespuesLlegueElCorrecto() {
        UUID id = iniciar();
        String bueno = mailer.ultimo();
        for (int i = 0; i < 5; i++) {
            ApiException e = assertThrows(ApiException.class, () -> mfa.verificar(id, codigoErrado(bueno), "10.0.0.1"));
            assertEquals(HttpStatus.UNAUTHORIZED, e.getEstado());
            assertEquals("MFA_INVALIDO", e.getCodigo());
        }
        assertThrows(ApiException.class, () -> mfa.verificar(id, bueno, "10.0.0.1")); // ya agotado/invalidado
        verify(emisor, never()).emitir(any(), any());
    }

    @Test
    void codigoVencidoSeRechazaAunqueSeaElCorrecto() {
        UUID id = iniciar();
        repo.vencer(id);
        assertThrows(ApiException.class, () -> mfa.verificar(id, mailer.ultimo(), "10.0.0.1"));
        verify(emisor, never()).emitir(any(), any());
    }

    @Test
    void desafioInexistenteDaLaMismaRespuestaQueUnCodigoMalo() {
        ApiException e = assertThrows(ApiException.class, () -> mfa.verificar(UUID.randomUUID(), "123456", "10.0.0.1"));
        assertEquals("MFA_INVALIDO", e.getCodigo());
        assertEquals("Codigo invalido o vencido.", e.getMessage());
    }

    @Test
    void unDesafioNuevoInvalidaLosAnteriores() {
        UUID primero = iniciar();
        String codigoViejo = mailer.ultimo();
        UUID segundo = iniciar();
        assertNotEquals(primero, segundo);
        assertThrows(ApiException.class, () -> mfa.verificar(primero, codigoViejo, "10.0.0.1"));
        assertEquals("jwt.completo.valor", mfa.verificar(segundo, mailer.ultimo(), "10.0.0.1").accessToken());
    }

    @Test
    void elCodigoDeUnDesafioNoSirveEnOtro() {
        iniciar();
        String codigoA = mailer.ultimo();
        UUID b = mfa.iniciar(org, usuario).desafioId(); // invalida a
        assertThrows(ApiException.class, () -> mfa.verificar(b, codigoA, "10.0.0.1"));
    }

    @Test
    void reenviarSustituyeElCodigoAnteriorYRespetaElMaximoDeReenvios() {
        UUID id = iniciar();
        String c0 = mailer.ultimo();
        for (int i = 0; i < 3; i++) mfa.reenviar(id, "10.0.0.1");
        assertEquals(4, mailer.codigos.size());
        // el primer codigo ya no sirve
        if (!c0.equals(mailer.ultimo())) {
            assertThrows(ApiException.class, () -> mfa.verificar(id, c0, "10.0.0.1"));
        }
        // cuarto reenvio -> rechazado
        ApiException e = assertThrows(ApiException.class, () -> mfa.reenviar(id, "10.0.0.1"));
        assertEquals("REENVIO_NO_PERMITIDO", e.getCodigo());
        assertEquals(4, mailer.codigos.size());
        assertEquals("jwt.completo.valor", mfa.verificar(id, mailer.ultimo(), "10.0.0.1").accessToken());
    }

    @Test
    void reenviarRespetaElIntervaloMinimo() {
        var props = new SeguridadProperties(PropsTest.props().jwt(), PropsTest.props().sesion(), PropsTest.props().cors(),
                PropsTest.props().login(),
                new SeguridadProperties.Mfa(true, PropsTest.props().mfa().secret(), 10, 5, 3, 60, "x@test.local"),
                PropsTest.props().bootstrap(), 4);
        mfa = nuevo(props);
        UUID id = iniciar();
        ApiException e = assertThrows(ApiException.class, () -> mfa.reenviar(id, "10.0.0.1"));
        assertEquals("REENVIO_NO_PERMITIDO", e.getCodigo());
    }

    @Test
    void reenviarUnDesafioInexistenteOConsumidoNoRevelaNada() {
        assertEquals("REENVIO_NO_PERMITIDO", assertThrows(ApiException.class, () -> mfa.reenviar(UUID.randomUUID(), "10.0.0.1")).getCodigo());
        UUID id = iniciar();
        mfa.verificar(id, mailer.ultimo(), "10.0.0.1");
        assertEquals("REENVIO_NO_PERMITIDO", assertThrows(ApiException.class, () -> mfa.reenviar(id, "10.0.0.1")).getCodigo());
    }

    @Test
    void siFallaElSmtpNoHayTokenSeInvalidaElDesafioYSeDa503() {
        mailer.caido = true;
        ApiException e = assertThrows(ApiException.class, () -> mfa.iniciar(org, usuario));
        assertEquals(HttpStatus.SERVICE_UNAVAILABLE, e.getEstado());
        assertEquals("MFA_ENVIO_FALLIDO", e.getCodigo());
        Desafio d = repo.datos.values().iterator().next();
        assertNotNull(d.invalidadoAt());
        verify(emisor, never()).emitir(any(), any());
        verify(auditoria).registrar(org.getId(), usuario.getId(), "MFA_ENVIO_FALLIDO", "desafio", d.id(), null);
    }

    @Test
    void usuarioDesactivadoDespuesDelDesafioNoObtieneToken() {
        UUID id = iniciar();
        usuario.setActivo(false);
        assertThrows(ApiException.class, () -> mfa.verificar(id, mailer.ultimo(), "10.0.0.1"));
        verify(emisor, never()).emitir(any(), any());
    }

    @Test
    void cienEnviosConcurrentesDelCodigoCorrectoEmitenUnSoloToken() throws Exception {
        UUID id = iniciar();
        String bueno = mailer.ultimo();
        int hilos = 20;
        ExecutorService pool = Executors.newFixedThreadPool(hilos);
        CountDownLatch salida = new CountDownLatch(1);
        AtomicInteger exitos = new AtomicInteger();
        List<Future<?>> fs = new ArrayList<>();
        for (int i = 0; i < hilos; i++) {
            fs.add(pool.submit(() -> {
                salida.await();
                try {
                    mfa.verificar(id, bueno, "10.0.0." + (int) (Math.random() * 200));
                    exitos.incrementAndGet();
                } catch (ApiException e) {
                    // rechazado por haber sido usado ya, o por el tope de verificaciones por usuario
                    assertTrue(e.getCodigo().equals("MFA_INVALIDO") || e.getCodigo().equals("DEMASIADOS_INTENTOS"), e.getCodigo());
                }
                return null;
            }));
        }
        salida.countDown();
        for (Future<?> f : fs) f.get();
        pool.shutdown();
        assertEquals(1, exitos.get());
        verify(emisor, times(1)).emitir(org, usuario);
    }

    @Test
    void intentosConcurrentesNuncaSuperanElMaximoPermitido() throws Exception {
        UUID id = iniciar();
        String bueno = mailer.ultimo();
        ExecutorService pool = Executors.newFixedThreadPool(20);
        List<Future<?>> fs = new ArrayList<>();
        for (int i = 0; i < 60; i++) {
            fs.add(pool.submit(() -> {
                try { mfa.verificar(id, codigoErrado(bueno), "10.9.9." + (int) (Math.random() * 200)); } catch (ApiException ignorada) { }
                return null;
            }));
        }
        for (Future<?> f : fs) f.get();
        pool.shutdown();
        assertTrue(repo.buscar(id).orElseThrow().intentos() <= 5);
    }

    @Test
    void elCodigoNuncaApareceEnLogsNiEnAuditoria() {
        Logger logger = (Logger) LoggerFactory.getLogger("com.incidesec");
        ListAppender<ILoggingEvent> appender = new ListAppender<>();
        appender.start();
        logger.addAppender(appender);
        try {
            mailer.caido = false;
            UUID id = iniciar();
            String codigo = mailer.ultimo();
            assertThrows(ApiException.class, () -> mfa.verificar(id, codigoErrado(codigo), "10.0.0.1"));
            mfa.verificar(id, codigo, "10.0.0.1");
            mailer.caido = true;
            assertThrows(ApiException.class, () -> mfa.iniciar(org, usuario));
            for (ILoggingEvent ev : appender.list) {
                assertFalse(ev.getFormattedMessage().contains(codigo), "el log contiene el codigo");
            }
            // la auditoria solo recibe literales fijos como motivo (nunca el codigo)
            verify(auditoria, atLeastOnce()).registrar(any(), any(), anyString(), anyString(), any(),
                    argThat(m -> m == null || !m.contains(codigo)));
        } finally {
            logger.detachAppender(appender);
        }
    }

    @Test
    void laClaveDelServidorEsObligatoria() {
        var sinClave = new SeguridadProperties(PropsTest.props().jwt(), PropsTest.props().sesion(), PropsTest.props().cors(),
                PropsTest.props().login(), new SeguridadProperties.Mfa(true, null, 10, 5, 3, 0, "x@test.local"),
                PropsTest.props().bootstrap(), 4);
        assertThrows(IllegalStateException.class, () -> nuevo(sinClave));
    }

    @Test
    void iniciarDesafiosEnSerieEstaLimitadoParaNoInundarDeCorreosAlTitular() {
        for (int i = 0; i < 5; i++) iniciar();
        ApiException e = assertThrows(ApiException.class, () -> mfa.iniciar(org, usuario));
        assertEquals(HttpStatus.TOO_MANY_REQUESTS, e.getEstado());
        assertEquals(5, mailer.codigos.size(), "no debe enviarse un sexto correo");
    }

    @Test
    void reenviarNoReviveUnDesafioVencido() {
        UUID id = iniciar();
        repo.vencer(id);
        assertEquals("REENVIO_NO_PERMITIDO", assertThrows(ApiException.class, () -> mfa.reenviar(id, "10.0.0.1")).getCodigo());
        assertEquals(1, mailer.codigos.size(), "no debe enviarse un nuevo correo");
    }

    @Test
    void elTopeDeIntentosVaParaTodoElDesafioIncluidosLosReenvios() {
        UUID id = iniciar();
        for (int i = 0; i < 3; i++) assertThrows(ApiException.class, () -> mfa.verificar(id, codigoErrado(mailer.ultimo()), "10.0.0.1"));
        mfa.reenviar(id, "10.0.0.1");
        for (int i = 0; i < 2; i++) assertThrows(ApiException.class, () -> mfa.verificar(id, codigoErrado(mailer.ultimo()), "10.0.0.1"));
        // 5 intentos gastados en total: el reenvio NO los devolvio; ni el codigo correcto sirve ya.
        assertThrows(ApiException.class, () -> mfa.verificar(id, mailer.ultimo(), "10.0.0.1"));
        verify(emisor, never()).emitir(any(), any());
    }

    @Test
    void lasVerificacionesPorUsuarioEstanLimitadasAunqueSeInicienDesafiosNuevos() {
        UUID ultimo = null;
        for (int i = 0; i < 5; i++) {            // cada login correcto crea un desafio nuevo
            ultimo = iniciar();
            final UUID id = ultimo;
            for (int k = 0; k < 2; k++) assertThrows(ApiException.class, () -> mfa.verificar(id, codigoErrado(mailer.ultimo()), "10.0.0." + (int) (Math.random() * 200)));
        }
        final UUID id = ultimo;
        // 10 verificaciones fallidas ya consumidas: la 11.a se bloquea por usuario, incluso con el codigo correcto.
        ApiException e = assertThrows(ApiException.class, () -> mfa.verificar(id, mailer.ultimo(), "10.77.77.7"));
        assertEquals(HttpStatus.TOO_MANY_REQUESTS, e.getEstado());
        verify(emisor, never()).emitir(any(), any());
    }

    @Test
    void elSecretoMfaNoPuedeSerElDelJwt() {
        String igual = PropsTest.props().mfa().secret();
        var props = PropsTest.props(igual, 480, 15, 100, 1800);
        assertThrows(IllegalStateException.class, () -> nuevo(props));
    }

    @Test
    void elCodigoGeneradoTieneSeisDigitosYVaria() {
        java.util.Set<String> distintos = new java.util.HashSet<>();
        for (int i = 0; i < 200; i++) {
            String c = MfaService.generarCodigo();
            assertTrue(c.matches("\\d{6}"));
            distintos.add(c);
        }
        assertTrue(distintos.size() > 150, "poca entropia: " + distintos.size());
    }
}
