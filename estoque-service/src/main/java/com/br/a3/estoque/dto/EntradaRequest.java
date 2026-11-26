package com.br.a3.estoque.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

// Entrada de mercadoria no estoque
public class EntradaRequest {

    @NotNull
    @Min(value = 1, message = "a quantidade precisa ser maior que zero")
    @Max(1000000)
    private Integer quantidade;

    public Integer getQuantidade() { return quantidade; }
    public void setQuantidade(Integer quantidade) { this.quantidade = quantidade; }
}
