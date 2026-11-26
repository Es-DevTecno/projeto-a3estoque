package com.br.a3.gateway.filter;

import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseAuthException;
import com.google.firebase.auth.FirebaseToken;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.mock.http.server.reactive.MockServerHttpRequest;
import org.springframework.mock.web.server.MockServerWebExchange;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

// Testa o filtro do gateway sem subir o servidor e sem Firebase (o FirebaseAuth é falso)
class AutenticacaoFilterTest {

    private static final String TOKEN_INTERNO = "token-interno-de-teste-com-mais-de-32-letras";

    private FirebaseAuth firebaseAuth;
    private GatewayFilterChain chain;
    private AutenticacaoFilter filtro;

    @BeforeEach
    void preparar() {
        firebaseAuth = mock(FirebaseAuth.class);
        chain = mock(GatewayFilterChain.class);
        when(chain.filter(any())).thenReturn(Mono.empty());
        filtro = new AutenticacaoFilter(firebaseAuth, new LimiteRequisicoes());
        ReflectionTestUtils.setField(filtro, "tokenInterno", TOKEN_INTERNO);
    }

    // roda o filtro e devolve a requisição que chegou no serviço (ou null se foi barrada)
    private HttpHeaders rodar(MockServerWebExchange exchange) {
        filtro.filter(exchange, chain).block();
        ArgumentCaptor<ServerWebExchange> repassada = ArgumentCaptor.forClass(ServerWebExchange.class);
        verify(chain, atMostOnce()).filter(repassada.capture());
        if (repassada.getAllValues().isEmpty()) {
            return null;
        }
        return repassada.getValue().getRequest().getHeaders();
    }

    @Test
    void rotaInternaEhBloqueada() {
        MockServerWebExchange exchange = MockServerWebExchange.from(MockServerHttpRequest.post("/interno/reservas"));

        assertNull(rodar(exchange));
        assertEquals(HttpStatus.NOT_FOUND, exchange.getResponse().getStatusCode());
    }

    @Test
    void catalogoEhPublicoERecebeTokenInterno() {
        MockServerWebExchange exchange = MockServerWebExchange.from(MockServerHttpRequest.get("/produtos"));

        HttpHeaders headers = rodar(exchange);

        assertNotNull(headers);
        assertEquals(TOKEN_INTERNO, headers.getFirst("X-Internal-Token"));
    }

    @Test
    void loginECadastroSaoPublicos() {
        assertNotNull(rodar(MockServerWebExchange.from(MockServerHttpRequest.post("/auth/login"))));
    }

    @Test
    void headerDeAdminForjadoEhApagado() {
        MockServerWebExchange exchange = MockServerWebExchange.from(MockServerHttpRequest.get("/produtos")
                .header("X-User-Role", "ADMIN")
                .header("X-User-Id", "hacker"));

        HttpHeaders headers = rodar(exchange);

        assertNull(headers.getFirst("X-User-Role"));
        assertNull(headers.getFirst("X-User-Id"));
    }

    @Test
    void rotaProtegidaSemTokenDa401() {
        MockServerWebExchange exchange = MockServerWebExchange.from(MockServerHttpRequest.get("/pedidos"));

        assertNull(rodar(exchange));
        assertEquals(HttpStatus.UNAUTHORIZED, exchange.getResponse().getStatusCode());
    }

    @Test
    void tokenFalsoDa401() throws Exception {
        when(firebaseAuth.verifyIdToken("abc.def.ghi")).thenThrow(mock(FirebaseAuthException.class));
        MockServerWebExchange exchange = MockServerWebExchange.from(MockServerHttpRequest.get("/pedidos")
                .header("Authorization", "Bearer abc.def.ghi"));

        assertNull(rodar(exchange));
        assertEquals(HttpStatus.UNAUTHORIZED, exchange.getResponse().getStatusCode());
    }

    @Test
    void tokenValidoRepassaQuemEhOUsuario() throws Exception {
        FirebaseToken token = mock(FirebaseToken.class);
        when(token.getUid()).thenReturn("uid-ana");
        Map<String, Object> claims = new HashMap<>();
        claims.put("papel", "CLIENTE");
        when(token.getClaims()).thenReturn(claims);
        when(firebaseAuth.verifyIdToken("token-bom")).thenReturn(token);

        MockServerWebExchange exchange = MockServerWebExchange.from(MockServerHttpRequest.get("/pedidos")
                .header("Authorization", "Bearer token-bom")
                .header("X-User-Role", "ADMIN")); // tentativa de virar admin

        HttpHeaders headers = rodar(exchange);

        assertEquals("uid-ana", headers.getFirst("X-User-Id"));
        assertEquals("CLIENTE", headers.getFirst("X-User-Role"));
        assertNull(headers.getFirst("Authorization")); // o serviço não recebe o JWT
    }

    @Test
    void adminDoTokenViraAdmin() throws Exception {
        FirebaseToken token = mock(FirebaseToken.class);
        when(token.getUid()).thenReturn("uid-admin");
        Map<String, Object> claims = new HashMap<>();
        claims.put("papel", "ADMIN");
        when(token.getClaims()).thenReturn(claims);
        when(firebaseAuth.verifyIdToken("token-admin")).thenReturn(token);

        HttpHeaders headers = rodar(MockServerWebExchange.from(MockServerHttpRequest.post("/produtos")
                .header("Authorization", "Bearer token-admin")));

        assertEquals("ADMIN", headers.getFirst("X-User-Role"));
    }
}
