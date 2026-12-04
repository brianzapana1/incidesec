package com.incidesec.backend.integraciones.config;

import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyStore;
import java.time.Clock;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLSocketFactory;
import javax.net.ssl.TrustManagerFactory;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import com.incidesec.backend.agentes.repositorio.AgenteRepositorio;
import com.incidesec.backend.integraciones.repositorio.FuenteRepositorio;
import com.incidesec.backend.integraciones.repositorio.IngestaRepositorio;
import com.incidesec.backend.integraciones.repositorio.CredencialSalienteRepositorio;
import com.incidesec.backend.integraciones.servicio.AsignacionesWazuh;
import com.incidesec.backend.integraciones.servicio.CifradoCredenciales;
import com.incidesec.backend.integraciones.servicio.CredencialSalienteService;
import com.incidesec.backend.integraciones.servicio.ClienteHttpsFijado;
import com.incidesec.backend.integraciones.servicio.DestinoSaliente;
import com.incidesec.backend.integraciones.servicio.IngestaService;
import com.incidesec.backend.integraciones.servicio.VinculacionWazuh;
import com.incidesec.backend.integraciones.servicio.WazuhPullService;
import com.incidesec.backend.seguridad.servicio.AuditoriaService;
import com.incidesec.backend.seguridad.servicio.PoliticaAutenticacionService;

/**
 * Conexiones salientes (cliente PULL de Wazuh). Apagado por defecto (incidesec.integraciones.wazuh.pull-habilitado=false). Los puertos
 * permitidos y los recursos confiables internos (host:puerto[=ip fijada]) son configuracion del OPERADOR, nunca de un usuario. Confianza TLS: la del
 * JDK o un almacen PKCS12 propio (la CA del laboratorio Wazuh); jamas trust-all. Con el cliente habilitado, un almacen ilegible aborta el arranque.
 */
@Configuration
public class WazuhPullConfig {

    @Bean
    DestinoSaliente destinoSaliente(@Value("${incidesec.integraciones.salientes.puertos:443,9200,55000}") List<Integer> puertos,
            @Value("${incidesec.integraciones.salientes.confiables:}") List<String> confiables,
            @Value("${incidesec.integraciones.salientes.loopback-administrado:}") List<String> loopbackAdministrado) {
        Set<DestinoSaliente.Confiable> c = new HashSet<>();
        for (String hp : confiables) {
            if (!hp.isBlank()) c.add(DestinoSaliente.Confiable.de(hp));
        }
        Set<String> lb = new HashSet<>();
        for (String par : loopbackAdministrado) {
            if (!par.isBlank()) lb.add(par);
        }
        return new DestinoSaliente(Set.copyOf(puertos), c, DestinoSaliente::resolutorSistema, lb);
    }

    /** Asignacion de agentes del operador; una contradiccion (un agente en dos organizaciones) aborta el arranque. */
    @Bean
    AsignacionesWazuh asignacionesWazuh(@Value("${incidesec.integraciones.wazuh.asignaciones:}") String config) {
        return new AsignacionesWazuh(config);
    }

    @Bean
    VinculacionWazuh vinculacionWazuh(FuenteRepositorio fuentes, AsignacionesWazuh asignaciones) {
        return new VinculacionWazuh(fuentes, asignaciones);
    }

    /** Clave maestra de credenciales salientes (V7): fuera de la base y del repositorio. Sin clave, el registro desde la interfaz responde 503. */
    @Bean
    CifradoCredenciales cifradoCredenciales(@Value("${incidesec.integraciones.credenciales.clave:}") String clave,
            @Value("${incidesec.integraciones.credenciales.clave-archivo:}") String archivo,
            @Value("${incidesec.integraciones.credenciales.claves-anteriores:}") String anteriores) throws java.io.IOException {
        String k = clave;
        if ((k == null || k.isBlank()) && archivo != null && !archivo.isBlank()) k = Files.readString(Path.of(archivo)).strip();
        return new CifradoCredenciales(k, anteriores);
    }

    @Bean
    CredencialSalienteService credencialSalienteService(CredencialSalienteRepositorio repo, FuenteRepositorio fuentes, CifradoCredenciales cifrado,
            AuditoriaService auditoria, PoliticaAutenticacionService politicas) {
        return new CredencialSalienteService(repo, fuentes, cifrado, auditoria, politicas);
    }

    @Bean
    WazuhPullService wazuhPullService(@Value("${incidesec.integraciones.wazuh.pull-habilitado:false}") boolean habilitado,
            @Value("${incidesec.integraciones.wazuh.truststore:}") String almacen,
            @Value("${incidesec.integraciones.wazuh.truststore-password:}") String claveAlmacen, FuenteRepositorio fuentes, IngestaRepositorio repo,
            IngestaService ingesta, AgenteRepositorio agentes, AuditoriaService auditoria, DestinoSaliente destinos, VinculacionWazuh vinculacion, CredencialSalienteService credenciales)
            throws Exception {
        SSLSocketFactory tls = habilitado ? fabricaTls(almacen, claveAlmacen) : null;
        ClienteHttpsFijado http = tls == null ? null : new ClienteHttpsFijado(tls, 2 * 1024 * 1024, 5_000, 15_000, 30_000);
        return new WazuhPullService(habilitado, fuentes, repo, ingesta, agentes, auditoria, destinos, http, System::getenv, Clock.systemUTC(), vinculacion, credenciales);
    }

    static SSLSocketFactory fabricaTls(String almacen, String clave) throws Exception {
        if (almacen == null || almacen.isBlank()) return SSLContext.getDefault().getSocketFactory();
        KeyStore ks = KeyStore.getInstance("PKCS12");
        try (InputStream in = Files.newInputStream(Path.of(almacen))) {
            ks.load(in, clave == null ? new char[0] : clave.toCharArray());
        }
        TrustManagerFactory tmf = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
        tmf.init(ks);
        SSLContext ctx = SSLContext.getInstance("TLS");
        ctx.init(null, tmf.getTrustManagers(), null);
        return ctx.getSocketFactory();
    }
}
