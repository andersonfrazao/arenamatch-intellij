package br.com.arenamatch.config;

import br.com.arenamatch.enums.AmbientePagamento;
import jakarta.annotation.PostConstruct;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * Configuração da cobrança (ARENA-113). Os valores vêm de variáveis de ambiente; nenhuma credencial no repositório.
 * Desligar a venda nunca desliga webhook, reconciliação, cancelamento e arrependimento.
 */
@Component
@ConfigurationProperties("arenamatch.pagamento")
@Getter
@Setter
public class PagamentoProperties {

    public static final String GATEWAY_SIMULADO = "simulado";
    public static final String GATEWAY_MERCADO_PAGO = "mercadopago";

    private boolean vendaHabilitada;
    /** E-mails das contas piloto, separados por vírgula: veem a venda mesmo com ela desligada. */
    private List<String> usuariosPiloto = new ArrayList<>();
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

    public boolean isPiloto(String email) {
        if (email == null) {
            return false;
        }
        String normalizado = email.trim().toLowerCase(Locale.ROOT);
        return usuariosPiloto.stream()
                .filter(e -> e != null && !e.isBlank())
                .anyMatch(e -> e.trim().toLowerCase(Locale.ROOT).equals(normalizado));
    }

    public boolean isVendaDisponivelPara(String email) {
        return vendaHabilitada || isPiloto(email);
    }

    public String getRetornoUrlEfetiva() {
        return temTexto(mercadopago.getRetornoUrl()) ? mercadopago.getRetornoUrl() : urlPublica + "/assinatura-retorno.xhtml";
    }

    public String getNotificationUrlEfetiva() {
        return temTexto(mercadopago.getNotificationUrl()) ? mercadopago.getNotificationUrl()
                : urlPublica + "/api/pagamentos/webhooks/mercadopago";
    }

    /** Fail fast: com a venda aberta, faltar credencial do Mercado Pago impede a aplicação de subir. */
    @PostConstruct
    void validar() {
        boolean vendeAlguem = vendaHabilitada || usuariosPiloto.stream().anyMatch(e -> e != null && !e.isBlank());
        if (!vendeAlguem) {
            return;
        }
        if (isGatewaySimulado()) {
            if (mercadopago.getAmbiente() == AmbientePagamento.PRODUCAO) {
                throw new IllegalStateException("Venda habilitada em PRODUCAO com o gateway simulado. Configure PAGAMENTO_GATEWAY=mercadopago.");
            }
            return;
        }
        if (!temTexto(mercadopago.getAccessToken()) || !temTexto(mercadopago.getWebhookSecret())
                || !temTexto(mercadopago.getContaRecebedora())) {
            throw new IllegalStateException("Venda habilitada sem MP_ACCESS_TOKEN, MP_WEBHOOK_SECRET ou MP_CONTA_RECEBEDORA.");
        }
    }

    private static boolean temTexto(String valor) {
        return valor != null && !valor.isBlank();
    }
}
