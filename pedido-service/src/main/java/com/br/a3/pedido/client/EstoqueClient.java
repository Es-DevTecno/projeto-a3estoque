package com.br.a3.pedido.client;

import com.br.a3.pedido.dto.ReservaResponse;
import com.br.a3.pedido.exception.EstoqueInsuficienteException;
import com.br.a3.pedido.exception.PedidoInvalidoException;
import com.br.a3.pedido.model.ItemPedido;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

// Chama a API do estoque-service. O pedido-service NÃO acessa o banco do estoque (bancos separados).
@Component
public class EstoqueClient {

    private final RestClient restClient;

    public EstoqueClient(RestClient.Builder builder,
                         @Value("${a3.servicos.estoque-url}") String estoqueUrl,
                         @Value("${a3.seguranca.token-interno}") String tokenInterno) {
        // tempo máximo de espera, para o pedido não ficar travado se o estoque cair
        SimpleClientHttpRequestFactory fabrica = new SimpleClientHttpRequestFactory();
        fabrica.setConnectTimeout(3000);
        fabrica.setReadTimeout(30000);

        this.restClient = builder
                .baseUrl(estoqueUrl)
                .requestFactory(fabrica)
                .defaultHeader("X-Internal-Token", tokenInterno)
                .build();
    }

    public ReservaResponse reservar(String pedidoId, String usuarioId, List<ItemPedido> itens) {
        Map<String, Object> corpo = new HashMap<>();
        corpo.put("pedidoId", pedidoId);
        corpo.put("usuarioId", usuarioId);
        corpo.put("itens", itens);

        try {
            return restClient.post()
                    .uri("/interno/reservas")
                    .body(corpo)
                    .retrieve()
                    .body(ReservaResponse.class);
        } catch (HttpClientErrorException e) {
            String mensagem = lerMensagem(e);
            if (e.getStatusCode().value() == 409) {
                throw new EstoqueInsuficienteException(mensagem);
            }
            // 400 ou 404: produto não existe ou dado inválido
            throw new PedidoInvalidoException(mensagem);
        }
    }

    private String lerMensagem(HttpClientErrorException e) {
        try {
            Map<?, ?> erro = e.getResponseBodyAs(Map.class);
            if (erro != null && erro.get("erro") != null) {
                return erro.get("erro").toString();
            }
        } catch (Exception ignorada) {
            // se não der para ler o corpo, usa a mensagem padrão
        }
        return "Não foi possível reservar o estoque";
    }
}
