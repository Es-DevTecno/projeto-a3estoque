package com.br.a3.auth.service;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TentativasLoginServiceTest {

    @Test
    void quatroFalhasAindaNaoBloqueiam() {
        TentativasLoginService tentativas = new TentativasLoginService();
        for (int i = 0; i < 4; i++) {
            tentativas.registrarFalha("ana@a3.com");
        }
        assertFalse(tentativas.estaBloqueado("ana@a3.com"));
    }

    @Test
    void cincoFalhasBloqueiamSoAqueleEmail() {
        TentativasLoginService tentativas = new TentativasLoginService();
        for (int i = 0; i < 5; i++) {
            tentativas.registrarFalha("ana@a3.com");
        }
        assertTrue(tentativas.estaBloqueado("ana@a3.com"));
        assertFalse(tentativas.estaBloqueado("bia@a3.com"));
    }

    @Test
    void loginCertoZeraAsFalhas() {
        TentativasLoginService tentativas = new TentativasLoginService();
        for (int i = 0; i < 4; i++) {
            tentativas.registrarFalha("ana@a3.com");
        }
        tentativas.registrarSucesso("ana@a3.com");
        tentativas.registrarFalha("ana@a3.com");
        assertFalse(tentativas.estaBloqueado("ana@a3.com"));
    }
}
