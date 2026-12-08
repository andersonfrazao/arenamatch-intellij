package br.com.arenamatch.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import br.com.arenamatch.dto.GestaoPartidaRequestDTO;
import br.com.arenamatch.entity.Atleta;
import br.com.arenamatch.entity.GestaoPartida;
import br.com.arenamatch.entity.PartidaExterna;
import br.com.arenamatch.entity.Time;
import br.com.arenamatch.entity.Usuario;
import br.com.arenamatch.enums.EtapaGestaoPartida;
import br.com.arenamatch.enums.MandoPartida;
import br.com.arenamatch.enums.PapelParticipacao;
import br.com.arenamatch.enums.StatusGestaoPartida;
import br.com.arenamatch.enums.TipoEventoSumula;
import br.com.arenamatch.repository.AtletaRepository;
import br.com.arenamatch.repository.GestaoPartidaRepository;
import br.com.arenamatch.repository.ParticipacaoPartidaRepository;
import br.com.arenamatch.repository.PartidaExternaRepository;
import br.com.arenamatch.repository.PartidaRepository;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

/** Escalação e súmula de jogos registrados pelo próprio time (partida_externa, ARENA-105). */
class GestaoPartidaJogoRegistradoTest {

    private final GestaoPartidaRepository gestaoRepository = mock(GestaoPartidaRepository.class);
    private final PartidaRepository partidaRepository = mock(PartidaRepository.class);
    private final PartidaExternaRepository externaRepository = mock(PartidaExternaRepository.class);
    private final ParticipacaoPartidaRepository participacaoRepository = mock(ParticipacaoPartidaRepository.class);
    private final AtletaRepository atletaRepository = mock(AtletaRepository.class);
    private final GestaoTimeAuthorizationService authorizationService = mock(GestaoTimeAuthorizationService.class);
    private final GestaoPartidaService service = new GestaoPartidaService(gestaoRepository, partidaRepository,
            externaRepository, participacaoRepository, atletaRepository, new GestaoPartidaValidator(),
            authorizationService);

    private Time meuTime;
    private Usuario usuario;
    private Atleta atleta;

    @BeforeEach
    void preparar() {
        usuario = new Usuario();
        usuario.setNome("Representante");
        meuTime = new Time();
        meuTime.setId(10L);
        meuTime.setNome("Arena FC");
        atleta = new Atleta();
        atleta.setId(7L);
        atleta.setNome("Camisa Sete");
        atleta.setTime(meuTime);
        var acesso = new GestaoTimeAuthorizationService.ContextoAcesso(usuario, meuTime, true);
        when(authorizationService.exigirAcessoPro()).thenReturn(acesso);
        when(authorizationService.consultarContexto()).thenReturn(acesso);
        when(gestaoRepository.findByPartidaExternaIdAndTimeId(any(), any())).thenReturn(Optional.empty());
        when(gestaoRepository.saveAndFlush(any())).thenAnswer(invocacao -> invocacao.getArgument(0));
        when(atletaRepository.findAllById(anyList())).thenReturn(List.of(atleta));
    }

    @Test
    void disponibilidadeUsaOPlacarDoProprioTimeSemConfirmacaoDoAdversario() {
        PartidaExterna jogo = jogo(MandoPartida.VISITANTE, 1, 3);
        when(externaRepository.findById(55L)).thenReturn(Optional.of(jogo));

        var disponibilidade = service.consultarDisponibilidade(55L, true);

        assertTrue(disponibilidade.editavel());
        assertTrue(disponibilidade.placarInformado());
        assertTrue(disponibilidade.placarConfirmado(), "placar informado basta para publicar");
        assertEquals("Várzea FC", disponibilidade.nomeTimeMandante());
        assertEquals("Arena FC", disponibilidade.nomeTimeVisitante());
        assertEquals(3, disponibilidade.golsDoTime(), "visitante: gols do time são os do visitante");
        verify(partidaRepository, never()).findById(any());
    }

    @Test
    void jogoRegistradoPorOutroTimeNaoPodeSerAberto() {
        Time outro = new Time();
        outro.setId(99L);
        PartidaExterna jogo = jogo(MandoPartida.MANDANTE, 2, 0);
        jogo.setTime(outro);
        when(externaRepository.findById(55L)).thenReturn(Optional.of(jogo));
        doThrow(new ResponseStatusException(HttpStatus.NOT_FOUND, "Jogo nao encontrado."))
                .when(authorizationService).exigirAcessoAoRecurso(false, "Jogo");

        ResponseStatusException erro = assertThrows(ResponseStatusException.class,
                () -> service.buscar(55L, true));

        assertEquals(HttpStatus.NOT_FOUND, erro.getStatusCode());
        verify(gestaoRepository, never()).findByPartidaExternaIdAndTimeId(any(), any());
    }

    @Test
    void publicarGravaASumulaNoJogoRegistradoComGolContraSemTimeAdversario() {
        PartidaExterna jogo = jogo(MandoPartida.MANDANTE, 2, 1);
        when(externaRepository.findById(55L)).thenReturn(Optional.of(jogo));

        var resposta = service.publicar(55L, true, request(
                new GestaoPartidaRequestDTO.EventoRequestDTO(7L, TipoEventoSumula.GOL, null),
                new GestaoPartidaRequestDTO.EventoRequestDTO(null, TipoEventoSumula.GOL_CONTRA, null)));

        ArgumentCaptor<GestaoPartida> captor = ArgumentCaptor.forClass(GestaoPartida.class);
        verify(gestaoRepository, org.mockito.Mockito.atLeastOnce()).saveAndFlush(captor.capture());
        GestaoPartida gravada = captor.getValue();
        assertSame(jogo, gravada.getPartidaExterna());
        assertNull(gravada.getPartida());
        assertEquals(StatusGestaoPartida.PUBLICADO, gravada.getStatus());
        assertNull(gravada.getEventos().stream()
                .filter(evento -> evento.getTipo() == TipoEventoSumula.GOL_CONTRA)
                .findFirst().orElseThrow().getAdversario());
        assertEquals(55L, resposta.partidaId());
    }

    @Test
    void naoPublicaSemPlacarInformado() {
        PartidaExterna jogo = jogo(MandoPartida.MANDANTE, null, null);
        when(externaRepository.findById(55L)).thenReturn(Optional.of(jogo));

        ResponseStatusException erro = assertThrows(ResponseStatusException.class,
                () -> service.publicar(55L, true, request()));

        assertEquals(HttpStatus.CONFLICT, erro.getStatusCode());
        assertEquals("Informe o placar do jogo na Agenda antes de publicar a sumula.", erro.getReason());
    }

    @Test
    void naoAtribuiMaisGolsQueOPlacarDoTime() {
        PartidaExterna jogo = jogo(MandoPartida.VISITANTE, 4, 0);
        when(externaRepository.findById(55L)).thenReturn(Optional.of(jogo));

        ResponseStatusException erro = assertThrows(ResponseStatusException.class,
                () -> service.publicar(55L, true, request(
                        new GestaoPartidaRequestDTO.EventoRequestDTO(7L, TipoEventoSumula.GOL, null))));

        assertEquals(HttpStatus.CONFLICT, erro.getStatusCode());
    }

    @Test
    void jogoCanceladoNaoAceitaRascunho() {
        PartidaExterna jogo = jogo(MandoPartida.MANDANTE, 1, 1);
        jogo.setCanceladaEm(LocalDateTime.now());
        when(externaRepository.findById(55L)).thenReturn(Optional.of(jogo));

        ResponseStatusException erro = assertThrows(ResponseStatusException.class,
                () -> service.salvarRascunho(55L, true, request()));

        assertEquals(HttpStatus.CONFLICT, erro.getStatusCode());
        assertFalse(service.consultarDisponibilidade(55L, true).editavel());
    }

    @Test
    void jogoFuturoSemPlacarAindaNaoLiberaAPrancheta() {
        PartidaExterna jogo = jogo(MandoPartida.MANDANTE, null, null);
        jogo.setDataHoraInicio(LocalDateTime.now().plusDays(2));
        when(externaRepository.findById(55L)).thenReturn(Optional.of(jogo));

        assertFalse(service.consultarDisponibilidade(55L, true).editavel());
        ResponseStatusException erro = assertThrows(ResponseStatusException.class,
                () -> service.salvarRascunho(55L, true, request()));
        assertEquals(HttpStatus.CONFLICT, erro.getStatusCode());
    }

    private PartidaExterna jogo(MandoPartida mando, Integer golsMandante, Integer golsVisitante) {
        PartidaExterna jogo = new PartidaExterna();
        jogo.setId(55L);
        jogo.setTime(meuTime);
        jogo.setNomeAdversario("Várzea FC");
        jogo.setMando(mando);
        jogo.setDataHoraInicio(LocalDateTime.now().minusDays(1));
        jogo.setGolsMandante(golsMandante);
        jogo.setGolsVisitante(golsVisitante);
        return jogo;
    }

    private GestaoPartidaRequestDTO request(GestaoPartidaRequestDTO.EventoRequestDTO... eventos) {
        return new GestaoPartidaRequestDTO(null, EtapaGestaoPartida.OCORRENCIAS, "3-5-2", null, 90,
                List.of(new GestaoPartidaRequestDTO.ParticipacaoRequestDTO(
                        7L, PapelParticipacao.TITULAR, 7, "Atacante", "ATA", null, null, 0)),
                List.of(eventos), List.of());
    }
}
