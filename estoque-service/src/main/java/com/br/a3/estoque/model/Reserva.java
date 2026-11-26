package com.br.a3.estoque.model;

import com.google.cloud.Timestamp;

import java.util.ArrayList;
import java.util.List;

// Reserva de estoque de um pedido (coleção "reservas", o id do documento é o id do pedido)
public class Reserva {

    private String pedidoId;
    private String usuarioId;
    private String status; // RESERVADA ou LIBERADA
    private List<ItemReserva> itens = new ArrayList<>();
    private Double total;
    private Timestamp criadaEm;

    public Reserva() {
    }

    public String getPedidoId() { return pedidoId; }
    public void setPedidoId(String pedidoId) { this.pedidoId = pedidoId; }

    public String getUsuarioId() { return usuarioId; }
    public void setUsuarioId(String usuarioId) { this.usuarioId = usuarioId; }

    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }

    public List<ItemReserva> getItens() { return itens; }
    public void setItens(List<ItemReserva> itens) { this.itens = itens; }

    public Double getTotal() { return total; }
    public void setTotal(Double total) { this.total = total; }

    public Timestamp getCriadaEm() { return criadaEm; }
    public void setCriadaEm(Timestamp criadaEm) { this.criadaEm = criadaEm; }
}
