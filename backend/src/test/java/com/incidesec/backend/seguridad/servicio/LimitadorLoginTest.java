package com.incidesec.backend.seguridad.servicio;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.Test;

import com.incidesec.backend.seguridad.PropsTest;
import com.incidesec.backend.seguridad.servicio.LimitadorLogin.Cupo;

class LimitadorLoginTest {

    @Test
    void concedeHastaElMaximoYBloqueaDespues() {
        LimitadorLogin l = new LimitadorLogin(PropsTest.props(15, 100));
        for (int i = 0; i < 5; i++) assertEquals(0, l.reservar("k", 5));
        assertTrue(l.reservar("k", 5) > 0);
        assertTrue(l.reservar("k", 5) > 0);
        assertEquals(0, l.reservar("otra", 5));
    }

    @Test
    void reiniciarYLiberarDevuelvenCupo() {
        LimitadorLogin l = new LimitadorLogin(PropsTest.props(15, 100));
        for (int i = 0; i < 5; i++) l.reservar("k", 5);
        l.reiniciar("k");
        assertEquals(0, l.reservar("k", 5));

        for (int i = 0; i < 4; i++) l.reservar("ip", 5); // 4 usados
        l.liberar("ip");                                  // 3 usados
        assertEquals(0, l.reservar("ip", 5));             // 4
        assertEquals(0, l.reservar("ip", 5));             // 5
        assertTrue(l.reservar("ip", 5) > 0);
        l.liberar("inexistente");                         // no falla
    }

    @Test
    void laVentanaExpiradaYaNoBloquea() {
        LimitadorLogin l = new LimitadorLogin(PropsTest.props(0, 100)); // ventana de 0 minutos: toda ventana esta vencida
        for (int i = 0; i < 10; i++) assertEquals(0, l.reservar("k", 5));
    }

    @Test
    void reservarTodosEsAtomicoYUnBloqueoNoConsumeNingunCupo() {
        LimitadorLogin l = new LimitadorLogin(PropsTest.props(15, 100));
        List<Cupo> cupos = List.of(new Cupo("ip", 20), new Cupo("cuenta-ip", 2), new Cupo("cuenta", 30));
        assertEquals(0, l.reservarTodos(cupos));
        assertEquals(0, l.reservarTodos(cupos));
        assertTrue(l.reservarTodos(cupos) > 0); // "cuenta-ip" agotada
        // El rechazo devolvio los cupos de "ip" y "cuenta": solo se consumieron las 2 reservas validas.
        assertEquals(18, cuposRestantes(l, "ip", 20));
        assertEquals(28, cuposRestantes(l, "cuenta", 30));
    }

    private static int cuposRestantes(LimitadorLogin l, String clave, int maximo) {
        int n = 0;
        while (l.reservar(clave, maximo) == 0) n++;
        return n;
    }

    @Test
    void otroOrigenNoQuedaBloqueadoPorLosFallosDeUnaIp() {
        LimitadorLogin l = new LimitadorLogin(PropsTest.props(15, 100));
        for (int i = 0; i < 5; i++) assertEquals(0, l.reservarTodos(List.of(new Cupo("ipA", 20), new Cupo("cuenta|ipA", 5), new Cupo("cuenta", 30))));
        assertTrue(l.reservarTodos(List.of(new Cupo("ipA", 20), new Cupo("cuenta|ipA", 5), new Cupo("cuenta", 30))) > 0);
        // La victima entra desde otra IP: sus cupos (ipB, cuenta|ipB) estan intactos.
        assertEquals(0, l.reservarTodos(List.of(new Cupo("ipB", 20), new Cupo("cuenta|ipB", 5), new Cupo("cuenta", 30))));
    }

    @Test
    void elTopeGlobalDeLaCuentaFrenaUnAtaqueDistribuidoDesdeMuchasIp() {
        LimitadorLogin l = new LimitadorLogin(PropsTest.props(15, 1000));
        int concedidos = 0;
        for (int ip = 0; ip < 100; ip++) {
            if (l.reservarTodos(List.of(new Cupo("ip" + ip, 20), new Cupo("cuenta|ip" + ip, 5), new Cupo("cuenta", 30))) == 0) concedidos++;
        }
        assertEquals(30, concedidos);
    }

    @Test
    void elTamanoNuncaSuperaElTope() {
        LimitadorLogin l = new LimitadorLogin(PropsTest.props(15, 3));
        for (int i = 0; i < 50; i++) l.reservar("clave-" + i, 5);
        assertTrue(l.tamano() <= 3, "tamano=" + l.tamano());
    }

    @Test
    void alLlenarseDescartaLaVentanaDeMenosIntentosYConservaLasCercanasAlBloqueo() {
        LimitadorLogin l = new LimitadorLogin(PropsTest.props(15, 3));
        for (int i = 0; i < 4; i++) l.reservar("victima", 5);          // 4 de 5 intentos
        l.reservar("ruido-1", 5);
        l.reservar("ruido-2", 5);
        for (int i = 0; i < 20; i++) l.reservar("inundacion-" + i, 5); // intenta desalojar a la victima
        assertEquals(0, l.reservar("victima", 5));                     // 5.o intento: conserva su contador
        assertTrue(l.reservar("victima", 5) > 0, "el contador de la victima debia seguir vigente");
    }

    @Test
    void bajoConcurrenciaNuncaSeConcedeMasDelMaximo() throws Exception {
        LimitadorLogin l = new LimitadorLogin(PropsTest.props(15, 100));
        int hilos = 32, porHilo = 50;
        AtomicInteger concedidos = new AtomicInteger();
        ExecutorService pool = Executors.newFixedThreadPool(hilos);
        List<Future<?>> fs = new ArrayList<>();
        for (int h = 0; h < hilos; h++) {
            fs.add(pool.submit(() -> {
                for (int i = 0; i < porHilo; i++) if (l.reservar("compartida", 5) == 0) concedidos.incrementAndGet();
            }));
        }
        for (Future<?> f : fs) f.get();
        pool.shutdown();
        assertEquals(5, concedidos.get());
    }
}
