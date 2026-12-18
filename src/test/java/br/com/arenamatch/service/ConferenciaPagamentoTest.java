package br.com.arenamatch.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import br.com.arenamatch.entity.Assinatura;
import br.com.arenamatch.entity.Cobranca;
import br.com.arenamatch.enums.AmbientePagamento;
import br.com.arenamatch.enums.DivergenciaPagamento;
import br.com.arenamatch.integracao.pagamento.GatewayPagamento.PagamentoExterno;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** ARENA-113: pagamento só concede acesso se conta, ambiente, moeda, valor e referência baterem. */
class ConferenciaPagamentoTest {

    private static final String CONTA = "123456";

    private Assinatura assinatura;
    private Cobranca cobranca;

    @BeforeEach
    void preparar() {
        assinatura = new Assinatura();
        assinatura.setAmbiente(AmbientePagamento.TESTE);
        assinatura.setReferencia(UUID.randomUUID());
        cobranca = new Cobranca();
        cobranca.setValor(new BigDecimal("19.90"));
        cobranca.setReferencia(UUID.randomUUID());
    }

    @Test
    void pagamentoCorretoNaoTemDivergencia() {
        assertNull(conferir(pagamento(CONTA, false, "BRL", "19.9", cobranca.getReferencia().toString())));
        // Renovação do cartão chega com a referência da assinatura.
        assertNull(conferir(pagamento(CONTA, false, "BRL", "19.90", assinatura.getReferencia().toString())));
        // Campos ausentes no retorno não bloqueiam.
        assertNull(conferir(pagamento(null, false, null, "19.90", null)));
    }

    @Test
    void contaRecebedoraDiferente() {
        assertEquals(DivergenciaPagamento.CONTA, conferir(pagamento("999", false, "BRL", "19.90", null)));
    }

    @Test
    void pagamentoDeTesteNaoLiberaProducao() {
        assinatura.setAmbiente(AmbientePagamento.PRODUCAO);
        assertEquals(DivergenciaPagamento.AMBIENTE, conferir(pagamento(CONTA, false, "BRL", "19.90", null)));
        assertNull(conferir(pagamento(CONTA, true, "BRL", "19.90", null)));
    }

    @Test
    void contaDeTesteDoMercadoPagoChegaComLiveModeTrue() {
        // Ambiente TESTE: as contas de teste (credenciais APP_USR) geram pagamentos com live_mode=true.
        assertNull(conferir(pagamento(CONTA, true, "BRL", "19.90", null)));
        // A conta recebedora continua sendo conferida.
        assertEquals(DivergenciaPagamento.CONTA, conferir(pagamento("999", true, "BRL", "19.90", null)));
    }

    @Test
    void moedaEstrangeira() {
        assertEquals(DivergenciaPagamento.MOEDA, conferir(pagamento(CONTA, false, "USD", "19.90", null)));
    }

    @Test
    void valorDiferenteOuAusente() {
        assertEquals(DivergenciaPagamento.VALOR, conferir(pagamento(CONTA, false, "BRL", "19.89", null)));
        assertEquals(DivergenciaPagamento.VALOR, conferir(pagamento(CONTA, false, "BRL", "1.00", null)));
        assertEquals(DivergenciaPagamento.VALOR, conferir(pagamento(CONTA, false, "BRL", null, null)));
    }

    @Test
    void referenciaDeOutraCobranca() {
        assertEquals(DivergenciaPagamento.REFERENCIA,
                conferir(pagamento(CONTA, false, "BRL", "19.90", UUID.randomUUID().toString())));
    }

    private DivergenciaPagamento conferir(PagamentoExterno p) {
        return ProcessamentoPagamentoService.conferir(p, cobranca, assinatura, CONTA);
    }

    private static PagamentoExterno pagamento(String conta, boolean producao, String moeda, String valor, String referencia) {
        BigDecimal v = valor == null ? null : new BigDecimal(valor);
        return new PagamentoExterno("pg-1", referencia, null, "approved", "accredited", v, v, moeda, conta, producao,
                "credit_card", 1, LocalDateTime.now(), LocalDateTime.now(), BigDecimal.ZERO);
    }
}
