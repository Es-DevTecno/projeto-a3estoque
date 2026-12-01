package com.br.a3.auth.service;

import com.br.a3.auth.client.FirebaseLoginClient;
import com.br.a3.auth.dto.CadastroRequest;
import com.br.a3.auth.dto.LoginRequest;
import com.br.a3.auth.dto.TokenResponse;
import com.br.a3.auth.exception.CredenciaisInvalidasException;
import com.br.a3.auth.exception.EmailJaCadastradoException;
import com.br.a3.auth.exception.MuitasTentativasException;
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
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

@Service
public class AuthService {

    private static final Logger log = LoggerFactory.getLogger(AuthService.class);
    public static final String VERSAO_TERMOS = "2026-11";

    private final FirebaseAuth firebaseAuth;
    private final Firestore firestore;
    private final UsuarioRepository usuarioRepository;
    private final EventoRepository eventoRepository;
    private final FirebaseLoginClient loginClient;
    private final TentativasLoginService tentativas;

    // e-mails que viram ADMIN no cadastro (configurado em ADMIN_EMAILS)
    @Value("${a3.admin-emails:}")
    private String emailsAdmin;

    public AuthService(FirebaseAuth firebaseAuth, Firestore firestore, UsuarioRepository usuarioRepository,
                       EventoRepository eventoRepository, FirebaseLoginClient loginClient,
                       TentativasLoginService tentativas) {
        this.firebaseAuth = firebaseAuth;
        this.firestore = firestore;
        this.usuarioRepository = usuarioRepository;
        this.eventoRepository = eventoRepository;
        this.loginClient = loginClient;
        this.tentativas = tentativas;
    }

    public Usuario cadastrar(CadastroRequest request) throws InterruptedException {
        String email = request.getEmail().trim().toLowerCase(Locale.ROOT);
        String papel = ehAdmin(email) ? "ADMIN" : "CLIENTE";

        // 1) cria o login no Firebase Authentication (ele guarda a senha com hash)
        UserRecord registro;
        try {
            UserRecord.CreateRequest novo = new UserRecord.CreateRequest()
                    .setEmail(email)
                    .setPassword(request.getSenha())
                    .setDisplayName(request.getNome().trim());
            registro = firebaseAuth.createUser(novo);

            // o papel vai dentro do token JWT (custom claim) e o gateway lê de lá
            Map<String, Object> claims = new HashMap<>();
            claims.put("papel", papel);
            firebaseAuth.setCustomUserClaims(registro.getUid(), claims);
        } catch (FirebaseAuthException e) {
            if (e.getAuthErrorCode() == AuthErrorCode.EMAIL_ALREADY_EXISTS) {
                throw new EmailJaCadastradoException("Não foi possível cadastrar com este e-mail");
            }
            log.warn("Erro no Firebase Auth ao cadastrar: {}", e.getAuthErrorCode());
            throw new ServicoIndisponivelException("Não foi possível cadastrar agora");
        }

        // 2) salva o perfil e o consentimento (LGPD) no Firestore
        Usuario usuario = new Usuario();
        usuario.setNome(request.getNome().trim());
        usuario.setEmail(email);
        usuario.setPapel(papel);
        usuario.setCriadoEm(Timestamp.now());
        usuario.setVersaoTermos(VERSAO_TERMOS);
        usuario.setTermosAceitosEm(Timestamp.now());
        usuario.setAceitaMarketing(Boolean.TRUE.equals(request.getAceiteMarketing()));
        usuario.setMarketingAtualizadoEm(Timestamp.now());

        DocumentReference ref = usuarioRepository.referencia(registro.getUid());
        try {
            Transacao.executar(firestore.runTransaction(transacao -> {
                transacao.create(ref, usuario);
                eventoRepository.salvar(transacao, new Evento("USUARIO_CADASTRADO", null, registro.getUid(), null, null));
                return null;
            }));
        } catch (RuntimeException e) {
            // se não salvou o perfil, apaga o login criado no passo 1 (não deixa cadastro pela metade)
            log.error("Erro ao salvar perfil, desfazendo cadastro", e);
            try {
                firebaseAuth.deleteUser(registro.getUid());
            } catch (FirebaseAuthException ignorada) {
                log.error("Não conseguiu desfazer o usuário {}", registro.getUid());
            }
            throw new ServicoIndisponivelException("Não foi possível cadastrar agora");
        }

        usuario.setId(registro.getUid());
        return usuario;
    }

    public TokenResponse login(LoginRequest request) {
        String email = request.getEmail().trim().toLowerCase(Locale.ROOT);

        if (tentativas.estaBloqueado(email)) {
            throw new MuitasTentativasException("Muitas tentativas. Aguarde 15 minutos.");
        }
        try {
            TokenResponse tokens = loginClient.login(email, request.getSenha());
            tentativas.registrarSucesso(email);
            return tokens;
        } catch (CredenciaisInvalidasException e) {
            tentativas.registrarFalha(email);
            throw e;
        }
    }

    public TokenResponse renovar(String refreshToken) {
        return loginClient.renovar(refreshToken);
    }

    // logout em todos os aparelhos: invalida os refresh tokens
    public void logout(String usuarioId) {
        try {
            firebaseAuth.revokeRefreshTokens(usuarioId);
        } catch (FirebaseAuthException e) {
            throw new ServicoIndisponivelException("Não foi possível sair agora");
        }
    }

    // sem "private" para o teste unitário conseguir chamar
    boolean ehAdmin(String email) {
        for (String admin : emailsAdmin.split(",")) {
            if (admin.trim().toLowerCase(Locale.ROOT).equals(email)) {
                return true;
            }
        }
        return false;
    }
}
