package com.br.a3.auth.config;

import com.google.auth.oauth2.AccessToken;
import com.google.auth.oauth2.GoogleCredentials;
import com.google.cloud.firestore.Firestore;
import com.google.cloud.firestore.FirestoreOptions;
import com.google.firebase.FirebaseApp;
import com.google.firebase.FirebaseOptions;
import com.google.firebase.auth.FirebaseAuth;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.io.FileInputStream;
import java.io.IOException;
import java.util.Date;

// Firebase do projeto a3-auth: Authentication (login) + Firestore (perfil dos usuários)
@Configuration
public class FirebaseConfig {

    @Value("${a3.firebase.project-id}")
    private String projectId;

    @Value("${a3.firebase.credenciais:}")
    private String credenciais;

    @Value("${a3.firebase.emulador:}")
    private String emulador;

    @Bean
    public FirebaseAuth firebaseAuth() throws IOException {
        FirebaseOptions options = FirebaseOptions.builder()
                .setProjectId(projectId)
                .setCredentials(credenciais())
                .build();

        FirebaseApp app;
        if (FirebaseApp.getApps().isEmpty()) {
            app = FirebaseApp.initializeApp(options);
        } else {
            app = FirebaseApp.getInstance();
        }
        return FirebaseAuth.getInstance(app);
    }

    @Bean
    public Firestore firestore() throws IOException {
        FirestoreOptions.Builder builder = FirestoreOptions.newBuilder();
        builder.setProjectId(projectId);
        if (!emulador.isEmpty()) {
            builder.setEmulatorHost(emulador);
        } else {
            builder.setCredentials(credenciais());
        }
        return builder.build().getService();
    }

    private GoogleCredentials credenciais() throws IOException {
        // no emulador não precisa de credencial de verdade
        if (System.getenv("FIREBASE_AUTH_EMULATOR_HOST") != null) {
            return GoogleCredentials.create(new AccessToken("emulador", new Date(Long.MAX_VALUE)));
        }
        if (!credenciais.isEmpty()) {
            return GoogleCredentials.fromStream(new FileInputStream(credenciais));
        }
        return GoogleCredentials.getApplicationDefault();
    }
}
