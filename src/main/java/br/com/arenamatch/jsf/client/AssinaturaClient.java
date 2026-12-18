package br.com.arenamatch.jsf.client;

import br.com.arenamatch.dto.ArquivoDTO;
import br.com.arenamatch.dto.CheckoutDTO;
import br.com.arenamatch.dto.CobrancaResumoDTO;
import br.com.arenamatch.dto.ContratacaoDTO;
import br.com.arenamatch.dto.MinhaAssinaturaDTO;
import br.com.arenamatch.dto.NotaFiscalResumoDTO;
import br.com.arenamatch.dto.OfertasDTO;
import br.com.arenamatch.dto.PreviaCancelamentoDTO;
import br.com.arenamatch.dto.ProtocoloDTO;
import br.com.arenamatch.dto.SimulacaoPagamentoDTO;
import br.com.arenamatch.dto.PixDTO;
import br.com.arenamatch.dto.SituacaoCheckoutDTO;
import br.com.arenamatch.dto.SolicitacaoCancelamentoDTO;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

/** Chamadas da tela "Minha assinatura", do retorno do checkout, do simulador e da página de planos. */
@Component
public class AssinaturaClient {

    private final RestClient restClient;

    public AssinaturaClient(RestClient restClient) {
        this.restClient = restClient;
    }

    public OfertasDTO ofertas() {
        return restClient.get().uri("/api/assinaturas/ofertas").retrieve().body(OfertasDTO.class);
    }

    public MinhaAssinaturaDTO minha() {
        return restClient.get().uri("/api/assinaturas/minha").retrieve().body(MinhaAssinaturaDTO.class);
    }

    public List<CobrancaResumoDTO> cobrancas() {
        CobrancaResumoDTO[] r = restClient.get().uri("/api/assinaturas/minha/cobrancas").retrieve().body(CobrancaResumoDTO[].class);
        return r != null ? Arrays.asList(r) : new ArrayList<>();
    }

    public List<NotaFiscalResumoDTO> notasFiscais() {
        NotaFiscalResumoDTO[] r = restClient.get().uri("/api/assinaturas/minha/notas-fiscais").retrieve()
                .body(NotaFiscalResumoDTO[].class);
        return r != null ? Arrays.asList(r) : new ArrayList<>();
    }

    public ArquivoDTO documentoNota(Long notaId, String formato) {
        return ClienteArquivo.baixar(restClient.get().uri("/api/assinaturas/minha/notas-fiscais/{id}/{formato}", notaId, formato)
                .retrieve().toEntity(byte[].class));
    }

    public CheckoutDTO contratar(ContratacaoDTO dto) {
        return restClient.post().uri("/api/assinaturas").body(dto).retrieve().body(CheckoutDTO.class);
    }

    public SituacaoCheckoutDTO situacao(String referencia) {
        return restClient.get().uri("/api/assinaturas/checkout/{ref}/situacao", referencia).retrieve()
                .body(SituacaoCheckoutDTO.class);
    }

    /** Pix na nossa tela (ARENA-123). */
    public PixDTO pix(String referencia) {
        return restClient.get().uri("/api/assinaturas/pix/{ref}", referencia).retrieve().body(PixDTO.class);
    }

    public CheckoutDTO pagarProximoPeriodo() {
        return restClient.post().uri("/api/assinaturas/minha/proximo-periodo").retrieve().body(CheckoutDTO.class);
    }

    public PreviaCancelamentoDTO previaCancelamento() {
        return restClient.get().uri("/api/assinaturas/minha/cancelamento/previa").retrieve().body(PreviaCancelamentoDTO.class);
    }

    public ProtocoloDTO cancelar(String motivo) {
        SolicitacaoCancelamentoDTO dto = new SolicitacaoCancelamentoDTO();
        dto.setMotivo(motivo);
        return restClient.post().uri("/api/assinaturas/minha/cancelamento").body(dto).retrieve().body(ProtocoloDTO.class);
    }

    public ProtocoloDTO arrepender(String motivo) {
        SolicitacaoCancelamentoDTO dto = new SolicitacaoCancelamentoDTO();
        dto.setMotivo(motivo);
        return restClient.post().uri("/api/assinaturas/minha/arrependimento").body(dto).retrieve().body(ProtocoloDTO.class);
    }

    public ProtocoloDTO reativarPix() {
        return restClient.post().uri("/api/assinaturas/minha/reativacao").retrieve().body(ProtocoloDTO.class);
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

    /** Lê nome e tipo do arquivo da resposta HTTP. */
    static final class ClienteArquivo {
        private ClienteArquivo() {
        }

        static ArquivoDTO baixar(ResponseEntity<byte[]> resposta) {
            HttpHeaders h = resposta.getHeaders();
            String nome = h.getContentDisposition() != null && h.getContentDisposition().getFilename() != null
                    ? h.getContentDisposition().getFilename() : "arquivo";
            String tipo = h.getContentType() != null ? h.getContentType().toString() : "application/octet-stream";
            return new ArquivoDTO(nome, tipo, resposta.getBody());
        }
    }
}
