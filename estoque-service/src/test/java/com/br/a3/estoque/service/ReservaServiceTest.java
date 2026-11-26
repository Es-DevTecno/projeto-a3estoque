package com.br.a3.estoque.service;

import com.br.a3.estoque.dto.ItemRequest;
import com.br.a3.estoque.dto.ReservaRequest;
import com.br.a3.estoque.exception.EstoqueInsuficienteException;
import com.br.a3.estoque.exception.NaoEncontradoException;
import com.br.a3.estoque.model.Evento;
import com.br.a3.estoque.model.Movimentacao;
import com.br.a3.estoque.model.Produto;
import com.br.a3.estoque.model.Reserva;
import com.br.a3.estoque.repository.EventoRepository;
import com.br.a3.estoque.repository.MovimentacaoRepository;
import com.br.a3.estoque.repository.ProdutoRepository;
import com.br.a3.estoque.repository.ReservaRepository;
import com.google.api.core.ApiFutures;
import com.google.cloud.firestore.DocumentReference;
import com.google.cloud.firestore.DocumentSnapshot;
import com.google.cloud.firestore.Firestore;
import com.google.cloud.firestore.Transaction;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

/*
 * Testa as regras da reserva sem Firestore de verdade.
 * O "firestore.runTransaction" falso só executa o código da transação uma vez
 * com uma Transaction falsa, então dá para conferir o que seria lido e gravado.
 * A concorrência de verdade (duas pessoas ao mesmo tempo) é testada no teste-completo.sh.
 */
class ReservaServiceTest {

    private Firestore firestore;
    private ProdutoRepository produtoRepository;
    private ReservaRepository reservaRepository;
    private MovimentacaoRepository movimentacaoRepository;
    private EventoRepository eventoRepository;
    private Transaction transacao;
    private ReservaService reservaService;

    private DocumentReference reservaRef;
    private DocumentReference produtoRef;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void preparar() {
        firestore = mock(Firestore.class);
        produtoRepository = mock(ProdutoRepository.class);
        reservaRepository = mock(ReservaRepository.class);
        movimentacaoRepository = mock(MovimentacaoRepository.class);
        eventoRepository = mock(EventoRepository.class);
        transacao = mock(Transaction.class);
        reservaService = new ReservaService(firestore, produtoRepository, reservaRepository,
                movimentacaoRepository, eventoRepository);

        reservaRef = mock(DocumentReference.class);
        produtoRef = mock(DocumentReference.class);
        when(reservaRepository.referencia("pedido1")).thenReturn(reservaRef);
        when(produtoRepository.referencia("p1")).thenReturn(produtoRef);

        // roda o código da transação com a Transaction falsa (como o Firestore faria)
        doAnswer(invocacao -> {
            Transaction.Function<Object> funcao = invocacao.getArgument(0);
            try {
                return ApiFutures.immediateFuture(funcao.updateCallback(transacao));
            } catch (Exception e) {
                return ApiFutures.immediateFailedFuture(e);
            }
        }).when(firestore).runTransaction(any(), any());
    }

    // monta o documento falso de um produto
    private void produtoNoBanco(int quantidade, boolean ativo) {
        Produto produto = new Produto();
        produto.setNome("Mouse");
        produto.setPreco(10.5);
        produto.setQuantidade(quantidade);
        produto.setEstoqueMinimo(1);
        produto.setAtivo(ativo);

        DocumentSnapshot documento = mock(DocumentSnapshot.class);
        when(documento.exists()).thenReturn(true);
        when(documento.getBoolean("ativo")).thenReturn(ativo);
        when(documento.getId()).thenReturn("p1");
        when(documento.toObject(Produto.class)).thenReturn(produto);
        when(transacao.get(produtoRef)).thenReturn(ApiFutures.immediateFuture(documento));
    }

    // monta o documento falso da reserva (existe ou não)
    private void reservaNoBanco(String status) {
        DocumentSnapshot documento = mock(DocumentSnapshot.class);
        if (status == null) {
            when(documento.exists()).thenReturn(false);
        } else {
            Reserva reserva = new Reserva();
            reserva.setPedidoId("pedido1");
            reserva.setStatus(status);
            when(documento.exists()).thenReturn(true);
            when(documento.toObject(Reserva.class)).thenReturn(reserva);
        }
        when(transacao.get(reservaRef)).thenReturn(ApiFutures.immediateFuture(documento));
    }

    private ReservaRequest pedido(int... quantidades) {
        List<ItemRequest> itens = new ArrayList<>();
        for (int quantidade : quantidades) {
            ItemRequest item = new ItemRequest();
            item.setProdutoId("p1");
            item.setQuantidade(quantidade);
            itens.add(item);
        }
        ReservaRequest request = new ReservaRequest();
        request.setPedidoId("pedido1");
        request.setUsuarioId("ana");
        request.setItens(itens);
        return request;
    }

    @Test
    void reservaComEstoqueSuficienteBaixaOSaldo() throws Exception {
        reservaNoBanco(null);
        produtoNoBanco(5, true);

        Reserva reserva = reservaService.reservar(pedido(2));

        assertEquals("RESERVADA", reserva.getStatus());
        assertEquals(21.0, reserva.getTotal());               // 2 x 10,50
        assertEquals(10.5, reserva.getItens().get(0).getPrecoUnitario()); // preço vem do banco
        verify(transacao).update(eq(produtoRef), eq("quantidade"), eq(3), eq("atualizadoEm"), any());
        verify(transacao).create(reservaRef, reserva);
        verify(movimentacaoRepository).salvar(eq(transacao), any(Movimentacao.class));
    }

    @Test
    void semEstoqueSuficienteNaoGravaNada() throws Exception {
        reservaNoBanco(null);
        produtoNoBanco(1, true);

        assertThrows(EstoqueInsuficienteException.class, () -> reservaService.reservar(pedido(2)));
        verifyNoInteractions(movimentacaoRepository, eventoRepository);
        verify(transacao, never()).create(eq(reservaRef), any(Object.class));
    }

    @Test
    void itensRepetidosSaoSomados() throws Exception {
        reservaNoBanco(null);
        produtoNoBanco(3, true);

        // 1 + 2 do mesmo produto = 3: zera o estoque
        Reserva reserva = reservaService.reservar(pedido(1, 2));

        assertEquals(1, reserva.getItens().size());
        assertEquals(3, reserva.getItens().get(0).getQuantidade());
        verify(transacao).update(eq(produtoRef), eq("quantidade"), eq(0), eq("atualizadoEm"), any());
    }

    @Test
    void estoqueAbaixoDoMinimoGeraEventoDeAlerta() throws Exception {
        reservaNoBanco(null);
        produtoNoBanco(2, true); // mínimo é 1

        reservaService.reservar(pedido(1));

        ArgumentCaptor<Evento> eventos = ArgumentCaptor.forClass(Evento.class);
        verify(eventoRepository, times(2)).salvar(eq(transacao), eventos.capture());
        assertEquals("ESTOQUE_BAIXO", eventos.getAllValues().get(0).getTipo());
        assertEquals("ESTOQUE_RESERVADO", eventos.getAllValues().get(1).getTipo());
    }

    @Test
    void produtoDesativadoNaoPodeSerReservado() throws Exception {
        reservaNoBanco(null);
        produtoNoBanco(5, false);

        assertThrows(NaoEncontradoException.class, () -> reservaService.reservar(pedido(1)));
    }

    @Test
    void mesmoPedidoDuasVezesNaoBaixaDeNovo() throws Exception {
        reservaNoBanco("RESERVADA");

        Reserva reserva = reservaService.reservar(pedido(1));

        assertEquals("RESERVADA", reserva.getStatus());
        verify(transacao, never()).get(produtoRef);
        verifyNoInteractions(movimentacaoRepository, eventoRepository);
    }

    @Test
    void pedidoJaCanceladoNaoReserva() {
        reservaNoBanco("CANCELADA");
        assertThrows(EstoqueInsuficienteException.class, () -> reservaService.reservar(pedido(1)));
    }

    @Test
    void liberarSemReservaDeixaMarcaDeCancelado() throws Exception {
        reservaNoBanco(null);

        String resultado = reservaService.liberar("pedido1");

        assertEquals("SEM_RESERVA", resultado);
        ArgumentCaptor<Reserva> marca = ArgumentCaptor.forClass(Reserva.class);
        verify(transacao).create(eq(reservaRef), marca.capture());
        assertEquals("CANCELADA", marca.getValue().getStatus());
    }

    @Test
    void liberarReservaJaLiberadaNaoFazNada() throws Exception {
        reservaNoBanco("LIBERADA");

        assertEquals("LIBERADA", reservaService.liberar("pedido1"));
        verifyNoInteractions(movimentacaoRepository, eventoRepository);
    }

    @Test
    void liberarComIdInvalidoEhRecusado() {
        assertThrows(IllegalArgumentException.class, () -> reservaService.liberar("../x"));
        verifyNoInteractions(firestore);
    }
}
