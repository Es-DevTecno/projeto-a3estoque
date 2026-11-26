package com.br.a3.gateway.config;

import com.google.auth.oauth2.AccessToken;
import com.google.auth.oauth2.GoogleCredentials;
import com.google.firebase.FirebaseApp;
import com.google.firebase.FirebaseOptions;
import com.google.firebase.auth.FirebaseAuth;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.Date;

// Para conferir o token JWT do Firebase não precisa da chave privada:
// o SDK baixa as chaves públicas do Google e confere a assinatura.
// Por isso o gateway não recebe nenhuma credencial.
@Configuration
public class FirebaseConfig {

    @Value("${a3.firebase.auth-project-id}")
    private String projectId;

    @Bean
    public FirebaseAuth firebaseAuth() {
        FirebaseOptions options = FirebaseOptions.builder()
                .setProjectId(projectId)
                .setCredentials(GoogleCredentials.create(new AccessToken("so-verificacao", new Date(Long.MAX_VALUE))))
                .build();

        FirebaseApp app;
        if (FirebaseApp.getApps().isEmpty()) {
            app = FirebaseApp.initializeApp(options);
        } else {
            app = FirebaseApp.getInstance();
        }
        return FirebaseAuth.getInstance(app);
    }
}
