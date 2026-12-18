package br.com.arenamatch.integracao.pagamento;

import br.com.arenamatch.config.ClockConfig;
import br.com.arenamatch.config.PagamentoProperties;
import br.com.arenamatch.enums.AmbientePagamento;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.math.BigDecimal;
import java.net.SocketTimeoutException;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

/**
 * Mercado Pago real (ARENA-113), com RestClient e sem o SDK oficial (a configuração estática dele dificulta
 * operar duas contas). Ativado com PAGAMENTO_GATEWAY=mercadopago. Os pontos marcados "confirmar no spike"
 * dependem das respostas da ARENA-111. Logs só com ids e estados: nunca token, e-mail ou URL de checkout.
 */
@Component
@ConditionalOnProperty(name = "arenamatch.pagamento.gateway", havingValue = PagamentoProperties.GATEWAY_MERCADO_PAGO)
public class MercadoPagoGateway implements GatewayPagamento {

    private static final DateTimeFormatter FORMATO_MP = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss.SSSXXX");
    /** Código no começo do campo "message" do erro, ex.: "CC_VAL_433 Credit card validation has failed". */
    private static final Pattern CODIGO_ERRO_MP = Pattern.compile("\"message\"\\s*:\\s*\"([A-Z]{2,}(?:_[A-Z0-9]+)+)\\b");
    private static final Pattern MENSAGEM_ERRO_MP = Pattern.compile("\"message\"\\s*:\\s*\"([^\"]{1,300})\"");

    private final PagamentoProperties properties;
    private final RestClient restClient;
    private final ObjectMapper objectMapper;

    public MercadoPagoGateway(PagamentoProperties properties, ObjectMapper objectMapper) {
        this.properties = properties;
        this.objectMapper = objectMapper;
        SimpleClientHttpRequestFactory fabrica = new SimpleClientHttpRequestFactory();
        fabrica.setConnectTimeout(5_000);
        fabrica.setReadTimeout(15_000);
        this.restClient = RestClient.builder()
                .baseUrl(properties.getMercadopago().getBaseUrl())
                .requestFactory(fabrica)
                .defaultHeader("Authorization", "Bearer " + properties.getMercadopago().getAccessToken())
                .build();
    }

    @Override
    public Contrato criarContratoRecorrente(NovoContrato novo) {
        return paraContrato(post("/preapproval", corpoContrato(novo), novo.referencia()));
    }

    /**
     * Corpo do preapproval. Com o token do cartão (ARENA-122), o contrato nasce "authorized" e a 1ª mensalidade é
     * cobrada na hora (ou em start_date, na reativação); a recusa do cartão volta como 400 na mesma chamada.
     * Testado em 18/12/2026 no sandbox e em produção (ARENA-60, comentários 10218 e 10219).
     */
    ObjectNode corpoContrato(NovoContrato novo) {
        ObjectNode corpo = objectMapper.createObjectNode();
        corpo.put("reason", novo.descricao());
        corpo.put("external_reference", novo.referencia());
        corpo.put("payer_email", novo.emailPagador());
        corpo.put("back_url", novo.urlRetorno());
        if (novo.tokenCartao() != null && !novo.tokenCartao().isBlank()) {
            corpo.put("card_token_id", novo.tokenCartao());
            corpo.put("status", STATUS_CONTRATO_AUTORIZADO);
        } else {
            corpo.put("status", STATUS_CONTRATO_PENDENTE);
        }
        ObjectNode recorrencia = corpo.putObject("auto_recurring");
        recorrencia.put("frequency", 1);
        recorrencia.put("frequency_type", "months");
        recorrencia.put("transaction_amount", novo.valor());
        recorrencia.put("currency_id", novo.moeda());
        if (novo.inicioEm() != null) {
            // Reativação: a 1ª cobrança só em pago_ate (confirmado no sandbox em 18/12/2026).
            recorrencia.put("start_date", formatar(novo.inicioEm()));
        }
        return corpo;
    }

    @Override
    public Optional<Contrato> buscarContrato(String contratoId) {
        return get("/preapproval/" + contratoId).map(this::paraContrato);
    }

    @Override
    public Optional<Contrato> buscarContratoPorReferencia(String referencia) {
        return get("/preapproval/search?external_reference=" + referencia)
                .map(r -> r.path("results"))
                .filter(r -> r.isArray() && r.size() > 0)
                .map(r -> paraContrato(r.get(0)));
    }

    @Override
    public void cancelarContrato(String contratoId) {
        ObjectNode corpo = objectMapper.createObjectNode();
        corpo.put("status", STATUS_CONTRATO_CANCELADO);
        executar(() -> restClient.put().uri("/preapproval/" + contratoId).contentType(MediaType.APPLICATION_JSON)
                .body(corpo).retrieve().body(JsonNode.class));
    }

    @Override
    public Optional<Fatura> buscarFatura(String faturaId) {
        return get("/authorized_payments/" + faturaId).map(this::paraFatura);
    }

    @Override
    public List<Fatura> buscarFaturasDoContrato(String contratoId) {
        return lista(get("/authorized_payments/search?preapproval_id=" + contratoId), this::paraFatura);
    }

    @Override
    public Optional<PagamentoExterno> buscarPagamento(String pagamentoId) {
        return get("/v1/payments/" + pagamentoId).map(this::paraPagamento);
    }

    @Override
    public List<PagamentoExterno> buscarPagamentosPorReferencia(String referencia) {
        return lista(get("/v1/payments/search?external_reference=" + referencia), this::paraPagamento);
    }

    @Override
    public List<PagamentoExterno> buscarPagamentosAlterados(LocalDateTime desde) {
        String inicio = formatar(desde).replace("+", "%2B");
        return lista(get("/v1/payments/search?range=date_last_updated&begin_date=" + inicio + "&end_date=NOW&limit=100"),
                this::paraPagamento);
    }

    @Override
    public Checkout criarCheckoutAvulso(NovoCheckout novo) {
        ObjectNode corpo = objectMapper.createObjectNode();
        ObjectNode item = corpo.putArray("items").addObject();
        item.put("title", novo.descricao());
        item.put("quantity", 1);
        item.put("unit_price", novo.valor());
        item.put("currency_id", novo.moeda());
        corpo.put("external_reference", novo.referencia());
        if (novo.somentePix()) {
            ArrayNode excluidos = corpo.putObject("payment_methods").putArray("excluded_payment_types");
            // O saldo da conta (account_money) não pode ser excluído: o Mercado Pago recusa a preferência
            // ("account_money cannot be excluded", sandbox em 18/12/2026). Quem não entra na conta só vê o Pix.
            for (String tipo : List.of("credit_card", "debit_card", "ticket", "atm", "prepaid_card")) {
                excluidos.addObject().put("id", tipo);
            }
        }
        corpo.put("expires", true);
        corpo.put("expiration_date_to", formatar(novo.expiraEm()));
        corpo.put("notification_url", novo.urlNotificacao());
        ObjectNode retorno = corpo.putObject("back_urls");
        retorno.put("success", novo.urlRetorno());
        retorno.put("pending", novo.urlRetorno());
        retorno.put("failure", novo.urlRetorno());
        corpo.put("auto_return", "approved");
        JsonNode r = post("/checkout/preferences", corpo, novo.referencia());
        return new Checkout(r.path("id").asText(), r.path("init_point").asText(), novo.expiraEm());
    }

    @Override
    public PixGerado criarPix(NovoPix novo) {
        JsonNode r = post("/v1/payments", corpoPix(novo), novo.chaveIdempotencia());
        JsonNode dados = r.path("point_of_interaction").path("transaction_data");
        String copiaECola = texto(dados, "qr_code");
        if (copiaECola == null || copiaECola.isBlank()) {
            // Sem código: conta sem chave Pix cadastrada ou Pix indisponível no Mercado Pago.
            throw new RecusouException("Mercado Pago nao devolveu o codigo Pix (pagamento " + r.path("id").asText() + ")");
        }
        return new PixGerado(r.path("id").asText(), copiaECola, texto(dados, "qr_code_base64"), novo.expiraEm());
    }

    ObjectNode corpoPix(NovoPix novo) {
        ObjectNode corpo = objectMapper.createObjectNode();
        corpo.put("transaction_amount", novo.valor());
        corpo.put("description", novo.descricao());
        corpo.put("payment_method_id", "pix");
        corpo.put("external_reference", novo.referencia());
        corpo.put("date_of_expiration", formatar(novo.expiraEm()));
        if (novo.urlNotificacao() != null && novo.urlNotificacao().startsWith("https://")) {
            corpo.put("notification_url", novo.urlNotificacao());
        }
        corpo.putObject("payer").put("email", novo.emailPagador());
        return corpo;
    }

    @Override
    public Devolucao devolver(String pagamentoId, BigDecimal valor, String chaveIdempotencia) {
        ObjectNode corpo = objectMapper.createObjectNode();
        corpo.put("amount", valor);
        JsonNode r = post("/v1/payments/" + pagamentoId + "/refunds", corpo, chaveIdempotencia);
        return new Devolucao(r.path("id").asText(), pagamentoId, r.path("status").asText(), valor, chaveIdempotencia);
    }

    @Override
    public List<Devolucao> buscarDevolucoes(String pagamentoId) {
        Optional<JsonNode> r = get("/v1/payments/" + pagamentoId + "/refunds");
        List<Devolucao> devolucoes = new ArrayList<>();
        r.filter(JsonNode::isArray).ifPresent(arr -> arr.forEach(d -> devolucoes.add(new Devolucao(d.path("id").asText(),
                pagamentoId, d.path("status").asText(), d.path("amount").decimalValue(), null))));
        return devolucoes;
    }

    @Override
    public String contaRecebedora() {
        return properties.getMercadopago().getContaRecebedora();
    }

    @Override
    public AmbientePagamento ambiente() {
        return properties.getMercadopago().getAmbiente();
    }

    // ------------------------------------------------------------------ HTTP

    private JsonNode post(String caminho, Object corpo, String chaveIdempotencia) {
        return executar(() -> restClient.post().uri(caminho)
                .contentType(MediaType.APPLICATION_JSON)
                .header("X-Idempotency-Key", chaveIdempotencia != null ? chaveIdempotencia : UUID.randomUUID().toString())
                .body(corpo).retrieve().body(JsonNode.class));
    }

    private Optional<JsonNode> get(String caminho) {
        try {
            return Optional.ofNullable(executar(() -> restClient.get().uri(caminho).retrieve().body(JsonNode.class)));
        } catch (RecusouException e) {
            return Optional.empty();
        }
    }

    private <T> T executar(Supplier<T> chamada) {
        try {
            return chamada.get();
        } catch (HttpClientErrorException e) {
            throw new RecusouException("Mercado Pago recusou (" + e.getStatusCode().value() + codigoErro(e) + ")");
        } catch (RestClientResponseException e) {
            HttpStatusCode status = e.getStatusCode();
            if (status.is4xxClientError()) {
                throw new RecusouException("Mercado Pago recusou (" + status.value() + codigoErro(e) + ")");
            }
            throw new IndisponivelException("Mercado Pago indisponivel (" + status.value() + ")", e);
        } catch (ResourceAccessException e) {
            throw new IndisponivelException(e.getCause() instanceof SocketTimeoutException
                    ? "Mercado Pago sem resposta (timeout)" : "Falha de comunicacao com o Mercado Pago", e);
        }
    }

    /**
     * Só o código da recusa (ex.: " CC_VAL_433"), para o log ajudar a entender recusas de cartão. Nunca devolve o
     * resto da mensagem, que pode trazer dados do pagador.
     */
    static String codigoErro(RestClientResponseException e) {
        String corpo = e.getResponseBodyAsString();
        Matcher m = CODIGO_ERRO_MP.matcher(corpo == null ? "" : corpo);
        if (m.find()) {
            return " " + m.group(1);
        }
        // Sem código: a mensagem do Mercado Pago, sem e-mails nem números longos (CPF, cartão, ids).
        Matcher msg = MENSAGEM_ERRO_MP.matcher(corpo == null ? "" : corpo);
        if (!msg.find()) {
            return "";
        }
        String texto = msg.group(1)
                .replaceAll("[^\\s@\"]+@[^\\s@\"]+", "[e-mail]")
                .replaceAll("\\d{4,}", "[n]");
        return " " + (texto.length() > 120 ? texto.substring(0, 120) : texto);
    }

    // ------------------------------------------------------------------ conversão

    private Contrato paraContrato(JsonNode n) {
        return new Contrato(n.path("id").asText(), texto(n, "external_reference"), n.path("status").asText(),
                texto(n, "init_point"), n.path("auto_recurring").path("transaction_amount").decimalValue(),
                data(n, "next_payment_date"));
    }

    private Fatura paraFatura(JsonNode n) {
        JsonNode pagamento = n.path("payment");
        return new Fatura(n.path("id").asText(), texto(n, "preapproval_id"), n.path("status").asText(),
                pagamento.hasNonNull("id") ? pagamento.path("id").asText() : null, texto(pagamento, "status"),
                data(n, "debit_date"), n.path("transaction_amount").decimalValue());
    }

    private PagamentoExterno paraPagamento(JsonNode n) {
        BigDecimal devolvido = n.path("transaction_amount_refunded").isMissingNode() ? BigDecimal.ZERO
                : n.path("transaction_amount_refunded").decimalValue();
        return new PagamentoExterno(n.path("id").asText(), texto(n, "external_reference"),
                texto(n.path("metadata"), "preapproval_id"), n.path("status").asText(), texto(n, "status_detail"),
                n.path("transaction_amount").decimalValue(),
                n.path("transaction_details").path("total_paid_amount").decimalValue(),
                texto(n, "currency_id"), n.path("collector_id").asText(null), n.path("live_mode").asBoolean(false),
                texto(n, "payment_type_id"), n.path("installments").isMissingNode() ? null : n.path("installments").asInt(),
                data(n, "date_approved"), data(n, "date_last_updated"), devolvido);
    }

    private <T> List<T> lista(Optional<JsonNode> resposta, java.util.function.Function<JsonNode, T> conversor) {
        List<T> itens = new ArrayList<>();
        resposta.map(r -> r.path("results")).filter(JsonNode::isArray).ifPresent(arr -> arr.forEach(i -> itens.add(conversor.apply(i))));
        return itens;
    }

    private static String texto(JsonNode n, String campo) {
        return n.hasNonNull(campo) ? n.get(campo).asText() : null;
    }

    private static LocalDateTime data(JsonNode n, String campo) {
        if (!n.hasNonNull(campo)) {
            return null;
        }
        return OffsetDateTime.parse(n.get(campo).asText()).atZoneSameInstant(ClockConfig.FUSO_SAO_PAULO).toLocalDateTime();
    }

    private static String formatar(LocalDateTime data) {
        return data.atZone(ClockConfig.FUSO_SAO_PAULO).format(FORMATO_MP);
    }
}
