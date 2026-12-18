package br.com.arenamatch.integracao.pagamento;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import br.com.arenamatch.config.PagamentoProperties;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import org.junit.jupiter.api.Test;

/** ARENA-123: Pix criado direto no gateway, com o código mostrado na nossa tela. */
class MercadoPagoGatewayPixTest {

    private static final LocalDateTime EXPIRA = LocalDateTime.of(2027, 3, 11, 14, 0);

    private final MercadoPagoGateway gateway = new MercadoPagoGateway(new PagamentoProperties(), new ObjectMapper());

    private static GatewayPagamento.NovoPix pix(String urlNotificacao) {
        return new GatewayPagamento.NovoPix("ref-cobranca", "Arena Match PRO - 30 dias", "pagador@exemplo.com",
                new BigDecimal("19.90"), EXPIRA, urlNotificacao, "PIX:ref-cobranca:1");
    }

    @Test
    void corpoDoPagamentoPix() {
        ObjectNode corpo = gateway.corpoPix(pix("https://arena.teste/api/pagamentos/webhooks/mercadopago"));

        assertEquals("pix", corpo.path("payment_method_id").asText());
        assertEquals(0, new BigDecimal("19.90").compareTo(corpo.path("transaction_amount").decimalValue()));
        assertEquals("ref-cobranca", corpo.path("external_reference").asText());
        assertEquals("pagador@exemplo.com", corpo.path("payer").path("email").asText());
        assertTrue(corpo.path("date_of_expiration").asText().startsWith("2027-03-11T14:00:00"));
        assertEquals("https://arena.teste/api/pagamentos/webhooks/mercadopago", corpo.path("notification_url").asText());
    }

    @Test
    void notificacaoSemHttpsNaoVai() {
        // O Mercado Pago recusa URL que não seja pública (ex.: localhost no teste local).
        assertFalse(gateway.corpoPix(pix("http://localhost:8080/api/pagamentos/webhooks/mercadopago")).has("notification_url"));
    }

    @Test
    void toStringNaoMostraEmailNemCodigo() {
        assertFalse(pix(null).toString().contains("pagador@exemplo.com"));
        GatewayPagamento.PixGerado gerado = new GatewayPagamento.PixGerado("1", "000201-codigo", "base64", EXPIRA);
        assertFalse(gerado.toString().contains("000201-codigo"));
    }

    @Test
    void simuladoGeraCodigoEPagaPeloSimulador() {
        Clock clock = Clock.fixed(LocalDateTime.of(2027, 3, 10, 14, 0).atZone(ZoneId.of("America/Sao_Paulo")).toInstant(),
                ZoneId.of("America/Sao_Paulo"));
        GatewayPagamentoSimulado simulado = new GatewayPagamentoSimulado(clock);

        GatewayPagamento.PixGerado gerado = simulado.criarPix(pix(null));
        assertTrue(gerado.copiaECola().startsWith("000201"));
        assertTrue(simulado.conheceReferencia("ref-cobranca"));

        simulado.simularCheckout("ref-cobranca", GatewayPagamentoSimulado.Resultado.APROVADO);
        List<GatewayPagamento.PagamentoExterno> pagos = simulado.buscarPagamentosPorReferencia("ref-cobranca");
        assertEquals(1, pagos.size());
        assertEquals(GatewayPagamento.STATUS_PAGAMENTO_APROVADO, pagos.get(0).status());
    }
}
