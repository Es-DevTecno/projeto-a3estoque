package com.br.a3.gateway.filter;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LimiteRequisicoesTest {

    @Test
    void passaDoLimiteEhBarrado() {
        LimiteRequisicoes limite = new LimiteRequisicoes();
        for (int i = 0; i < 20; i++) {
            assertTrue(limite.permitir("1.2.3.4-login", 20));
        }
        assertFalse(limite.permitir("1.2.3.4-login", 20));
    }

    @Test
    void cadaIpTemSeuContador() {
        LimiteRequisicoes limite = new LimiteRequisicoes();
        for (int i = 0; i < 3; i++) {
            limite.permitir("1.1.1.1", 3);
        }
        assertFalse(limite.permitir("1.1.1.1", 3));
        assertTrue(limite.permitir("2.2.2.2", 3));
    }
}
