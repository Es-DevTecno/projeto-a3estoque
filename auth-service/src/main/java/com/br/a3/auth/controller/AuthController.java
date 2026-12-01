package com.br.a3.auth.controller;

import com.br.a3.auth.dto.CadastroRequest;
import com.br.a3.auth.dto.LoginRequest;
import com.br.a3.auth.dto.RefreshRequest;
import com.br.a3.auth.dto.TokenResponse;
import com.br.a3.auth.dto.UsuarioResponse;
import com.br.a3.auth.exception.AcessoNegadoException;
import com.br.a3.auth.service.AuthService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/auth")
public class AuthController {

    private final AuthService authService;

    public AuthController(AuthService authService) {
        this.authService = authService;
    }

    // público
    @PostMapping("/cadastro")
    @ResponseStatus(HttpStatus.CREATED)
    public UsuarioResponse cadastro(@Valid @RequestBody CadastroRequest request) throws InterruptedException {
        return new UsuarioResponse(authService.cadastrar(request));
    }

    // público
    @PostMapping("/login")
    public TokenResponse login(@Valid @RequestBody LoginRequest request) {
        return authService.login(request);
    }

    // público: troca o refresh token por um token novo
    @PostMapping("/refresh")
    public TokenResponse refresh(@Valid @RequestBody RefreshRequest request) {
        return authService.renovar(request.getRefreshToken());
    }

    @PostMapping("/logout")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void logout(@RequestHeader(value = "X-User-Id", required = false) String usuarioId) {
        if (usuarioId == null) {
            throw new AcessoNegadoException("Login necessário");
        }
        authService.logout(usuarioId);
    }
}
