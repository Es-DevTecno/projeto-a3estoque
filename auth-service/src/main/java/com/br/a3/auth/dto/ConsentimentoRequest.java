package com.br.a3.auth.dto;

import jakarta.validation.constraints.NotNull;

public class ConsentimentoRequest {

    @NotNull
    private Boolean aceiteMarketing;

    public Boolean getAceiteMarketing() { return aceiteMarketing; }
    public void setAceiteMarketing(Boolean aceiteMarketing) { this.aceiteMarketing = aceiteMarketing; }
}
