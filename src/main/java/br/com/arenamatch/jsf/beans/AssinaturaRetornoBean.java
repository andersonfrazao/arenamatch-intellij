package br.com.arenamatch.jsf.beans;

import br.com.arenamatch.dto.SituacaoCheckoutDTO;
import br.com.arenamatch.jsf.client.AssinaturaClient;
import jakarta.annotation.PostConstruct;
import jakarta.faces.view.ViewScoped;
import jakarta.inject.Inject;
import jakarta.inject.Named;
import java.io.Serializable;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import lombok.Getter;

/**
 * Retorno do checkout (assinatura-retorno.xhtml?ref=...). Consulta a situação a cada 3 s por até 60 s; o backend
 * sincroniza com o gateway sob demanda. O acesso nunca é liberado pela URL de retorno, só pelo pagamento confirmado.
 */
@Named
@ViewScoped
public class AssinaturaRetornoBean implements Serializable {

    private static final long serialVersionUID = 1L;
    private static final int MAXIMO_CONSULTAS = 20;

    @Inject private AssinaturaClient assinaturaClient;
    @Inject private SessaoBean sessaoBean;

    @Getter private String referencia;
    @Getter private String situacao = SituacaoCheckoutDTO.AGUARDANDO;
    @Getter private String acessoAte;
    @Getter private int consultas;
    /** O plano da sessão mudou nesta consulta: o topo e o menu, já desenhados, precisam de uma recarga. */
    @Getter private boolean recarregarTopo;

    @PostConstruct
    public void init() {
        referencia = MensagemTela.parametro("ref");
        consultar();
    }

    public void consultar() {
        if (referencia == null || referencia.isBlank()) {
            situacao = SituacaoCheckoutDTO.EXPIRADO;
            return;
        }
        if (isFinalizado()) {
            return;
        }
        consultas++;
        try {
            SituacaoCheckoutDTO dto = assinaturaClient.situacao(referencia);
            situacao = dto.getSituacao();
            if (SituacaoCheckoutDTO.CONFIRMADO.equals(situacao)) {
                recarregarTopo = sessaoBean.getUsuarioLogado() != null
                        && (sessaoBean.getUsuarioLogado().getPlanoAssinatura() != dto.getPlanoAssinatura()
                        || sessaoBean.getUsuarioLogado().getStatusPagamento() != dto.getStatusPagamento());
                sessaoBean.atualizarPlano(dto.getPlanoAssinatura(), dto.getStatusPagamento(), dto.getAcessoAte());
                acessoAte = fim(dto.getAcessoAte());
            }
        } catch (Exception e) {
            // Falha momentânea: continua tentando até o limite; a mensagem final orienta o usuário.
            if (consultas >= MAXIMO_CONSULTAS) {
                MensagemTela.erro(e, "Não foi possível confirmar o pagamento agora.");
            }
        }
    }

    /** Para o p:poll: terminou (confirmado, recusado, expirado) ou passou de 60 s. */
    public boolean isFinalizado() {
        return !SituacaoCheckoutDTO.AGUARDANDO.equals(situacao) || consultas >= MAXIMO_CONSULTAS;
    }

    public boolean isDemorando() {
        return SituacaoCheckoutDTO.AGUARDANDO.equals(situacao) && consultas >= MAXIMO_CONSULTAS;
    }

    private static String fim(LocalDateTime fimExclusivo) {
        return fimExclusivo == null ? null : fimExclusivo.minusSeconds(1).format(DateTimeFormatter.ofPattern("dd/MM/yyyy"));
    }
}
