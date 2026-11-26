package com.br.a3.estoque.service;

import com.br.a3.estoque.dto.ProdutoRequest;
import com.br.a3.estoque.exception.NaoEncontradoException;
import com.br.a3.estoque.model.Produto;
import com.br.a3.estoque.repository.MovimentacaoRepository;
import com.br.a3.estoque.repository.ProdutoRepository;
import com.google.api.core.ApiFutures;
import com.google.cloud.firestore.DocumentReference;
import com.google.cloud.firestore.Firestore;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

// Testes do ProdutoService com o banco "falso" (mock)
class ProdutoServiceTest {

    private Firestore firestore;
    private ProdutoRepository produtoRepository;
    private MovimentacaoRepository movimentacaoRepository;
    private ProdutoService produtoService;

    @BeforeEach
    void preparar() {
        firestore = mock(Firestore.class);
        produtoRepository = mock(ProdutoRepository.class);
        movimentacaoRepository = mock(MovimentacaoRepository.class);
        produtoService = new ProdutoService(firestore, produtoRepository, movimentacaoRepository);
    }

    private Produto produto(String id, boolean ativo) {
        Produto produto = new Produto();
        produto.setId(id);
        produto.setNome("Mouse");
        produto.setPreco(99.9);
        produto.setQuantidade(5);
        produto.setAtivo(ativo);
        return produto;
    }

    @Test
    void idComBarraEPontosEhRecusado() {
        assertThrows(IllegalArgumentException.class, () -> produtoService.buscar("../segredo"));
        assertThrows(IllegalArgumentException.class, () -> ProdutoService.validarId(null));
        assertThrows(IllegalArgumentException.class, () -> ProdutoService.validarId(""));
    }

    @Test
    void idNormalEhAceito() {
        assertDoesNotThrow(() -> ProdutoService.validarId("abc-123_XYZ"));
    }

    @Test
    void buscarProdutoQueNaoExisteDa404() throws Exception {
        when(produtoRepository.buscarPorId("p1")).thenReturn(null);
        assertThrows(NaoEncontradoException.class, () -> produtoService.buscar("p1"));
    }

    @Test
    void produtoDesativadoNaoApareceNaBusca() throws Exception {
        when(produtoRepository.buscarPorId("p1")).thenReturn(produto("p1", false));
        assertThrows(NaoEncontradoException.class, () -> produtoService.buscar("p1"));
    }

    @Test
    void buscarProdutoAtivo() throws Exception {
        when(produtoRepository.buscarPorId("p1")).thenReturn(produto("p1", true));
        assertEquals("Mouse", produtoService.buscar("p1").getNome());
    }

    @Test
    void listarDevolveOsAtivosDoRepositorio() throws Exception {
        List<Produto> lista = new ArrayList<>();
        lista.add(produto("p1", true));
        when(produtoRepository.listarAtivos()).thenReturn(lista);
        assertEquals(1, produtoService.listar().size());
    }

    @Test
    void criarProdutoSemQuantidadeComecaComZero() throws Exception {
        DocumentReference ref = mock(DocumentReference.class);
        when(ref.getId()).thenReturn("novo-id");
        when(produtoRepository.novaReferencia()).thenReturn(ref);
        doReturn(ApiFutures.immediateFuture(null)).when(firestore).runTransaction(any());

        ProdutoRequest request = new ProdutoRequest();
        request.setNome("  Teclado  ");
        request.setPreco(150.0);

        Produto criado = produtoService.criar(request, "admin-1");

        assertEquals("novo-id", criado.getId());
        assertEquals("Teclado", criado.getNome());
        assertEquals(0, criado.getQuantidade());
        assertEquals(0, criado.getEstoqueMinimo());
        assertTrue(criado.getAtivo());
    }

    @Test
    void desativarProdutoQueNaoExisteNaoMexeNoBanco() throws Exception {
        when(produtoRepository.buscarPorId("p1")).thenReturn(null);
        assertThrows(NaoEncontradoException.class, () -> produtoService.desativar("p1"));
        verify(produtoRepository, never()).referencia(any());
    }
}
