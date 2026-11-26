package com.br.a3.estoque.config;

import com.google.auth.oauth2.GoogleCredentials;
import com.google.cloud.firestore.Firestore;
import com.google.cloud.firestore.FirestoreOptions;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.io.FileInputStream;
import java.io.IOException;

// Conexão com o Firestore do projeto a3-estoque (cada serviço tem o seu banco)
@Configuration
public class FirebaseConfig {

    @Value("${a3.firebase.project-id}")
    private String projectId;

    // caminho do JSON da conta de serviço (fica fora do Git)
    @Value("${a3.firebase.credenciais:}")
    private String credenciais;

    // usado só nos testes com o Firebase Emulator
    @Value("${a3.firebase.emulador:}")
    private String emulador;

    @Bean
    public Firestore firestore() throws IOException {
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
