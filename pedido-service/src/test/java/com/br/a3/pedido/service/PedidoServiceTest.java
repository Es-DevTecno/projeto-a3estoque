package com.br.a3.pedido.service;

import com.br.a3.pedido.client.EstoqueClient;
import com.br.a3.pedido.dto.ItemPedidoRequest;
import com.br.a3.pedido.dto.PedidoRequest;
import com.br.a3.pedido.dto.ReservaResponse;
import com.br.a3.pedido.exception.EstoqueInsuficienteException;
import com.br.a3.pedido.exception.NaoEncontradoException;
import com.br.a3.pedido.exception.PedidoInvalidoException;
import com.br.a3.pedido.exception.ServicoIndisponivelException;
import com.br.a3.pedido.model.ItemPedido;
import com.br.a3.pedido.model.Pedido;
import com.br.a3.pedido.repository.EventoRepository;
import com.br.a3.pedido.repository.PedidoRepository;
import com.google.api.core.ApiFutures;
import com.google.cloud.firestore.DocumentReference;
import com.google.cloud.firestore.DocumentSnapshot;
import com.google.cloud.firestore.Firestore;
import com.google.cloud.firestore.Transaction;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.web.client.ResourceAccessException;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

// Testes do PedidoService: o estoque-service e o Firestore são falsos (mock)
class PedidoServiceTest {

    private Firestore firestore;
    private PedidoRepository pedidoRepository;
    private EventoRepository eventoRepository;
    private EstoqueClient estoqueClient;
    private PedidoService pedidoService;
    private DocumentReference ref;

    @BeforeEach
    void preparar() {
        firestore = mock(Firestore.class);
        pedidoRepository = mock(PedidoRepository.class);
        eventoRepository = mock(EventoRepository.class);
        estoqueClient = mock(EstoqueClient.class);
        pedidoService = new PedidoService(firestore, pedidoRepository, eventoRepository, estoqueClient);

        ref = mock(DocumentReference.class);
        when(ref.getId()).thenReturn("pedido1");
        doReturn(ApiFutures.immediateFuture(null)).when(ref).set(any(Object.class));
        when(pedidoRepository.novaReferencia()).thenReturn(ref);
        when(pedidoRepository.referencia("pedido1")).thenReturn(ref);
        // a transação que muda o status: só finge que salvou
        doReturn(ApiFutures.immediateFuture(null)).when(firestore).runTransaction(any());
    }

    private PedidoRequest pedidoDeUmMouse() {
        ItemPedidoRequest item = new ItemPedidoRequest();
        item.setProdutoId("p1");
        item.setQuantidade(2);
        List<ItemPedidoRequest> itens = new ArrayList<>();
        itens.add(item);
        PedidoRequest request = new PedidoRequest();
        request.setItens(itens);
        return request;
    }

    private Pedido pedidoDa(String usuarioId, String status) {
        Pedido pedido = new Pedido();
        pedido.setId("pedido1");
        pedido.setUsuarioId(usuarioId);
        pedido.setStatus(status);
        return pedido;
    }

    // pega o pedido que foi salvo no banco (para ver o status final)
    private Pedido pedidoSalvo() {
        ArgumentCaptor<Object> salvo = ArgumentCaptor.forClass(Object.class);
        verify(ref).set(salvo.capture());
        return (Pedido) salvo.getValue();
    }

    @Test
    void pedidoComEstoqueFicaConfirmadoComPrecoDoServidor() throws Exception {
        ItemPedido item = new ItemPedido("p1", 2);
        item.setNome("Mouse");
        item.setPrecoUnitario(99.9);
        List<ItemPedido> itens = new ArrayList<>();
        itens.add(item);
        ReservaResponse reserva = new ReservaResponse();
        reserva.setItens(itens);
        reserva.setTotal(199.8);
        when(estoqueClient.reservar(eq("pedido1"), eq("ana"), anyList())).thenReturn(reserva);

        Pedido pedido = pedidoService.criar(pedidoDeUmMouse(), "ana");

        assertEquals("CONFIRMADO", pedido.getStatus());
        assertEquals(199.8, pedido.getTotal());
        assertEquals("Mouse", pedido.getItens().get(0).getNome());
        assertEquals("ana", pedido.getUsuarioId());
    }

    @Test
    void semEstoqueOPedidoFicaRejeitado() {
        when(estoqueClient.reservar(anyString(), anyString(), anyList()))
                .thenThrow(new EstoqueInsuficienteException("Estoque insuficiente para Mouse"));

        assertThrows(EstoqueInsuficienteException.class, () -> pedidoService.criar(pedidoDeUmMouse(), "ana"));
        assertEquals("REJEITADO", pedidoSalvo().getStatus());
        assertEquals("Estoque insuficiente para Mouse", pedidoSalvo().getMotivo());
    }

    @Test
    void estoqueForaDoArDeixaOPedidoComoFalhou() {
        when(estoqueClient.reservar(anyString(), anyString(), anyList()))
                .thenThrow(new ResourceAccessException("timeout"));

        assertThrows(ServicoIndisponivelException.class, () -> pedidoService.criar(pedidoDeUmMouse(), "ana"));
        assertEquals("FALHOU", pedidoSalvo().getStatus());
    }

    @Test
    void donoConsegueVerOPedido() throws Exception {
        when(pedidoRepository.buscarPorId("pedido1")).thenReturn(pedidoDa("ana", "CONFIRMADO"));
        assertEquals("pedido1", pedidoService.buscar("pedido1", "ana", false).getId());
    }

    @Test
    void outroClienteNaoVeOPedido() throws Exception {
        // IDOR: a Bia tenta ver o pedido da Ana e recebe 404, como se não existisse
        when(pedidoRepository.buscarPorId("pedido1")).thenReturn(pedidoDa("ana", "CONFIRMADO"));
        assertThrows(NaoEncontradoException.class, () -> pedidoService.buscar("pedido1", "bia", false));
    }

    @Test
    void adminVePedidoDeQualquerUm() throws Exception {
        when(pedidoRepository.buscarPorId("pedido1")).thenReturn(pedidoDa("ana", "CONFIRMADO"));
        assertNotNull(pedidoService.buscar("pedido1", "admin", true));
    }

    @Test
    void idInvalidoEhRecusado() {
        assertThrows(IllegalArgumentException.class, () -> pedidoService.buscar("../../x", "ana", false));
    }

    @Test
    void soAdminListaTodosOsPedidos() throws Exception {
        pedidoService.listar("admin", true, true);
        verify(pedidoRepository).listar(null);

        // cliente pedindo "todos=true" continua vendo só os dele
        pedidoService.listar("ana", false, true);
        verify(pedidoRepository).listar("ana");
    }

    @Test
    void naoCancelaPedidoDeOutraPessoa() throws Exception {
        when(pedidoRepository.buscarPorId("pedido1")).thenReturn(pedidoDa("ana", "CONFIRMADO"));

        assertThrows(NaoEncontradoException.class, () -> pedidoService.cancelar("pedido1", "bia", false));
        verifyNoInteractions(firestore);
    }

    @Test
    @SuppressWarnings("unchecked")
    void soCancelaPedidoConfirmado() throws Exception {
        when(pedidoRepository.buscarPorId("pedido1")).thenReturn(pedidoDa("ana", "REJEITADO"));
        Transaction transacao = mock(Transaction.class);
        DocumentSnapshot documento = mock(DocumentSnapshot.class);
        when(documento.getId()).thenReturn("pedido1");
        when(documento.toObject(Pedido.class)).thenReturn(pedidoDa("ana", "REJEITADO"));
        when(transacao.get(ref)).thenReturn(ApiFutures.immediateFuture(documento));
        // aqui o código da transação roda de verdade, com a Transaction falsa
        doAnswer(invocacao -> {
            Transaction.Function<Object> funcao = invocacao.getArgument(0);
            try {
                return ApiFutures.immediateFuture(funcao.updateCallback(transacao));
            } catch (Exception e) {
                return ApiFutures.immediateFailedFuture(e);
            }
        }).when(firestore).runTransaction(any());

        assertThrows(PedidoInvalidoException.class, () -> pedidoService.cancelar("pedido1", "ana", false));
        verifyNoInteractions(eventoRepository);
    }
}
