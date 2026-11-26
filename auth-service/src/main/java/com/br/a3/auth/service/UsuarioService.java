package com.br.a3.auth.service;

import com.br.a3.auth.dto.AtualizarUsuarioRequest;
import com.br.a3.auth.exception.NaoEncontradoException;
import com.br.a3.auth.exception.ServicoIndisponivelException;
import com.br.a3.auth.model.Evento;
import com.br.a3.auth.model.Usuario;
import com.br.a3.auth.repository.EventoRepository;
import com.br.a3.auth.repository.UsuarioRepository;
import com.google.cloud.Timestamp;
import com.google.cloud.firestore.DocumentReference;
import com.google.cloud.firestore.Firestore;
import com.google.firebase.auth.AuthErrorCode;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseAuthException;
import com.google.firebase.auth.UserRecord;
import org.springframework.stereotype.Service;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ExecutionException;

// Direitos do titular dos dados (LGPD, art. 18)
@Service
public class UsuarioService {

    private final FirebaseAuth firebaseAuth;
    private final Firestore firestore;
    private final UsuarioRepository usuarioRepository;
    private final EventoRepository eventoRepository;

    public UsuarioService(FirebaseAuth firebaseAuth, Firestore firestore,
                          UsuarioRepository usuarioRepository, EventoRepository eventoRepository) {
        this.firebaseAuth = firebaseAuth;
        this.firestore = firestore;
        this.usuarioRepository = usuarioRepository;
        this.eventoRepository = eventoRepository;
    }

    public Usuario buscar(String id) throws ExecutionException, InterruptedException {
        Usuario usuario = usuarioRepository.buscarPorId(id);
        if (usuario == null) {
            throw new NaoEncontradoException("Usuário não encontrado");
        }
        return usuario;
    }

    // art. 18, III: corrigir dados
    public Usuario atualizar(String id, AtualizarUsuarioRequest request) throws ExecutionException, InterruptedException {
        buscar(id);
        String nome = request.getNome().trim();
        try {
            firebaseAuth.updateUser(new UserRecord.UpdateRequest(id).setDisplayName(nome));
        } catch (FirebaseAuthException e) {
            throw new ServicoIndisponivelException("Não foi possível atualizar agora");
        }
        usuarioRepository.referencia(id).update("nome", nome, "atualizadoEm", Timestamp.now()).get();
        return buscar(id);
    }

    // art. 8, §5: o consentimento pode ser revogado a qualquer momento
    public Usuario alterarConsentimento(String id, boolean aceitaMarketing) throws ExecutionException, InterruptedException {
        buscar(id);
        usuarioRepository.referencia(id).update("aceitaMarketing", aceitaMarketing,
                "marketingAtualizadoEm", Timestamp.now()).get();
        return buscar(id);
    }

    // art. 18, I, II e V: confirmar, acessar e levar os dados (JSON)
    public Map<String, Object> meusDados(String id) throws ExecutionException, InterruptedException {
        Usuario usuario = buscar(id);

        Map<String, Object> dados = new LinkedHashMap<>();
        dados.put("controlador", "Projeto A3 Estoque (trabalho acadêmico UniRitter)");
        dados.put("finalidade", "login, controle de acesso e processamento de pedidos");
        dados.put("id", usuario.getId());
        dados.put("nome", usuario.getNome());
        dados.put("email", usuario.getEmail());
        dados.put("papel", usuario.getPapel());
        dados.put("criadoEm", texto(usuario.getCriadoEm()));
        dados.put("versaoTermos", usuario.getVersaoTermos());
        dados.put("termosAceitosEm", texto(usuario.getTermosAceitosEm()));
        dados.put("aceitaMarketing", usuario.getAceitaMarketing());
        dados.put("marketingAtualizadoEm", texto(usuario.getMarketingAtualizadoEm()));
        dados.put("pedidos", "consulte GET /pedidos");
        return dados;
    }

    // art. 18, VI: eliminação. Apaga o login e o perfil e avisa os outros serviços pelo evento USUARIO_EXCLUIDO.
    // O worker recebe esse evento e pede para o pedido-service anonimizar os pedidos.
    public void excluir(String id) throws InterruptedException {
        try {
            firebaseAuth.revokeRefreshTokens(id);
            firebaseAuth.deleteUser(id);
        } catch (FirebaseAuthException e) {
            if (e.getAuthErrorCode() != AuthErrorCode.USER_NOT_FOUND) {
                throw new ServicoIndisponivelException("Não foi possível excluir agora");
            }
        }

        DocumentReference ref = usuarioRepository.referencia(id);
        Transacao.executar(firestore.runTransaction(transacao -> {
            transacao.delete(ref);
            eventoRepository.salvar(transacao, new Evento("USUARIO_EXCLUIDO", null, id, null, null));
            return null;
        }));
    }

    private String texto(Timestamp data) {
        return data == null ? null : data.toString();
    }
}
