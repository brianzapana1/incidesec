package com.incidesec.backend.integraciones.servicio;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.Test;
import org.springframework.boot.DefaultApplicationArguments;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

/** P-BD-10: el recifrado solo corre si el operador lo pide, y nunca sin clave maestra. Sin base de datos ni claves reales. */
class RecifradoRunnerTest {

    private static final String BANDERA = "incidesec.integraciones.credenciales.recifrar.enabled=true";

    @Test
    void conClaveDisponibleRecifraUnaSolaVez() {
        CredencialSalienteService s = mock(CredencialSalienteService.class);
        when(s.disponible()).thenReturn(true);
        when(s.recifrarPendientes()).thenReturn(3);
        new RecifradoRunner(s).run(new DefaultApplicationArguments());
        verify(s, times(1)).recifrarPendientes();
    }

    @Test
    void sinClaveMaestraNoTocaNada() {
        CredencialSalienteService s = mock(CredencialSalienteService.class);
        when(s.disponible()).thenReturn(false);
        new RecifradoRunner(s).run(new DefaultApplicationArguments());
        verify(s, never()).recifrarPendientes();
    }

    @Test
    void apagadoPorDefectoYEncendidoSoloConLaBandera() {
        var base = new ApplicationContextRunner().withBean(CredencialSalienteService.class, () -> mock(CredencialSalienteService.class))
                .withUserConfiguration(RecifradoRunner.class);
        base.run(ctx -> assertEquals(0, ctx.getBeansOfType(RecifradoRunner.class).size(), "sin bandera no existe el runner"));
        base.withPropertyValues("incidesec.integraciones.credenciales.recifrar.enabled=false")
                .run(ctx -> assertEquals(0, ctx.getBeansOfType(RecifradoRunner.class).size()));
        base.withPropertyValues(BANDERA).run(ctx -> assertEquals(1, ctx.getBeansOfType(RecifradoRunner.class).size()));
    }
}
