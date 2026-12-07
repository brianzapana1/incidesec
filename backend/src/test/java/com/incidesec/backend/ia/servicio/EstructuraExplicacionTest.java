package com.incidesec.backend.ia.servicio;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;

import com.incidesec.backend.ia.servicio.ExplicacionContextualService.Campo;
import com.incidesec.backend.ia.servicio.ExplicacionContextualService.Estructura;

/** El esqueleto de Nexo contextual (S91): titulos y orden los pone el servidor; el modelo solo redacta cada explicacion tras un marcador numerado. Sin Spring ni Ollama. */
class EstructuraExplicacionTest {

    private static final List<Campo> CAMPOS = List.of(new Campo("SPF", "NONE"), new Campo("Fase", "FILTRADO"), new Campo("Estado de relay", "NO_APLICA"));

    @Test
    void conservaOrdenValoresYResumenAunqueLosMarcadoresLleguenPartidos() {
        List<String> vivo = new ArrayList<>();
        Estructura e = new Estructura(CAMPOS, false, vivo::add);
        e.texto("@@1 Explica SPF. ");
        e.texto("@@");   // el marcador llega partido entre fragmentos
        e.texto("2 Explica fase. @@3");
        e.texto(" Explica relay. @@R Resumen final.");
        String t = e.cerrar();
        assertThat(t).contains("**SPF — NONE**", "**Fase — FILTRADO**", "**Estado de relay — NO_APLICA**", "**En resumen**", "Explica SPF.", "Explica fase.", "Explica relay.", "Resumen final.");
        assertThat(t.indexOf("**SPF")).isLessThan(t.indexOf("Explica SPF."));
        assertThat(t.indexOf("Explica SPF.")).isLessThan(t.indexOf("**Fase"));
        assertThat(t.indexOf("Explica fase.")).isLessThan(t.indexOf("**Estado de relay"));
        assertThat(t.indexOf("Explica relay.")).isLessThan(t.indexOf("**En resumen**"));
        assertThat(String.join("", vivo).strip()).isEqualTo(t); // lo mostrado en vivo coincide con el texto final
        assertThat(t).doesNotContain("@@");
    }

    @Test
    void textoAntesDelPrimerMarcadorSeDescartaYUnaExplicacionNuncaQuedaBajoElTituloDeOtroCampo() {
        Estructura e = new Estructura(CAMPOS, false, s -> { });
        e.texto("SPF = NONE\n@@1 Esta es SPF. @@2 Esta es fase. @@3 Esta es relay. @@R Cierre.");
        String t = e.cerrar();
        assertThat(t).doesNotContain("SPF = NONE");
        assertThat(t.indexOf("Esta es SPF.")).isBetween(t.indexOf("**SPF"), t.indexOf("**Fase"));
        assertThat(t.indexOf("Esta es fase.")).isBetween(t.indexOf("**Fase"), t.indexOf("**Estado de relay"));
        assertThat(t.indexOf("Esta es relay.")).isBetween(t.indexOf("**Estado de relay"), t.indexOf("**En resumen**"));
    }

    @Test
    void siElModeloOmiteCamposSeRotulanSinInventarTexto() {
        Estructura e = new Estructura(CAMPOS, false, s -> { });
        e.texto("@@1 Solo SPF. @@3 Solo relay.");
        String t = e.cerrar();
        assertThat(t).contains("Solo SPF.", "**Fase — FILTRADO**", "Solo relay.", "No se genero el resumen.");
        assertThat(t.split("No se genero una explicacion para este campo.", -1)).hasSize(2); // solo Fase
        assertThat(t.indexOf("Solo SPF.")).isLessThan(t.indexOf("**Fase"));
        assertThat(t.indexOf("**Fase")).isLessThan(t.indexOf("Solo relay."));
    }

    @Test
    void unModeloQueNoEscribeNadaDejaTodosLosCamposYUnoQueNoUsaMarcadoresMuestraSuTextoBajoElPrimero() {
        Estructura vacio = new Estructura(CAMPOS, true, s -> { });
        assertThat(vacio.cerrar()).contains("**SPF — NONE**", "**Fase — FILTRADO**", "**In short**", "No summary was generated.");
        Estructura sinMarcas = new Estructura(CAMPOS, false, s -> { });
        sinMarcas.texto("Texto libre sin marcadores.");
        String t = sinMarcas.cerrar();
        assertThat(t.indexOf("Texto libre sin marcadores.")).isBetween(t.indexOf("**SPF"), t.indexOf("**Fase"));
    }

    @Test
    void marcadoresRepetidosHaciaAtrasOFueraDeRangoSeIgnoran() {
        Estructura e = new Estructura(CAMPOS, false, s -> { });
        e.texto("@@1 a @@2 b @@1 c @@99 d @@R e @@2 f @@R g");
        String t = e.cerrar();
        assertThat(t.split("\\*\\*En resumen\\*\\*", -1)).hasSize(2);
        assertThat(t).doesNotContain("@@");
    }

    @Test
    void tituloSinValorOConFormatoDeMarkdownQuedaEnUnaLineaSegura() {
        assertThat(ExplicacionContextualService.titulo(new Campo("Severidad técnica", null), false)).isEqualTo("**Severidad técnica — sin dato**");
        assertThat(ExplicacionContextualService.titulo(new Campo("Severity", ""), true)).isEqualTo("**Severity — no data**");
        assertThat(ExplicacionContextualService.titulo(new Campo("Estado de relay", "NO_APLICA"), false)).isEqualTo("**Estado de relay — NO_APLICA**"); // el guion bajo se conserva
        String t = ExplicacionContextualService.titulo(new Campo("Asunto", "**Hola**\n[x](http://a) `b` <i>"), false);
        assertThat(t).startsWith("**Asunto — ").endsWith("**").doesNotContain("\n").doesNotContain("`").doesNotContain("[").doesNotContain("<");
        assertThat(ExplicacionContextualService.titulo(new Campo("X", "a".repeat(500)), false).length()).isLessThan(150);
    }
}
