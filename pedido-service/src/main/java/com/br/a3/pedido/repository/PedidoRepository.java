package com.br.a3.pedido.repository;

import com.br.a3.pedido.model.Pedido;
import com.google.cloud.firestore.DocumentReference;
import com.google.cloud.firestore.DocumentSnapshot;
import com.google.cloud.firestore.Firestore;
import com.google.cloud.firestore.Query;
import com.google.cloud.firestore.QueryDocumentSnapshot;
import com.google.cloud.firestore.WriteBatch;
import com.google.cloud.Timestamp;
import org.springframework.stereotype.Repository;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutionException;

@Repository
public class PedidoRepository {

    private static final String COLECAO = "pedidos";
    private final Firestore firestore;

    public PedidoRepository(Firestore firestore) {
        this.firestore = firestore;
    }

    public DocumentReference novaReferencia() {
        return firestore.collection(COLECAO).document();
    }

    public DocumentReference referencia(String id) {
        return firestore.collection(COLECAO).document(id);
    }

    public Pedido buscarPorId(String id) throws ExecutionException, InterruptedException {
        DocumentSnapshot documento = referencia(id).get().get();
        if (!documento.exists()) {
            return null;
        }
        return converter(documento);
    }

    public List<Pedido> listar(String usuarioId) throws ExecutionException, InterruptedException {
        Query consulta = firestore.collection(COLECAO);
        if (usuarioId != null) {
            consulta = consulta.whereEqualTo("usuarioId", usuarioId);
        }
        List<Pedido> pedidos = new ArrayList<>();
        for (QueryDocumentSnapshot documento : consulta.limit(100).get().get().getDocuments()) {
            pedidos.add(converter(documento));
        }
        return pedidos;
    }

    // LGPD: troca o id do usuário por "ANONIMIZADO" em todos os pedidos dele
    public int anonimizarPorUsuario(String usuarioId) throws ExecutionException, InterruptedException {
        List<QueryDocumentSnapshot> documentos = firestore.collection(COLECAO)
                .whereEqualTo("usuarioId", usuarioId).get().get().getDocuments();

        WriteBatch lote = firestore.batch();
        for (QueryDocumentSnapshot documento : documentos) {
            lote.update(documento.getReference(), "usuarioId", "ANONIMIZADO", "atualizadoEm", Timestamp.now());
        }
        lote.commit().get();
        return documentos.size();
    }

    public static Pedido converter(DocumentSnapshot documento) {
        Pedido pedido = documento.toObject(Pedido.class);
        pedido.setId(documento.getId());
        return pedido;
    }
}
