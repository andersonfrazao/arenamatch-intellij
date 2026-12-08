package br.com.arenamatch.jsf.client;

import br.com.arenamatch.dto.DisponibilidadeGestaoPartidaDTO;
import br.com.arenamatch.dto.GestaoPartidaDTO;
import br.com.arenamatch.dto.GestaoPartidaRequestDTO;
import br.com.arenamatch.dto.PaginaHistoricoGestaoPartidaDTO;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

@Component
public class GestaoPartidaClient {
    private final RestClient restClient;
    public GestaoPartidaClient(RestClient restClient) { this.restClient = restClient; }
    public DisponibilidadeGestaoPartidaDTO disponibilidade(Long partidaId) { return disponibilidade(partidaId, false); }
    public GestaoPartidaDTO buscar(Long partidaId) { return buscar(partidaId, false); }
    public GestaoPartidaDTO salvar(Long partidaId, GestaoPartidaRequestDTO dto) { return salvar(partidaId, false, dto); }
    public GestaoPartidaDTO publicar(Long partidaId, GestaoPartidaRequestDTO dto) { return publicar(partidaId, false, dto); }

    /** externa = jogo registrado pelo próprio time (partida_externa, ARENA-105); senão, partida do app. */
    public DisponibilidadeGestaoPartidaDTO disponibilidade(Long id, boolean externa) {
        return restClient.get().uri(base(externa) + "/{id}/disponibilidade", id)
                .retrieve().body(DisponibilidadeGestaoPartidaDTO.class);
    }
    public GestaoPartidaDTO buscar(Long id, boolean externa) {
        return restClient.get().uri(base(externa) + "/{id}", id).retrieve().body(GestaoPartidaDTO.class);
    }
    public PaginaHistoricoGestaoPartidaDTO buscarHistorico(int pagina) {
        return restClient.get().uri(uri -> uri.path("/api/gestao-partidas/historico")
                        .queryParam("pagina", pagina).build())
                .retrieve().body(PaginaHistoricoGestaoPartidaDTO.class);
    }
    public GestaoPartidaDTO salvar(Long id, boolean externa, GestaoPartidaRequestDTO dto) {
        return restClient.put().uri(base(externa) + "/{id}/rascunho", id)
                .contentType(MediaType.APPLICATION_JSON).body(dto).retrieve().body(GestaoPartidaDTO.class);
    }
    public GestaoPartidaDTO publicar(Long id, boolean externa, GestaoPartidaRequestDTO dto) {
        return restClient.post().uri(base(externa) + "/{id}/publicar", id)
                .contentType(MediaType.APPLICATION_JSON).body(dto).retrieve().body(GestaoPartidaDTO.class);
    }

    private static String base(boolean externa) {
        return externa ? "/api/gestao-partidas/externas" : "/api/gestao-partidas";
    }
}
