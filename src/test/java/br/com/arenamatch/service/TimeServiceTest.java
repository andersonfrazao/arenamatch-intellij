package br.com.arenamatch.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.mock;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.server.ResponseStatusException;

import br.com.arenamatch.entity.Partida;
import br.com.arenamatch.entity.Time;
import br.com.arenamatch.entity.Usuario;
import br.com.arenamatch.enums.Perfil;
import br.com.arenamatch.enums.PlanoAssinatura;
import br.com.arenamatch.enums.StatusPagamento;
import br.com.arenamatch.enums.StatusPlacar;
import br.com.arenamatch.enums.StatusUsuario;
import br.com.arenamatch.repository.PartidaRepository;
import br.com.arenamatch.repository.TimeRepository;
import br.com.arenamatch.repository.UsuarioRepository;
import jakarta.persistence.Tuple;
import br.com.arenamatch.enums.Modalidade;
import br.com.arenamatch.enums.MandoPartida;
import br.com.arenamatch.enums.OrigemPartida;
import br.com.arenamatch.enums.OrigemScout;
import br.com.arenamatch.enums.PeriodoScout;
import br.com.arenamatch.repository.PartidaExternaRepository;

@ExtendWith(MockitoExtension.class)
class TimeServiceTest {

    @Mock
    private TimeRepository timeRepository;

    @Mock
    private UsuarioRepository usuarioRepository;

    @Mock
    private AssinaturaService assinaturaService;

    @Mock
    private PartidaRepository partidaRepository;

    @Mock
    private DistanciaService distanciaService;

    @Mock
    private PartidaExternaRepository partidaExternaRepository;

    @InjectMocks
    private TimeService timeService;

    private Usuario usuario;

    @BeforeEach
    void autenticarUsuario() {
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken("time@arena.com", null, List.of()));

        usuario = new Usuario();
        usuario.setEmail("time@arena.com");
        usuario.setPerfil(Perfil.REPRESENTANTE);
        usuario.setPlanoAssinatura(PlanoAssinatura.PRO);
        usuario.setStatusPagamento(StatusPagamento.PAGO);
    }

    @AfterEach
    void limparAutenticacao() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void scoutGeralSomaArenaMatchEPartidasExternasDoTimeAutenticado() {
        Time time = criarTime(1L, "Arena FC");
        autorizarComTime(time);
        Tuple match = resumo("MATCH", 3, 2, 0, 1, 7, 4);
        Tuple externas = resumo("MANUAL", 2, 1, 1, 0, 3, 1);
        when(match.get("saldo_taxas")).thenReturn(new BigDecimal("150.00"));
        when(externas.get("saldo_taxas")).thenReturn(new BigDecimal("-550.00"));
        when(partidaExternaRepository.resumirScout(eq(1L), eq("FUTEBOL_CAMPO"), any(), eq(true), eq(true)))
                .thenReturn(List.of(match, externas));

        var scout = timeService.buscarScoutDoUsuarioAutenticado();

        assertEquals("Arena FC", scout.getNome());
        assertEquals(OrigemScout.TOTAL, scout.getOrigem());
        assertEquals(5, scout.getPartidasJogadas());
        assertEquals(3, scout.getVitorias());
        assertEquals(1, scout.getEmpates());
        assertEquals(1, scout.getDerrotas());
        assertEquals(10, scout.getGolsPro());
        assertEquals(5, scout.getGolsContra());
        assertEquals(5, scout.getSaldoGols());
        assertEquals(0, new BigDecimal("-400.00").compareTo(scout.getSaldoTaxas()), "mandante recebe, visitante paga");
        verify(timeRepository).findByResponsavel(usuario);
    }

    @Test
    void scoutArenaMatchNaoConsultaAsPartidasExternas() {
        autorizarComTime(criarTime(1L, "Arena FC"));
        Tuple match = resumo("MATCH", 3, 2, 0, 1, 7, 4);
        when(partidaExternaRepository.resumirScout(eq(1L), eq("FUTEBOL_CAMPO"), any(), eq(true), eq(false)))
                .thenReturn(List.of(match));

        var scout = timeService.buscarScoutDoUsuarioAutenticado(Modalidade.FUTEBOL_CAMPO, OrigemScout.MATCH, null);

        assertEquals(OrigemScout.MATCH, scout.getOrigem());
        assertEquals(3, scout.getPartidasJogadas());
        assertEquals(3, scout.getSaldoGols());
    }

    @Test
    void scoutFiltraOrigemEPeriodoNaConsulta() {
        Time time = criarTime(1L, "Arena FC");
        autorizarComTime(time);
        when(partidaExternaRepository.resumirScout(eq(1L), eq("FUTSAL"), any(), eq(false), eq(true)))
                .thenReturn(List.of());

        var scout = timeService.buscarScoutDoUsuarioAutenticado(Modalidade.FUTSAL, OrigemScout.MANUAL,
                PeriodoScout.ULTIMOS_30_DIAS);

        assertEquals(0, scout.getPartidasJogadas());
        assertEquals(PeriodoScout.ULTIMOS_30_DIAS, scout.getPeriodo());
        ArgumentCaptor<LocalDateTime> desde = ArgumentCaptor.forClass(LocalDateTime.class);
        verify(partidaExternaRepository).resumirScout(eq(1L), eq("FUTSAL"), desde.capture(), eq(false), eq(true));
        assertEquals(LocalDate.now().minusDays(30).atStartOfDay(), desde.getValue());
    }

    @Test
    void scoutDePartidasExternasUsaSoOsRegistrosDoTime() {
        Time time = criarTime(1L, "Arena FC");
        autorizarComTime(time);
        Tuple externas = resumo("MANUAL", 2, 1, 1, 0, 3, 1);
        when(partidaExternaRepository.resumirScout(eq(1L), eq("FUTEBOL_CAMPO"), any(), eq(false), eq(true)))
                .thenReturn(List.of(externas));

        var scout = timeService.buscarScoutDoUsuarioAutenticado(Modalidade.FUTEBOL_CAMPO, OrigemScout.MANUAL, null);

        assertEquals(OrigemScout.MANUAL, scout.getOrigem());
        assertEquals(2, scout.getPartidasJogadas());
        assertEquals(2, scout.getSaldoGols());
        assertEquals(PeriodoScout.TODO_PERIODO, scout.getPeriodo());
    }

    @Test
    void partidasExternasVemNaVisaoDoTimeComOsDadosDoRegistro() {
        Time meuTime = criarTime(10L, "Areiao");
        autorizarComTime(meuTime);
        Tuple externa = jogo("MANUAL", LocalDateTime.of(2026, 5, 10, 12, 0), false, 3, 2, "União da Vila",
                "Campo do União", "Rua A, 10", new BigDecimal("150.00"));
        when(partidaExternaRepository.listarJogosDoScout(eq(10L), eq("FUTEBOL_CAMPO"), any(), eq(false), eq(true),
                eq(11), eq(0))).thenReturn(List.of(externa));

        var pagina = timeService.buscarJogosRealizadosDoUsuarioAutenticado(0, Modalidade.FUTEBOL_CAMPO,
                OrigemScout.MANUAL, PeriodoScout.TODO_PERIODO);
        var jogos = pagina.getJogos();

        assertEquals(1, jogos.size());
        assertFalse(pagina.isTemMais());
        assertEquals(OrigemPartida.MANUAL, jogos.get(0).getOrigem());
        assertEquals(LocalDateTime.of(2026, 5, 10, 12, 0), jogos.get(0).getDataHora());
        assertEquals("Areiao", jogos.get(0).getNomeMeuTime());
        assertEquals(3, jogos.get(0).getGolsMeuTime());
        assertEquals(2, jogos.get(0).getGolsAdversario());
        assertEquals("União da Vila", jogos.get(0).getNomeAdversario());
        assertEquals(MandoPartida.VISITANTE, jogos.get(0).getMando());
        assertEquals("Campo do União", jogos.get(0).getNomeCampo());
        assertEquals(new BigDecimal("150.00"), jogos.get(0).getValorTaxa());
        assertEquals(Modalidade.FUTEBOL_CAMPO, jogos.get(0).getModalidade());
    }

    @Test
    void deveIndicarQueHaMaisJogosQuandoAConsultaTrazUmAMais() {
        Time meuTime = criarTime(10L, "Areiao");
        autorizarComTime(meuTime);
        Tuple linha = jogo("MATCH", LocalDateTime.of(2026, 4, 20, 9, 0), true, 1, 0, "Unidos", null, null, null);
        when(partidaExternaRepository.listarJogosDoScout(eq(10L), eq("FUTEBOL_CAMPO"), any(), eq(true), eq(true),
                eq(11), eq(10))).thenReturn(java.util.Collections.nCopies(11, linha));

        var pagina = timeService.buscarJogosRealizadosDoUsuarioAutenticado(1);

        assertEquals(10, pagina.getJogos().size());
        assertTrue(pagina.isTemMais());
    }

    @Test
    void deveNormalizarNumeroDePaginaNegativo() {
        Time meuTime = criarTime(10L, "Areiao");
        autorizarComTime(meuTime);
        when(partidaExternaRepository.listarJogosDoScout(eq(10L), eq("FUTEBOL_CAMPO"), any(), eq(true), eq(true),
                eq(11), eq(0))).thenReturn(List.of());

        var pagina = timeService.buscarJogosRealizadosDoUsuarioAutenticado(-3);

        assertEquals(0, pagina.getJogos().size());
        assertFalse(pagina.isTemMais());
    }

    @Test
    void scoutExigeModalidade() {
        autorizarComTime(criarTime(10L, "Areiao"));
        ResponseStatusException erro = assertThrows(ResponseStatusException.class,
                () -> timeService.buscarScoutDoUsuarioAutenticado(null, OrigemScout.MATCH, PeriodoScout.TODO_PERIODO));
        assertEquals(400, erro.getStatusCode().value());
    }

    private void autorizarComTime(Time time) {
        when(usuarioRepository.findByEmail("time@arena.com")).thenReturn(Optional.of(usuario));
        when(assinaturaService.atualizarTrialExpirado(usuario)).thenReturn(usuario);
        when(assinaturaService.temAcessoCompleto(usuario)).thenReturn(true);
        when(timeRepository.findByResponsavel(usuario)).thenReturn(Optional.of(time));
    }

    private Tuple resumo(String origem, long jogos, long vitorias, long empates, long derrotas, long golsPro, long golsContra) {
        Tuple t = mock(Tuple.class);
        when(t.get("jogos")).thenReturn(jogos);
        when(t.get("vitorias")).thenReturn(vitorias);
        when(t.get("empates")).thenReturn(empates);
        when(t.get("derrotas")).thenReturn(derrotas);
        when(t.get("gols_pro")).thenReturn(golsPro);
        when(t.get("gols_contra")).thenReturn(golsContra);
        return t;
    }

    private Tuple jogo(String origem, LocalDateTime dataHora, boolean souMandante, int golsPro, int golsContra,
            String adversario, String campo, String endereco, BigDecimal taxa) {
        Tuple t = mock(Tuple.class);
        when(t.get("origem", String.class)).thenReturn(origem);
        when(t.get("data_hora")).thenReturn(dataHora);
        when(t.get("sou_mandante")).thenReturn(souMandante);
        when(t.get("gols_pro")).thenReturn(golsPro);
        when(t.get("gols_contra")).thenReturn(golsContra);
        when(t.get("nome_adversario", String.class)).thenReturn(adversario);
        when(t.get("nome_campo", String.class)).thenReturn(campo);
        when(t.get("endereco", String.class)).thenReturn(endereco);
        when(t.get("valor_taxa")).thenReturn(taxa);
        return t;
    }

    @Test
    void deveNegarPlanoSemAcessoCompleto() {
        usuario.setPlanoAssinatura(PlanoAssinatura.BASICO);
        usuario.setStatusPagamento(StatusPagamento.EXPIRADO);

        when(usuarioRepository.findByEmail("time@arena.com")).thenReturn(Optional.of(usuario));
        when(assinaturaService.atualizarTrialExpirado(usuario)).thenReturn(usuario);
        when(assinaturaService.temAcessoCompleto(usuario)).thenReturn(false);

        ResponseStatusException erro = assertThrows(
                ResponseStatusException.class,
                () -> timeService.buscarScoutDoUsuarioAutenticado());

        assertEquals(403, erro.getStatusCode().value());
    }

    @Test
    void devePermitirTrialAtivo() {
        usuario.setPlanoAssinatura(PlanoAssinatura.TRIAL);
        usuario.setStatusPagamento(StatusPagamento.TRIAL);
        usuario.setDataExpiracao(LocalDateTime.now().plusDays(2));

        Time time = new Time();
        time.setNome("Trial FC");

        when(usuarioRepository.findByEmail("time@arena.com")).thenReturn(Optional.of(usuario));
        when(assinaturaService.atualizarTrialExpirado(usuario)).thenReturn(usuario);
        when(assinaturaService.temAcessoCompleto(usuario)).thenReturn(true);
        when(timeRepository.findByResponsavel(usuario)).thenReturn(Optional.of(time));

        assertEquals("Trial FC", timeService.buscarScoutDoUsuarioAutenticado().getNome());
    }

    @Test
    void deveRetornarNotFoundQuandoUsuarioNaoTemTime() {
        when(usuarioRepository.findByEmail("time@arena.com")).thenReturn(Optional.of(usuario));
        when(assinaturaService.atualizarTrialExpirado(usuario)).thenReturn(usuario);
        when(assinaturaService.temAcessoCompleto(usuario)).thenReturn(true);
        when(timeRepository.findByResponsavel(usuario)).thenReturn(Optional.empty());

        ResponseStatusException erro = assertThrows(
                ResponseStatusException.class,
                () -> timeService.buscarScoutDoUsuarioAutenticado());

        assertEquals(404, erro.getStatusCode().value());
    }

    @Test
    void deveRetornarRankingComTodosOsTimesDaConsulta() {
        Time primeiro = new Time();
        primeiro.setNome("Primeiro FC");
        Time segundo = new Time();
        segundo.setNome("Segundo FC");

        when(usuarioRepository.findByEmail("time@arena.com")).thenReturn(Optional.of(usuario));
        when(assinaturaService.atualizarTrialExpirado(usuario)).thenReturn(usuario);
        when(assinaturaService.temAcessoCompleto(usuario)).thenReturn(true);
        var linhasRanking = List.of(estatisticas(primeiro), estatisticas(segundo));
        when(partidaRepository.buscarRankingPorModalidade("FUTEBOL_CAMPO")).thenReturn(linhasRanking);

        var ranking = timeService.buscarRankingGeral();

        assertEquals(2, ranking.size());
        assertEquals("Primeiro FC", ranking.get(0).getNome());
        assertEquals("Segundo FC", ranking.get(1).getNome());
    }

    @Test
    void administradorNaoTemMaisAtalhoParaORanking() {
        // ARENA-121: o perfil ADMIN não dá acesso PRO; vale só o plano.
        usuario.setPerfil(Perfil.ADMIN);
        usuario.setPlanoAssinatura(PlanoAssinatura.BASICO);
        usuario.setStatusPagamento(StatusPagamento.EXPIRADO);

        when(usuarioRepository.findByEmail("time@arena.com")).thenReturn(Optional.of(usuario));
        when(assinaturaService.atualizarTrialExpirado(usuario)).thenReturn(usuario);
        when(assinaturaService.temAcessoCompleto(usuario)).thenReturn(false);

        ResponseStatusException erro = assertThrows(
                ResponseStatusException.class,
                () -> timeService.buscarRankingGeral());

        assertEquals(403, erro.getStatusCode().value());
    }

    @Test
    void deveMontarDetalhesDoAdversarioNaPerspectivaDoTimeAutenticado() {
        Time meuTime = criarTime(10L, "Arena FC");
        meuTime.setLatitude(-23.5);
        meuTime.setLongitude(-46.6);

        Time adversario = criarTime(20L, "Rival FC");
        adversario.setResponsavel(criarResponsavelAtivo());
        adversario.setLatitude(-23.6);
        adversario.setLongitude(-46.7);
        adversario.setPartidasJogadas(9);
        adversario.setVitorias(5);
        adversario.setEmpates(2);
        adversario.setDerrotas(2);
        adversario.setGolsPro(18);
        adversario.setGolsContra(10);

        Partida confronto = new Partida();
        confronto.setId(100L);
        confronto.setDataHora(LocalDateTime.of(2026, 5, 10, 15, 0));
        confronto.setMandante(adversario);
        confronto.setVisitante(meuTime);
        confronto.setGolsMandante(1);
        confronto.setGolsVisitante(3);
        confronto.setStatusPlacar(StatusPlacar.CONFIRMADO);

        Tuple resumo = mock(Tuple.class);
        when(resumo.get("jogos")).thenReturn(3L);
        when(resumo.get("vitorias")).thenReturn(1L);
        when(resumo.get("empates")).thenReturn(1L);
        when(resumo.get("derrotas")).thenReturn(1L);
        when(resumo.get("golsMeuTime")).thenReturn(6L);
        when(resumo.get("golsAdversario")).thenReturn(5L);

        PageRequest cincoPrimeiros = PageRequest.of(0, 5);
        when(usuarioRepository.findByEmail("time@arena.com")).thenReturn(Optional.of(usuario));
        when(assinaturaService.atualizarTrialExpirado(usuario)).thenReturn(usuario);
        when(assinaturaService.temAcessoCompleto(usuario)).thenReturn(true);
        when(timeRepository.findByResponsavel(usuario)).thenReturn(Optional.of(meuTime));
        when(timeRepository.findById(20L)).thenReturn(Optional.of(adversario));
        when(distanciaService.calcularDistancia(-23.5, -46.6, -23.6, -46.7)).thenReturn(12.4);
        when(partidaRepository.buscarResumoConfrontosPorModalidade(10L, List.of(20L), "FUTEBOL_CAMPO")).thenReturn(List.of(resumo));
        when(partidaRepository.buscarJogosConfirmadosPorModalidade(20L, Modalidade.FUTEBOL_CAMPO, cincoPrimeiros))
                .thenReturn(new PageImpl<>(List.of(confronto)));
        var linhasRanking = List.of(estatisticas(meuTime), estatisticas(adversario));
        when(partidaRepository.buscarRankingPorModalidade("FUTEBOL_CAMPO")).thenReturn(linhasRanking);

        var detalhes = timeService.buscarDetalhesAdversario(20L);

        assertEquals("Rival FC", detalhes.getNome());
        assertEquals(12.4, detalhes.getDistanciaKm());
        assertEquals(2, detalhes.getPosicaoRanking());
        assertEquals(3L, detalhes.getConfronto().getJogos());
        assertEquals(1L, detalhes.getConfronto().getVitorias());
        assertEquals(6L, detalhes.getConfronto().getGolsMeuTime());
        assertEquals(1, detalhes.getResultadosRecentes().get(0).getGolsMeuTime());
        assertEquals(3, detalhes.getResultadosRecentes().get(0).getGolsAdversario());
    }

    @Test
    void deveRejeitarConsultaDoProprioTimeComoAdversario() {
        Time meuTime = criarTime(10L, "Arena FC");

        when(usuarioRepository.findByEmail("time@arena.com")).thenReturn(Optional.of(usuario));
        when(assinaturaService.atualizarTrialExpirado(usuario)).thenReturn(usuario);
        when(assinaturaService.temAcessoCompleto(usuario)).thenReturn(true);
        when(timeRepository.findByResponsavel(usuario)).thenReturn(Optional.of(meuTime));
        when(timeRepository.findById(10L)).thenReturn(Optional.of(meuTime));

        ResponseStatusException erro = assertThrows(
                ResponseStatusException.class,
                () -> timeService.buscarDetalhesAdversario(10L));

        assertEquals(400, erro.getStatusCode().value());
    }

    @Test
    void deveOcultarAdversarioInativo() {
        Time meuTime = criarTime(10L, "Arena FC");
        Time adversario = criarTime(20L, "Rival FC");
        Usuario responsavel = criarResponsavelAtivo();
        responsavel.setStatusUsuario(StatusUsuario.INATIVO);
        adversario.setResponsavel(responsavel);

        when(usuarioRepository.findByEmail("time@arena.com")).thenReturn(Optional.of(usuario));
        when(assinaturaService.atualizarTrialExpirado(usuario)).thenReturn(usuario);
        when(assinaturaService.temAcessoCompleto(usuario)).thenReturn(true);
        when(timeRepository.findByResponsavel(usuario)).thenReturn(Optional.of(meuTime));
        when(timeRepository.findById(20L)).thenReturn(Optional.of(adversario));

        ResponseStatusException erro = assertThrows(
                ResponseStatusException.class,
                () -> timeService.buscarDetalhesAdversario(20L));

        assertEquals(404, erro.getStatusCode().value());
    }

    private Tuple estatisticas(Time time) {
        Tuple t = mock(Tuple.class);
        when(t.get("id")).thenReturn(time.getId());
        when(t.get("nome", String.class)).thenReturn(time.getNome());
        when(t.get("escudo", String.class)).thenReturn(time.getEscudo());
        when(t.get("jogos")).thenReturn(time.getPartidasJogadas());
        when(t.get("pontos")).thenReturn(time.getPontos());
        when(t.get("vitorias")).thenReturn(time.getVitorias());
        when(t.get("empates")).thenReturn(time.getEmpates());
        when(t.get("derrotas")).thenReturn(time.getDerrotas());
        when(t.get("golsPro")).thenReturn(time.getGolsPro());
        when(t.get("golsContra")).thenReturn(time.getGolsContra());
        return t;
    }

    private Time criarTime(Long id, String nome) {
        Time time = new Time();
        time.setId(id);
        time.setNome(nome);
        return time;
    }

    private Usuario criarResponsavelAtivo() {
        Usuario responsavel = new Usuario();
        responsavel.setStatusUsuario(StatusUsuario.ATIVO);
        return responsavel;
    }
}
