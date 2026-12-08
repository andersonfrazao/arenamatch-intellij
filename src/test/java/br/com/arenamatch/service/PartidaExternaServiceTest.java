package br.com.arenamatch.service;

import br.com.arenamatch.dto.HorarioAgendaTimeDTO;
import br.com.arenamatch.dto.PlacarPartidaExternaDTO;
import br.com.arenamatch.dto.RegistroPartidaExternaDTO;
import br.com.arenamatch.entity.*;
import br.com.arenamatch.enums.*;
import br.com.arenamatch.repository.*;
import jakarta.persistence.EntityManager;
import java.math.BigDecimal;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.server.ResponseStatusException;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class PartidaExternaServiceTest {
    @Mock private PartidaExternaRepository partidas;
    @Mock private AdversarioExternoRepository adversarios;
    @Mock private TimeRepository times;
    @Mock private UsuarioRepository usuarios;
    @Mock private PartidaRepository partidasOficiais;
    @Mock private AgendaRepository agendas;
    @Mock private EntityManager entityManager;
    @Mock private CodigoConviteService codigosConvite;
    @Mock private ReconhecimentoPartidaExternaRepository reconhecimentos;
    @Mock private br.com.arenamatch.repository.GestaoPartidaRepository gestoes;
    @InjectMocks private PartidaExternaService service;

    private Time time;
    private Usuario usuario;
    private RegistroPartidaExternaDTO dto;

    @BeforeEach
    void prepararDados() {
        usuario = new Usuario();
        usuario.setId(1L);
        usuario.setEmail("representante@teste.local");
        usuario.setPlanoAssinatura(PlanoAssinatura.BASICO);
        time = new Time();
        time.setId(10L);
        time.setNome("Mocidade FC");
        time.setResponsavel(usuario);
        time.getModalidades().add(Modalidade.FUTEBOL_CAMPO);
        // Por padrão o time joga todos os dias, para os testes que não tratam do dia da semana.
        time.setAgendas(new ArrayList<>());
        lenient().when(agendas.findByTimeId(10L)).thenAnswer(invocacao -> time.getAgendas());
        for (DayOfWeek dia : DayOfWeek.values()) {
            time.getAgendas().add(agenda(dia, Categoria.ESPORTE, "12:00", "14:00"));
        }
        dto = new RegistroPartidaExternaDTO();
        dto.setChaveSolicitacao(UUID.randomUUID());
        dto.setNomeAdversario("União da Vila");
        dto.setModalidade(Modalidade.FUTEBOL_CAMPO);
        dto.setCategoria(Categoria.ESPORTE);
        dto.setData(LocalDate.now().plusDays(3));
        dto.setHoraInicio(LocalTime.NOON);
        dto.setHoraFim(LocalTime.of(14, 0));
        dto.setNomeCampo("Campo do União");
        dto.setValorTaxa(new BigDecimal("150.00"));
    }

    @AfterEach
    void limparAutenticacao() {
        SecurityContextHolder.clearContext();
    }

    private Agenda agenda(DayOfWeek dia, Categoria categoria, String inicio, String fim) {
        Agenda agenda = new Agenda();
        agenda.setTime(time);
        agenda.setDiaSemana(PartidaHorarioService.nomeDia(dia));
        agenda.setModalidade(Modalidade.FUTEBOL_CAMPO);
        agenda.setCategoria(categoria);
        agenda.setHoraInicio(inicio);
        agenda.setHoraFim(fim);
        return agenda;
    }

    private static LocalDate proximo(DayOfWeek dia) {
        return LocalDate.now().plusDays(1).with(TemporalAdjusters.nextOrSame(dia));
    }

    private PartidaExterna partidaSalva() {
        var captor = ArgumentCaptor.forClass(PartidaExterna.class);
        verify(partidas).save(captor.capture());
        return captor.getValue();
    }

    @Test
    void recusaDiaDaSemanaForaDaAgendaDoTime() {
        autenticar();
        time.setAgendas(new ArrayList<>(List.of(agenda(DayOfWeek.FRIDAY, Categoria.ESPORTE, "20:00", "22:00"))));
        dto.setData(proximo(DayOfWeek.SATURDAY));
        var erro = assertThrows(ResponseStatusException.class, () -> service.registrar(dto));
        assertEquals(HttpStatus.BAD_REQUEST, erro.getStatusCode());
        assertTrue(erro.getReason().contains("não joga de sábado"), erro.getReason());
        assertTrue(erro.getReason().contains("Escolha uma data de sexta"), erro.getReason());
        dto.setData(proximo(DayOfWeek.FRIDAY).minusWeeks(2));
        dto.setCategoria(Categoria.MASTER);
        erro = assertThrows(ResponseStatusException.class, () -> service.registrar(dto));
        assertTrue(erro.getReason().contains("não tem dia de jogo cadastrado"), erro.getReason());
        verify(partidas, never()).save(any());
    }

    @Test
    void mandanteUsaHorarioLocalETaxaDoCadastroEIgnoraOFormulario() {
        autenticar();
        permitirPersistencia();
        time.setMandoCampo(true);
        time.setNomeCampo("Arena Mocidade");
        time.setLogradouro("Rua das Flores");
        time.setNumero("10");
        time.setBairro("Centro");
        time.setCidade("Campinas");
        time.setUf("SP");
        time.setValorTaxa(150.0);
        time.setAgendas(new ArrayList<>(List.of(agenda(DayOfWeek.FRIDAY, Categoria.ESPORTE, "20:00", "22:00"))));
        dto.setData(proximo(DayOfWeek.FRIDAY));
        dto.setHoraInicio(LocalTime.of(9, 0));
        dto.setHoraFim(LocalTime.of(10, 0));
        dto.setNomeCampo("Outro campo");
        dto.setValorTaxa(BigDecimal.ONE);
        service.registrar(dto);
        PartidaExterna partida = partidaSalva();
        assertEquals(dto.getData().atTime(20, 0), partida.getDataHoraInicio());
        assertEquals(dto.getData().atTime(22, 0), partida.getDataHoraFim());
        assertEquals("Arena Mocidade", partida.getNomeCampo());
        assertEquals("Rua das Flores, 10, Centro, Campinas/SP", partida.getEndereco());
        assertEquals(new BigDecimal("150.00"), partida.getValorTaxa());
    }

    @Test
    void visitanteSemHorarioCampoETaxaUsaHorarioDaAgenda() {
        autenticar();
        permitirPersistencia();
        time.setAgendas(new ArrayList<>(List.of(agenda(DayOfWeek.SUNDAY, Categoria.ESPORTE, "22:00", "00:00"))));
        dto.setData(proximo(DayOfWeek.SUNDAY));
        dto.setHoraInicio(null);
        dto.setHoraFim(null);
        dto.setNomeCampo("   ");
        dto.setValorTaxa(null);
        service.registrar(dto);
        PartidaExterna partida = partidaSalva();
        assertEquals(dto.getData().atTime(22, 0), partida.getDataHoraInicio());
        assertEquals(dto.getData().plusDays(1).atStartOfDay(), partida.getDataHoraFim());
        assertNull(partida.getNomeCampo());
        assertNull(partida.getValorTaxa());
    }

    @Test
    void visitanteComSoInicioFicaComDuasHorasEFimSemInicioERecusado() {
        autenticar();
        permitirPersistencia();
        dto.setHoraInicio(LocalTime.of(18, 0));
        dto.setHoraFim(null);
        service.registrar(dto);
        assertEquals(dto.getData().atTime(20, 0), partidaSalva().getDataHoraFim());
        RegistroPartidaExternaDTO outro = new RegistroPartidaExternaDTO();
        outro.setChaveSolicitacao(UUID.randomUUID());
        outro.setNomeAdversario("Vila Nova");
        outro.setModalidade(Modalidade.FUTEBOL_CAMPO);
        outro.setCategoria(Categoria.ESPORTE);
        outro.setData(dto.getData());
        outro.setHoraFim(LocalTime.of(20, 0));
        assertEquals(HttpStatus.BAD_REQUEST, assertThrows(ResponseStatusException.class,
                () -> service.registrar(outro)).getStatusCode());
    }

    @Test
    void opcoesTrazemAgendaDoTimeELocalDoMandante() {
        autenticar();
        time.setMandoCampo(true);
        time.setNomeCampo("Arena Mocidade");
        time.setCidade("Campinas");
        time.setAgendas(new ArrayList<>(List.of(
                agenda(DayOfWeek.SUNDAY, Categoria.ESPORTE, "09:00", "11:00"),
                agenda(DayOfWeek.FRIDAY, Categoria.ESPORTE, "20:00", "22:00"),
                agenda(DayOfWeek.MONDAY, Categoria.ESPORTE, "hora", "22:00"))));
        var opcoes = service.buscarOpcoes();
        assertEquals(List.of(DayOfWeek.FRIDAY, DayOfWeek.SUNDAY),
                opcoes.getHorarios().stream().map(HorarioAgendaTimeDTO::getDia).toList());
        assertEquals(LocalTime.of(20, 0), opcoes.getHorarios().getFirst().getHoraInicio());
        assertEquals("Arena Mocidade", opcoes.getNomeCampo());
        assertEquals("Campinas", opcoes.getEndereco());
    }

    private void autenticar() {
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(usuario.getEmail(), null, List.of()));
        when(usuarios.findByEmail(usuario.getEmail())).thenReturn(Optional.of(usuario));
        when(times.findByResponsavel(usuario)).thenReturn(Optional.of(time));
    }

    private void permitirPersistencia() {
        when(adversarios.save(any())).thenAnswer(invocacao -> invocacao.getArgument(0));
        when(partidas.save(any())).thenAnswer(invocacao -> {
            PartidaExterna partida = invocacao.getArgument(0);
            partida.setId(50L);
            return partida;
        });
    }

    @Test
    void registraVisitanteBasicoComCampoTaxaEOrigemSemCriarTimeOficial() {
        autenticar();
        permitirPersistencia();
        when(codigosConvite.gerar()).thenReturn("K7M2QX9A");
        var evento = service.registrar(dto);
        assertEquals("União da Vila", evento.getNomeTimeMandante());
        assertEquals("Mocidade FC", evento.getNomeTimeVisitante());
        // ARENA-73: adversário novo ganha o código do convite, que a agenda usa enquanto não houver vínculo.
        assertEquals("K7M2QX9A", evento.getCodigoConviteAdversario());
        assertEquals(new BigDecimal("150.00"), evento.getTaxaRegistroManual());
        assertTrue(evento.isRegistroManual());
        assertNull(evento.getIdPartida());
        assertEquals(50L, evento.getIdPartidaExterna());
        assertEquals("Campo do União", evento.getNomeCampo());
        assertFalse(evento.isPassouDaHora());
        var captor = ArgumentCaptor.forClass(PartidaExterna.class);
        verify(partidas).save(captor.capture());
        assertSame(time, captor.getValue().getTime());
        assertSame(usuario, captor.getValue().getAutor());
        assertEquals(OrigemPartida.MANUAL, captor.getValue().getOrigem());
        verify(times, never()).save(any());
        verify(partidasOficiais, never()).save(any());
    }

    @Test
    void aceitaRetroativoGratuitoComPlacarVazio() {
        autenticar();
        permitirPersistencia();
        dto.setData(LocalDate.now().minusYears(1));
        dto.setValorTaxa(BigDecimal.ZERO);
        time.setMandoCampo(true);
        var evento = service.registrar(dto);
        assertTrue(evento.isPassouDaHora());
        assertEquals("PENDENTE", evento.getStatusPlacar());
        assertEquals(SituacaoPartidaExterna.AGUARDANDO_PLACAR, evento.getSituacaoRegistroManual());
        assertNull(evento.getGolsMandante());
        assertNull(evento.getGolsVisitante());
        assertEquals("Mocidade FC", evento.getNomeTimeMandante());
        assertEquals("União da Vila", evento.getNomeTimeVisitante());
    }

    @Test
    void mandoVemDoCadastroEAdversarioFicaComOMandoOposto() {
        autenticar();
        permitirPersistencia();
        time.setMandoCampo(true);
        var evento = service.registrar(dto);
        assertEquals("Mandante", evento.getPosicaoMeuTime());
        assertEquals("Mocidade FC", evento.getNomeTimeMandante());
        assertEquals("União da Vila", evento.getNomeTimeVisitante());
        var captor = ArgumentCaptor.forClass(PartidaExterna.class);
        verify(partidas).save(captor.capture());
        assertEquals(MandoPartida.MANDANTE, captor.getValue().getMando());
    }

    @Test
    void opcoesDoMandanteTrazemATaxaDoCadastro() {
        autenticar();
        time.setMandoCampo(true);
        time.setValorTaxa(120.0);
        var opcoes = service.buscarOpcoes();
        assertEquals(MandoPartida.MANDANTE, opcoes.getMandoTime());
        assertEquals(new BigDecimal("120.00"), opcoes.getValorTaxa());
    }

    @Test
    void opcoesDoVisitanteNaoTrazemTaxaDoProprioCadastro() {
        autenticar();
        time.setMandoCampo(false);
        time.setValorTaxa(120.0);
        var opcoes = service.buscarOpcoes();
        assertEquals(MandoPartida.VISITANTE, opcoes.getMandoTime());
        assertNull(opcoes.getValorTaxa());
    }

    @Test
    void registraRetroativoComPlacarComoRealizado() {
        autenticar();
        permitirPersistencia();
        dto.setData(LocalDate.now().minusDays(2));
        dto.setGolsMandante(0);
        dto.setGolsVisitante(0);
        var evento = service.registrar(dto);
        assertEquals(SituacaoPartidaExterna.REALIZADO, evento.getSituacaoRegistroManual());
        assertEquals("INFORMADO", evento.getStatusPlacar());
        assertEquals(0, evento.getGolsMandante());
        assertEquals(0, evento.getGolsVisitante());
        var captor = ArgumentCaptor.forClass(PartidaExterna.class);
        verify(partidas).save(captor.capture());
        assertEquals(0, captor.getValue().getGolsMandante());
        assertEquals(0, captor.getValue().getGolsVisitante());
    }

    @Test
    void jogoFuturoFicaAgendado() {
        autenticar();
        permitirPersistencia();
        var evento = service.registrar(dto);
        assertEquals(SituacaoPartidaExterna.AGENDADO, evento.getSituacaoRegistroManual());
        assertFalse(evento.isPassouDaHora());
    }

    @Test
    void rejeitaPlacarEmJogoFuturoIncompletoOuForaDoLimite() {
        autenticar();
        dto.setGolsMandante(1);
        dto.setGolsVisitante(0);
        assertEquals(HttpStatus.BAD_REQUEST, assertThrows(ResponseStatusException.class,
                () -> service.registrar(dto)).getStatusCode());
        dto.setData(LocalDate.now().minusDays(1));
        dto.setGolsVisitante(null);
        assertEquals(HttpStatus.BAD_REQUEST, assertThrows(ResponseStatusException.class,
                () -> service.registrar(dto)).getStatusCode());
        dto.setGolsVisitante(-1);
        assertEquals(HttpStatus.BAD_REQUEST, assertThrows(ResponseStatusException.class,
                () -> service.registrar(dto)).getStatusCode());
        dto.setGolsVisitante(100);
        assertEquals(HttpStatus.BAD_REQUEST, assertThrows(ResponseStatusException.class,
                () -> service.registrar(dto)).getStatusCode());
        verify(partidas, never()).save(any());
    }

    @Test
    void reenvioDaMesmaChaveRetornaMesmoRegistro() {
        autenticar();
        permitirPersistencia();
        service.registrar(dto);
        var captor = ArgumentCaptor.forClass(PartidaExterna.class);
        verify(partidas).save(captor.capture());
        when(partidas.findByTimeIdAndChaveSolicitacao(time.getId(), dto.getChaveSolicitacao()))
                .thenReturn(Optional.of(captor.getValue()));
        assertEquals(50L, service.registrar(dto).getIdPartidaExterna());
        verify(partidas, times(1)).save(any());
        dto.setNomeCampo("Outro campo");
        assertEquals(HttpStatus.CONFLICT, assertThrows(ResponseStatusException.class,
                () -> service.registrar(dto)).getStatusCode());
    }

    @Test
    void reutilizaAdversarioSomenteDoProprioTime() {
        autenticar();
        AdversarioExterno adversario = new AdversarioExterno();
        adversario.setTime(time);
        when(adversarios.findByTimeIdAndNomeNormalizado(10L, "união da vila"))
                .thenReturn(Optional.of(adversario));
        when(partidas.save(any())).thenAnswer(invocacao -> invocacao.getArgument(0));
        dto.setNomeAdversario("  União   da Vila ");
        service.registrar(dto);
        verify(adversarios, never()).save(any());
        var captor = ArgumentCaptor.forClass(PartidaExterna.class);
        verify(partidas).save(captor.capture());
        assertSame(adversario, captor.getValue().getAdversario());
    }

    @Test
    void protegeConsultaPorProprietarioENegaAgendaDeOutroTime() {
        autenticar();
        assertEquals(HttpStatus.NOT_FOUND, assertThrows(ResponseStatusException.class,
                () -> service.buscar(99L)).getStatusCode());
        verify(partidas).findByIdAndTimeId(99L, 10L);
        assertEquals(HttpStatus.FORBIDDEN, assertThrows(ResponseStatusException.class,
                () -> service.buscarEventos(20L, LocalDate.now(), LocalDate.now())).getStatusCode());
        verify(partidas, never()).findByTimeIdAndDataHoraInicioBetweenOrderByDataHoraInicioAsc(any(), any(), any());
    }

    @Test
    void rejeitaRegistroSemAutenticacao() {
        assertEquals(HttpStatus.UNAUTHORIZED, assertThrows(ResponseStatusException.class,
                () -> service.registrar(dto)).getStatusCode());
        verifyNoInteractions(partidas, adversarios);
    }

    @Test
    void rejeitaModalidadeNaoCadastradaNoTime() {
        autenticar();
        dto.setModalidade(Modalidade.FUTSAL);
        assertEquals(HttpStatus.BAD_REQUEST, assertThrows(ResponseStatusException.class,
                () -> service.registrar(dto)).getStatusCode());
        verify(partidas, never()).save(any());
    }

    @Test
    void rejeitaConflitoDeHorarioExternoEJogoOficialConfirmado() {
        autenticar();
        when(partidas.existeConflito(any(), any(), any(), any())).thenReturn(true);
        assertEquals(HttpStatus.CONFLICT, assertThrows(ResponseStatusException.class,
                () -> service.registrar(dto)).getStatusCode());
        when(partidas.existeConflito(any(), any(), any(), any())).thenReturn(false);
        Partida oficial = new Partida();
        oficial.setStatus(StatusPartida.AGENDADO);
        oficial.setModalidade(Modalidade.FUTEBOL_CAMPO);
        when(partidasOficiais.buscarPartidasPorIntervalo(any(), any(), any())).thenReturn(List.of(oficial));
        assertEquals(HttpStatus.CONFLICT, assertThrows(ResponseStatusException.class,
                () -> service.registrar(dto)).getStatusCode());
        verifyNoInteractions(adversarios);
    }

    @Test
    void validaObrigatoriosTaxaEIntervaloAntesDePersistir() {
        dto.setValorTaxa(new BigDecimal("-1"));
        assertThrows(ResponseStatusException.class, () -> service.registrar(dto));
        dto.setValorTaxa(new BigDecimal("1.001"));
        assertThrows(ResponseStatusException.class, () -> service.registrar(dto));
        dto.setValorTaxa(BigDecimal.ZERO);
        dto.setHoraFim(dto.getHoraInicio());
        assertThrows(ResponseStatusException.class, () -> service.registrar(dto));
        dto.setHoraFim(LocalTime.of(14, 0));
        dto.setCategoria(null);
        assertThrows(ResponseStatusException.class, () -> service.registrar(dto));
        verifyNoInteractions(partidas, adversarios);
    }

    // --- ARENA-71: placar posterior, correção e cancelamento ---

    private PartidaExterna partidaRegistrada(LocalDate data, MandoPartida mando) {
        PartidaExterna partida = new PartidaExterna();
        partida.setId(70L);
        partida.setTime(time);
        partida.setNomeAdversario("União da Vila");
        partida.setModalidade(Modalidade.FUTEBOL_CAMPO);
        partida.setCategoria(Categoria.ESPORTE);
        partida.setMando(mando);
        partida.setDataHoraInicio(data.atTime(12, 0));
        partida.setDataHoraFim(data.atTime(14, 0));
        when(partidas.findByIdAndTimeId(70L, 10L)).thenReturn(Optional.of(partida));
        return partida;
    }

    @Test
    void informaPlacarDepoisEMantemOsNomesDoConfronto() {
        autenticar();
        PartidaExterna partida = partidaRegistrada(LocalDate.now().minusDays(1), MandoPartida.VISITANTE);
        // Mocidade FC visitante faz 2 e o União da Vila (mandante) faz 1: União da Vila 1 x 2 Mocidade FC.
        var evento = service.informarPlacar(70L, new PlacarPartidaExternaDTO(1, 2));
        assertEquals(SituacaoPartidaExterna.REALIZADO, evento.getSituacaoRegistroManual());
        assertEquals("União da Vila", evento.getNomeTimeMandante());
        assertEquals(1, evento.getGolsMandante());
        assertEquals("Mocidade FC", evento.getNomeTimeVisitante());
        assertEquals(2, evento.getGolsVisitante());
        assertNotNull(partida.getPlacarInformadoEm());
        verify(entityManager).lock(partida, jakarta.persistence.LockModeType.PESSIMISTIC_WRITE);
    }

    @Test
    void corrigePlacarEReenvioIgualNaoAlteraORegistro() {
        autenticar();
        PartidaExterna partida = partidaRegistrada(LocalDate.now().minusDays(1), MandoPartida.MANDANTE);
        service.informarPlacar(70L, new PlacarPartidaExternaDTO(0, 0));
        assertEquals(0, partida.getGolsMandante());
        var primeiroRegistro = partida.getPlacarInformadoEm();
        service.informarPlacar(70L, new PlacarPartidaExternaDTO(0, 0));
        assertSame(primeiroRegistro, partida.getPlacarInformadoEm(), "reenvio igual não muda nada");
        var evento = service.informarPlacar(70L, new PlacarPartidaExternaDTO(3, 1));
        assertEquals(3, evento.getGolsMandante());
        assertEquals(1, evento.getGolsVisitante());
        verify(partidas, never()).save(any());
        // ARENA-73: cada placar diferente volta para a revisão do time vinculado; o reenvio igual não.
        verify(reconhecimentos, times(2)).findById(70L);
        // ARENA-105: cada placar diferente devolve a súmula publicada para revisão; o reenvio igual não.
        verify(gestoes, times(2)).reabrirSumulaPublicadaDoJogoRegistrado(70L);
    }

    @Test
    void recusaPlacarIncompletoForaDoLimiteFuturoOuDeOutroTime() {
        autenticar();
        partidaRegistrada(LocalDate.now().plusDays(2), MandoPartida.MANDANTE);
        assertEquals(HttpStatus.BAD_REQUEST, assertThrows(ResponseStatusException.class,
                () -> service.informarPlacar(70L, new PlacarPartidaExternaDTO(1, null))).getStatusCode());
        assertEquals(HttpStatus.BAD_REQUEST, assertThrows(ResponseStatusException.class,
                () -> service.informarPlacar(70L, new PlacarPartidaExternaDTO(1, 0))).getStatusCode());
        assertEquals(HttpStatus.NOT_FOUND, assertThrows(ResponseStatusException.class,
                () -> service.informarPlacar(99L, new PlacarPartidaExternaDTO(1, 0))).getStatusCode());
        PartidaExterna passada = partidaRegistrada(LocalDate.now().minusDays(1), MandoPartida.MANDANTE);
        assertEquals(HttpStatus.BAD_REQUEST, assertThrows(ResponseStatusException.class,
                () -> service.informarPlacar(70L, new PlacarPartidaExternaDTO(100, 0))).getStatusCode());
        assertNull(passada.getGolsMandante());
    }

    @Test
    void cancelaEmQualquerSituacaoMantemHistoricoESegundoCancelamentoNaoMudaNada() {
        autenticar();
        PartidaExterna partida = partidaRegistrada(LocalDate.now().minusDays(1), MandoPartida.VISITANTE);
        partida.setGolsMandante(1);
        partida.setGolsVisitante(2);
        var evento = service.cancelar(70L);
        assertEquals(SituacaoPartidaExterna.CANCELADO, evento.getSituacaoRegistroManual());
        assertEquals(1, evento.getGolsMandante(), "o placar continua no histórico");
        var canceladaEm = partida.getCanceladaEm();
        assertNotNull(canceladaEm);
        service.cancelar(70L);
        assertSame(canceladaEm, partida.getCanceladaEm());
        // ARENA-105: só o primeiro cancelamento reabre a súmula publicada.
        verify(gestoes, times(1)).reabrirSumulaPublicadaDoJogoRegistrado(70L);
        assertEquals(HttpStatus.CONFLICT, assertThrows(ResponseStatusException.class,
                () -> service.informarPlacar(70L, new PlacarPartidaExternaDTO(3, 0))).getStatusCode());
        verify(partidas, never()).delete(any());
    }

    @Test
    void cancelamentoSoPeloTimeProprietario() {
        autenticar();
        assertEquals(HttpStatus.NOT_FOUND, assertThrows(ResponseStatusException.class,
                () -> service.cancelar(123L)).getStatusCode());
        verify(partidas).findByIdAndTimeId(123L, 10L);
    }

    @Test
    void registroRetroativoComPlacarGuardaQuandoOPlacarFoiInformado() {
        autenticar();
        permitirPersistencia();
        dto.setData(LocalDate.now().minusDays(2));
        dto.setGolsMandante(2);
        dto.setGolsVisitante(2);
        service.registrar(dto);
        assertNotNull(partidaSalva().getPlacarInformadoEm());
    }
}
