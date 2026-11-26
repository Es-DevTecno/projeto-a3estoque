package com.br.a3.pedido.dto;

import com.br.a3.pedido.model.ItemPedido;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.util.List;

// Resposta do estoque-service quando a reserva dá certo
@JsonIgnoreProperties(ignoreUnknown = true)
public class ReservaResponse {

    private String pedidoId;
    private String status;
    private List<ItemPedido> itens;
    private Double total;

    public String getPedidoId() { return pedidoId; }
    public void setPedidoId(String pedidoId) { this.pedidoId = pedidoId; }

    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }

    public List<ItemPedido> getItens() { return itens; }
    public void setItens(List<ItemPedido> itens) { this.itens = itens; }

    public Double getTotal() { return total; }
    public void setTotal(Double total) { this.total = total; }
}
