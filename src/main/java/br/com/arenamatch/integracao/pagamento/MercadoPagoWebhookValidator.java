package br.com.arenamatch.integracao.pagamento;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.Locale;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.stereotype.Component;

/**
 * Valida o cabeçalho x-signature do webhook do Mercado Pago (ARENA-113): manifesto
 * "id:{data.id};request-id:{x-request-id};ts:{ts};", HMAC-SHA256 com o segredo do painel e comparação em
 * tempo constante. O formato exato por tópico deve ser conferido no spike (ARENA-111).
 */
@Component
public class MercadoPagoWebhookValidator {

    public record Assinatura(String ts, String v1) {
    }

    public boolean valido(String segredo, String cabecalhoAssinatura, String requestId, String dataId) {
        if (segredo == null || segredo.isBlank() || cabecalhoAssinatura == null || requestId == null || dataId == null) {
            return false;
        }
        Assinatura assinatura = ler(cabecalhoAssinatura);
        if (assinatura == null) {
            return false;
        }
        String esperado = calcular(segredo, manifesto(dataId, requestId, assinatura.ts()));
        return MessageDigest.isEqual(esperado.getBytes(StandardCharsets.UTF_8),
                assinatura.v1().toLowerCase(Locale.ROOT).getBytes(StandardCharsets.UTF_8));
    }

    public Assinatura ler(String cabecalho) {
        String ts = null;
        String v1 = null;
        for (String parte : cabecalho.split(",")) {
            String[] chaveValor = parte.trim().split("=", 2);
            if (chaveValor.length != 2) {
                continue;
            }
            if ("ts".equals(chaveValor[0].trim())) {
                ts = chaveValor[1].trim();
            } else if ("v1".equals(chaveValor[0].trim())) {
                v1 = chaveValor[1].trim();
            }
        }
        return ts != null && v1 != null ? new Assinatura(ts, v1) : null;
    }

    /** Ids alfanuméricos entram em minúsculas, como pede a documentação do Mercado Pago. */
    public String manifesto(String dataId, String requestId, String ts) {
        return "id:" + dataId.toLowerCase(Locale.ROOT) + ";request-id:" + requestId + ";ts:" + ts + ";";
    }

    public String calcular(String segredo, String manifesto) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(segredo.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            return HexFormat.of().formatHex(mac.doFinal(manifesto.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            throw new IllegalStateException("Falha ao calcular a assinatura do webhook", e);
        }
    }
}
