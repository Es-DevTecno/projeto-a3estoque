package com.br.a3.pedido.service;

import com.br.a3.pedido.client.EstoqueClient;
import com.br.a3.pedido.dto.ItemPedidoRequest;
import com.br.a3.pedido.dto.PedidoRequest;
import com.br.a3.pedido.dto.ReservaResponse;
import com.br.a3.pedido.exception.EstoqueInsuficienteException;
import com.br.a3.pedido.exception.NaoEncontradoException;
import com.br.a3.pedido.exception.PedidoInvalidoException;
import com.br.a3.pedido.exception.ServicoIndisponivelException;
import com.br.a3.pedido.model.Evento;
import com.br.a3.pedido.model.ItemPedido;
import com.br.a3.pedido.model.Pedido;
import com.br.a3.pedido.repository.EventoRepository;
import com.br.a3.pedido.repository.PedidoRepository;
import com.google.cloud.Timestamp;
import com.google.cloud.firestore.DocumentReference;
import com.google.cloud.firestore.DocumentSnapshot;
import com.google.cloud.firestore.Firestore;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.concurrent.ExecutionException;

/*
 * Como um pedido é criado:
 * 1. salva o pedido como PENDENTE;
 * 2. pede para o estoque-service reservar os itens (lá fica a transação que resolve a concorrência);
 * 3. se reservou: CONFIRMADO. Se faltou estoque: REJEITADO.
 *    Se o estoque não respondeu: FALHOU, e o evento PEDIDO_FALHOU faz o worker devolver
 *    a reserva caso ela tenha chegado a acontecer.
 * Toda mudança de status salva um evento junto, na mesma transação.
 */
@Service
public class PedidoService {

    private static final Logger log = LoggerFactory.getLogger(PedidoService.class);

    private final Firestore firestore;
    private final PedidoRepository pedidoRepository;
    private final EventoRepository eventoRepository;
    private final EstoqueClient estoqueClient;

    public PedidoService(Firestore firestore, PedidoRepository pedidoRepository,
                         EventoRepository eventoRepository, EstoqueClient estoqueClient) {
        this.firestore = firestore;
        this.pedidoRepository = pedidoRepository;
        this.eventoRepository = eventoRepository;
        this.estoqueClient = estoqueClient;
    }

    public Pedido criar(PedidoRequest request, String usuarioId) throws ExecutionException, InterruptedException {
        DocumentReference ref = pedidoRepository.novaReferencia();

        Pedido pedido = new Pedido();
        pedido.setUsuarioId(usuarioId);
        pedido.setStatus("PENDENTE");
        pedido.setTotal(0.0);
        pedido.setCriadoEm(Timestamp.now());
        for (ItemPedidoRequest item : request.getItens()) {
            pedido.getItens().add(new ItemPedido(item.getProdutoId(), item.getQuantidade()));
        }
        ref.set(pedido).get();
        pedido.setId(ref.getId());

        try {
            ReservaResponse reserva = estoqueClient.reservar(pedido.getId(), usuarioId, pedido.getItens());
            pedido.setItens(reserva.getItens());
            pedido.setTotal(reserva.getTotal());
            mudarStatus(pedido, "CONFIRMADO", null, "PEDIDO_CONFIRMADO");

        } catch (EstoqueInsuficienteException | PedidoInvalidoException e) {
            mudarStatus(pedido, "REJEITADO", e.getMessage(), "PEDIDO_REJEITADO");
            throw e;

        } catch (RuntimeException e) {
            log.warn("Estoque não respondeu para o pedido {}", pedido.getId(), e);
            mudarStatus(pedido, "FALHOU", "Estoque indisponível", "PEDIDO_FALHOU");
            throw new ServicoIndisponivelException("Não foi possível concluir o pedido agora. Tente de novo.");
        }

        return pedido;
    }

    public Pedido buscar(String id, String usuarioId, boolean admin) throws ExecutionException, InterruptedException {
        validarId(id);
        Pedido pedido = pedidoRepository.buscarPorId(id);

        // pedido de outra pessoa responde 404, como se não existisse (evita IDOR)
        if (pedido == null || (!admin && !pedido.getUsuarioId().equals(usuarioId))) {
            throw new NaoEncontradoException("Pedido não encontrado");
        }
        return pedido;
    }

    public List<Pedido> listar(String usuarioId, boolean admin, boolean todos) throws ExecutionException, InterruptedException {
        if (admin && todos) {
            return pedidoRepository.listar(null);
        }
        return pedidoRepository.listar(usuarioId);
    }

    public Pedido cancelar(String id, String usuarioId, boolean admin) throws ExecutionException, InterruptedException {
        buscar(id, usuarioId, admin);
        DocumentReference ref = pedidoRepository.referencia(id);

        // transação: se duas pessoas cancelarem ao mesmo tempo, só uma gera o evento
        Transacao.executar(firestore.runTransaction(transacao -> {
            DocumentSnapshot documento = transacao.get(ref).get();
            Pedido atual = PedidoRepository.converter(documento);
            if (!"CONFIRMADO".equals(atual.getStatus())) {
                throw new PedidoInvalidoException("Só é possível cancelar pedido confirmado");
            }
            transacao.update(ref, "status", "CANCELADO", "atualizadoEm", Timestamp.now());
            // o estoque volta de forma assíncrona: o worker lê este evento e chama o estoque-service
            eventoRepository.salvar(transacao, new Evento("PEDIDO_CANCELADO", id, atual.getUsuarioId(), null, null));
            return null;
        }));

        return buscar(id, usuarioId, admin);
    }

    // LGPD: chamado pelo worker quando um usuário exclui a conta
    public int anonimizar(String usuarioId) throws ExecutionException, InterruptedException {
        validarId(usuarioId);
        return pedidoRepository.anonimizarPorUsuario(usuarioId);
    }

    private void mudarStatus(Pedido pedido, String status, String motivo, String tipoEvento) throws InterruptedException {
        pedido.setStatus(status);
        pedido.setMotivo(motivo);
        pedido.setAtualizadoEm(Timestamp.now());
        DocumentReference ref = pedidoRepository.referencia(pedido.getId());

        Transacao.executar(firestore.runTransaction(transacao -> {
            transacao.set(ref, pedido);
            eventoRepository.salvar(transacao, new Evento(tipoEvento, pedido.getId(), pedido.getUsuarioId(), null, motivo));
            return null;
        }));
    }

    private void validarId(String id) {
        if (id == null || !id.matches("[A-Za-z0-9_-]{1,64}")) {
            throw new IllegalArgumentException("Id inválido");
        }
    }
}
