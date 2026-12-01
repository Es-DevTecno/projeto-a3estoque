package com.br.a3.pedido.model;

import com.google.cloud.Timestamp;
import com.google.cloud.firestore.annotation.Exclude;

import java.util.ArrayList;
import java.util.List;

// Documento da coleção "pedidos". Guarda só o id do usuário, nunca nome ou e-mail (LGPD: minimização).
public class Pedido {

    private String id;
    private String usuarioId;
    private List<ItemPedido> itens = new ArrayList<>();
    private Double total;
    private String status; // PENDENTE, CONFIRMADO, REJEITADO, FALHOU ou CANCELADO
    private String motivo;
    private Timestamp criadoEm;
    private Timestamp atualizadoEm;

    public Pedido() {
    }

    @Exclude
    public String getId() { return id; }
    public void setId(String id) { this.id = id; }

    public String getUsuarioId() { return usuarioId; }
    public void setUsuarioId(String usuarioId) { this.usuarioId = usuarioId; }

    public List<ItemPedido> getItens() { return itens; }
    public void setItens(List<ItemPedido> itens) { this.itens = itens; }

    public Double getTotal() { return total; }
    public void setTotal(Double total) { this.total = total; }

    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }

    public String getMotivo() { return motivo; }
    public void setMotivo(String motivo) { this.motivo = motivo; }

    public Timestamp getCriadoEm() { return criadoEm; }
    public void setCriadoEm(Timestamp criadoEm) { this.criadoEm = criadoEm; }

    public Timestamp getAtualizadoEm() { return atualizadoEm; }
    public void setAtualizadoEm(Timestamp atualizadoEm) { this.atualizadoEm = atualizadoEm; }
}
