package com.br.a3.worker.config;

import com.google.auth.oauth2.GoogleCredentials;
import com.google.cloud.firestore.Firestore;
import com.google.cloud.firestore.FirestoreOptions;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.io.FileInputStream;
import java.io.IOException;

// O worker conecta nos 3 bancos, mas só mexe na coleção "eventos" de cada um.
// Ele não lê nem altera produtos, pedidos ou usuários: para isso chama a API do serviço dono.
@Configuration
public class FirebaseConfig {

    @Value("${a3.emulador:}")
    private String emulador;

    @Bean
    public Firestore firestoreAuth(@Value("${a3.fontes.auth.project-id}") String projectId,
                                   @Value("${a3.fontes.auth.credenciais:}") String credenciais) throws IOException {
        return criar(projectId, credenciais);
    }

    @Bean
    public Firestore firestoreEstoque(@Value("${a3.fontes.estoque.project-id}") String projectId,
                                      @Value("${a3.fontes.estoque.credenciais:}") String credenciais) throws IOException {
        return criar(projectId, credenciais);
    }

    @Bean
    public Firestore firestorePedidos(@Value("${a3.fontes.pedidos.project-id}") String projectId,
                                      @Value("${a3.fontes.pedidos.credenciais:}") String credenciais) throws IOException {
        return criar(projectId, credenciais);
    }

    private Firestore criar(String projectId, String credenciais) throws IOException {
        FirestoreOptions.Builder builder = FirestoreOptions.newBuilder();
        builder.setProjectId(projectId);
        if (!emulador.isEmpty()) {
            builder.setEmulatorHost(emulador);
        } else if (!credenciais.isEmpty()) {
            builder.setCredentials(GoogleCredentials.fromStream(new FileInputStream(credenciais)));
        } else {
            builder.setCredentials(GoogleCredentials.getApplicationDefault());
        }
        return builder.build().getService();
    }
}
