package br.com.arenamatch.service;

import br.com.arenamatch.config.PagamentoProperties;
import br.com.arenamatch.entity.Usuario;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.web.util.HtmlUtils;

/**
 * Monta os e-mails da assinatura (ARENA-113/114/115/116). O envio passa sempre pelo outbox (ENVIAR_EMAIL), com
 * uma chave por etapa, então cada e-mail sai uma única vez. O endereço é lido na hora do envio.
 */
@Service
public class NotificacaoAssinaturaService {

    public static final String PAGAMENTO_CONFIRMADO = "PAGAMENTO_CONFIRMADO";
    public static final String RENOVADA = "RENOVADA";
    public static final String ATRASO_CARTAO = "ATRASO_CARTAO";
    public static final String ATRASO_PIX = "ATRASO_PIX";
    public static final String REGULARIZADO = "REGULARIZADO";
    public static final String DOWNGRADE_INADIMPLENCIA = "DOWNGRADE_INADIMPLENCIA";
    public static final String CANCELAMENTO_RECEBIDO = "CANCELAMENTO_RECEBIDO";
    public static final String PRO_TERMINOU = "PRO_TERMINOU";
    public static final String REATIVADA = "REATIVADA";
    public static final String ARREPENDIMENTO_RECEBIDO = "ARREPENDIMENTO_RECEBIDO";
    public static final String DEVOLUCAO_CONCLUIDA = "DEVOLUCAO_CONCLUIDA";
    public static final String LEMBRETE_PIX = "LEMBRETE_PIX";
    public static final String TESTE_REABERTO = "TESTE_REABERTO";
    public static final String PRO_VIROU_TESTE = "PRO_VIROU_TESTE";

    public record Mensagem(String assunto, String html) {
    }

    private final PagamentoProperties pagamentoProperties;

    public NotificacaoAssinaturaService(PagamentoProperties pagamentoProperties) {
        this.pagamentoProperties = pagamentoProperties;
    }

    public Mensagem montar(String modelo, Usuario usuario, Map<String, String> p) {
        String nome = usuario.getNome() != null ? usuario.getNome().split(" ")[0] : "";
        String link = pagamentoProperties.getUrlPublica() + "/minha-assinatura.xhtml";
        return switch (modelo) {
            case PAGAMENTO_CONFIRMADO -> msg("Arena Match - Seu PRO está ativo", nome,
                    "Recebemos o pagamento do plano PRO. Seus recursos PRO estão liberados até <b>" + v(p, "acessoAte") + "</b>.",
                    link, "Ver minha assinatura");
            case RENOVADA -> msg("Arena Match - Assinatura PRO renovada", nome,
                    "Sua assinatura PRO foi renovada. O acesso agora vai até <b>" + v(p, "acessoAte") + "</b>.",
                    link, "Ver minha assinatura");
            case ATRASO_CARTAO -> msg("Arena Match - Não conseguimos cobrar seu cartão", nome,
                    "A renovação do plano PRO não foi aprovada no cartão. Para continuar, atualize o cartão na sua conta do "
                            + "Mercado Pago, em <b>Assinaturas</b>. O Mercado Pago tenta a cobrança de novo nos próximos dias. "
                            + "Seu acesso PRO continua até <b>" + v(p, "toleranciaAte") + "</b>; depois disso a conta volta ao "
                            + "plano Básico, sem perder nenhum dado.", link, "Ver minha assinatura");
            case ATRASO_PIX -> msg("Arena Match - Seu PRO venceu", nome,
                    "O período pago do plano PRO terminou. Pague o próximo período até <b>" + v(p, "toleranciaAte")
                            + "</b> para não perder os recursos PRO. Seus dados ficam guardados.", link, "Pagar próximo período");
            case REGULARIZADO -> msg("Arena Match - Pagamento regularizado", nome,
                    "Recebemos o pagamento e seu plano PRO está em dia até <b>" + v(p, "acessoAte") + "</b>.",
                    link, "Ver minha assinatura");
            case DOWNGRADE_INADIMPLENCIA -> msg("Arena Match - Seu plano voltou ao Básico", nome,
                    "Não recebemos o pagamento do plano PRO dentro do prazo de tolerância, e a conta voltou ao plano Básico. "
                            + "Nenhum dado foi apagado: ao assinar de novo, tudo volta como estava.", link, "Assinar novamente");
            case CANCELAMENTO_RECEBIDO -> msg("Arena Match - Cancelamento recebido (" + v(p, "protocolo") + ")", nome,
                    "Recebemos o cancelamento da sua assinatura PRO. Protocolo: <b>" + v(p, "protocolo") + "</b>. "
                            + "Não haverá novas cobranças e o acesso PRO continua até <b>" + v(p, "acessoAte") + "</b>.",
                    link, "Ver minha assinatura");
            case PRO_TERMINOU -> msg("Arena Match - Seu PRO terminou", nome,
                    "O período da sua assinatura PRO terminou e a conta voltou ao plano Básico. Seus dados continuam "
                            + "guardados. Quando quiser, é só assinar de novo.", link, "Assinar novamente");
            case REATIVADA -> msg("Arena Match - Assinatura PRO reativada", nome,
                    "Sua assinatura PRO foi reativada e volta a ser renovada normalmente.", link, "Ver minha assinatura");
            case ARREPENDIMENTO_RECEBIDO -> msg("Arena Match - Desistência recebida (" + v(p, "protocolo") + ")", nome,
                    "Recebemos a sua desistência da assinatura PRO. Protocolo: <b>" + v(p, "protocolo") + "</b>. "
                            + "A devolução de <b>R$ " + v(p, "valor") + "</b> foi solicitada ao Mercado Pago, no mesmo meio "
                            + "de pagamento. Avisaremos quando for concluída.", link, "Ver minha assinatura");
            case DEVOLUCAO_CONCLUIDA -> msg("Arena Match - Devolução concluída", nome,
                    "A devolução de <b>R$ " + v(p, "valor") + "</b> foi concluída pelo Mercado Pago. O prazo para aparecer "
                            + "no extrato depende do meio de pagamento.", link, "Ver minha assinatura");
            case LEMBRETE_PIX -> msg("Arena Match - Seu PRO vence em " + v(p, "vencimento"), nome,
                    "O seu período PRO pago no Pix vence em <b>" + v(p, "vencimento") + "</b>. Para não perder os recursos, "
                            + "pague o próximo período em Minha assinatura. O link de pagamento é gerado na hora.",
                    link, "Pagar próximo período");
            case TESTE_REABERTO -> msg("Arena Match - Seu teste foi reaberto", nome,
                    "O período de teste do Arena Match passou a ser de 4 meses, e o seu foi reaberto até <b>"
                            + v(p, "ate") + "</b>, com todos os recursos PRO e PREMIUM.", link, "Ver minha assinatura");
            case PRO_VIROU_TESTE -> msg("Arena Match - Seu acesso PRO foi mantido como teste", nome,
                    "A assinatura do plano PRO agora é feita pelo Mercado Pago. Seu acesso PRO continua, como período de "
                            + "teste, até <b>" + v(p, "ate") + "</b>. Antes dessa data, assine em Minha assinatura para não "
                            + "perder os recursos.", link, "Ver minha assinatura");
            default -> throw new IllegalArgumentException("Modelo de e-mail desconhecido: " + modelo);
        };
    }

    private static String v(Map<String, String> p, String chave) {
        return HtmlUtils.htmlEscape(p.getOrDefault(chave, ""));
    }

    static Mensagem msg(String assunto, String nome, String texto, String link, String acao) {
        String html = "<div style=\"font-family:'Segoe UI',Arial,sans-serif;font-size:15px;color:#0f172a;line-height:1.5\">"
                + "<p>Olá" + (nome.isBlank() ? "" : ", " + HtmlUtils.htmlEscape(nome)) + "!</p>"
                + "<p>" + texto + "</p>"
                + "<p><a href=\"" + HtmlUtils.htmlEscape(link) + "\" style=\"display:inline-block;padding:10px 18px;"
                + "background:#0ea5e9;color:#ffffff;border-radius:8px;text-decoration:none;font-weight:700\">" + acao + "</a></p>"
                + "<p style=\"color:#64748b;font-size:13px\">Arena Match · Este é um e-mail automático.</p></div>";
        return new Mensagem(assunto, html);
    }
}
