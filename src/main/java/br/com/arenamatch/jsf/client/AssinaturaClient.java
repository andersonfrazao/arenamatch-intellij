package br.com.arenamatch.jsf.client;

import br.com.arenamatch.dto.CheckoutDTO;
import br.com.arenamatch.dto.ContratacaoDTO;
import br.com.arenamatch.dto.SimulacaoPagamentoDTO;
import br.com.arenamatch.dto.SituacaoCheckoutDTO;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

/** Chamadas da tela "Minha assinatura", do retorno do checkout, do simulador e da página de planos. */
@Component
public class AssinaturaClient {

    private final RestClient restClient;

    public AssinaturaClient(RestClient restClient) {
        this.restClient = restClient;
    }

    public CheckoutDTO contratar(ContratacaoDTO dto) {
        return restClient.post().uri("/api/assinaturas").body(dto).retrieve().body(CheckoutDTO.class);
    }

    public SituacaoCheckoutDTO situacao(String referencia) {
        return restClient.get().uri("/api/assinaturas/checkout/{ref}/situacao", referencia).retrieve()
                .body(SituacaoCheckoutDTO.class);
    }

    /** Modalidade do checkout simulado (CARTAO_RECORRENTE ou PIX_MENSAL). */
    public String modalidadeSimulada(String referencia) {
        CheckoutDTO r = restClient.get().uri("/api/pagamentos/simulador/{ref}", referencia).retrieve().body(CheckoutDTO.class);
        return r != null ? r.getUrl() : null;
    }

    /** Conclui o checkout simulado e devolve a URL de retorno. */
    public String concluirSimulacao(String referencia, String acao) {
        SimulacaoPagamentoDTO dto = new SimulacaoPagamentoDTO();
        dto.setAcao(acao);
        CheckoutDTO r = restClient.post().uri("/api/pagamentos/simulador/{ref}", referencia).body(dto).retrieve()
                .body(CheckoutDTO.class);
        return r != null ? r.getUrl() : null;
    }
}
