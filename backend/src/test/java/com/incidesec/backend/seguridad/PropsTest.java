package com.incidesec.backend.seguridad;

import java.util.List;

import com.incidesec.backend.seguridad.config.SeguridadProperties;
import com.incidesec.backend.seguridad.config.SeguridadProperties.Bootstrap;
import com.incidesec.backend.seguridad.config.SeguridadProperties.Cors;
import com.incidesec.backend.seguridad.config.SeguridadProperties.Jwt;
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
        return props(null, 480, ventanaMinutos, maxClaves, 1800);
    }

    public static SeguridadProperties props(String jwtSecret, long ttlMinutos, long ventanaMinutos, int maxClaves,
            long inactividadSegundos) {
        return new SeguridadProperties(new Jwt(jwtSecret, null, ttlMinutos), new Sesion(inactividadSegundos, false, 30),
                new Cors(List.of()), new Login(5, 20, ventanaMinutos, maxClaves, 30, 100),
                new Mfa(true, "c2VjcmV0by1tZmEtZGUtcHJ1ZWJhcy1zaW4tdXNvLXJlYWw=", 10, 5, 3, 0, "noreply@test.local"),
                new Bootstrap(false, null, null, null, null, null, null), 4);
    }
}
