package com.br.a3.estoque.service;

import com.br.a3.estoque.dto.ItemRequest;
import com.br.a3.estoque.dto.ReservaRequest;
import com.br.a3.estoque.exception.EstoqueInsuficienteException;
import com.br.a3.estoque.exception.NaoEncontradoException;
import com.br.a3.estoque.model.Evento;
import com.br.a3.estoque.model.ItemReserva;
import com.br.a3.estoque.model.Movimentacao;
import com.br.a3.estoque.model.Produto;
import com.br.a3.estoque.model.Reserva;
import com.br.a3.estoque.repository.EventoRepository;
import com.br.a3.estoque.repository.MovimentacaoRepository;
import com.br.a3.estoque.repository.ProdutoRepository;
import com.br.a3.estoque.repository.ReservaRepository;
import com.google.cloud.Timestamp;
import com.google.cloud.firestore.DocumentReference;
import com.google.cloud.firestore.DocumentSnapshot;
import com.google.cloud.firestore.Firestore;
import com.google.cloud.firestore.TransactionOptions;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/*
 * CONCORRÊNCIA
 * Problema: dois clientes compram a última unidade ao mesmo tempo. Os dois leem "quantidade = 1"
 * e os dois gravam "0". O sistema venderia 2 unidades, mas só tinha 1.
 *
 * Solução: runTransaction do Firestore. Ele lê os documentos e, na hora de salvar, confere se
 * alguém alterou algum deles nesse meio tempo. Se alterou, desfaz tudo e roda a transação de novo
 * com os dados atualizados. Na segunda vez o perdedor lê "quantidade = 0" e recebe erro 409.
 */
@Service
public class ReservaService {

    // Com muita gente comprando o mesmo produto, a transação pode precisar repetir várias vezes.
    // O padrão do Firestore é 5 tentativas; aqui deixamos 25.
    private static final TransactionOptions OPCOES = TransactionOptions.createReadWriteOptionsBuilder()
            .setNumberOfAttempts(25)
            .build();

    private final Firestore firestore;
    private final ProdutoRepository produtoRepository;
    private final ReservaRepository reservaRepository;
    private final MovimentacaoRepository movimentacaoRepository;
    private final EventoRepository eventoRepository;

    public ReservaService(Firestore firestore, ProdutoRepository produtoRepository, ReservaRepository reservaRepository,
                          MovimentacaoRepository movimentacaoRepository, EventoRepository eventoRepository) {
        this.firestore = firestore;
        this.produtoRepository = produtoRepository;
        this.reservaRepository = reservaRepository;
        this.movimentacaoRepository = movimentacaoRepository;
        this.eventoRepository = eventoRepository;
    }

    public Reserva reservar(ReservaRequest request) throws InterruptedException {
        // junta itens repetidos (ex.: 2x o mesmo produto vira 1 item com quantidade somada)
        Map<String, Integer> quantidades = new LinkedHashMap<>();
        for (ItemRequest item : request.getItens()) {
            quantidades.merge(item.getProdutoId(), item.getQuantidade(), Integer::sum);
        }

        DocumentReference reservaRef = reservaRepository.referencia(request.getPedidoId());

        return Transacao.executar(firestore.runTransaction(transacao -> {
            // 1) LEITURAS (no Firestore, tudo que for ler tem que vir antes das escritas)
            DocumentSnapshot reservaExistente = transacao.get(reservaRef).get();
            if (reservaExistente.exists()) {
                Reserva anterior = reservaExistente.toObject(Reserva.class);
                if ("CANCELADA".equals(anterior.getStatus()) || "LIBERADA".equals(anterior.getStatus())) {
                    // o pedido já foi cancelado antes desta reserva chegar: não pode baixar o estoque
                    throw new EstoqueInsuficienteException("Pedido já cancelado");
                }
                // esse pedido já foi reservado antes (ex.: retry). Devolve a mesma reserva, sem baixar de novo.
                return anterior;
            }

            List<Produto> produtos = new ArrayList<>();
            for (String produtoId : quantidades.keySet()) {
                DocumentSnapshot documento = transacao.get(produtoRepository.referencia(produtoId)).get();
                if (!documento.exists() || !Boolean.TRUE.equals(documento.getBoolean("ativo"))) {
                    throw new NaoEncontradoException("Produto não encontrado: " + produtoId);
                }
                produtos.add(ProdutoRepository.converter(documento));
            }

            // 2) VALIDAÇÃO: se faltar qualquer item, nada é salvo
            for (Produto produto : produtos) {
                int pedido = quantidades.get(produto.getId());
                if (produto.getQuantidade() < pedido) {
                    throw new EstoqueInsuficienteException("Estoque insuficiente para " + produto.getNome()
                            + " (disponível: " + produto.getQuantidade() + ", pedido: " + pedido + ")");
                }
            }

            // 3) ESCRITAS: baixa do estoque, histórico, reserva e evento, tudo no mesmo commit
            Reserva reserva = new Reserva();
            reserva.setPedidoId(request.getPedidoId());
            reserva.setUsuarioId(request.getUsuarioId());
            reserva.setStatus("RESERVADA");
            reserva.setCriadaEm(Timestamp.now());
            double total = 0;

            for (Produto produto : produtos) {
                int pedido = quantidades.get(produto.getId());
                int novoSaldo = produto.getQuantidade() - pedido;

                transacao.update(produtoRepository.referencia(produto.getId()),
                        "quantidade", novoSaldo, "atualizadoEm", Timestamp.now());
                movimentacaoRepository.salvar(transacao, new Movimentacao(produto.getId(), "SAIDA", pedido,
                        novoSaldo, request.getPedidoId(), request.getUsuarioId()));

                if (novoSaldo <= produto.getEstoqueMinimo()) {
                    eventoRepository.salvar(transacao, new Evento("ESTOQUE_BAIXO", null, null, produto.getId(),
                            produto.getNome() + " ficou com " + novoSaldo + " unidade(s)"));
                }

                reserva.getItens().add(new ItemReserva(produto.getId(), produto.getNome(), pedido, produto.getPreco()));
                total = total + produto.getPreco() * pedido;
            }

            reserva.setTotal(Math.round(total * 100) / 100.0);
            transacao.create(reservaRef, reserva);
            eventoRepository.salvar(transacao, new Evento("ESTOQUE_RESERVADO", request.getPedidoId(),
                    request.getUsuarioId(), null, null));
            return reserva;
        }, OPCOES));
    }

    // Devolve os itens para o estoque (pedido cancelado ou que deu erro).
    // Pode ser chamado mais de uma vez sem problema: se já foi liberada, não faz nada.
    public String liberar(String pedidoId) throws InterruptedException {
        ProdutoService.validarId(pedidoId);
        DocumentReference reservaRef = reservaRepository.referencia(pedidoId);

        return Transacao.executar(firestore.runTransaction(transacao -> {
            DocumentSnapshot documento = transacao.get(reservaRef).get();
            if (!documento.exists()) {
                // A reserva ainda não chegou (ou nunca vai chegar). Deixamos uma marca "CANCELADA":
                // se a reserva chegar atrasada, ela vê a marca e não baixa o estoque.
                Reserva marca = new Reserva();
                marca.setPedidoId(pedidoId);
                marca.setStatus("CANCELADA");
                marca.setTotal(0.0);
                marca.setCriadaEm(Timestamp.now());
                transacao.create(reservaRef, marca);
                return "SEM_RESERVA";
            }
            Reserva reserva = documento.toObject(Reserva.class);
            if (!"RESERVADA".equals(reserva.getStatus())) {
                return reserva.getStatus();
            }

            // lê todos os produtos primeiro
            List<Produto> produtos = new ArrayList<>();
            for (ItemReserva item : reserva.getItens()) {
                DocumentSnapshot produtoDoc = transacao.get(produtoRepository.referencia(item.getProdutoId())).get();
                produtos.add(ProdutoRepository.converter(produtoDoc));
            }

            // depois devolve as quantidades
            for (int i = 0; i < produtos.size(); i++) {
                Produto produto = produtos.get(i);
                ItemReserva item = reserva.getItens().get(i);
                int novoSaldo = produto.getQuantidade() + item.getQuantidade();

                transacao.update(produtoRepository.referencia(produto.getId()),
                        "quantidade", novoSaldo, "atualizadoEm", Timestamp.now());
                movimentacaoRepository.salvar(transacao, new Movimentacao(produto.getId(), "ESTORNO",
                        item.getQuantidade(), novoSaldo, pedidoId, null));
            }

            transacao.update(reservaRef, "status", "LIBERADA");
            eventoRepository.salvar(transacao, new Evento("ESTOQUE_LIBERADO", pedidoId, reserva.getUsuarioId(), null, null));
            return "LIBERADA";
        }, OPCOES));
    }
}
