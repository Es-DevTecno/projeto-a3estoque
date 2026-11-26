package com.br.a3.estoque.model;

import com.google.cloud.Timestamp;
import com.google.cloud.firestore.annotation.Exclude;

// Documento da coleção "produtos"
public class Produto {

    private String id;
    private String nome;
    private String descricao;
    private Double preco;
    private Integer quantidade;
    private Integer estoqueMinimo;
    private Boolean ativo;
    private Timestamp criadoEm;
    private Timestamp atualizadoEm;

    public Produto() {
    }

    // o id é o nome do documento, não um campo dentro dele
    @Exclude
    public String getId() { return id; }
    public void setId(String id) { this.id = id; }

    public String getNome() { return nome; }
    public void setNome(String nome) { this.nome = nome; }

    public String getDescricao() { return descricao; }
    public void setDescricao(String descricao) { this.descricao = descricao; }

    public Double getPreco() { return preco; }
    public void setPreco(Double preco) { this.preco = preco; }

    public Integer getQuantidade() { return quantidade; }
    public void setQuantidade(Integer quantidade) { this.quantidade = quantidade; }

    public Integer getEstoqueMinimo() { return estoqueMinimo; }
    public void setEstoqueMinimo(Integer estoqueMinimo) { this.estoqueMinimo = estoqueMinimo; }

    public Boolean getAtivo() { return ativo; }
    public void setAtivo(Boolean ativo) { this.ativo = ativo; }

    public Timestamp getCriadoEm() { return criadoEm; }
    public void setCriadoEm(Timestamp criadoEm) { this.criadoEm = criadoEm; }

    public Timestamp getAtualizadoEm() { return atualizadoEm; }
    public void setAtualizadoEm(Timestamp atualizadoEm) { this.atualizadoEm = atualizadoEm; }
}
