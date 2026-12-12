package br.com.arenamatch.jsf.client;

import br.com.arenamatch.dto.AdminAssinaturaDetalheDTO;
import br.com.arenamatch.dto.ArquivoDTO;
import br.com.arenamatch.dto.ConfiguracaoNfseDTO;
import br.com.arenamatch.dto.DadosPortalNotaFiscalDTO;
import br.com.arenamatch.dto.EstenderTesteDTO;
import br.com.arenamatch.dto.ImportacaoNotaFiscalDTO;
import br.com.arenamatch.dto.PaginaNotasFiscaisDTO;
import br.com.arenamatch.dto.PendenciasPagamentoDTO;
import br.com.arenamatch.dto.ResultadoImportacaoNotaDTO;
import br.com.arenamatch.dto.ResumoNotasFiscaisDTO;
import br.com.arenamatch.dto.SimulacaoPagamentoDTO;
import java.time.LocalDate;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

/** Chamadas das telas administrativas de Assinaturas, Pendências e Notas fiscais. */
@Component
public class AdminAssinaturaClient {

    private final RestClient restClient;

    public AdminAssinaturaClient(RestClient restClient) {
        this.restClient = restClient;
    }

    // ------------------------------------------------------------------ assinaturas

    public AdminAssinaturaDetalheDTO detalhe(Long usuarioId) {
        return restClient.get().uri("/api/admin/assinaturas/usuarios/{id}", usuarioId).retrieve()
                .body(AdminAssinaturaDetalheDTO.class);
    }

    public AdminAssinaturaDetalheDTO estenderTeste(Long usuarioId, EstenderTesteDTO dto) {
        return restClient.post().uri("/api/admin/assinaturas/usuarios/{id}/teste", usuarioId).body(dto).retrieve()
                .body(AdminAssinaturaDetalheDTO.class);
    }

    public AdminAssinaturaDetalheDTO reconciliar(Long usuarioId) {
        return restClient.post().uri("/api/admin/assinaturas/usuarios/{id}/reconciliacao", usuarioId).retrieve()
                .body(AdminAssinaturaDetalheDTO.class);
    }

    public AdminAssinaturaDetalheDTO simular(Long usuarioId, SimulacaoPagamentoDTO dto) {
        return restClient.post().uri("/api/admin/assinaturas/usuarios/{id}/simulador", usuarioId).body(dto).retrieve()
                .body(AdminAssinaturaDetalheDTO.class);
    }

    public PendenciasPagamentoDTO pendencias() {
        return restClient.get().uri("/api/admin/assinaturas/pendencias").retrieve().body(PendenciasPagamentoDTO.class);
    }

    public PendenciasPagamentoDTO reprocessarEvento(Long id) {
        return restClient.post().uri("/api/admin/assinaturas/eventos/{id}/reprocessamento", id).retrieve()
                .body(PendenciasPagamentoDTO.class);
    }

    public PendenciasPagamentoDTO reprocessarOperacao(Long id) {
        return restClient.post().uri("/api/admin/assinaturas/operacoes/{id}/reprocessamento", id).retrieve()
                .body(PendenciasPagamentoDTO.class);
    }

    // ------------------------------------------------------------------ notas fiscais

    public ResumoNotasFiscaisDTO resumoNotas() {
        return restClient.get().uri("/api/admin/notas-fiscais/resumo").retrieve().body(ResumoNotasFiscaisDTO.class);
    }

    public PaginaNotasFiscaisDTO listarNotas(String situacao, LocalDate desde, LocalDate ate, String termo, int pagina, int tamanho) {
        return restClient.get().uri(b -> {
            b.path("/api/admin/notas-fiscais").queryParam("pagina", pagina).queryParam("tamanho", tamanho);
            if (situacao != null && !situacao.isBlank()) {
                b.queryParam("situacao", situacao);
            }
            if (desde != null) {
                b.queryParam("desde", desde);
            }
            if (ate != null) {
                b.queryParam("ate", ate);
            }
            if (termo != null && !termo.isBlank()) {
                b.queryParam("termo", termo.trim());
            }
            return b.build();
        }).retrieve().body(PaginaNotasFiscaisDTO.class);
    }

    public DadosPortalNotaFiscalDTO dadosPortal(Long id) {
        return restClient.get().uri("/api/admin/notas-fiscais/{id}/dados-portal", id).retrieve().body(DadosPortalNotaFiscalDTO.class);
    }

    public ResultadoImportacaoNotaDTO importarNota(Long id, ImportacaoNotaFiscalDTO dto) {
        return restClient.post().uri("/api/admin/notas-fiscais/{id}/importacao", id).body(dto).retrieve()
                .body(ResultadoImportacaoNotaDTO.class);
    }

    public ResultadoImportacaoNotaDTO anexarPdf(Long id, ImportacaoNotaFiscalDTO dto) {
        return restClient.post().uri("/api/admin/notas-fiscais/{id}/pdf", id).body(dto).retrieve()
                .body(ResultadoImportacaoNotaDTO.class);
    }

    public ResultadoImportacaoNotaDTO importarCancelamento(Long id, ImportacaoNotaFiscalDTO dto) {
        return restClient.post().uri("/api/admin/notas-fiscais/{id}/cancelamento-importado", id).body(dto).retrieve()
                .body(ResultadoImportacaoNotaDTO.class);
    }

    public void reenviarNota(Long id) {
        restClient.post().uri("/api/admin/notas-fiscais/{id}/reenvio", id).retrieve().toBodilessEntity();
    }

    public void emitirNota(Long id) {
        restClient.post().uri("/api/admin/notas-fiscais/{id}/emissao", id).retrieve().toBodilessEntity();
    }

    public void cancelarNota(Long id) {
        restClient.post().uri("/api/admin/notas-fiscais/{id}/cancelamento", id).retrieve().toBodilessEntity();
    }

    public ResumoNotasFiscaisDTO configurarNfse(boolean emissaoAutomatica) {
        ConfiguracaoNfseDTO dto = new ConfiguracaoNfseDTO();
        dto.setEmissaoAutomatica(emissaoAutomatica);
        return restClient.put().uri("/api/admin/notas-fiscais/configuracao").body(dto).retrieve().body(ResumoNotasFiscaisDTO.class);
    }

    public ArquivoDTO documentoNota(Long id, String formato) {
        return AssinaturaClient.ClienteArquivo.baixar(restClient.get()
                .uri("/api/admin/notas-fiscais/{id}/documentos/{formato}", id, formato).retrieve().toEntity(byte[].class));
    }
}
