package com.br.a3.auth.dto;

// Devolvido no login. O front manda o idToken no header: Authorization: Bearer <idToken>
public class TokenResponse {

    private String idToken;
    private String refreshToken;
    private Long expiraEmSegundos;
    private String usuarioId;

    public TokenResponse(String idToken, String refreshToken, Long expiraEmSegundos, String usuarioId) {
        this.idToken = idToken;
        this.refreshToken = refreshToken;
        this.expiraEmSegundos = expiraEmSegundos;
        this.usuarioId = usuarioId;
    }

    public String getIdToken() { return idToken; }
    public String getRefreshToken() { return refreshToken; }
    public Long getExpiraEmSegundos() { return expiraEmSegundos; }
    public String getUsuarioId() { return usuarioId; }
}
