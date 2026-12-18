package br.com.arenamatch.service;

import br.com.arenamatch.config.PagamentoProperties;
import br.com.arenamatch.entity.EventoGateway;
import br.com.arenamatch.entity.Assinatura;
import br.com.arenamatch.enums.EstadoEventoGateway;
import br.com.arenamatch.enums.OrigemHistorico;
import br.com.arenamatch.integracao.pagamento.GatewayPagamento;
import br.com.arenamatch.integracao.pagamento.MercadoPagoWebhookValidator;
import br.com.arenamatch.repository.EventoGatewayRepository;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

/**
 * Caixa de entrada dos webhooks (ARENA-113, seção 5.2). O webhook é só um gatilho: grava o evento (sem duplicar)
 * e responde 200 na hora; o job processa buscando o recurso no gateway. Nunca se confia no corpo do webhook.
 */
@Service
public class EventoGatewayService {

    private static final Logger LOG = LoggerFactory.getLogger(EventoGatewayService.class);
    static final int MAXIMO_TENTATIVAS = 10;
    private static final int LOTE = 20;
    private static final int MINUTOS_TRAVA = 5;
    private static final int[] ESPERA_MINUTOS = {1, 5, 15, 60};

    private final EventoGatewayRepository repository;
    private final ProcessamentoPagamentoService processamento;
    private final MercadoPagoWebhookValidator validador;
    private final GatewayPagamento gateway;
    private final PagamentoProperties properties;
    private final ObjectMapper objectMapper;
    private final TransactionTemplate transactionTemplate;
    private final Clock clock;

    public EventoGatewayService(EventoGatewayRepository repository, ProcessamentoPagamentoService processamento,
                                MercadoPagoWebhookValidator validador, GatewayPagamento gateway,
                                PagamentoProperties properties, ObjectMapper objectMapper,
                                TransactionTemplate transactionTemplate, Clock clock) {
        this.repository = repository;
        this.processamento = processamento;
        this.validador = validador;
        this.gateway = gateway;
        this.properties = properties;
        this.objectMapper = objectMapper;
        this.transactionTemplate = transactionTemplate;
        this.clock = clock;
    }

    // ================================================================== recepção

    /**
     * POST público do Mercado Pago. Assinatura inválida: 401 (o gateway repete). Evento repetido: 200 sem duplicar.
     * Nada do corpo é registrado em log.
     */
    public void receber(Map<String, String> query, String corpo, String assinatura, String requestId) {
        JsonNode json = lerJson(corpo);
        String topico = primeiro(query.get("type"), query.get("topic"), texto(json, "type"), texto(json, "topic"));
        String recurso = primeiro(query.get("data.id"), query.get("id"), texto(json.path("data"), "id"), texto(json, "resource"));
        String acao = texto(json, "action");
        if (recurso != null && recurso.contains("/")) {
            recurso = recurso.substring(recurso.lastIndexOf('/') + 1);
        }

        String segredo = properties.getMercadopago().getWebhookSecret();
        boolean temSegredo = segredo != null && !segredo.isBlank();
        if (!temSegredo && !properties.isGatewaySimulado()) {
            LOG.error("Webhook recebido sem MP_WEBHOOK_SECRET configurado; evento recusado.");
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Assinatura do webhook não configurada.");
        }
        if (temSegredo && !validador.valido(segredo, assinatura, requestId, recurso)) {
            LOG.warn("Webhook com assinatura invalida (topico {}).", topico);
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Assinatura do webhook inválida.");
        }
        if (topico == null || recurso == null) {
            LOG.info("Webhook sem topico ou recurso; ignorado.");
            return;
        }
        String idNotificacao = texto(json, "id");
        String chave = idNotificacao != null ? "N:" + idNotificacao
                : "H:" + hash(topico + "|" + recurso + "|" + acao + "|" + (requestId != null ? requestId : corpo));
        gravar(chave, topico, acao, recurso, corpo);
    }

    /** Eventos do simulador entram pela mesma fila, como se viessem do gateway. */
    public void registrarInterno(String topico, String recurso) {
        gravar("SIM:" + UUID.randomUUID(), topico, "simulado", recurso, null);
    }

    private void gravar(String chave, String topico, String acao, String recurso, String corpo) {
        String payload = corpo != null && corpo.length() < 20_000 && lerJson(corpo).isObject() ? corpo : null;
        transactionTemplate.executeWithoutResult(s -> repository.inserirSeNovo(Assinatura.GATEWAY_MERCADO_PAGO, gateway.ambiente().name(),
                limitar(chave, 80), limitar(topico, 60), limitar(acao, 60), limitar(recurso, 60), payload, agora()));
    }

    // ================================================================== processamento

    /** Processa um lote; devolve quantos eventos foram tratados. */
    public int processarPendentes() {
        List<Long> ids = transactionTemplate.execute(s -> {
            LocalDateTime agora = agora();
            repository.liberarTravados(agora);
            List<EventoGateway> lote = repository.travarLote(agora, MAXIMO_TENTATIVAS, LOTE);
            lote.forEach(e -> {
                e.setEstado(EstadoEventoGateway.EM_EXECUCAO);
                e.setBloqueadoAte(agora.plusMinutes(MINUTOS_TRAVA));
            });
            return lote.stream().map(EventoGateway::getId).toList();
        });
        for (Long id : ids) {
            processar(id);
        }
        return ids.size();
    }

    private void processar(Long id) {
        EventoGateway evento = repository.findById(id).orElse(null);
        if (evento == null) {
            return;
        }
        try {
            boolean conhecido = processamento.processarEvento(evento.getTopico(), evento.getRecursoExterno(),
                    OrigemHistorico.WEBHOOK);
            finalizar(id, conhecido ? EstadoEventoGateway.PROCESSADO : EstadoEventoGateway.IGNORADO, null);
        } catch (RuntimeException e) {
            LOG.warn("Evento {} do gateway falhou: {}", id, e.getClass().getSimpleName() + ": " + e.getMessage());
            finalizar(id, EstadoEventoGateway.ERRO, e.getClass().getSimpleName() + ": " + e.getMessage());
        }
    }

    private void finalizar(Long id, EstadoEventoGateway estado, String erro) {
        transactionTemplate.executeWithoutResult(s -> repository.findById(id).ifPresent(e -> {
            LocalDateTime agora = agora();
            e.setEstado(estado);
            e.setBloqueadoAte(null);
            if (estado == EstadoEventoGateway.ERRO) {
                int tentativas = e.getTentativas() + 1;
                e.setTentativas(tentativas);
                e.setUltimoErro(limitar(erro, 500));
                int espera = tentativas <= ESPERA_MINUTOS.length ? ESPERA_MINUTOS[tentativas - 1] : 360;
                e.setProximaExecucaoEm(agora.plusMinutes(espera));
            } else {
                e.setProcessadoEm(agora);
                e.setUltimoErro(null);
            }
            repository.save(e);
        }));
    }

    /** Admin "Reprocessar evento". */
    public void reprocessar(Long id) {
        transactionTemplate.executeWithoutResult(s -> {
            EventoGateway e = repository.findById(id)
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Evento não encontrado."));
            e.setEstado(EstadoEventoGateway.PENDENTE);
            e.setProximaExecucaoEm(agora());
            e.setBloqueadoAte(null);
            if (e.getTentativas() >= MAXIMO_TENTATIVAS) {
                e.setTentativas(MAXIMO_TENTATIVAS - 1);
            }
            repository.save(e);
        });
        processar(id);
    }

    // ================================================================== apoio

    private JsonNode lerJson(String corpo) {
        if (corpo == null || corpo.isBlank()) {
            return objectMapper.createObjectNode();
        }
        try {
            return objectMapper.readTree(corpo);
        } catch (Exception e) {
            return objectMapper.createObjectNode();
        }
    }

    private static String texto(JsonNode node, String campo) {
        JsonNode v = node == null ? null : node.get(campo);
        return v == null || v.isNull() ? null : v.asText();
    }

    private static String primeiro(String... valores) {
        for (String v : valores) {
            if (v != null && !v.isBlank()) {
                return v.trim();
            }
        }
        return null;
    }

    private static String limitar(String texto, int maximo) {
        return texto == null || texto.length() <= maximo ? texto : texto.substring(0, maximo);
    }

    private static String hash(String texto) {
        try {
            byte[] d = MessageDigest.getInstance("SHA-256").digest(texto.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(d).substring(0, 64);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private LocalDateTime agora() {
        return LocalDateTime.now(clock);
    }
}
