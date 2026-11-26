package com.br.a3.estoque.controller;

import com.br.a3.estoque.dto.EntradaRequest;
import com.br.a3.estoque.dto.ProdutoRequest;
import com.br.a3.estoque.dto.ProdutoResponse;
import com.br.a3.estoque.exception.AcessoNegadoException;
import com.br.a3.estoque.model.Movimentacao;
import com.br.a3.estoque.model.Produto;
import com.br.a3.estoque.service.ProdutoService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutionException;

// O gateway valida o login e manda quem é o usuário nos headers X-User-Id e X-User-Role
@RestController
@RequestMapping("/produtos")
public class ProdutoController {

    private final ProdutoService produtoService;

    public ProdutoController(ProdutoService produtoService) {
        this.produtoService = produtoService;
    }

    // público: catálogo
    @GetMapping
    public List<ProdutoResponse> listar() throws ExecutionException, InterruptedException {
        List<ProdutoResponse> resposta = new ArrayList<>();
        for (Produto produto : produtoService.listar()) {
            resposta.add(new ProdutoResponse(produto));
        }
        return resposta;
    }

    // público
    @GetMapping("/{id}")
    public ProdutoResponse buscar(@PathVariable String id) throws ExecutionException, InterruptedException {
        return new ProdutoResponse(produtoService.buscar(id));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ProdutoResponse criar(@Valid @RequestBody ProdutoRequest request,
                                 @RequestHeader(value = "X-User-Id", required = false) String usuarioId,
                                 @RequestHeader(value = "X-User-Role", required = false) String papel)
            throws ExecutionException, InterruptedException {
        verificarAdmin(papel);
        return new ProdutoResponse(produtoService.criar(request, usuarioId));
    }

    @PutMapping("/{id}")
    public ProdutoResponse atualizar(@PathVariable String id, @Valid @RequestBody ProdutoRequest request,
                                     @RequestHeader(value = "X-User-Role", required = false) String papel)
            throws ExecutionException, InterruptedException {
        verificarAdmin(papel);
        return new ProdutoResponse(produtoService.atualizar(id, request));
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void desativar(@PathVariable String id,
                          @RequestHeader(value = "X-User-Role", required = false) String papel)
            throws ExecutionException, InterruptedException {
        verificarAdmin(papel);
        produtoService.desativar(id);
    }

    @PostMapping("/{id}/entradas")
    public ProdutoResponse entrada(@PathVariable String id, @Valid @RequestBody EntradaRequest request,
                                   @RequestHeader(value = "X-User-Id", required = false) String usuarioId,
                                   @RequestHeader(value = "X-User-Role", required = false) String papel)
            throws ExecutionException, InterruptedException {
        verificarAdmin(papel);
        return new ProdutoResponse(produtoService.entrada(id, request.getQuantidade(), usuarioId));
    }

    @GetMapping("/{id}/movimentacoes")
    public List<Movimentacao> movimentacoes(@PathVariable String id,
                                            @RequestHeader(value = "X-User-Role", required = false) String papel)
            throws ExecutionException, InterruptedException {
        verificarAdmin(papel);
        return produtoService.movimentacoes(id);
    }

    private void verificarAdmin(String papel) {
        if (!"ADMIN".equals(papel)) {
            throw new AcessoNegadoException("Apenas administradores");
        }
    }
}
