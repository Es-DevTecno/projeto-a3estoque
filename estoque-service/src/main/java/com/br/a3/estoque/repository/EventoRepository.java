package com.br.a3.estoque.repository;

import com.br.a3.estoque.model.Evento;
import com.google.cloud.firestore.Firestore;
import com.google.cloud.firestore.Transaction;
import org.springframework.stereotype.Repository;

// Mensageria via banco: o evento é salvo NA MESMA transação da alteração.
// Se a transação falhar, o evento também não é salvo (nunca fica um sem o outro).
@Repository
public class EventoRepository {

    private static final String COLECAO = "eventos";
    private final Firestore firestore;

    public EventoRepository(Firestore firestore) {
        this.firestore = firestore;
    }

    public void salvar(Transaction transacao, Evento evento) {
        transacao.create(firestore.collection(COLECAO).document(), evento);
    }
}
