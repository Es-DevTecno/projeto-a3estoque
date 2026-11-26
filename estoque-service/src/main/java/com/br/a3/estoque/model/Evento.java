package com.br.a3.estoque.model;

import com.google.cloud.Timestamp;

// Mensagem gravada na coleção "eventos" (mensageria via banco).
// O notificacao-worker lê essa coleção e processa cada evento.
public class Evento {

    private String tipo;
    private String origem;
    private String status;
    private Integer tentativas;
    private String pedidoId;
    private String usuarioId;
    private String produtoId;
    private String mensagem;
    private Timestamp criadoEm;
    private Timestamp proximaTentativaEm;

    public Evento() {
    }

    public Evento(String tipo, String pedidoId, String usuarioId, String produtoId, String mensagem) {
        this.tipo = tipo;
        this.origem = "estoque-service";
        this.status = "PENDENTE";
        this.tentativas = 0;
        this.pedidoId = pedidoId;
        this.usuarioId = usuarioId;
        this.produtoId = produtoId;
        this.mensagem = mensagem;
        this.criadoEm = Timestamp.now();
        this.proximaTentativaEm = Timestamp.now();
    }

    public String getTipo() { return tipo; }
    public void setTipo(String tipo) { this.tipo = tipo; }

    public String getOrigem() { return origem; }
    public void setOrigem(String origem) { this.origem = origem; }

    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }

    public Integer getTentativas() { return tentativas; }
    public void setTentativas(Integer tentativas) { this.tentativas = tentativas; }

    public String getPedidoId() { return pedidoId; }
    public void setPedidoId(String pedidoId) { this.pedidoId = pedidoId; }

    public String getUsuarioId() { return usuarioId; }
    public void setUsuarioId(String usuarioId) { this.usuarioId = usuarioId; }

    public String getProdutoId() { return produtoId; }
    public void setProdutoId(String produtoId) { this.produtoId = produtoId; }

    public String getMensagem() { return mensagem; }
    public void setMensagem(String mensagem) { this.mensagem = mensagem; }

    public Timestamp getCriadoEm() { return criadoEm; }
    public void setCriadoEm(Timestamp criadoEm) { this.criadoEm = criadoEm; }

    public Timestamp getProximaTentativaEm() { return proximaTentativaEm; }
    public void setProximaTentativaEm(Timestamp proximaTentativaEm) { this.proximaTentativaEm = proximaTentativaEm; }
}
