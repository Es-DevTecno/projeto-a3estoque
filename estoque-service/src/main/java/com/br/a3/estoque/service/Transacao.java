package com.br.a3.estoque.service;

import com.google.api.core.ApiFuture;

import java.util.concurrent.ExecutionException;

// O Firestore embrulha as exceções da transação numa ExecutionException.
// Aqui a gente desembrulha para o GlobalExceptionHandler receber a exceção original
// (ex.: EstoqueInsuficienteException vira 409 e não 500).
public class Transacao {

    public static <T> T executar(ApiFuture<T> futuro) throws InterruptedException {
        try {
            return futuro.get();
        } catch (ExecutionException e) {
            if (e.getCause() instanceof RuntimeException) {
                throw (RuntimeException) e.getCause();
            }
            throw new RuntimeException(e.getCause());
        }
    }
}
