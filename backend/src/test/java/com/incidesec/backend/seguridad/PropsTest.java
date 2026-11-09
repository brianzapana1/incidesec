package com.incidesec.backend.seguridad;

import java.util.List;

import com.incidesec.backend.seguridad.config.SeguridadProperties;
import com.incidesec.backend.seguridad.config.SeguridadProperties.Bootstrap;
import com.incidesec.backend.seguridad.config.SeguridadProperties.Cookie;
import com.incidesec.backend.seguridad.config.SeguridadProperties.Cors;
import com.incidesec.backend.seguridad.config.SeguridadProperties.Login;
import com.incidesec.backend.seguridad.config.SeguridadProperties.Mfa;
import com.incidesec.backend.seguridad.config.SeguridadProperties.Sesion;

/** Fabrica de propiedades para pruebas unitarias (sin contexto Spring). */
public final class PropsTest {

    private PropsTest() {
    }

    public static SeguridadProperties props() {
        return props(15, 10000);
    }

    public static SeguridadProperties props(long ventanaMinutos, int maxClaves) {
        return props(480, ventanaMinutos, maxClaves, 1800);
    }

    public static SeguridadProperties props(long ttlMinutos, long ventanaMinutos, int maxClaves, long inactividadSegundos) {
        return props(new Sesion(inactividadSegundos, false, 30, ttlMinutos, false, false, new Cookie(true, null)), List.of(),
                ventanaMinutos, maxClaves);
    }

    /** Sesion y origenes CORS a medida (pruebas de configuracion de la cookie y de Origin). */
    public static SeguridadProperties props(Sesion sesion, List<String> origenes) {
        return props(sesion, origenes, 15, 10000);
    }

    private static SeguridadProperties props(Sesion sesion, List<String> origenes, long ventanaMinutos, int maxClaves) {
        return new SeguridadProperties(sesion, new Cors(origenes), new Login(5, 100, ventanaMinutos, maxClaves, 30, 100),
                new Mfa("c2VjcmV0by1tZmEtZGUtcHJ1ZWJhcy1zaW4tdXNvLXJlYWw=", null, 10, 5, 3, 0, "noreply@test.local", 100),
                new Bootstrap(false, null, null, null, null, null, null), 4);
    }
}
