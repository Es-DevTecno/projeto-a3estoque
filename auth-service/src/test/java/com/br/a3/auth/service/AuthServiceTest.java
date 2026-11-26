package com.br.a3.auth.service;

import com.br.a3.auth.client.FirebaseLoginClient;
import com.br.a3.auth.dto.CadastroRequest;
import com.br.a3.auth.dto.LoginRequest;
import com.br.a3.auth.dto.TokenResponse;
import com.br.a3.auth.exception.CredenciaisInvalidasException;
import com.br.a3.auth.exception.EmailJaCadastradoException;
import com.br.a3.auth.exception.MuitasTentativasException;
import com.br.a3.auth.exception.ServicoIndisponivelException;
import com.br.a3.auth.model.Usuario;
import com.br.a3.auth.repository.EventoRepository;
import com.br.a3.auth.repository.UsuarioRepository;
import com.google.api.core.ApiFutures;
import com.google.cloud.firestore.DocumentReference;
import com.google.cloud.firestore.Firestore;
import com.google.firebase.auth.AuthErrorCode;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseAuthException;
import com.google.firebase.auth.UserRecord;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

// Testes do AuthService sem Firebase de verdade: tudo que fala com o Firebase é "mock" (falso)
class AuthServiceTest {

    private FirebaseAuth firebaseAuth;
    private Firestore firestore;
    private UsuarioRepository usuarioRepository;
    private EventoRepository eventoRepository;
    private FirebaseLoginClient loginClient;
    private TentativasLoginService tentativas;
    private AuthService authService;

    @BeforeEach
    void preparar() {
        firebaseAuth = mock(FirebaseAuth.class);
        firestore = mock(Firestore.class);
        usuarioRepository = mock(UsuarioRepository.class);
        eventoRepository = mock(EventoRepository.class);
        loginClient = mock(FirebaseLoginClient.class);
        tentativas = new TentativasLoginService(); // esse é simples, usamos o de verdade
        authService = new AuthService(firebaseAuth, firestore, usuarioRepository, eventoRepository, loginClient, tentativas);
        ReflectionTestUtils.setField(authService, "emailsAdmin", "admin@a3.com, Chefe@A3.com");
    }

    private CadastroRequest cadastro(String email) {
        CadastroRequest request = new CadastroRequest();
        request.setNome("  Ana  ");
        request.setEmail(email);
        request.setSenha("senha1234");
        request.setAceiteTermos(true);
        return request;
    }

    private LoginRequest login(String email, String senha) {
        LoginRequest request = new LoginRequest();
        request.setEmail(email);
        request.setSenha(senha);
        return request;
    }

    @Test
    void ehAdminReconheceEmailDaLista() {
        assertTrue(authService.ehAdmin("admin@a3.com"));
        // a lista tem espaço e letra maiúscula, mesmo assim tem que achar
        assertTrue(authService.ehAdmin("chefe@a3.com"));
    }

    @Test
    void ehAdminRecusaEmailForaDaLista() {
        assertFalse(authService.ehAdmin("ana@a3.com"));
        assertFalse(authService.ehAdmin(""));
    }

    @Test
    void ehAdminComListaVaziaNinguemEhAdmin() {
        ReflectionTestUtils.setField(authService, "emailsAdmin", "");
        assertFalse(authService.ehAdmin("admin@a3.com"));
    }

    @Test
    void cadastroDeAdminColocaPapelNoToken() throws Exception {
        UserRecord registro = mock(UserRecord.class);
        when(registro.getUid()).thenReturn("uid-1");
        when(firebaseAuth.createUser(any(UserRecord.CreateRequest.class))).thenReturn(registro);
        when(usuarioRepository.referencia("uid-1")).thenReturn(mock(DocumentReference.class));
        doReturn(ApiFutures.immediateFuture(null)).when(firestore).runTransaction(any());

        Usuario usuario = authService.cadastrar(cadastro("  ADMIN@a3.com "));

        assertEquals("uid-1", usuario.getId());
        assertEquals("admin@a3.com", usuario.getEmail()); // e-mail sempre minúsculo
        assertEquals("Ana", usuario.getNome());           // nome sem espaços sobrando
        assertEquals("ADMIN", usuario.getPapel());
        assertEquals(AuthService.VERSAO_TERMOS, usuario.getVersaoTermos());
        assertFalse(usuario.getAceitaMarketing());        // não marcou: fica false

        Map<String, Object> claims = new HashMap<>();
        claims.put("papel", "ADMIN");
        verify(firebaseAuth).setCustomUserClaims("uid-1", claims);
    }

    @Test
    void cadastroNormalViraCliente() throws Exception {
        UserRecord registro = mock(UserRecord.class);
        when(registro.getUid()).thenReturn("uid-2");
        when(firebaseAuth.createUser(any(UserRecord.CreateRequest.class))).thenReturn(registro);
        when(usuarioRepository.referencia("uid-2")).thenReturn(mock(DocumentReference.class));
        doReturn(ApiFutures.immediateFuture(null)).when(firestore).runTransaction(any());

        Usuario usuario = authService.cadastrar(cadastro("ana@a3.com"));

        assertEquals("CLIENTE", usuario.getPapel());
    }

    @Test
    void cadastroComEmailRepetidoDaErro() throws Exception {
        FirebaseAuthException erro = mock(FirebaseAuthException.class);
        when(erro.getAuthErrorCode()).thenReturn(AuthErrorCode.EMAIL_ALREADY_EXISTS);
        when(firebaseAuth.createUser(any(UserRecord.CreateRequest.class))).thenThrow(erro);

        assertThrows(EmailJaCadastradoException.class, () -> authService.cadastrar(cadastro("ana@a3.com")));
        verifyNoInteractions(firestore);
    }

    @Test
    void cadastroDesfazLoginSeNaoSalvarOPerfil() throws Exception {
        UserRecord registro = mock(UserRecord.class);
        when(registro.getUid()).thenReturn("uid-3");
        when(firebaseAuth.createUser(any(UserRecord.CreateRequest.class))).thenReturn(registro);
        when(usuarioRepository.referencia("uid-3")).thenReturn(mock(DocumentReference.class));
        // a transação do Firestore falha
        doReturn(ApiFutures.immediateFailedFuture(new RuntimeException("Firestore fora do ar")))
                .when(firestore).runTransaction(any());

        assertThrows(ServicoIndisponivelException.class, () -> authService.cadastrar(cadastro("ana@a3.com")));
        // o login criado no Firebase Auth tem que ser apagado
        verify(firebaseAuth).deleteUser("uid-3");
    }

    @Test
    void loginCertoDevolveTokenComEmailMinusculo() {
        TokenResponse tokens = new TokenResponse("id-token", "refresh", 3600L, "uid-1");
        when(loginClient.login("ana@a3.com", "senha1234")).thenReturn(tokens);

        TokenResponse resposta = authService.login(login(" Ana@A3.com ", "senha1234"));

        assertEquals("id-token", resposta.getIdToken());
    }

    @Test
    void senhaErradaRepassaOErro() {
        when(loginClient.login(anyString(), anyString())).thenThrow(new CredenciaisInvalidasException("E-mail ou senha inválidos"));

        assertThrows(CredenciaisInvalidasException.class, () -> authService.login(login("ana@a3.com", "errada123")));
    }

    @Test
    void cincoSenhasErradasBloqueiamOLogin() {
        when(loginClient.login(anyString(), anyString())).thenThrow(new CredenciaisInvalidasException("E-mail ou senha inválidos"));
        for (int i = 0; i < 5; i++) {
            assertThrows(CredenciaisInvalidasException.class, () -> authService.login(login("ana@a3.com", "errada123")));
        }

        // na sexta vez nem chega a chamar o Firebase
        assertThrows(MuitasTentativasException.class, () -> authService.login(login("ana@a3.com", "senha1234")));
        verify(loginClient, times(5)).login(anyString(), anyString());
    }
}
