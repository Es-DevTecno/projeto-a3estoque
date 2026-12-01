package com.br.a3.estoque.controller;

import com.br.a3.estoque.dto.ReservaRequest;
import com.br.a3.estoque.model.Reserva;
import com.br.a3.estoque.service.ReservaService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.*;

import java.util.HashMap;
import java.util.Map;

// Rotas internas: só o pedido-service e o worker chamam.
// O gateway bloqueia /interno para quem vem da internet.
@RestController
@RequestMapping("/interno/reservas")
public class ReservaController {

    private final ReservaService reservaService;

    public ReservaController(ReservaService reservaService) {
        this.reservaService = reservaService;
    }

    @PostMapping
    public Reserva reservar(@Valid @RequestBody ReservaRequest request) throws InterruptedException {
        return reservaService.reservar(request);
    }

    @PostMapping("/{pedidoId}/liberar")
    public Map<String, String> liberar(@PathVariable String pedidoId) throws InterruptedException {
        Map<String, String> resposta = new HashMap<>();
        resposta.put("pedidoId", pedidoId);
        resposta.put("status", reservaService.liberar(pedidoId));
        return resposta;
    }
}
