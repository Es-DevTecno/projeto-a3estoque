package com.br.a3.pedido.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;

import java.util.List;

// O cliente manda só o produto e a quantidade. O preço vem do estoque-service,
// assim ninguém consegue mudar o preço editando o JSON.
public class PedidoRequest {

    @NotEmpty(message = "o pedido precisa ter itens")
    @Size(max = 20)
    @Valid
    private List<ItemPedidoRequest> itens;

    public List<ItemPedidoRequest> getItens() { return itens; }
    public void setItens(List<ItemPedidoRequest> itens) { this.itens = itens; }
}
