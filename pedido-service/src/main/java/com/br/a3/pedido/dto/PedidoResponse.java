package com.br.a3.pedido.dto;

import com.br.a3.pedido.model.ItemPedido;
import com.br.a3.pedido.model.Pedido;

import java.util.List;

public class PedidoResponse {

    private String id;
    private String status;
    private String motivo;
    private List<ItemPedido> itens;
    private Double total;
    private String criadoEm;

    public PedidoResponse(Pedido pedido) {
        this.id = pedido.getId();
        this.status = pedido.getStatus();
        this.motivo = pedido.getMotivo();
        this.itens = pedido.getItens();
        this.total = pedido.getTotal();
        this.criadoEm = pedido.getCriadoEm() == null ? null : pedido.getCriadoEm().toString();
    }

    public String getId() { return id; }
    public String getStatus() { return status; }
    public String getMotivo() { return motivo; }
    public List<ItemPedido> getItens() { return itens; }
    public Double getTotal() { return total; }
    public String getCriadoEm() { return criadoEm; }
}
