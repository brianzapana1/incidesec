package com.incidesec.backend;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.ContextConfiguration;

/** Integracion: arranca el contexto contra Incidesec_test (GuardiaBdPruebas aborta si la BD es otra). */
@Tag("integration")
@SpringBootTest
@ActiveProfiles("test")
@ContextConfiguration(initializers = GuardiaBdPruebas.class)
class BackendApplicationIT {

	@Test
	void contextLoads() {
	}

}
