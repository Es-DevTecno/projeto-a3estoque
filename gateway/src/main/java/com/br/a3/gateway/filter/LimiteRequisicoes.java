package com.br.a3.gateway.filter;

import org.springframework.stereotype.Component;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

// Conta quantas requisições cada IP fez no minuto atual.
// Obs.: cada cópia do gateway tem o seu contador. Com várias cópias o ideal é Redis.
@Component
public class LimiteRequisicoes {

    private final Map<String, Integer> contador = new ConcurrentHashMap<>();
    private long minutoAtual = 0;

    public synchronized boolean permitir(String chave, int limitePorMinuto) {
        long minuto = System.currentTimeMillis() / 60000;
        if (minuto != minutoAtual) {
            // virou o minuto: zera tudo
            contador.clear();
            minutoAtual = minuto;
        }
        int total = contador.getOrDefault(chave, 0) + 1;
        contador.put(chave, total);
        return total <= limitePorMinuto;
    }
}
