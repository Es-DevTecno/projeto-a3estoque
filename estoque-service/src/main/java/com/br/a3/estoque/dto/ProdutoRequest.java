package com.br.a3.estoque.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

// Dados que o admin envia para criar ou editar um produto
public class ProdutoRequest {

    @NotBlank(message = "o nome é obrigatório")
    @Size(max = 120)
    private String nome;

    @Size(max = 500)
    private String descricao;

    @NotNull(message = "o preço é obrigatório")
    @Min(value = 0, message = "o preço não pode ser negativo")
    @Max(1000000)
    private Double preco;

    @Min(0)
    @Max(1000000)
    private Integer quantidadeInicial;

    @Min(0)
    @Max(1000000)
    private Integer estoqueMinimo;

    public String getNome() { return nome; }
    public void setNome(String nome) { this.nome = nome; }

    public String getDescricao() { return descricao; }
    public void setDescricao(String descricao) { this.descricao = descricao; }

    public Double getPreco() { return preco; }
    public void setPreco(Double preco) { this.preco = preco; }

    public Integer getQuantidadeInicial() { return quantidadeInicial; }
    public void setQuantidadeInicial(Integer quantidadeInicial) { this.quantidadeInicial = quantidadeInicial; }

    public Integer getEstoqueMinimo() { return estoqueMinimo; }
    public void setEstoqueMinimo(Integer estoqueMinimo) { this.estoqueMinimo = estoqueMinimo; }
}
