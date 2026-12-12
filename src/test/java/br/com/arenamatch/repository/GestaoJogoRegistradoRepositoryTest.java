package br.com.arenamatch.repository;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import br.com.arenamatch.dto.GestaoPartidaRequestDTO;
import br.com.arenamatch.dto.PlacarPartidaExternaDTO;
import br.com.arenamatch.entity.AdversarioExterno;
import br.com.arenamatch.entity.Atleta;
import br.com.arenamatch.entity.GestaoPartida;
import br.com.arenamatch.entity.Partida;
import br.com.arenamatch.entity.PartidaExterna;
import br.com.arenamatch.entity.Time;
import br.com.arenamatch.entity.Usuario;
import br.com.arenamatch.enums.Categoria;
import br.com.arenamatch.enums.EtapaGestaoPartida;
import br.com.arenamatch.enums.MandoPartida;
import br.com.arenamatch.enums.Modalidade;
import br.com.arenamatch.enums.PapelParticipacao;
import br.com.arenamatch.enums.Perfil;
import br.com.arenamatch.enums.PlanoAssinatura;
import br.com.arenamatch.enums.StatusGestaoPartida;
import br.com.arenamatch.enums.StatusPagamento;
import br.com.arenamatch.enums.StatusPartida;
import br.com.arenamatch.enums.StatusPlacar;
import br.com.arenamatch.enums.TipoEventoSumula;
import br.com.arenamatch.service.AgendaService;
import br.com.arenamatch.service.AssinaturaService;
import br.com.arenamatch.service.CodigoConviteService;
import br.com.arenamatch.service.EstatisticasGestaoTimeService;
import br.com.arenamatch.service.GestaoPartidaService;
import br.com.arenamatch.service.GestaoPartidaValidator;
import br.com.arenamatch.service.GestaoTimeAuthorizationService;
import br.com.arenamatch.service.HorarioJogoService;
import br.com.arenamatch.service.MinutosJogadosCalculator;
import br.com.arenamatch.service.PartidaExternaService;
import jakarta.persistence.EntityManager;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.context.ActiveProfiles;

/**
 * ARENA-105: súmula de jogo registrado (partida_externa) em PostgreSQL real e descartável.
 * Rode com ARENA105_TEST_DB_URL/USER/PASSWORD apontando para um container temporário.
 */
@DataJpaTest(properties = {
        "spring.datasource.url=${ARENA105_TEST_DB_URL}",
        "spring.datasource.username=${ARENA105_TEST_DB_USER:postgres}",
        "spring.datasource.password=${ARENA105_TEST_DB_PASSWORD}",
        "spring.jpa.hibernate.ddl-auto=none", "spring.flyway.enabled=true", "spring.jpa.show-sql=false"})
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@ActiveProfiles("test")
@Import({GestaoPartidaService.class, GestaoPartidaValidator.class, GestaoTimeAuthorizationService.class,
        AssinaturaService.class, br.com.arenamatch.service.ConcessaoAcessoService.class,
        br.com.arenamatch.service.HistoricoAssinaturaService.class, br.com.arenamatch.config.ClockConfig.class,
        EstatisticasGestaoTimeService.class, MinutosJogadosCalculator.class,
        PartidaExternaService.class, AgendaService.class, HorarioJogoService.class, CodigoConviteService.class})
@EnabledIfEnvironmentVariable(named = "ARENA105_TEST_DB_URL", matches = ".+")
class GestaoJogoRegistradoRepositoryTest {

    @Autowired private EntityManager em;
    @Autowired private GestaoPartidaService gestaoService;
    @Autowired private EstatisticasGestaoTimeService estatisticasService;
    @Autowired private PartidaExternaService partidaExternaService;
    @Autowired private GestaoPartidaRepository gestoes;

    @AfterEach
    void limparContexto() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void historicoUneAsDuasOrigensEIgnoraCanceladoEFuturo() {
        Time meuTime = criarTimePro();
        Time rival = criarTimePro();
        autenticar(meuTime);
        LocalDateTime base = LocalDateTime.now().minusDays(10).withNano(0);
        Partida app = partidaApp(meuTime, rival, base, 2, 1);
        PartidaExterna registrado = jogoRegistrado(meuTime, base.plusDays(3), MandoPartida.VISITANTE, 0, 2);
        PartidaExterna cancelado = jogoRegistrado(meuTime, base.plusDays(4), MandoPartida.MANDANTE, 1, 0);
        cancelado.setCanceladaEm(LocalDateTime.now());
        jogoRegistrado(meuTime, LocalDateTime.now().plusDays(3), MandoPartida.MANDANTE, null, null);
        jogoRegistrado(rival, base.plusDays(5), MandoPartida.MANDANTE, 1, 1);
        em.flush();

        var linhas = gestoes.buscarJogosElegiveis(meuTime.getId(), 10, 0);

        assertEquals(2, linhas.size());
        assertEquals("MANUAL", linhas.get(0).getOrigem());
        assertEquals(registrado.getId(), linhas.get(0).getId());
        assertEquals("MATCH", linhas.get(1).getOrigem());
        assertEquals(app.getId(), linhas.get(1).getId());

        var historico = gestaoService.buscarHistorico(0);
        assertEquals(2, historico.partidas().size());
        assertTrue(historico.partidas().get(0).isExterna());
    }

    @Test
    void sumulaPublicadaDoJogoRegistradoEntraNasEstatisticasEVoltaParaRevisaoAoCorrigirOPlacar() {
        Time meuTime = criarTimePro();
        autenticar(meuTime);
        Atleta atleta = atleta(meuTime);
        LocalDateTime inicio = LocalDate.now().minusDays(2).atTime(12, 0);
        PartidaExterna jogo = jogoRegistrado(meuTime, inicio, MandoPartida.VISITANTE, 1, 3);
        em.flush();

        var publicada = gestaoService.publicar(jogo.getId(), true, request(atleta,
                new GestaoPartidaRequestDTO.EventoRequestDTO(atleta.getId(), TipoEventoSumula.GOL, null),
                new GestaoPartidaRequestDTO.EventoRequestDTO(atleta.getId(), TipoEventoSumula.CARTAO_AMARELO, null),
                new GestaoPartidaRequestDTO.EventoRequestDTO(null, TipoEventoSumula.GOL_CONTRA, null)));
        em.flush();
        em.clear();
        assertEquals(StatusGestaoPartida.PUBLICADO, publicada.status());
        GestaoPartida gravada = gestoes.findByPartidaExternaIdAndTimeId(jogo.getId(), meuTime.getId()).orElseThrow();
        assertNull(gravada.getPartida());

        LocalDate de = LocalDate.now().minusDays(30);
        LocalDate ate = LocalDate.now();
        var resumo = estatisticasService.resumirTime(de, ate);
        assertEquals(1, resumo.getJogos());
        assertEquals(1, resumo.getVitorias());
        assertEquals(3, resumo.getGolsPro());
        assertEquals(1, resumo.getGolsContra());

        var detalhe = estatisticasService.detalharJogador(atleta.getId(), de, ate, 0);
        assertEquals(1, detalhe.getPartidas());
        assertEquals(1, detalhe.getGols());
        assertEquals(1, detalhe.getCartoesAmarelos());
        assertEquals(1, detalhe.getHistorico().size());
        assertTrue(detalhe.getHistorico().get(0).isExterna());
        assertEquals("Adversário registrado", detalhe.getHistorico().get(0).getAdversario());
        assertEquals(3, detalhe.getHistorico().get(0).getGolsMeuTime());
        assertTrue(estatisticasService.listarAnosDisponiveis().contains(inicio.getYear()));

        // Placar corrigido: a súmula publicada volta para revisão e sai das estatísticas dos jogadores.
        partidaExternaService.informarPlacar(jogo.getId(), new PlacarPartidaExternaDTO(1, 0));
        em.flush();
        em.clear();
        GestaoPartida reaberta = gestoes.findByPartidaExternaIdAndTimeId(jogo.getId(), meuTime.getId()).orElseThrow();
        assertEquals(StatusGestaoPartida.PENDENTE_CONCLUSAO, reaberta.getStatus());
        assertEquals(0, estatisticasService.detalharJogador(atleta.getId(), de, ate, 0).getPartidas());

        // Cancelado: sai também do resumo do time.
        partidaExternaService.cancelar(jogo.getId());
        em.flush();
        em.clear();
        assertEquals(0, estatisticasService.resumirTime(de, ate).getJogos());
    }

    @Test
    void salvarDeNovoUmaSumulaComSubstituicaoRegravaAsTrocas() {
        Time meuTime = criarTimePro();
        autenticar(meuTime);
        Atleta titular = atleta(meuTime);
        Atleta reserva = atleta(meuTime);
        PartidaExterna jogo = jogoRegistrado(meuTime, LocalDate.now().minusDays(1).atTime(12, 0),
                MandoPartida.MANDANTE, 1, 0);
        em.flush();

        var primeira = gestaoService.salvarRascunho(jogo.getId(), true, requestComTroca(null, titular, reserva));
        em.flush();
        // O segundo salvamento (rascunho de novo ou publicação) apaga e recria escalação e trocas.
        var segunda = gestaoService.salvarRascunho(jogo.getId(), true, requestComTroca(primeira.versao(), titular, reserva));
        em.flush();
        em.clear();

        assertEquals(1, segunda.substituicoes().size());
        assertEquals(reserva.getId(), segunda.substituicoes().get(0).atletaEntrouId());
        GestaoPartida gravada = gestoes.findByPartidaExternaIdAndTimeId(jogo.getId(), meuTime.getId()).orElseThrow();
        assertEquals(2, gravada.getParticipacoes().size());
        assertEquals(1, gravada.getSubstituicoes().size());
    }

    private GestaoPartidaRequestDTO requestComTroca(Long versao, Atleta titular, Atleta reserva) {
        return new GestaoPartidaRequestDTO(versao, EtapaGestaoPartida.OCORRENCIAS, "3-5-2", null, 90,
                List.of(new GestaoPartidaRequestDTO.ParticipacaoRequestDTO(
                                titular.getId(), PapelParticipacao.TITULAR, 9, "Atacante", "ATA", null, null, 0),
                        new GestaoPartidaRequestDTO.ParticipacaoRequestDTO(
                                reserva.getId(), PapelParticipacao.RESERVA, 10, null, null, null, null, 1)),
                List.of(), List.of(new GestaoPartidaRequestDTO.SubstituicaoRequestDTO(
                        titular.getId(), reserva.getId(), 30, 0)));
    }

    @Test
    void bancoExigeExatamenteUmaOrigemNaGestao() {
        Time meuTime = criarTimePro();
        GestaoPartida semOrigem = new GestaoPartida();
        semOrigem.setTime(meuTime);
        em.persist(semOrigem);
        assertThrows(RuntimeException.class, () -> em.flush());
    }

    // ----- dados -----

    private GestaoPartidaRequestDTO request(Atleta atleta, GestaoPartidaRequestDTO.EventoRequestDTO... eventos) {
        return new GestaoPartidaRequestDTO(null, EtapaGestaoPartida.PUBLICACAO, "3-5-2", null, 90,
                List.of(new GestaoPartidaRequestDTO.ParticipacaoRequestDTO(
                        atleta.getId(), PapelParticipacao.TITULAR, 9, "Atacante", "ATA", null, null, 0)),
                List.of(eventos), List.of());
    }

    private Time criarTimePro() {
        Usuario usuario = new Usuario();
        usuario.setNome("Representante de teste");
        usuario.setEmail(UUID.randomUUID() + "@teste.local");
        usuario.setSenha("teste");
        usuario.setCpf(UUID.randomUUID().toString().replace("-", "").substring(0, 11));
        usuario.setPerfil(Perfil.REPRESENTANTE);
        usuario.setPlanoAssinatura(PlanoAssinatura.PRO);
        usuario.setStatusPagamento(StatusPagamento.PAGO);
        usuario.setDataExpiracao(LocalDateTime.now().plusDays(30)); // ARENA-112: pago vale até o fim do período
        em.persist(usuario);
        Time time = new Time();
        time.setNome("Time " + UUID.randomUUID().toString().substring(0, 6));
        time.setResponsavel(usuario);
        time.getModalidades().add(Modalidade.FUTEBOL_CAMPO);
        em.persist(time);
        em.flush();
        return time;
    }

    private Atleta atleta(Time time) {
        Atleta atleta = new Atleta();
        atleta.setTime(time);
        atleta.setNome("Camisa Nove");
        em.persist(atleta);
        return atleta;
    }

    private Partida partidaApp(Time mandante, Time visitante, LocalDateTime dataHora, int golsMandante, int golsVisitante) {
        Partida partida = new Partida();
        partida.setMandante(mandante);
        partida.setVisitante(visitante);
        partida.setDataHora(dataHora);
        partida.setStatus(StatusPartida.FINALIZADO);
        partida.setModalidade(Modalidade.FUTEBOL_CAMPO);
        partida.setGolsMandante(golsMandante);
        partida.setGolsVisitante(golsVisitante);
        partida.setStatusPlacar(StatusPlacar.CONFIRMADO);
        em.persist(partida);
        return partida;
    }

    private PartidaExterna jogoRegistrado(Time time, LocalDateTime inicio, MandoPartida mando,
                                          Integer golsMandante, Integer golsVisitante) {
        AdversarioExterno adversario = new AdversarioExterno();
        adversario.setTime(time);
        adversario.setNome("Adversário registrado");
        adversario.setNomeNormalizado("adversario registrado " + UUID.randomUUID());
        adversario.setCodigoConvite(UUID.randomUUID().toString().substring(0, 8).toUpperCase());
        em.persist(adversario);
        PartidaExterna jogo = new PartidaExterna();
        jogo.setTime(time);
        jogo.setAdversario(adversario);
        jogo.setNomeAdversario(adversario.getNome());
        jogo.setModalidade(Modalidade.FUTEBOL_CAMPO);
        jogo.setCategoria(Categoria.ESPORTE);
        jogo.setMando(mando);
        jogo.setDataHoraInicio(inicio);
        jogo.setDataHoraFim(inicio.plusHours(2));
        jogo.setGolsMandante(golsMandante);
        jogo.setGolsVisitante(golsVisitante);
        jogo.setPlacarInformadoEm(golsMandante == null ? null : inicio.plusHours(2));
        jogo.setChaveSolicitacao(UUID.randomUUID());
        jogo.setAutor(time.getResponsavel());
        em.persist(jogo);
        return jogo;
    }

    private void autenticar(Time time) {
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(time.getResponsavel().getEmail(), null, List.of()));
    }
}
