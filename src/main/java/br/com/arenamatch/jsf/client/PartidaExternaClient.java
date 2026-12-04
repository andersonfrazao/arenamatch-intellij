package br.com.arenamatch.jsf.client;

import br.com.arenamatch.dto.EventoAgendaDTO;
import br.com.arenamatch.dto.OpcoesPartidaExternaDTO;
import br.com.arenamatch.dto.PlacarPartidaExternaDTO;
import br.com.arenamatch.dto.RegistroPartidaExternaDTO;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

@Component
public class PartidaExternaClient {
    private final RestClient restClient;

    public PartidaExternaClient(RestClient restClient) {
        this.restClient = restClient;
    }

    public OpcoesPartidaExternaDTO buscarOpcoes() {
        return restClient.get().uri("/api/partidas-externas/opcoes").retrieve().body(OpcoesPartidaExternaDTO.class);
    }

    public EventoAgendaDTO registrar(RegistroPartidaExternaDTO dto) {
        return restClient.post().uri("/api/partidas-externas").body(dto).retrieve().body(EventoAgendaDTO.class);
    }

    public EventoAgendaDTO informarPlacar(Long id, PlacarPartidaExternaDTO placar) {
        return restClient.put().uri("/api/partidas-externas/{id}/placar", id).body(placar).retrieve().body(EventoAgendaDTO.class);
    }

    public EventoAgendaDTO cancelar(Long id) {
        return restClient.put().uri("/api/partidas-externas/{id}/cancelamento", id).retrieve().body(EventoAgendaDTO.class);
    }
}
