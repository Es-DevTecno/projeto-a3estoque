package com.br.a3.estoque.filter;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

// Só deixa passar requisição que veio do gateway ou do worker (header X-Internal-Token).
// Assim ninguém consegue chamar o serviço direto e pular o login.
@Component
public class FiltroGateway extends OncePerRequestFilter {

    @Value("${a3.seguranca.token-interno}")
    private String tokenInterno;

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String caminho = request.getRequestURI();
        return caminho.startsWith("/actuator/health")
                || caminho.startsWith("/swagger-ui")
                || caminho.startsWith("/v3/api-docs");
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String token = request.getHeader("X-Internal-Token");

        if (token == null || !tokenValido(token)) {
            response.setStatus(403);
            response.setContentType("application/json");
            response.getWriter().write("{\"erro\":\"Acesso direto não permitido\"}");
            return;
        }

        // cabeçalhos de segurança
        response.setHeader("X-Content-Type-Options", "nosniff");
        response.setHeader("X-Frame-Options", "DENY");
        response.setHeader("Cache-Control", "no-store");

        chain.doFilter(request, response);
    }

    // MessageDigest.isEqual compara em tempo constante (evita ataque de tempo)
    private boolean tokenValido(String token) {
        return MessageDigest.isEqual(
                tokenInterno.getBytes(StandardCharsets.UTF_8),
                token.getBytes(StandardCharsets.UTF_8));
    }
}
