package com.br.a3.auth.dto;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public class CadastroRequest {

    @NotBlank(message = "o nome é obrigatório")
    @Size(min = 2, max = 100)
    private String nome;

    @NotBlank
    @Email(message = "e-mail inválido")
    @Size(max = 254)
    private String email;

    @NotBlank
    @Size(min = 8, max = 128, message = "a senha precisa ter entre 8 e 128 caracteres")
    @Pattern(regexp = "^(?=.*[A-Za-z])(?=.*[0-9]).+$", message = "a senha precisa ter letras e números")
    private String senha;

    // LGPD: sem aceitar os termos e a política de privacidade, não cadastra
    @AssertTrue(message = "é preciso aceitar os termos de uso e a política de privacidade")
    private Boolean aceiteTermos;

    // opcional: receber novidades por e-mail
    private Boolean aceiteMarketing;

    public String getNome() { return nome; }
    public void setNome(String nome) { this.nome = nome; }

    public String getEmail() { return email; }
    public void setEmail(String email) { this.email = email; }

    public String getSenha() { return senha; }
    public void setSenha(String senha) { this.senha = senha; }

    public Boolean getAceiteTermos() { return aceiteTermos; }
    public void setAceiteTermos(Boolean aceiteTermos) { this.aceiteTermos = aceiteTermos; }

    public Boolean getAceiteMarketing() { return aceiteMarketing; }
    public void setAceiteMarketing(Boolean aceiteMarketing) { this.aceiteMarketing = aceiteMarketing; }
}
