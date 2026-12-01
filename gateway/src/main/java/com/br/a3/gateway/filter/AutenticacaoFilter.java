package com.br.a3.gateway.filter;

import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseToken;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.core.Ordered;
import org.springframework.core.io.buffer.DataBuffer;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.http.server.reactive.ServerHttpResponse;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;
import reactor.core.scheduler.Schedulers;

import java.nio.charset.StandardCharsets;

/*
 * Filtro que roda em TODA requisição que chega no gateway:
 * 1. bloqueia /interno (rotas só entre serviços) e corpo maior que 64 KB;
 * 2. limita requisições por IP (300/min no geral, 20/min no login e cadastro);
 * 3. apaga os headers X-User-* e X-Internal-Token que vierem de fora
 *    (senão alguém mandaria "X-User-Role: ADMIN" e viraria admin);
 * 4. nas rotas protegidas, confere o token JWT do Firebase;
 * 5. repassa para o serviço quem é o usuário (X-User-Id e X-User-Role) e o token interno.
 */
@Component
public class AutenticacaoFilter implements GlobalFilter, Ordered {

    private static final long TAMANHO_MAXIMO = 64 * 1024;

    private final FirebaseAuth firebaseAuth;
    private final LimiteRequisicoes limite;

    @Value("${a3.seguranca.token-interno}")
    private String tokenInterno;

    public AutenticacaoFilter(FirebaseAuth firebaseAuth, LimiteRequisicoes limite) {
        this.firebaseAuth = firebaseAuth;
        this.limite = limite;
    }

    // roda antes de todos os outros filtros
    @Override
    public int getOrder() {
        return Ordered.HIGHEST_PRECEDENCE;
    }

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {
        ServerHttpRequest request = exchange.getRequest();
        String caminho = request.getPath().value();
        HttpMethod metodo = request.getMethod();

        if (caminho.startsWith("/interno") || caminho.contains("..")) {
            return erro(exchange, HttpStatus.NOT_FOUND, "Recurso não encontrado");
        }
        if (request.getHeaders().getContentLength() > TAMANHO_MAXIMO) {
            return erro(exchange, HttpStatus.CONTENT_TOO_LARGE, "Requisição muito grande");
        }

        String ip = "desconhecido";
        if (request.getRemoteAddress() != null && request.getRemoteAddress().getAddress() != null) {
            ip = request.getRemoteAddress().getAddress().getHostAddress();
        }
        if (!limite.permitir(ip, 300)) {
            return erro(exchange, HttpStatus.TOO_MANY_REQUESTS, "Muitas requisições, aguarde um minuto");
        }
        if (caminho.startsWith("/auth/login") || caminho.startsWith("/auth/cadastro")) {
            if (!limite.permitir(ip + "-login", 20)) {
                return erro(exchange, HttpStatus.TOO_MANY_REQUESTS, "Muitas tentativas, aguarde um minuto");
            }
        }

        // limpa headers que só o gateway pode colocar
        ServerHttpRequest.Builder novaRequest = request.mutate().headers(headers -> {
            headers.remove("X-User-Id");
            headers.remove("X-User-Role");
            headers.set("X-Internal-Token", tokenInterno);
        });

        if (metodo == HttpMethod.OPTIONS || rotaPublica(metodo, caminho)) {
            return chain.filter(exchange.mutate().request(novaRequest.build()).build());
        }

        String authorization = request.getHeaders().getFirst("Authorization");
        if (authorization == null || !authorization.startsWith("Bearer ") || authorization.length() > 4096) {
            return erro(exchange, HttpStatus.UNAUTHORIZED, "Login necessário");
        }
        String token = authorization.substring(7);

        // verifyIdToken trava a thread (pode baixar chaves do Google), então roda em outra thread
        return Mono.fromCallable(() -> firebaseAuth.verifyIdToken(token))
                .subscribeOn(Schedulers.boundedElastic())
                .flatMap(firebaseToken -> {
                    ServerHttpRequest comUsuario = novaRequest.headers(headers -> {
                        headers.remove("Authorization"); // o serviço não precisa do JWT
                        headers.set("X-User-Id", firebaseToken.getUid());
                        headers.set("X-User-Role", papel(firebaseToken));
                    }).build();
                    return chain.filter(exchange.mutate().request(comUsuario).build());
                })
                .onErrorResume(e -> erro(exchange, HttpStatus.UNAUTHORIZED, "Token inválido ou expirado"));
    }

    // rotas abertas: cadastro, login, refresh e ver o catálogo
    private boolean rotaPublica(HttpMethod metodo, String caminho) {
        if (metodo == HttpMethod.POST) {
            return caminho.equals("/auth/cadastro") || caminho.equals("/auth/login") || caminho.equals("/auth/refresh");
        }
        if (metodo == HttpMethod.GET) {
            return caminho.equals("/produtos") || caminho.matches("/produtos/[A-Za-z0-9_-]{1,64}");
        }
        return false;
    }

    private String papel(FirebaseToken token) {
        Object papel = token.getClaims().get("papel");
        if ("ADMIN".equals(papel)) {
            return "ADMIN";
        }
        return "CLIENTE";
    }

    private Mono<Void> erro(ServerWebExchange exchange, HttpStatus status, String mensagem) {
        ServerHttpResponse response = exchange.getResponse();
        response.setStatusCode(status);
        response.getHeaders().setContentType(MediaType.APPLICATION_JSON);
        String json = "{\"status\":" + status.value() + ",\"erro\":\"" + mensagem + "\"}";
        DataBuffer buffer = response.bufferFactory().wrap(json.getBytes(StandardCharsets.UTF_8));
        return response.writeWith(Mono.just(buffer));
    }
}
