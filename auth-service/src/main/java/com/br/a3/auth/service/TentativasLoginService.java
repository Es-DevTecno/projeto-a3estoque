package com.br.a3.auth.service;

import org.springframework.stereotype.Service;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

// Proteção contra força bruta: 5 senhas erradas seguidas bloqueiam o e-mail por 15 minutos.
// Obs.: o contador fica na memória de cada cópia do serviço. Com muitas cópias o ideal seria Redis.
@Service
public class TentativasLoginService {

    private static final int MAXIMO = 5;
    private static final long BLOQUEIO_MS = 15 * 60 * 1000;

    private final Map<String, Integer> falhas = new ConcurrentHashMap<>();
    private final Map<String, Long> bloqueadoAte = new ConcurrentHashMap<>();

    public boolean estaBloqueado(String email) {
        Long ate = bloqueadoAte.get(email);
        if (ate == null) {
            return false;
        }
        if (System.currentTimeMillis() > ate) {
            bloqueadoAte.remove(email);
            falhas.remove(email);
            return false;
        }
        return true;
    }

    public void registrarFalha(String email) {
        int total = falhas.getOrDefault(email, 0) + 1;
        falhas.put(email, total);
        if (total >= MAXIMO) {
            bloqueadoAte.put(email, System.currentTimeMillis() + BLOQUEIO_MS);
        }
    }

    public void registrarSucesso(String email) {
        falhas.remove(email);
        bloqueadoAte.remove(email);
    }
}
