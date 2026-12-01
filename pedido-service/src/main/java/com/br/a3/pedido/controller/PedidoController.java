package com.br.a3.pedido.controller;

import com.br.a3.pedido.dto.PedidoRequest;
import com.br.a3.pedido.dto.PedidoResponse;
import com.br.a3.pedido.exception.AcessoNegadoException;
import com.br.a3.pedido.model.Pedido;
import com.br.a3.pedido.service.PedidoService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutionException;

@RestController
@RequestMapping("/pedidos")
public class PedidoController {

    private final PedidoService pedidoService;

    public PedidoController(PedidoService pedidoService) {
        this.pedidoService = pedidoService;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public PedidoResponse criar(@Valid @RequestBody PedidoRequest request,
                                @RequestHeader(value = "X-User-Id", required = false) String usuarioId)
            throws ExecutionException, InterruptedException {
        verificarLogin(usuarioId);
        return new PedidoResponse(pedidoService.criar(request, usuarioId));
    }

    @GetMapping
    public List<PedidoResponse> listar(@RequestParam(defaultValue = "false") boolean todos,
                                       @RequestHeader(value = "X-User-Id", required = false) String usuarioId,
                                       @RequestHeader(value = "X-User-Role", required = false) String papel)
            throws ExecutionException, InterruptedException {
        verificarLogin(usuarioId);
        List<PedidoResponse> resposta = new ArrayList<>();
        for (Pedido pedido : pedidoService.listar(usuarioId, "ADMIN".equals(papel), todos)) {
            resposta.add(new PedidoResponse(pedido));
        }
        return resposta;
    }

    @GetMapping("/{id}")
    public PedidoResponse buscar(@PathVariable String id,
                                 @RequestHeader(value = "X-User-Id", required = false) String usuarioId,
                                 @RequestHeader(value = "X-User-Role", required = false) String papel)
            throws ExecutionException, InterruptedException {
        verificarLogin(usuarioId);
        return new PedidoResponse(pedidoService.buscar(id, usuarioId, "ADMIN".equals(papel)));
    }

    @PostMapping("/{id}/cancelar")
    public PedidoResponse cancelar(@PathVariable String id,
                                   @RequestHeader(value = "X-User-Id", required = false) String usuarioId,
                                   @RequestHeader(value = "X-User-Role", required = false) String papel)
            throws ExecutionException, InterruptedException {
        verificarLogin(usuarioId);
        return new PedidoResponse(pedidoService.cancelar(id, usuarioId, "ADMIN".equals(papel)));
    }

    private void verificarLogin(String usuarioId) {
        if (usuarioId == null || usuarioId.isBlank()) {
            throw new AcessoNegadoException("Login necessário");
        }
    }
}
