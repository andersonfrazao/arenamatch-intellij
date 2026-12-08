package br.com.arenamatch.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import br.com.arenamatch.entity.GestaoPartida;
import br.com.arenamatch.entity.Partida;
import br.com.arenamatch.entity.PartidaExterna;
import br.com.arenamatch.entity.Time;
import br.com.arenamatch.entity.Usuario;
import br.com.arenamatch.enums.MandoPartida;
import br.com.arenamatch.enums.OrigemPartida;
import br.com.arenamatch.enums.StatusGestaoPartida;
import br.com.arenamatch.repository.AtletaRepository;
import br.com.arenamatch.repository.GestaoPartidaRepository;
import br.com.arenamatch.repository.PartidaExternaRepository;
import br.com.arenamatch.repository.PartidaRepository;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

class GestaoPartidaHistoricoTest {

    @Test
    void deveListarHistoricoPaginadoComStatusDaGestao() {
        GestaoPartidaServiceFixture fixture = new GestaoPartidaServiceFixture();
        Time meuTime = time(10L, "Arena FC", "/arena.png");
        Time adversario = time(20L, "Rivais FC", "/rivais.png");
        Partida primeira = partida(101L, meuTime, adversario, 3, 1, LocalDateTime.of(2026, 9, 8, 20, 0));
        Partida segunda = partida(100L, adversario, meuTime, 2, 2, LocalDateTime.of(2026, 9, 1, 19, 0));
        GestaoPartida gestao = new GestaoPartida();
        gestao.setPartida(primeira);
        gestao.setStatus(StatusGestaoPartida.PUBLICADO);
        fixture.acesso(meuTime);
        // 11 linhas: uma a mais que a página indica que há próxima.
        List<GestaoPartidaRepository.JogoGestaoProjection> linhas = new ArrayList<>();
        linhas.add(linha("MATCH", 101L));
        linhas.add(linha("MATCH", 100L));
        for (long i = 0; i < 9; i++) linhas.add(linha("MATCH", 900L + i));
        when(fixture.gestaoRepository.buscarJogosElegiveis(10L, 11, 0)).thenReturn(linhas);
        when(fixture.partidaRepository.findAllById(org.mockito.ArgumentMatchers.anyList()))
                .thenReturn(List.of(primeira, segunda));
        when(fixture.gestaoRepository.findByTimeIdAndPartidaIdIn(org.mockito.ArgumentMatchers.eq(10L),
                org.mockito.ArgumentMatchers.anyList())).thenReturn(List.of(gestao));

        var resultado = fixture.service.buscarHistorico(0);

        assertEquals(2, resultado.partidas().size());
        assertEquals(101L, resultado.partidas().get(0).partidaId());
        assertEquals(StatusGestaoPartida.PUBLICADO, resultado.partidas().get(0).statusGestao());
        assertNull(resultado.partidas().get(1).statusGestao());
        assertEquals("Rivais FC", resultado.partidas().get(1).nomeTimeMandante());
        assertEquals("Arena FC", resultado.partidas().get(1).nomeTimeVisitante());
        assertEquals(OrigemPartida.MATCH, resultado.partidas().get(0).origem());
        assertTrue(resultado.temMais());
    }

    @Test
    void deveMisturarPartidasDoAppEJogosRegistradosNaOrdemDaConsulta() {
        GestaoPartidaServiceFixture fixture = new GestaoPartidaServiceFixture();
        Time meuTime = time(10L, "Arena FC", "/arena.png");
        Time adversario = time(20L, "Rivais FC", "/rivais.png");
        Partida partida = partida(101L, meuTime, adversario, 3, 1, LocalDateTime.of(2026, 9, 1, 20, 0));
        PartidaExterna registrado = new PartidaExterna();
        registrado.setId(55L);
        registrado.setTime(meuTime);
        registrado.setNomeAdversario("Várzea FC");
        registrado.setMando(MandoPartida.VISITANTE);
        registrado.setDataHoraInicio(LocalDateTime.of(2026, 9, 8, 9, 0));
        registrado.setGolsMandante(0);
        registrado.setGolsVisitante(2);
        GestaoPartida gestaoRegistrado = new GestaoPartida();
        gestaoRegistrado.setPartidaExterna(registrado);
        gestaoRegistrado.setStatus(StatusGestaoPartida.RASCUNHO);
        fixture.acesso(meuTime);
        when(fixture.gestaoRepository.buscarJogosElegiveis(10L, 11, 10))
                .thenReturn(List.of(linha("MANUAL", 55L), linha("MATCH", 101L)));
        when(fixture.partidaRepository.findAllById(List.of(101L))).thenReturn(List.of(partida));
        when(fixture.partidaExternaRepository.findAllById(List.of(55L))).thenReturn(List.of(registrado));
        when(fixture.gestaoRepository.findByTimeIdAndPartidaIdIn(10L, List.of(101L))).thenReturn(List.of());
        when(fixture.gestaoRepository.findByTimeIdAndPartidaExternaIdIn(10L, List.of(55L)))
                .thenReturn(List.of(gestaoRegistrado));

        var resultado = fixture.service.buscarHistorico(1);

        assertEquals(2, resultado.partidas().size());
        var primeiro = resultado.partidas().get(0);
        assertEquals(55L, primeiro.partidaId());
        assertTrue(primeiro.isExterna());
        assertEquals("Várzea FC", primeiro.nomeTimeMandante());
        assertEquals("Arena FC", primeiro.nomeTimeVisitante());
        assertNull(primeiro.escudoTimeMandante());
        assertEquals(StatusGestaoPartida.RASCUNHO, primeiro.statusGestao());
        assertFalse(resultado.partidas().get(1).isExterna());
        assertFalse(resultado.temMais());
    }

    @Test
    void deveBloquearHistoricoAntesDeConsultarPartidas() {
        GestaoPartidaServiceFixture fixture = new GestaoPartidaServiceFixture();
        when(fixture.authorizationService.exigirAcessoPro()).thenThrow(
                new ResponseStatusException(HttpStatus.FORBIDDEN, "Acesso PRO necessário."));

        assertThrows(ResponseStatusException.class, () -> fixture.service.buscarHistorico(0));

        verifyNoInteractions(fixture.partidaRepository, fixture.gestaoRepository, fixture.partidaExternaRepository);
    }

    private static GestaoPartidaRepository.JogoGestaoProjection linha(String origem, Long id) {
        return new GestaoPartidaRepository.JogoGestaoProjection() {
            @Override public String getOrigem() { return origem; }
            @Override public Long getId() { return id; }
        };
    }

    private Time time(Long id, String nome, String escudo) {
        Time time = new Time();
        time.setId(id);
        time.setNome(nome);
        time.setEscudo(escudo);
        return time;
    }

    private Partida partida(Long id, Time mandante, Time visitante, int golsMandante,
                            int golsVisitante, LocalDateTime dataHora) {
        Partida partida = new Partida();
        partida.setId(id);
        partida.setMandante(mandante);
        partida.setVisitante(visitante);
        partida.setGolsMandante(golsMandante);
        partida.setGolsVisitante(golsVisitante);
        partida.setDataHora(dataHora);
        return partida;
    }

    private static class GestaoPartidaServiceFixture {
        final GestaoPartidaRepository gestaoRepository = mock(GestaoPartidaRepository.class);
        final PartidaRepository partidaRepository = mock(PartidaRepository.class);
        final PartidaExternaRepository partidaExternaRepository = mock(PartidaExternaRepository.class);
        final GestaoTimeAuthorizationService authorizationService = mock(GestaoTimeAuthorizationService.class);
        final GestaoPartidaService service = new GestaoPartidaService(gestaoRepository, partidaRepository,
                partidaExternaRepository, mock(br.com.arenamatch.repository.ParticipacaoPartidaRepository.class),
                mock(AtletaRepository.class), new GestaoPartidaValidator(), authorizationService);

        void acesso(Time time) {
            when(authorizationService.exigirAcessoPro())
                    .thenReturn(new GestaoTimeAuthorizationService.ContextoAcesso(new Usuario(), time, true));
        }
    }
}
