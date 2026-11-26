package com.br.a3.auth.repository;

import com.br.a3.auth.model.Usuario;
import com.google.cloud.firestore.DocumentReference;
import com.google.cloud.firestore.DocumentSnapshot;
import com.google.cloud.firestore.Firestore;
import org.springframework.stereotype.Repository;

import java.util.concurrent.ExecutionException;

@Repository
public class UsuarioRepository {

    private static final String COLECAO = "usuarios";
    private final Firestore firestore;

    public UsuarioRepository(Firestore firestore) {
        this.firestore = firestore;
    }

    // o id do documento é o mesmo id (uid) do Firebase Authentication
    public DocumentReference referencia(String id) {
        return firestore.collection(COLECAO).document(id);
    }

    public Usuario buscarPorId(String id) throws ExecutionException, InterruptedException {
        DocumentSnapshot documento = referencia(id).get().get();
        if (!documento.exists()) {
            return null;
        }
        Usuario usuario = documento.toObject(Usuario.class);
        usuario.setId(documento.getId());
        return usuario;
    }
}
