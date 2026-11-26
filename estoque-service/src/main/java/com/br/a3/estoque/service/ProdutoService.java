package com.br.a3.estoque.service;

import com.br.a3.estoque.dto.ProdutoRequest;
import com.br.a3.estoque.exception.NaoEncontradoException;
import com.br.a3.estoque.model.Movimentacao;
import com.br.a3.estoque.model.Produto;
import com.br.a3.estoque.repository.MovimentacaoRepository;
import com.br.a3.estoque.repository.ProdutoRepository;
import com.google.cloud.Timestamp;
import com.google.cloud.firestore.DocumentReference;
import com.google.cloud.firestore.DocumentSnapshot;
import com.google.cloud.firestore.Firestore;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.concurrent.ExecutionException;

@Service
public class ProdutoService {

    private final Firestore firestore;
    private final ProdutoRepository produtoRepository;
    private final MovimentacaoRepository movimentacaoRepository;

    public ProdutoService(Firestore firestore, ProdutoRepository produtoRepository,
                          MovimentacaoRepository movimentacaoRepository) {
        this.firestore = firestore;
        this.produtoRepository = produtoRepository;
        this.movimentacaoRepository = movimentacaoRepository;
    }

    public List<Produto> listar() throws ExecutionException, InterruptedException {
        return produtoRepository.listarAtivos();
    }

    public Produto buscar(String id) throws ExecutionException, InterruptedException {
        validarId(id);
        Produto produto = produtoRepository.buscarPorId(id);
        if (produto == null || !Boolean.TRUE.equals(produto.getAtivo())) {
            throw new NaoEncontradoException("Produto não encontrado");
        }
        return produto;
    }

    public Produto criar(ProdutoRequest request, String adminId) throws ExecutionException, InterruptedException {
        DocumentReference ref = produtoRepository.novaReferencia();

        Produto produto = new Produto();
        produto.setNome(request.getNome().trim());
        produto.setDescricao(request.getDescricao());
        produto.setPreco(request.getPreco());
        produto.setQuantidade(request.getQuantidadeInicial() == null ? 0 : request.getQuantidadeInicial());
        produto.setEstoqueMinimo(request.getEstoqueMinimo() == null ? 0 : request.getEstoqueMinimo());
        produto.setAtivo(true);
        produto.setCriadoEm(Timestamp.now());

        // produto e primeira movimentação são salvos juntos
        Transacao.executar(firestore.runTransaction(transacao -> {
            transacao.create(ref, produto);
            if (produto.getQuantidade() > 0) {
                movimentacaoRepository.salvar(transacao, new Movimentacao(ref.getId(), "ENTRADA",
                        produto.getQuantidade(), produto.getQuantidade(), null, adminId));
            }
            return null;
        }));

        produto.setId(ref.getId());
        return produto;
    }

    // O saldo não muda aqui. Saldo só muda por entrada ou reserva (fica no histórico).
    public Produto atualizar(String id, ProdutoRequest request) throws ExecutionException, InterruptedException {
        Produto produto = buscar(id);
        produto.setNome(request.getNome().trim());
        produto.setDescricao(request.getDescricao());
        produto.setPreco(request.getPreco());
        if (request.getEstoqueMinimo() != null) {
            produto.setEstoqueMinimo(request.getEstoqueMinimo());
        }
        produto.setAtualizadoEm(Timestamp.now());

        DocumentReference ref = produtoRepository.referencia(id);
        ref.update("nome", produto.getNome(), "descricao", produto.getDescricao(), "preco", produto.getPreco(),
                "estoqueMinimo", produto.getEstoqueMinimo(), "atualizadoEm", produto.getAtualizadoEm()).get();
        return produto;
    }

    // Exclusão lógica: o produto some do catálogo, mas o histórico continua
    public void desativar(String id) throws ExecutionException, InterruptedException {
        buscar(id);
        produtoRepository.referencia(id).update("ativo", false, "atualizadoEm", Timestamp.now()).get();
    }

    // Entrada de mercadoria. Usa transação para não perder atualização se duas entradas chegarem juntas.
    public Produto entrada(String id, int quantidade, String adminId) throws ExecutionException, InterruptedException {
        validarId(id);
        DocumentReference ref = produtoRepository.referencia(id);

        Transacao.executar(firestore.runTransaction(transacao -> {
            DocumentSnapshot documento = transacao.get(ref).get();
            if (!documento.exists()) {
                throw new NaoEncontradoException("Produto não encontrado");
            }
            Produto produto = ProdutoRepository.converter(documento);
            int novoSaldo = produto.getQuantidade() + quantidade;

            transacao.update(ref, "quantidade", novoSaldo, "atualizadoEm", Timestamp.now());
            movimentacaoRepository.salvar(transacao, new Movimentacao(id, "ENTRADA", quantidade, novoSaldo, null, adminId));
            return null;
        }));

        return buscar(id);
    }

    public List<Movimentacao> movimentacoes(String id) throws ExecutionException, InterruptedException {
        validarId(id);
        return movimentacaoRepository.listarPorProduto(id);
    }

    // aceita só letras, números, - e _ (bloqueia coisas como "../")
    public static void validarId(String id) {
        if (id == null || !id.matches("[A-Za-z0-9_-]{1,64}")) {
            throw new IllegalArgumentException("Id inválido");
        }
    }
}
