package br.com.arenamatch.integracao.pagamento;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import br.com.arenamatch.config.PagamentoProperties;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneId;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.web.client.HttpClientErrorException;

/** ARENA-122: assinatura criada já autorizada com o token do cartão. */
class MercadoPagoGatewayCartaoTest {

    private final MercadoPagoGateway gateway = new MercadoPagoGateway(new PagamentoProperties(), new ObjectMapper());

    private static GatewayPagamento.NovoContrato contrato(String token, LocalDateTime inicio) {
        return new GatewayPagamento.NovoContrato("ref-1", "Arena Match PRO mensal", "pagador@exemplo.com",
                new BigDecimal("19.90"), "BRL", inicio, "https://arena.teste/retorno", "https://arena.teste/webhook", token);
    }

    @Test
    void comTokenOContratoNasceAutorizadoComOCartao() {
        ObjectNode corpo = gateway.corpoContrato(contrato("tok-1", null));

        assertEquals("authorized", corpo.path("status").asText());
        assertEquals("tok-1", corpo.path("card_token_id").asText());
        assertEquals("pagador@exemplo.com", corpo.path("payer_email").asText());
        assertEquals("ref-1", corpo.path("external_reference").asText());
        assertEquals(0, new BigDecimal("19.90").compareTo(corpo.path("auto_recurring").path("transaction_amount").decimalValue()));
        assertFalse(corpo.path("auto_recurring").has("start_date"));
    }

    @Test
    void semTokenContinuaPendente() {
        ObjectNode corpo = gateway.corpoContrato(contrato(null, null));

        assertEquals("pending", corpo.path("status").asText());
        assertFalse(corpo.has("card_token_id"));
    }

    @Test
    void reativacaoComCartaoComecaNoFimDoPeriodoPago() {
        ObjectNode corpo = gateway.corpoContrato(contrato("tok-1", LocalDateTime.of(2027, 1, 10, 12, 0)));

        assertEquals("authorized", corpo.path("status").asText());
        assertTrue(corpo.path("auto_recurring").path("start_date").asText().startsWith("2027-01-10T12:00:00"));
    }

    @Test
    void codigoDaRecusaVaiParaOLogSemORestoDaMensagem() {
        HttpClientErrorException recusa = HttpClientErrorException.create(org.springframework.http.HttpStatus.BAD_REQUEST,
                "Bad Request", HttpHeaders.EMPTY,
                "{\"message\":\"CC_VAL_433 Credit card validation has failed\",\"status\":400}".getBytes(StandardCharsets.UTF_8),
                StandardCharsets.UTF_8);
        assertEquals(" CC_VAL_433", MercadoPagoGateway.codigoErro(recusa));

        HttpClientErrorException outra = HttpClientErrorException.create(org.springframework.http.HttpStatus.BAD_REQUEST,
                "Bad Request", HttpHeaders.EMPTY,
                "{\"message\":\"Invalid payer pagador@exemplo.com with doc 12345678909\"}".getBytes(StandardCharsets.UTF_8),
                StandardCharsets.UTF_8);
        assertEquals(" Invalid payer [e-mail] with doc [n]", MercadoPagoGateway.codigoErro(outra));
    }

    @Test
    void simuladoAprovaOuRecusaPeloTokenDeTeste() {
        Clock clock = Clock.fixed(LocalDateTime.of(2027, 1, 1, 10, 0).atZone(ZoneId.of("America/Sao_Paulo")).toInstant(),
                ZoneId.of("America/Sao_Paulo"));
        GatewayPagamentoSimulado simulado = new GatewayPagamentoSimulado(clock);

        GatewayPagamento.Contrato aprovado = simulado.criarContratoRecorrente(
                contrato(GatewayPagamentoSimulado.TOKEN_CARTAO_APROVADO, null));
        assertEquals(GatewayPagamento.STATUS_CONTRATO_AUTORIZADO, aprovado.status());
        assertEquals(1, simulado.buscarFaturasDoContrato(aprovado.id()).size(), "1ª mensalidade cobrada na hora");

        GatewayPagamento.Contrato reativado = simulado.criarContratoRecorrente(
                contrato(GatewayPagamentoSimulado.TOKEN_CARTAO_APROVADO, LocalDateTime.of(2027, 1, 20, 10, 0)));
        assertTrue(simulado.buscarFaturasDoContrato(reativado.id()).isEmpty(), "reativação só cobra no fim do período pago");

        GatewayPagamento.RecusouException e = assertThrows(GatewayPagamento.RecusouException.class,
                () -> simulado.criarContratoRecorrente(contrato(GatewayPagamentoSimulado.TOKEN_CARTAO_RECUSADO, null)));
        assertTrue(e.getMessage().startsWith("CC_VAL_433"));
    }
}
