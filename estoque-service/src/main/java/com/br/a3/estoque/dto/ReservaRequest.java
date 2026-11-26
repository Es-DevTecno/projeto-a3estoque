package com.br.a3.estoque.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.util.List;

// Enviado pelo pedido-service para reservar os itens de um pedido
public class ReservaRequest {

    @NotBlank
    @Pattern(regexp = "[A-Za-z0-9_-]{1,64}")
    private String pedidoId;

    @NotBlank
    private String usuarioId;

    @NotEmpty
    @Size(max = 20)
    @Valid
    private List<ItemRequest> itens;

    public String getPedidoId() { return pedidoId; }
    public void setPedidoId(String pedidoId) { this.pedidoId = pedidoId; }

    public String getUsuarioId() { return usuarioId; }
    public void setUsuarioId(String usuarioId) { this.usuarioId = usuarioId; }

    public List<ItemRequest> getItens() { return itens; }
    public void setItens(List<ItemRequest> itens) { this.itens = itens; }
}
