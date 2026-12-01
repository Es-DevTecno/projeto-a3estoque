package com.br.a3.worker.service;

import com.br.a3.worker.client.ServicosClient;
import com.br.a3.worker.model.Evento;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

// O que fazer com cada tipo de evento.
// Tudo aqui pode rodar 2 vezes sem estragar nada (idempotente), porque se o worker cair no meio,
// o evento é processado de novo.
@Service
public class TratadorEventos {

    private static final Logger log = LoggerFactory.getLogger(TratadorEventos.class);
    private final ServicosClient servicos;

    public TratadorEventos(ServicosClient servicos) {
        this.servicos = servicos;
    }

    public String tratar(Evento evento) {
        switch (evento.getTipo()) {
            case "PEDIDO_CANCELADO":
            case "PEDIDO_FALHOU":
                String resultado = servicos.liberarReserva(evento.getPedidoId());
                notificar(evento.getUsuarioId(), "Pedido " + evento.getPedidoId() + " cancelado, " + resultado);
                return resultado;

            case "USUARIO_EXCLUIDO":
                return servicos.anonimizarPedidos(evento.getUsuarioId());

            case "PEDIDO_CONFIRMADO":
                notificar(evento.getUsuarioId(), "Seu pedido " + evento.getPedidoId() + " foi confirmado");
                return "notificado";

            case "PEDIDO_REJEITADO":
                notificar(evento.getUsuarioId(), "Seu pedido " + evento.getPedidoId() + " foi recusado: " + evento.getMensagem());
                return "notificado";

            case "ESTOQUE_BAIXO":
                notificar("ADMIN", "Estoque baixo: " + evento.getMensagem());
                return "alerta enviado";

            case "USUARIO_CADASTRADO":
                notificar(evento.getUsuarioId(), "Bem-vindo ao sistema!");
                return "notificado";

            default:
                return "nada a fazer";
        }
    }

    // Simula o envio de e-mail/push. LGPD: no log vai só o id do usuário, nunca e-mail ou nome.
    private void notificar(String usuarioId, String mensagem) {
        log.info("[NOTIFICACAO] para={} -> {}", usuarioId, mensagem);
    }
}
