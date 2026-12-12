package br.com.arenamatch.jsf.beans;

import br.com.arenamatch.dto.OfertaPlanoDTO;
import br.com.arenamatch.dto.OfertasDTO;
import br.com.arenamatch.enums.Periodicidade;
import br.com.arenamatch.enums.PlanoAssinatura;
import br.com.arenamatch.jsf.client.AssinaturaClient;
import jakarta.annotation.PostConstruct;
import jakarta.faces.view.ViewScoped;
import jakarta.inject.Inject;
import jakarta.inject.Named;
import java.io.Serializable;
import java.math.BigDecimal;
import java.text.NumberFormat;
import java.util.Locale;
import lombok.Getter;

/** Página pública de planos (ARENA-115): o preço vem da API; "Assinar" só aparece com a venda disponível. */
@Named
@ViewScoped
public class PlanosBean implements Serializable {

    private static final long serialVersionUID = 1L;

    @Inject private AssinaturaClient assinaturaClient;
    @Inject private SessaoBean sessaoBean;

    @Getter private boolean vendaDisponivel;
    private BigDecimal valorProMensal;

    @PostConstruct
    public void init() {
        try {
            OfertasDTO ofertas = assinaturaClient.ofertas();
            vendaDisponivel = ofertas != null && ofertas.isVendaDisponivel();
            if (ofertas != null) {
                valorProMensal = ofertas.getOfertas().stream()
                        .filter(o -> o.getPlano() == PlanoAssinatura.PRO && o.getPeriodicidade() == Periodicidade.MENSAL)
                        .map(OfertaPlanoDTO::getValor).findFirst().orElse(null);
            }
        } catch (Exception e) {
            vendaDisponivel = false;
        }
    }

    public boolean isTemPreco() {
        return valorProMensal != null;
    }

    public String getPrecoProMensal() {
        if (valorProMensal == null) {
            return "";
        }
        NumberFormat f = NumberFormat.getNumberInstance(Locale.of("pt", "BR"));
        f.setMinimumFractionDigits(2);
        f.setMaximumFractionDigits(2);
        return f.format(valorProMensal);
    }

    /** Logado vai direto para "Minha assinatura"; sem login, entra primeiro. */
    public String getDestinoAssinar() {
        return sessaoBean.isLogado() ? "minha-assinatura.xhtml" : "login.xhtml";
    }
}
