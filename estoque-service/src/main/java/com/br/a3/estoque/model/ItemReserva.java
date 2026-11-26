package com.br.a3.estoque.model;

// Um item dentro de uma reserva
public class ItemReserva {

    private String produtoId;
    private String nome;
    private Integer quantidade;
    private Double precoUnitario;

    public ItemReserva() {
    }

    public ItemReserva(String produtoId, String nome, Integer quantidade, Double precoUnitario) {
        this.produtoId = produtoId;
        this.nome = nome;
        this.quantidade = quantidade;
        this.precoUnitario = precoUnitario;
    }

    public String getProdutoId() { return produtoId; }
    public void setProdutoId(String produtoId) { this.produtoId = produtoId; }

    public String getNome() { return nome; }
    public void setNome(String nome) { this.nome = nome; }

    public Integer getQuantidade() { return quantidade; }
    public void setQuantidade(Integer quantidade) { this.quantidade = quantidade; }

    public Double getPrecoUnitario() { return precoUnitario; }
    public void setPrecoUnitario(Double precoUnitario) { this.precoUnitario = precoUnitario; }
}
