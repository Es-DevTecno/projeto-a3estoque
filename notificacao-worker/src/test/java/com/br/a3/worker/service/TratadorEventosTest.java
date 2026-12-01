package com.br.a3.worker.service;

import com.br.a3.worker.client.ServicosClient;
import com.br.a3.worker.model.Evento;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.ResourceAccessException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.*;

// Confere se cada tipo de evento chama a ação certa
class TratadorEventosTest {

    private ServicosClient servicos;
    private TratadorEventos tratador;

    @BeforeEach
    void preparar() {
        servicos = mock(ServicosClient.class);
        tratador = new TratadorEventos(servicos);
    }

    private Evento evento(String tipo) {
        Evento evento = new Evento();
        evento.setTipo(tipo);
        evento.setPedidoId("pedido1");
        evento.setUsuarioId("ana");
        evento.setMensagem("Mouse ficou com 1 unidade(s)");
        return evento;
    }

    @Test
    void pedidoCanceladoDevolveOEstoque() {
        when(servicos.liberarReserva("pedido1")).thenReturn("estoque LIBERADA");

        assertEquals("estoque LIBERADA", tratador.tratar(evento("PEDIDO_CANCELADO")));
        verify(servicos).liberarReserva("pedido1");
    }

    @Test
    void pedidoQueFalhouTambemDevolveOEstoque() {
        when(servicos.liberarReserva("pedido1")).thenReturn("estoque SEM_RESERVA");

        assertEquals("estoque SEM_RESERVA", tratador.tratar(evento("PEDIDO_FALHOU")));
    }

    @Test
    void usuarioExcluidoAnonimizaOsPedidos() {
        when(servicos.anonimizarPedidos("ana")).thenReturn("2 pedido(s) anonimizado(s)");

        assertEquals("2 pedido(s) anonimizado(s)", tratador.tratar(evento("USUARIO_EXCLUIDO")));
        verify(servicos).anonimizarPedidos("ana");
    }

    @Test
    void pedidoConfirmadoSoNotifica() {
        assertEquals("notificado", tratador.tratar(evento("PEDIDO_CONFIRMADO")));
        verifyNoInteractions(servicos);
    }

    @Test
    void pedidoRejeitadoSoNotifica() {
        assertEquals("notificado", tratador.tratar(evento("PEDIDO_REJEITADO")));
        verifyNoInteractions(servicos);
    }

    @Test
    void estoqueBaixoAvisaOAdmin() {
        assertEquals("alerta enviado", tratador.tratar(evento("ESTOQUE_BAIXO")));
    }

    @Test
    void tipoDesconhecidoNaoFazNada() {
        assertEquals("nada a fazer", tratador.tratar(evento("ESTOQUE_RESERVADO")));
        verifyNoInteractions(servicos);
    }

    @Test
    void erroNoServicoSobeParaOProcessadorTentarDeNovo() {
        when(servicos.liberarReserva("pedido1")).thenThrow(new ResourceAccessException("estoque fora do ar"));

        assertThrows(ResourceAccessException.class, () -> tratador.tratar(evento("PEDIDO_CANCELADO")));
    }
}
