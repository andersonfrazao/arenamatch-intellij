package br.com.arenamatch.config;

import br.com.arenamatch.enums.AmbientePagamento;
import jakarta.annotation.PostConstruct;
import lombok.Getter;
import lombok.Setter;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * Configuração da cobrança (ARENA-113). Os valores vêm de variáveis de ambiente; nenhuma credencial no repositório.
 * Abrir a venda e escolher os pilotos é feito no banco, pelo admin (ARENA-119, LiberacaoVendaService).
 * Desligar a venda nunca desliga webhook, reconciliação, cancelamento e arrependimento.
 */
@Component
@ConfigurationProperties("arenamatch.pagamento")
@Getter
@Setter
public class PagamentoProperties {

    private static final Logger LOG = LoggerFactory.getLogger(PagamentoProperties.class);

    public static final String GATEWAY_SIMULADO = "simulado";
    public static final String GATEWAY_MERCADO_PAGO = "mercadopago";

    private boolean migracaoTeste120;
    /** simulado (padrão, para desenvolvimento e homologação) ou mercadopago. */
    private String gateway = GATEWAY_SIMULADO;
    private String alertaEmail;
    /** Versão dos termos gravada no aceite da contratação (ARENA-115). */
    private String versaoTermos = "2026-12";
    /** Endereço público do site, usado no retorno do checkout e no webhook. */
    private String urlPublica = "http://localhost:8080";
    private MercadoPago mercadopago = new MercadoPago();

    @Getter
    @Setter
    public static class MercadoPago {
        private String accessToken;
        /** Chave pública do formulário de cartão no navegador (ARENA-122). Não é segredo. */
        private String publicKey;
        private String webhookSecret;
        private String contaRecebedora;
        private AmbientePagamento ambiente = AmbientePagamento.TESTE;
        private String baseUrl = "https://api.mercadopago.com";
        private String notificationUrl;
        private String retornoUrl;
    }

    public boolean isGatewaySimulado() {
        return GATEWAY_SIMULADO.equalsIgnoreCase(gateway);
    }

    /**
     * Por que o gateway configurado não pode vender agora, ou null quando pode: o simulado não vende em produção e o
     * Mercado Pago só vende com as credenciais e a chave pública do formulário de cartão.
     */
    public String motivoGatewayNaoPronto() {
        if (isGatewaySimulado()) {
            return mercadopago.getAmbiente() == AmbientePagamento.PRODUCAO
                    ? "O gateway simulado não pode vender em produção. Configure PAGAMENTO_GATEWAY=mercadopago."
                    : null;
        }
        if (!temTexto(mercadopago.getAccessToken()) || !temTexto(mercadopago.getWebhookSecret())
                || !temTexto(mercadopago.getContaRecebedora()) || !temTexto(mercadopago.getPublicKey())) {
            return "Faltam credenciais do Mercado Pago (MP_ACCESS_TOKEN, MP_PUBLIC_KEY, MP_WEBHOOK_SECRET ou MP_CONTA_RECEBEDORA).";
        }
        return null;
    }

    public String getRetornoUrlEfetiva() {
        return temTexto(mercadopago.getRetornoUrl()) ? mercadopago.getRetornoUrl() : urlPublica + "/assinatura-retorno.xhtml";
    }

    public String getNotificationUrlEfetiva() {
        return temTexto(mercadopago.getNotificationUrl()) ? mercadopago.getNotificationUrl()
                : urlPublica + "/api/pagamentos/webhooks/mercadopago";
    }

    /**
     * A venda é aberta no banco (ARENA-119), então a subida não falha mais: só avisa. Enquanto o gateway não estiver
     * pronto, ninguém vê a venda e o admin não consegue abri-la nem incluir pilotos.
     */
    @PostConstruct
    void avisarGatewayNaoPronto() {
        String motivo = motivoGatewayNaoPronto();
        if (motivo != null) {
            LOG.warn("Venda do PRO indisponível: {}", motivo);
        }
    }

    private static boolean temTexto(String valor) {
        return valor != null && !valor.isBlank();
    }
}
