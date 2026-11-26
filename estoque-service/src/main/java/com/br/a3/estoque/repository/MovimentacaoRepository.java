package com.br.a3.estoque.repository;

import com.br.a3.estoque.model.Movimentacao;
import com.google.cloud.firestore.Firestore;
import com.google.cloud.firestore.QueryDocumentSnapshot;
import com.google.cloud.firestore.Transaction;
import org.springframework.stereotype.Repository;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutionException;

@Repository
public class MovimentacaoRepository {

    private static final String COLECAO = "movimentacoes";
    private final Firestore firestore;

    public MovimentacaoRepository(Firestore firestore) {
        this.firestore = firestore;
    }

    // grava dentro da transação recebida (salva junto com a alteração do estoque)
    public void salvar(Transaction transacao, Movimentacao movimentacao) {
        transacao.create(firestore.collection(COLECAO).document(), movimentacao);
    }

    public List<Movimentacao> listarPorProduto(String produtoId) throws ExecutionException, InterruptedException {
        List<Movimentacao> lista = new ArrayList<>();
        List<QueryDocumentSnapshot> documentos = firestore.collection(COLECAO)
                .whereEqualTo("produtoId", produtoId)
                .limit(100)
                .get().get().getDocuments();

        for (QueryDocumentSnapshot documento : documentos) {
            lista.add(documento.toObject(Movimentacao.class));
        }
        return lista;
    }
}
