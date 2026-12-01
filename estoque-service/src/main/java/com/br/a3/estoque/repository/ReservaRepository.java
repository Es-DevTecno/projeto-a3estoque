package com.br.a3.estoque.repository;

import com.google.cloud.firestore.DocumentReference;
import com.google.cloud.firestore.Firestore;
import org.springframework.stereotype.Repository;

@Repository
public class ReservaRepository {

    private static final String COLECAO = "reservas";
    private final Firestore firestore;

    public ReservaRepository(Firestore firestore) {
        this.firestore = firestore;
    }

    // o id da reserva é o id do pedido: assim o mesmo pedido nunca é reservado duas vezes
    public DocumentReference referencia(String pedidoId) {
        return firestore.collection(COLECAO).document(pedidoId);
    }
}
