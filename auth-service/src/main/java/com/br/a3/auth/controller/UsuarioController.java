package com.br.a3.auth.controller;

import com.br.a3.auth.dto.AtualizarUsuarioRequest;
import com.br.a3.auth.dto.ConsentimentoRequest;
import com.br.a3.auth.dto.UsuarioResponse;
import com.br.a3.auth.exception.AcessoNegadoException;
import com.br.a3.auth.service.UsuarioService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import java.util.Map;
import java.util.concurrent.ExecutionException;

// Rotas do próprio usuário logado (o id vem do gateway, nunca da URL, então ninguém mexe nos dados de outro)
@RestController
@RequestMapping("/auth/me")
public class UsuarioController {

    private final UsuarioService usuarioService;

    public UsuarioController(UsuarioService usuarioService) {
        this.usuarioService = usuarioService;
    }

    @GetMapping
    public UsuarioResponse me(@RequestHeader(value = "X-User-Id", required = false) String usuarioId)
            throws ExecutionException, InterruptedException {
        return new UsuarioResponse(usuarioService.buscar(logado(usuarioId)));
    }

    @PatchMapping
    public UsuarioResponse atualizar(@Valid @RequestBody AtualizarUsuarioRequest request,
                                     @RequestHeader(value = "X-User-Id", required = false) String usuarioId)
            throws ExecutionException, InterruptedException {
        return new UsuarioResponse(usuarioService.atualizar(logado(usuarioId), request));
    }

    // LGPD: ver e baixar todos os meus dados
    @GetMapping("/dados")
    public Map<String, Object> meusDados(@RequestHeader(value = "X-User-Id", required = false) String usuarioId)
            throws ExecutionException, InterruptedException {
        return usuarioService.meusDados(logado(usuarioId));
    }

    // LGPD: aceitar ou recusar marketing
    @PutMapping("/consentimentos")
    public Map<String, Object> consentimento(@Valid @RequestBody ConsentimentoRequest request,
                                             @RequestHeader(value = "X-User-Id", required = false) String usuarioId)
            throws ExecutionException, InterruptedException {
        usuarioService.alterarConsentimento(logado(usuarioId), request.getAceiteMarketing());
        return usuarioService.meusDados(logado(usuarioId));
    }

    // LGPD: excluir minha conta
    @DeleteMapping
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void excluir(@RequestHeader(value = "X-User-Id", required = false) String usuarioId) throws InterruptedException {
        usuarioService.excluir(logado(usuarioId));
    }

    private String logado(String usuarioId) {
        if (usuarioId == null || usuarioId.isBlank()) {
            throw new AcessoNegadoException("Login necessário");
        }
        return usuarioId;
    }
}
