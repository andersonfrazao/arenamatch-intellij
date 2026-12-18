package br.com.arenamatch.jsf.beans;

import br.com.arenamatch.dto.SimulacaoPagamentoDTO;
import br.com.arenamatch.jsf.client.AssinaturaClient;
import jakarta.annotation.PostConstruct;
import jakarta.faces.view.ViewScoped;
import jakarta.inject.Inject;
import jakarta.inject.Named;
import java.io.Serializable;
import lombok.Getter;

/** Checkout simulado (pagamento-simulado.xhtml?ref=...): só existe com o gateway simulado. Nenhuma cobrança real. */
@Named
@ViewScoped
public class PagamentoSimuladoBean implements Serializable {

    private static final long serialVersionUID = 1L;

    @Inject private AssinaturaClient assinaturaClient;

    @Getter private String referencia;
    @Getter private String modalidade;
    @Getter private boolean disponivel;

    @PostConstruct
    public void init() {
        referencia = MensagemTela.parametro("ref");
        try {
            modalidade = referencia != null ? assinaturaClient.modalidadeSimulada(referencia) : null;
            disponivel = modalidade != null;
        } catch (Exception e) {
            disponivel = false;
        }
    }

    public boolean isCartao() {
        return "CARTAO_RECORRENTE".equals(modalidade);
    }

    public void aprovar() {
        concluir(SimulacaoPagamentoDTO.APROVAR);
    }

    public void recusar() {
        concluir(SimulacaoPagamentoDTO.RECUSAR);
    }

    public void deixarPendente() {
        concluir(SimulacaoPagamentoDTO.PENDENTE);
    }

    private void concluir(String acao) {
        try {
            MensagemTela.redirecionar(assinaturaClient.concluirSimulacao(referencia, acao));
        } catch (Exception e) {
            MensagemTela.erro(e, "O simulador não conseguiu concluir o pagamento.");
        }
    }
}
