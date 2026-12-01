package com.br.a3.auth.model;

import com.google.cloud.Timestamp;
import com.google.cloud.firestore.annotation.Exclude;

// Perfil do usuário (coleção "usuarios"). A senha NÃO fica aqui: quem guarda é o Firebase Authentication.
// LGPD (minimização): só guardamos o necessário para o sistema funcionar.
public class Usuario {

    private String id;
    private String nome;
    private String email;
    private String papel; // ADMIN ou CLIENTE
    private Timestamp criadoEm;
    private Timestamp atualizadoEm;

    // LGPD: registro do consentimento (o que foi aceito e quando)
    private String versaoTermos;
    private Timestamp termosAceitosEm;
    private Boolean aceitaMarketing;
    private Timestamp marketingAtualizadoEm;

    public Usuario() {
    }

    @Exclude
    public String getId() { return id; }
    public void setId(String id) { this.id = id; }

    public String getNome() { return nome; }
    public void setNome(String nome) { this.nome = nome; }

    public String getEmail() { return email; }
    public void setEmail(String email) { this.email = email; }

    public String getPapel() { return papel; }
    public void setPapel(String papel) { this.papel = papel; }

    public Timestamp getCriadoEm() { return criadoEm; }
    public void setCriadoEm(Timestamp criadoEm) { this.criadoEm = criadoEm; }

    public Timestamp getAtualizadoEm() { return atualizadoEm; }
    public void setAtualizadoEm(Timestamp atualizadoEm) { this.atualizadoEm = atualizadoEm; }

    public String getVersaoTermos() { return versaoTermos; }
    public void setVersaoTermos(String versaoTermos) { this.versaoTermos = versaoTermos; }

    public Timestamp getTermosAceitosEm() { return termosAceitosEm; }
    public void setTermosAceitosEm(Timestamp termosAceitosEm) { this.termosAceitosEm = termosAceitosEm; }

    public Boolean getAceitaMarketing() { return aceitaMarketing; }
    public void setAceitaMarketing(Boolean aceitaMarketing) { this.aceitaMarketing = aceitaMarketing; }

    public Timestamp getMarketingAtualizadoEm() { return marketingAtualizadoEm; }
    public void setMarketingAtualizadoEm(Timestamp marketingAtualizadoEm) { this.marketingAtualizadoEm = marketingAtualizadoEm; }
}
