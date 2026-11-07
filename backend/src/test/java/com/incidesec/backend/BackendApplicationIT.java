package com.incidesec.backend;

import org.junit.jupiter.api.Test;

import com.incidesec.backend.seguridad.IntegracionBase;

/** Integracion: arranca el contexto contra Incidesec_test con ddl-auto=validate (GuardiaBdPruebas aborta si la BD es otra). */
class BackendApplicationIT extends IntegracionBase {

	@Test
	void contextLoadsYElEsquemaValida() {
	}

}
