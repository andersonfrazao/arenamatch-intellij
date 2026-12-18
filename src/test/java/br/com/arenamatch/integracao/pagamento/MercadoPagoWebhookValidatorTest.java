package br.com.arenamatch.integracao.pagamento;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/** ARENA-113: assinatura x-signature do webhook (HMAC-SHA256 sobre "id:...;request-id:...;ts:...;"). */
class MercadoPagoWebhookValidatorTest {

    private final MercadoPagoWebhookValidator validator = new MercadoPagoWebhookValidator();

    @Test
    void hmacConfereComVetorConhecido() {
        // Vetor público do HMAC-SHA256 (RFC/Wikipedia).
        assertEquals("f7bc83f430538424b13298e6aa6fb143ef4d59a14946175997479dbc2d1a3cd8",
                validator.calcular("key", "The quick brown fox jumps over the lazy dog"));
    }

    @Test
    void manifestoNoFormatoDoMercadoPagoComIdEmMinusculas() {
        assertEquals("id:abc123;request-id:req-1;ts:1700000000;", validator.manifesto("ABC123", "req-1", "1700000000"));
    }

    @Test
    void aceitaAssinaturaCorreta() {
        String v1 = validator.calcular("segredo", validator.manifesto("123", "req-9", "1700000000"));

        assertTrue(validator.valido("segredo", "ts=1700000000,v1=" + v1, "req-9", "123"));
        assertTrue(validator.valido("segredo", " ts=1700000000 , v1=" + v1.toUpperCase(), "req-9", "123"));
    }

    @Test
    void recusaSegredoDadoOuCabecalhoErrados() {
        String v1 = validator.calcular("segredo", validator.manifesto("123", "req-9", "1700000000"));

        assertFalse(validator.valido("outro", "ts=1700000000,v1=" + v1, "req-9", "123"));
        assertFalse(validator.valido("segredo", "ts=1700000000,v1=" + v1, "req-9", "124"));
        assertFalse(validator.valido("segredo", "ts=1700000001,v1=" + v1, "req-9", "123"));
        assertFalse(validator.valido("segredo", "ts=1700000000,v1=" + v1, "req-8", "123"));
        assertFalse(validator.valido("segredo", "v1=" + v1, "req-9", "123"));
        assertFalse(validator.valido("", "ts=1700000000,v1=" + v1, "req-9", "123"));
        assertFalse(validator.valido("segredo", null, "req-9", "123"));
    }

    @Test
    void cabecalhoIncompletoNaoELido() {
        assertNull(validator.ler("ts=1"));
        assertNull(validator.ler("lixo"));
    }
}
