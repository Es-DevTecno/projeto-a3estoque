package com.br.a3.estoque.dto;

import com.br.a3.estoque.model.Produto;

// O que a API devolve sobre um produto
public class ProdutoResponse {

    private String id;
    private String nome;
    private String descricao;
    private Double preco;
    private Integer quantidade;
    private Integer estoqueMinimo;

    public ProdutoResponse(Produto produto) {
        this.id = produto.getId();
        this.nome = produto.getNome();
        this.descricao = produto.getDescricao();
        this.preco = produto.getPreco();
        this.quantidade = produto.getQuantidade();
        this.estoqueMinimo = produto.getEstoqueMinimo();
    }

    public String getId() { return id; }
    public String getNome() { return nome; }
    public String getDescricao() { return descricao; }
    public Double getPreco() { return preco; }
    public Integer getQuantidade() { return quantidade; }
    public Integer getEstoqueMinimo() { return estoqueMinimo; }
}
