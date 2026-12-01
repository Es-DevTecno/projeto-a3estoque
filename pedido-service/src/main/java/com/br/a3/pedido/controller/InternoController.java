package com.br.a3.pedido.controller;

import com.br.a3.pedido.service.PedidoService;
import org.springframework.web.bind.annotation.*;

import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ExecutionException;

// Rota interna, chamada só pelo notificacao-worker (o gateway bloqueia /interno)
@RestController
@RequestMapping("/interno")
public class InternoController {

    private final PedidoService pedidoService;

    public InternoController(PedidoService pedidoService) {
        this.pedidoService = pedidoService;
    }

    @PostMapping("/usuarios/{usuarioId}/anonimizar")
    public Map<String, Integer> anonimizar(@PathVariable String usuarioId) throws ExecutionException, InterruptedException {
        Map<String, Integer> resposta = new HashMap<>();
        resposta.put("pedidosAnonimizados", pedidoService.anonimizar(usuarioId));
        return resposta;
    }
}
