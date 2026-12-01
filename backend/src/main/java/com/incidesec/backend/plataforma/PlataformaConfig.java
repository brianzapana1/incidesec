package com.incidesec.backend.plataforma;

import java.net.URI;
import java.time.Duration;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import com.incidesec.backend.plataforma.repositorio.PlataformaRepositorio;
import com.incidesec.backend.plataforma.servicio.EnvioInvitacion;
import com.incidesec.backend.plataforma.servicio.InvitacionService;
import com.incidesec.backend.plataforma.servicio.PlataformaService;
import com.incidesec.backend.plataforma.web.PlataformaSesionFilter;
import com.incidesec.backend.seguridad.config.SeguridadProperties;
import com.incidesec.backend.seguridad.mfa.MfaCripto;
import com.incidesec.backend.seguridad.mfa.MfaDisponibilidad;
import com.incidesec.backend.seguridad.servicio.LimitadorLogin;
import com.incidesec.backend.seguridad.servicio.PoliticaPassword;

/**
 * Plano de plataforma (SUPERADMIN, alta de organizaciones con invitacion). APAGADO por defecto (incidesec.plataforma.habilitada=false):
 * requiere las tablas de plataforma (V6, parte del esquema congelado; aplicada en Incidesec_test) y TOTP disponible. Si se habilita sin las tablas o sin TOTP, el arranque FALLA con
 * un mensaje claro (nunca funciona a medias). La URL publica de los enlaces se configura (incidesec.plataforma.url-publica); jamas se
 * deriva de la cabecera Host (evita Host Header Injection). Fuera de modo local debe ser https.
 */
@Configuration
@ConditionalOnProperty(prefix = "incidesec.plataforma", name = "habilitada", havingValue = "true")
public class PlataformaConfig {

    private static final Logger log = LoggerFactory.getLogger(PlataformaConfig.class);

    @Bean
    PlataformaRepositorio plataformaRepositorio(JdbcTemplate jdbc) {
        PlataformaRepositorio r = new PlataformaRepositorio(jdbc);
        if (!r.esquemaDisponible()) {
            throw new IllegalStateException("incidesec.plataforma.habilitada=true pero la base no tiene las tablas de plataforma (V6, parte del esquema congelado). "
                    + "Apague la plataforma o use una base con el esquema vigente (nunca cree tablas desde la aplicacion).");
        }
        return r;
    }

    static String validarUrl(String url, boolean modoLocal) {
        URI u;
        try {
            u = URI.create(url == null ? "" : url.trim());
        } catch (IllegalArgumentException e) {
            throw new IllegalStateException("incidesec.plataforma.url-publica no es una URL valida.");
        }
        boolean local = "localhost".equalsIgnoreCase(u.getHost()) || "127.0.0.1".equals(u.getHost());
        boolean ok = u.getHost() != null && u.getRawUserInfo() == null && u.getRawQuery() == null && u.getRawFragment() == null && (u.getPath() == null || u.getPath().isEmpty())
                && ("https".equalsIgnoreCase(u.getScheme()) || (modoLocal && local && "http".equalsIgnoreCase(u.getScheme())));
        if (!ok) throw new IllegalStateException("incidesec.plataforma.url-publica debe ser un origen https (o http://localhost solo en modo local), sin ruta.");
        return u.getScheme().toLowerCase() + "://" + u.getRawAuthority();
    }

    @Bean
    PlataformaService plataformaService(PlataformaRepositorio repo, PasswordEncoder encoder, MfaCripto cripto, MfaDisponibilidad disp,
            LimitadorLogin limitador, PlatformTransactionManager tm, ObjectProvider<JavaMailSender> mail, SeguridadProperties props,
            @Value("${incidesec.plataforma.url-publica:}") String urlPublica, @Value("${incidesec.plataforma.invitacion-horas:72}") long horas,
            @Value("${incidesec.plataforma.sesion-minutos:120}") long minutos) {
        if (!disp.totp()) throw new IllegalStateException("La plataforma exige TOTP disponible: el SUPERADMIN siempre usa segundo factor.");
        return new PlataformaService(repo, encoder, cripto, limitador, new TransactionTemplate(tm), EnvioInvitacion.smtp(mail.getIfAvailable(),
                props.mfa().remitente()), validarUrl(urlPublica, props.sesion().modoLocal()), Duration.ofHours(Math.max(1, Math.min(horas, 168))),
                Duration.ofMinutes(Math.max(5, Math.min(minutos, 480))));
    }

    @Bean
    InvitacionService invitacionService(PlataformaRepositorio repo, PasswordEncoder encoder, LimitadorLogin limitador, PlatformTransactionManager tm) {
        return new InvitacionService(repo, encoder, limitador, new TransactionTemplate(tm));
    }

    @Bean
    PlataformaSesionFilter plataformaSesionFilter(PlataformaService servicio, SeguridadProperties props) {
        return new PlataformaSesionFilter(servicio, props.cors().origins(), props.sesion().cookie().secure());
    }

    @Bean
    com.incidesec.backend.plataforma.servicio.PlataformaWazuhService plataformaWazuhService(
            com.incidesec.backend.integraciones.repositorio.FuenteRepositorio fuentes, PlataformaRepositorio repo,
            org.springframework.transaction.PlatformTransactionManager tm) {
        return new com.incidesec.backend.plataforma.servicio.PlataformaWazuhService(fuentes, repo, new TransactionTemplate(tm));
    }

    /** Desactiva el registro automatico como filtro de servlet: solo corre dentro de la cadena de Spring Security. */
    @Bean
    org.springframework.boot.web.servlet.FilterRegistrationBean<PlataformaSesionFilter> registroFiltroPlataforma(PlataformaSesionFilter f) {
        var r = new org.springframework.boot.web.servlet.FilterRegistrationBean<>(f);
        r.setEnabled(false);
        return r;
    }

    /**
     * Bootstrap UNICO del primer SUPERADMIN (incidesec.plataforma.bootstrap.enabled=true + correo y contrasena TEMPORAL por entorno).
     * Si ya existe cualquier administrador de plataforma no hace nada. La cuenta nace PENDIENTE_MFA: no puede iniciar sesion hasta inscribir
     * TOTP y cambiar la contrasena. Nada de esto queda en Git, SQL ni documentacion.
     */
    @Bean
    @ConditionalOnProperty(prefix = "incidesec.plataforma.bootstrap", name = "enabled", havingValue = "true")
    ApplicationRunner plataformaBootstrap(PlataformaRepositorio repo, PasswordEncoder encoder, @Value("${incidesec.plataforma.bootstrap.correo:}") String correo,
            @Value("${incidesec.plataforma.bootstrap.nombre:Operador IncideSec}") String nombre,
            @Value("${incidesec.plataforma.bootstrap.password:}") String password) {
        return args -> {
            if (correo.isBlank() || !correo.contains("@")) throw new IllegalStateException("Bootstrap de plataforma: falta un correo valido.");
            if (repo.contarAdmins() > 0) {
                // Alta vencida (A1): la cuenta no se puede borrar (V6); el operador la renueva con una contrasena temporal nueva.
                if (!password.isBlank()) {
                    PoliticaPassword.validar(password, correo);
                    if (repo.renovarAltaVencida(correo.trim(), encoder.encode(password), com.incidesec.backend.plataforma.servicio.PlataformaService.VENTANA_ALTA)) {
                        repo.evento(null, "SUPERADMIN_BOOTSTRAP_RENOVADO", null, "{}");
                        log.info("Plataforma: alta vencida del SUPERADMIN inicial renovada; complete TOTP y contrasena dentro de la ventana.");
                        return;
                    }
                }
                log.info("Plataforma: ya existe un administrador de plataforma; el bootstrap no hace nada.");
                return;
            }
            PoliticaPassword.validar(password, correo);
            var id = repo.crearAdmin(correo.trim().toLowerCase(), nombre.trim(), encoder.encode(password), null);
            repo.evento(null, "SUPERADMIN_BOOTSTRAP", null, "{}");
            log.info("Plataforma: SUPERADMIN inicial creado ({}); debe inscribir TOTP y cambiar la contrasena antes de iniciar sesion.", id);
        };
    }
}
