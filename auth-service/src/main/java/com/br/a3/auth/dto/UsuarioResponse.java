package com.br.a3.auth.dto;

import com.br.a3.auth.model.Usuario;

public class UsuarioResponse {

    private String id;
    private String nome;
    private String email;
    private String papel;

    public UsuarioResponse(Usuario usuario) {
        this.id = usuario.getId();
        this.nome = usuario.getNome();
        this.email = usuario.getEmail();
        this.papel = usuario.getPapel();
    }

    public String getId() { return id; }
    public String getNome() { return nome; }
    public String getEmail() { return email; }
    public String getPapel() { return papel; }
}
