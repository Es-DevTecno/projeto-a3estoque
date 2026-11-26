package com.br.a3.estoque.model;

import com.google.cloud.Timestamp;

// Histórico de entradas e saídas (coleção "movimentacoes")
public class Movimentacao {

    private String produtoId;
    private String tipo; // ENTRADA, SAIDA ou ESTORNO
    private Integer quantidade;
    private Integer saldoDepois;
    private String pedidoId;
    private String usuarioId;
    private Timestamp data;

    public Movimentacao() {
    }

    public Movimentacao(String produtoId, String tipo, Integer quantidade, Integer saldoDepois,
                        String pedidoId, String usuarioId) {
        this.produtoId = produtoId;
        this.tipo = tipo;
        this.quantidade = quantidade;
        this.saldoDepois = saldoDepois;
        this.pedidoId = pedidoId;
        this.usuarioId = usuarioId;
        this.data = Timestamp.now();
    }

    public String getProdutoId() { return produtoId; }
    public void setProdutoId(String produtoId) { this.produtoId = produtoId; }

    public String getTipo() { return tipo; }
    public void setTipo(String tipo) { this.tipo = tipo; }

    public Integer getQuantidade() { return quantidade; }
    public void setQuantidade(Integer quantidade) { this.quantidade = quantidade; }

    public Integer getSaldoDepois() { return saldoDepois; }
    public void setSaldoDepois(Integer saldoDepois) { this.saldoDepois = saldoDepois; }

    public String getPedidoId() { return pedidoId; }
    public void setPedidoId(String pedidoId) { this.pedidoId = pedidoId; }

    public String getUsuarioId() { return usuarioId; }
    public void setUsuarioId(String usuarioId) { this.usuarioId = usuarioId; }

    public Timestamp getData() { return data; }
    public void setData(Timestamp data) { this.data = data; }
}
