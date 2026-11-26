package com.br.a3.estoque.repository;

import com.br.a3.estoque.model.Produto;
import com.google.cloud.firestore.DocumentReference;
import com.google.cloud.firestore.DocumentSnapshot;
import com.google.cloud.firestore.Firestore;
import com.google.cloud.firestore.QueryDocumentSnapshot;
import org.springframework.stereotype.Repository;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutionException;

// Acesso à coleção "produtos" do Firestore
@Repository
public class ProdutoRepository {

    private static final String COLECAO = "produtos";
    private final Firestore firestore;

    public ProdutoRepository(Firestore firestore) {
        this.firestore = firestore;
    }

    public DocumentReference referencia(String id) {
        return firestore.collection(COLECAO).document(id);
    }

    public DocumentReference novaReferencia() {
        return firestore.collection(COLECAO).document();
    }

    public List<Produto> listarAtivos() throws ExecutionException, InterruptedException {
        List<Produto> produtos = new ArrayList<>();
        List<QueryDocumentSnapshot> documentos = firestore.collection(COLECAO)
                .whereEqualTo("ativo", true)
                .limit(200)
                .get().get().getDocuments();

        for (QueryDocumentSnapshot documento : documentos) {
            produtos.add(converter(documento));
        }
        return produtos;
    }

    public Produto buscarPorId(String id) throws ExecutionException, InterruptedException {
        DocumentSnapshot documento = referencia(id).get().get();
        if (!documento.exists()) {
            return null;
        }
        return converter(documento);
    }

    public void salvar(Produto produto) throws ExecutionException, InterruptedException {
        referencia(produto.getId()).set(produto).get();
    }

    public static Produto converter(DocumentSnapshot documento) {
        Produto produto = documento.toObject(Produto.class);
        produto.setId(documento.getId());
        return produto;
    }
}
