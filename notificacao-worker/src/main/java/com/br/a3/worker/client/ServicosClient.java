package com.br.a3.worker.client;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.util.Map;

// Chamadas às rotas internas do estoque-service e do pedido-service
@Component
public class ServicosClient {

    private final RestClient estoque;
    private final RestClient pedidos;

    public ServicosClient(RestClient.Builder builder,
                          @Value("${a3.servicos.estoque-url}") String estoqueUrl,
                          @Value("${a3.servicos.pedido-url}") String pedidoUrl,
                          @Value("${a3.seguranca.token-interno}") String tokenInterno) {
        SimpleClientHttpRequestFactory fabrica = new SimpleClientHttpRequestFactory();
        fabrica.setConnectTimeout(3000);
        fabrica.setReadTimeout(10000);

        this.estoque = builder.clone().baseUrl(estoqueUrl).requestFactory(fabrica)
                .defaultHeader("X-Internal-Token", tokenInterno).build();
        this.pedidos = builder.clone().baseUrl(pedidoUrl).requestFactory(fabrica)
                .defaultHeader("X-Internal-Token", tokenInterno).build();
    }

    public String liberarReserva(String pedidoId) {
        Map<?, ?> resposta = estoque.post().uri("/interno/reservas/{id}/liberar", pedidoId)
                .retrieve().body(Map.class);
        return "estoque " + resposta.get("status");
    }

    public String anonimizarPedidos(String usuarioId) {
        Map<?, ?> resposta = pedidos.post().uri("/interno/usuarios/{id}/anonimizar", usuarioId)
                .retrieve().body(Map.class);
        return resposta.get("pedidosAnonimizados") + " pedido(s) anonimizado(s)";
    }
}
