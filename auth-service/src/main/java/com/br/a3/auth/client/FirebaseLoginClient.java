package com.br.a3.auth.client;

import com.br.a3.auth.dto.TokenResponse;
import com.br.a3.auth.exception.CredenciaisInvalidasException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;

import java.util.HashMap;
import java.util.Map;

// O Firebase Admin SDK não faz login com senha (ele é do lado do servidor).
// Para o login usamos a API REST do Firebase Auth (Identity Toolkit), a mesma que o SDK web usa.
// A API key fica só aqui no servidor, o front nunca fala direto com o Firebase.
@Component
public class FirebaseLoginClient {

    private final RestClient restClient;
    private final String identityUrl;
    private final String secureTokenUrl;
    private final String apiKey;

    public FirebaseLoginClient(RestClient.Builder builder,
                               @Value("${a3.firebase.identity-url}") String identityUrl,
                               @Value("${a3.firebase.securetoken-url}") String secureTokenUrl,
                               @Value("${a3.firebase.api-key}") String apiKey) {
        SimpleClientHttpRequestFactory fabrica = new SimpleClientHttpRequestFactory();
        fabrica.setConnectTimeout(3000);
        fabrica.setReadTimeout(10000);
        this.restClient = builder.requestFactory(fabrica).build();
        this.identityUrl = identityUrl;
        this.secureTokenUrl = secureTokenUrl;
        this.apiKey = apiKey;
    }

    public TokenResponse login(String email, String senha) {
        Map<String, Object> corpo = new HashMap<>();
        corpo.put("email", email);
        corpo.put("password", senha);
        corpo.put("returnSecureToken", true);

        try {
            Map<?, ?> resposta = restClient.post()
                    .uri(identityUrl + "/v1/accounts:signInWithPassword?key={key}", apiKey)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(corpo)
                    .retrieve()
                    .body(Map.class);

            return new TokenResponse(
                    (String) resposta.get("idToken"),
                    (String) resposta.get("refreshToken"),
                    Long.parseLong((String) resposta.get("expiresIn")),
                    (String) resposta.get("localId"));
        } catch (HttpClientErrorException e) {
            // e-mail que não existe e senha errada dão a mesma mensagem (não revela quem tem conta)
            throw new CredenciaisInvalidasException("E-mail ou senha inválidos");
        }
    }

    public TokenResponse renovar(String refreshToken) {
        MultiValueMap<String, String> formulario = new LinkedMultiValueMap<>();
        formulario.add("grant_type", "refresh_token");
        formulario.add("refresh_token", refreshToken);

        try {
            Map<?, ?> resposta = restClient.post()
                    .uri(secureTokenUrl + "/v1/token?key={key}", apiKey)
                    .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                    .body(formulario)
                    .retrieve()
                    .body(Map.class);

            return new TokenResponse(
                    (String) resposta.get("id_token"),
                    (String) resposta.get("refresh_token"),
                    Long.parseLong((String) resposta.get("expires_in")),
                    (String) resposta.get("user_id"));
        } catch (HttpClientErrorException e) {
            throw new CredenciaisInvalidasException("Sessão expirada, faça login de novo");
        }
    }
}
