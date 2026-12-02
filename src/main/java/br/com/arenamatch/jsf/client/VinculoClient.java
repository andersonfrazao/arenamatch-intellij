package br.com.arenamatch.jsf.client;

import br.com.arenamatch.dto.CodigoConviteDTO;
import br.com.arenamatch.dto.ReconhecimentoJogoDTO;
import br.com.arenamatch.dto.SolicitarVinculoDTO;
import br.com.arenamatch.dto.TimeVinculoDTO;
import br.com.arenamatch.dto.VinculosDTO;
import java.util.List;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

/** Chamadas da tela de vínculos (ARENA-73) à API {@code /api/vinculos}. */
@Component
public class VinculoClient {
    private static final String BASE = "/api/vinculos";

    private final RestClient restClient;

    public VinculoClient(RestClient restClient) {
        this.restClient = restClient;
    }

    public VinculosDTO consultar() {
        return restClient.get().uri(BASE).retrieve().body(VinculosDTO.class);
    }

    public List<TimeVinculoDTO> buscarTimes(String nome) {
        return restClient.get().uri(builder -> builder.path(BASE + "/times").queryParam("nome", nome).build())
                .retrieve().body(new ParameterizedTypeReference<List<TimeVinculoDTO>>() { });
    }

    public VinculosDTO solicitar(SolicitarVinculoDTO dto) {
        return restClient.post().uri(BASE + "/pedidos").body(dto).retrieve().body(VinculosDTO.class);
    }

    public VinculosDTO usarCodigo(String codigo) {
        return restClient.post().uri(BASE + "/codigo").body(new CodigoConviteDTO(codigo)).retrieve().body(VinculosDTO.class);
    }

    public VinculosDTO aceitar(Long idPedido) {
        return restClient.put().uri(BASE + "/pedidos/{id}/aceite", idPedido).retrieve().body(VinculosDTO.class);
    }

    public VinculosDTO recusar(Long idPedido) {
        return restClient.put().uri(BASE + "/pedidos/{id}/recusa", idPedido).retrieve().body(VinculosDTO.class);
    }

    public VinculosDTO cancelar(Long idPedido) {
        return restClient.put().uri(BASE + "/pedidos/{id}/cancelamento", idPedido).retrieve().body(VinculosDTO.class);
    }

    public VinculosDTO desfazer(Long idAdversario) {
        return restClient.put().uri(BASE + "/adversarios/{id}/desvinculo", idAdversario).retrieve().body(VinculosDTO.class);
    }

    public VinculosDTO reconhecer(Long idPartidaExterna, ReconhecimentoJogoDTO dto) {
        return restClient.put().uri(BASE + "/jogos/{id}/reconhecimento", idPartidaExterna).body(dto)
                .retrieve().body(VinculosDTO.class);
    }
}
