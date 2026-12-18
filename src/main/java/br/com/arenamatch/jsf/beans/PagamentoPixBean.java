package br.com.arenamatch.jsf.beans;

import br.com.arenamatch.dto.PixDTO;
import br.com.arenamatch.dto.SituacaoCheckoutDTO;
import br.com.arenamatch.jsf.client.AssinaturaClient;
import jakarta.annotation.PostConstruct;
import jakarta.faces.view.ViewScoped;
import jakarta.inject.Inject;
import jakarta.inject.Named;
import java.io.Serializable;
import java.math.BigDecimal;
import java.text.NumberFormat;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import lombok.Getter;
import org.primefaces.PrimeFaces;

/**
 * Pagamento via Pix na nossa tela (pagamento-pix.xhtml?ref=referência da cobrança, ARENA-123). Mostra o QR Code e o
 * código copia e cola e consulta a situação a cada 5 s. Só apresentação: o Pix é criado e conferido no backend, e o
 * acesso só é liberado pelo pagamento confirmado.
 */
@Named
@ViewScoped
public class PagamentoPixBean implements Serializable {

    private static final long serialVersionUID = 1L;
    /** 5 s x 360 = 30 minutos de espera com a página aberta. */
    private static final int MAXIMO_CONSULTAS = 360;
    private static final DateTimeFormatter DATA_HORA = DateTimeFormatter.ofPattern("dd/MM/yyyy 'às' HH:mm");

    @Inject private AssinaturaClient assinaturaClient;
    @Inject private SessaoBean sessaoBean;

    @Getter private String referencia;
    @Getter private PixDTO pix;
    @Getter private String situacao = SituacaoCheckoutDTO.AGUARDANDO;
    @Getter private boolean erroCarregamento;
    /** O plano da sessão mudou nesta consulta: o topo e o menu, já desenhados, precisam de uma recarga. */
    @Getter private boolean recarregarTopo;
    private int consultas;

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
        String antes = situacao;
        boolean demorandoAntes = isDemorando();
        try {
            PixDTO dto = assinaturaClient.pix(referencia);
            pix = dto;
            situacao = dto.getSituacao();
            erroCarregamento = false;
            if (SituacaoCheckoutDTO.CONFIRMADO.equals(situacao)) {
                recarregarTopo = sessaoBean.getUsuarioLogado() != null
                        && (sessaoBean.getUsuarioLogado().getPlanoAssinatura() != dto.getPlanoAssinatura()
                        || sessaoBean.getUsuarioLogado().getStatusPagamento() != dto.getStatusPagamento());
                sessaoBean.atualizarPlano(dto.getPlanoAssinatura(), dto.getStatusPagamento(), dto.getAcessoAte());
            }
        } catch (Exception e) {
            // Falha momentânea na consulta: o código já mostrado continua valendo; só avisa se nada carregou.
            if (pix == null) {
                erroCarregamento = true;
                MensagemTela.erro(e, "Não foi possível carregar o Pix agora.");
            }
        }
        PrimeFaces pf = PrimeFaces.current();
        if (pf.isAjaxRequest() && (!situacao.equals(antes) || demorandoAntes != isDemorando() || erroCarregamento)) {
            pf.ajax().update("formPix:painel");
        }
        if (pf.isAjaxRequest() && isFinalizado()) {
            pf.executeScript("if (window.PF && PF('pollPix')) { PF('pollPix').stop(); }");
        }
    }

    /** Para o p:poll: terminou (confirmado ou expirado) ou passou de 30 minutos. */
    public boolean isFinalizado() {
        return !SituacaoCheckoutDTO.AGUARDANDO.equals(situacao) || consultas >= MAXIMO_CONSULTAS || erroCarregamento;
    }

    public boolean isAguardando() {
        return SituacaoCheckoutDTO.AGUARDANDO.equals(situacao) && pix != null && !erroCarregamento;
    }

    public boolean isDemorando() {
        return isAguardando() && consultas >= MAXIMO_CONSULTAS;
    }

    public boolean isTemQrCode() {
        return pix != null && pix.getQrCodeBase64() != null && !pix.getQrCodeBase64().isBlank();
    }

    public String getQrCodeImagem() {
        return isTemQrCode() ? "data:image/png;base64," + pix.getQrCodeBase64() : null;
    }

    public String getValorTexto() {
        BigDecimal valor = pix != null ? pix.getValor() : null;
        return valor == null ? "" : NumberFormat.getCurrencyInstance(Locale.of("pt", "BR")).format(valor);
    }

    public String getValidadeTexto() {
        LocalDateTime expira = pix != null ? pix.getExpiraEm() : null;
        return expira == null ? "" : expira.format(DATA_HORA);
    }

    public String getAcessoAteTexto() {
        LocalDateTime fim = pix != null ? pix.getAcessoAte() : null;
        return fim == null ? null : fim.minusSeconds(1).format(DateTimeFormatter.ofPattern("dd/MM/yyyy"));
    }
}
