package com.br.a3.worker.service;

import com.br.a3.worker.model.Evento;
import com.google.cloud.Timestamp;
import com.google.cloud.firestore.DocumentReference;
import com.google.cloud.firestore.DocumentSnapshot;
import com.google.cloud.firestore.FieldValue;
import com.google.cloud.firestore.Firestore;
import com.google.cloud.firestore.QueryDocumentSnapshot;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.UUID;

/*
 * Lê a coleção "eventos" dos 3 bancos a cada 2 segundos.
 *
 * Podem rodar várias cópias do worker ao mesmo tempo (escala horizontal). Para duas cópias
 * não processarem o mesmo evento, cada uma "pega" o evento com uma transação que muda o status
 * de PENDENTE para PROCESSANDO. Se as duas tentarem juntas, o Firestore deixa só uma ganhar.
 *
 * Se der erro, o evento volta para PENDENTE e espera 2s, 4s, 8s... Depois de 5 erros vai para ERRO.
 * Se uma cópia morrer no meio, depois de 30s o evento é liberado para outra cópia.
 */
@Service
public class ProcessadorEventos {

    private static final Logger log = LoggerFactory.getLogger(ProcessadorEventos.class);
    private static final int MAXIMO_TENTATIVAS = 5;
    private static final int TEMPO_TRAVA_SEGUNDOS = 30;

    private final Firestore firestoreAuth;
    private final Firestore firestoreEstoque;
    private final Firestore firestorePedidos;
    private final TratadorEventos tratador;

    // nome desta cópia do worker (aparece no evento, ajuda a mostrar a escala na apresentação)
    private final String nomeInstancia = "worker-" + UUID.randomUUID().toString().substring(0, 8);

    public ProcessadorEventos(@Qualifier("firestoreAuth") Firestore firestoreAuth,
                              @Qualifier("firestoreEstoque") Firestore firestoreEstoque,
                              @Qualifier("firestorePedidos") Firestore firestorePedidos,
                              TratadorEventos tratador) {
        this.firestoreAuth = firestoreAuth;
        this.firestoreEstoque = firestoreEstoque;
        this.firestorePedidos = firestorePedidos;
        this.tratador = tratador;
        log.info("Iniciado como {}", nomeInstancia);
    }

    @Scheduled(fixedDelayString = "${a3.worker.intervalo-ms:2000}")
    public void executar() {
        processarBanco("auth", firestoreAuth);
        processarBanco("estoque", firestoreEstoque);
        processarBanco("pedidos", firestorePedidos);
    }

    private void processarBanco(String nome, Firestore firestore) {
        try {
            liberarTravados(nome, firestore);

            List<QueryDocumentSnapshot> pendentes = firestore.collection("eventos")
                    .whereEqualTo("status", "PENDENTE")
                    .limit(20)
                    .get().get().getDocuments();

            for (QueryDocumentSnapshot documento : pendentes) {
                Timestamp proxima = documento.getTimestamp("proximaTentativaEm");
                if (proxima != null && proxima.compareTo(Timestamp.now()) > 0) {
                    continue; // ainda esperando para tentar de novo
                }
                if (pegarEvento(firestore, documento.getReference())) {
                    processar(nome, documento.getReference());
                }
            }
        } catch (Exception e) {
            log.warn("Banco {} indisponível agora: {}", nome, e.getMessage());
        }
    }

    // Transação que "pega" o evento. Retorna false se outra cópia pegou antes.
    private boolean pegarEvento(Firestore firestore, DocumentReference ref) throws Exception {
        return firestore.runTransaction(transacao -> {
            DocumentSnapshot atual = transacao.get(ref).get();
            if (!"PENDENTE".equals(atual.getString("status"))) {
                return false;
            }
            Timestamp travaAte = Timestamp.ofTimeSecondsAndNanos(Timestamp.now().getSeconds() + TEMPO_TRAVA_SEGUNDOS, 0);
            transacao.update(ref, "status", "PROCESSANDO", "processadoPor", nomeInstancia, "travadoAte", travaAte);
            return true;
        }).get();
    }

    private void processar(String nome, DocumentReference ref) throws Exception {
        DocumentSnapshot documento = ref.get().get();
        Evento evento = documento.toObject(Evento.class);
        evento.setId(documento.getId());

        try {
            String resultado = tratador.tratar(evento);
            ref.update("status", "PROCESSADO",
                    "resultado", resultado,
                    "processadoEm", Timestamp.now(),
                    "travadoAte", FieldValue.delete()).get();
            log.info("[{}] {} processado por {}: {}", nome, evento.getTipo(), nomeInstancia, resultado);

        } catch (Exception e) {
            int tentativas = (evento.getTentativas() == null ? 0 : evento.getTentativas()) + 1;
            String novoStatus = tentativas >= MAXIMO_TENTATIVAS ? "ERRO" : "PENDENTE";
            long espera = (long) Math.pow(2, tentativas); // 2, 4, 8, 16 segundos

            ref.update("status", novoStatus,
                    "tentativas", tentativas,
                    "ultimoErro", e.getClass().getSimpleName(),
                    "proximaTentativaEm", Timestamp.ofTimeSecondsAndNanos(Timestamp.now().getSeconds() + espera, 0),
                    "travadoAte", FieldValue.delete()).get();
            log.warn("[{}] {} falhou (tentativa {}): {}", nome, evento.getTipo(), tentativas, e.getMessage());
        }
    }

    // Se uma cópia do worker morreu segurando um evento, devolve ele para a fila
    private void liberarTravados(String nome, Firestore firestore) throws Exception {
        List<QueryDocumentSnapshot> travados = firestore.collection("eventos")
                .whereLessThan("travadoAte", Timestamp.now())
                .limit(20)
                .get().get().getDocuments();

        for (QueryDocumentSnapshot documento : travados) {
            firestore.runTransaction(transacao -> {
                DocumentSnapshot atual = transacao.get(documento.getReference()).get();
                Timestamp trava = atual.getTimestamp("travadoAte");
                if ("PROCESSANDO".equals(atual.getString("status")) && trava != null
                        && trava.compareTo(Timestamp.now()) < 0) {
                    transacao.update(documento.getReference(), "status", "PENDENTE", "travadoAte", FieldValue.delete());
                    log.warn("[{}] evento {} liberado (a cópia {} parou)", nome, documento.getId(),
                            atual.getString("processadoPor"));
                }
                return null;
            }).get();
        }
    }
}
