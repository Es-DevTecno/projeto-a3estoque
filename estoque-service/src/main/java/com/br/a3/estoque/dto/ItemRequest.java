package com.br.a3.estoque.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

public class ItemRequest {

    @NotBlank
    @Pattern(regexp = "[A-Za-z0-9_-]{1,64}", message = "id inválido")
    private String produtoId;

    @NotNull
    @Min(1)
    @Max(100)
    private Integer quantidade;

    public String getProdutoId() { return produtoId; }
    public void setProdutoId(String produtoId) { this.produtoId = produtoId; }

    public Integer getQuantidade() { return quantidade; }
    public void setQuantidade(Integer quantidade) { this.quantidade = quantidade; }
}
