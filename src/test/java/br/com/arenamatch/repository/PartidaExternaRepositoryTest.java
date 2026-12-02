package br.com.arenamatch.repository;

import br.com.arenamatch.dto.RegistroPartidaExternaDTO;
import br.com.arenamatch.entity.*;
import br.com.arenamatch.enums.*;
import br.com.arenamatch.service.PartidaExternaService;
import br.com.arenamatch.service.AgendaService;
import br.com.arenamatch.service.HorarioJogoService;
import br.com.arenamatch.service.CodigoConviteService;
import jakarta.persistence.EntityManager;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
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
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import static org.junit.jupiter.api.Assertions.*;

@DataJpaTest(properties = {
        "spring.datasource.url=${ARENA70_TEST_DB_URL}",
        "spring.datasource.username=${ARENA70_TEST_DB_USER:postgres}",
        "spring.datasource.password=${ARENA70_TEST_DB_PASSWORD}",
        "spring.jpa.hibernate.ddl-auto=none", "spring.flyway.enabled=true", "spring.jpa.show-sql=false"})
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@ActiveProfiles("test")
@Import({PartidaExternaService.class, AgendaService.class, HorarioJogoService.class, CodigoConviteService.class})
@EnabledIfEnvironmentVariable(named = "ARENA70_TEST_DB_URL", matches = ".+")
class PartidaExternaRepositoryTest {
    @Autowired private EntityManager em;
    @Autowired private PartidaExternaService service;
    @Autowired private AgendaService agendaService;
    @Autowired private PartidaExternaRepository partidas;
    @Autowired private AdversarioExternoRepository adversarios;
    @Autowired private ReconhecimentoPartidaExternaRepository reconhecimentos;
    @Autowired private PartidaRepository oficiais;
    @Autowired private TimeRepository times;
    @Autowired private PlatformTransactionManager transactionManager;

    @AfterEach
    void limparContexto() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void persisteRegistroPrivadoSemPontuarERespeitaLimitesDoHorario() {
        Time time = criarTimeComAgenda();
        autenticar(time.getResponsavel().getEmail());
        var dto = dados();
        var evento = service.registrar(dto);
        em.flush();
        em.clear();
        PartidaExterna partida = partidas.findById(evento.getIdPartidaExterna()).orElseThrow();
        assertEquals(OrigemPartida.MANUAL, partida.getOrigem());
        assertNotNull(partida.getCriadoEm());
        assertNotNull(partida.getAtualizadoEm());
        assertEquals(new BigDecimal("150.00"), partida.getValorTaxa());
        assertEquals(time.getResponsavel().getId(), partida.getAutor().getId());
        assertTrue(oficiais.buscarRankingPorModalidade("FUTEBOL_CAMPO").isEmpty());
        assertTrue(partidas.existeConflito(time.getId(), Modalidade.FUTEBOL_CAMPO,
                dto.getData().atTime(13, 0), dto.getData().atTime(15, 0)));
        assertFalse(partidas.existeConflito(time.getId(), Modalidade.FUTEBOL_CAMPO,
                dto.getData().atTime(14, 0), dto.getData().atTime(16, 0)));
        assertFalse(partidas.existeConflito(time.getId(), Modalidade.FUTSAL,
                dto.getData().atTime(12, 0), dto.getData().atTime(14, 0)));
        assertEquals(evento.getIdPartidaExterna(), service.registrar(dto).getIdPartidaExterna());
    }

    @Test
    void agendaMostraJogosExternosFuturosERetroativosDoProprietario() {
        Time time = criarTimeComAgenda();
        autenticar(time.getResponsavel().getEmail());
        var futuro = dados();
        service.registrar(futuro);
        var passado = dados();
        passado.setData(LocalDate.now().minusDays(7));
        service.registrar(passado);
        var calendarioFuturo = agendaService.montarCalendario(time.getId(), futuro.getData(), 1).getFirst();
        assertTrue(calendarioFuturo.isTemJogoConfirmado());
        assertFalse(calendarioFuturo.isTemPlacarPendente());
        var calendarioPassado = agendaService.montarCalendario(time.getId(), passado.getData(), 1).getFirst();
        assertTrue(calendarioPassado.isTemPlacarPendente());
        assertFalse(calendarioPassado.isTemJogoRealizado());
        var realizado = dados();
        realizado.setData(LocalDate.now().minusDays(9));
        realizado.setGolsMandante(3);
        realizado.setGolsVisitante(2);
        service.registrar(realizado);
        var calendarioRealizado = agendaService.montarCalendario(time.getId(), realizado.getData(), 1).getFirst();
        assertTrue(calendarioRealizado.isTemJogoRealizado());
        assertFalse(calendarioRealizado.isTemPlacarPendente());
        assertFalse(calendarioRealizado.isTemJogoConfirmado());
        var detalheRealizado = agendaService.buscarDetalhesDoDia(time.getId(), realizado.getData()).getFirst();
        assertEquals(SituacaoPartidaExterna.REALIZADO, detalheRealizado.getSituacaoRegistroManual());
        assertEquals(3, detalheRealizado.getGolsMandante());
        assertEquals(2, detalheRealizado.getGolsVisitante());
        var detalhes = agendaService.buscarDetalhesDoDia(time.getId(), futuro.getData());
        assertEquals(1, detalhes.size());
        assertTrue(detalhes.getFirst().isRegistroManual());
        assertEquals("Visitante", detalhes.getFirst().getPosicaoMeuTime());
        assertEquals(1, agendaService.buscarJogosAgendadosFuturos(time.getId()).size());
    }

    @Test
    void buscaExcluiAdversarioOcupadoSomenteNaModalidadeRegistrada() {
        Time meu = criarTime();
        Time adversario = criarTime();
        meu.setLatitude(-23.5);
        meu.setLongitude(-46.6);
        adversario.setLatitude(-23.5);
        adversario.setLongitude(-46.6);
        adversario.setMandoCampo(true);
        LocalDate data = LocalDate.now().with(java.time.temporal.TemporalAdjusters.next(java.time.DayOfWeek.SATURDAY));
        for (Time time : List.of(meu, adversario)) {
            for (Modalidade modalidade : List.of(Modalidade.FUTEBOL_CAMPO, Modalidade.FUTSAL)) {
                Agenda agenda = new Agenda();
                agenda.setTime(time);
                agenda.setModalidade(modalidade);
                agenda.setCategoria(Categoria.ESPORTE);
                agenda.setDiaSemana("Sábado");
                agenda.setHoraInicio("12:00");
                agenda.setHoraFim("14:00");
                em.persist(agenda);
            }
        }
        autenticar(adversario.getResponsavel().getEmail());
        var dto = dados();
        dto.setData(data);
        service.registrar(dto);
        em.flush();
        assertTrue(times.buscarPorLocalizacaoEDia(-23.5, -46.6, 10d, null, meu.getId(), data,
                "Sábado", false, "ESPORTE", "FUTEBOL_CAMPO").isEmpty());
        var futsal = times.buscarPorLocalizacaoEDia(-23.5, -46.6, 10d, null, meu.getId(), data,
                "Sábado", false, "ESPORTE", "FUTSAL");
        assertEquals(1, futsal.size());
        assertEquals(adversario.getId().longValue(), ((Number) futsal.getFirst().get("id")).longValue());
    }

    @Test
    void cancelarLiberaHorarioBuscaEDesafiosEMantemHistorico() {
        Time meu = criarTime();
        Time adversario = criarTimeComAgenda();
        meu.setLatitude(-23.5);
        meu.setLongitude(-46.6);
        adversario.setLatitude(-23.5);
        adversario.setLongitude(-46.6);
        adversario.setMandoCampo(true);
        agendar(meu, "Sábado", "12:00", "14:00");
        LocalDate data = LocalDate.now().with(java.time.temporal.TemporalAdjusters.next(java.time.DayOfWeek.SATURDAY));
        autenticar(adversario.getResponsavel().getEmail());
        var dto = dados();
        dto.setData(data);
        var evento = service.registrar(dto);
        em.flush();
        assertTrue(partidas.existeConflito(adversario.getId(), Modalidade.FUTEBOL_CAMPO, data.atTime(12, 0), data.atTime(14, 0)));
        assertTrue(times.buscarPorLocalizacaoEDia(-23.5, -46.6, 10d, null, meu.getId(), data,
                "Sábado", false, "ESPORTE", "FUTEBOL_CAMPO").isEmpty());

        assertEquals(SituacaoPartidaExterna.CANCELADO, service.cancelar(evento.getIdPartidaExterna()).getSituacaoRegistroManual());
        em.flush();
        em.clear();
        assertFalse(partidas.existeConflito(adversario.getId(), Modalidade.FUTEBOL_CAMPO, data.atTime(12, 0), data.atTime(14, 0)));
        assertFalse(partidas.existsByTimeIdAndModalidadeAndCanceladaEmIsNullAndDataHoraInicioBetween(
                adversario.getId(), Modalidade.FUTEBOL_CAMPO, data.atStartOfDay(), data.atTime(23, 59, 59)));
        assertEquals(1, times.buscarPorLocalizacaoEDia(-23.5, -46.6, 10d, null, meu.getId(), data,
                "Sábado", false, "ESPORTE", "FUTEBOL_CAMPO").size());
        assertTrue(partidas.findById(evento.getIdPartidaExterna()).orElseThrow().getCanceladaEm() != null, "registro preservado");
        assertTrue(agendaService.buscarJogosAgendadosFuturos(adversario.getId()).isEmpty());
        var dia = agendaService.montarCalendario(adversario.getId(), data, 1).getFirst();
        assertTrue(dia.isTemCancelado());
        assertFalse(dia.isTemJogoConfirmado());
        // O horário livre aceita um novo registro.
        var novo = dados();
        novo.setData(data);
        assertNotNull(service.registrar(novo).getIdPartidaExterna());
    }

    @Test
    void placarInformadoDepoisFicaGravadoEPodeSerCorrigido() {
        Time time = criarTimeComAgenda();
        autenticar(time.getResponsavel().getEmail());
        var passado = dados();
        passado.setData(LocalDate.now().minusDays(4));
        Long id = service.registrar(passado).getIdPartidaExterna();
        service.informarPlacar(id, new br.com.arenamatch.dto.PlacarPartidaExternaDTO(0, 0));
        em.flush();
        em.clear();
        PartidaExterna partida = partidas.findById(id).orElseThrow();
        assertEquals(0, partida.getGolsMandante());
        assertEquals(0, partida.getGolsVisitante());
        assertNotNull(partida.getPlacarInformadoEm());
        assertEquals(SituacaoPartidaExterna.REALIZADO, service.informarPlacar(id,
                new br.com.arenamatch.dto.PlacarPartidaExternaDTO(2, 1)).getSituacaoRegistroManual());
        em.flush();
        em.clear();
        assertEquals(2, partidas.findById(id).orElseThrow().getGolsMandante());
    }

    @Test
    void bancoRejeitaPlacarIncompleto() {
        Time time = criarTimeComAgenda();
        autenticar(time.getResponsavel().getEmail());
        var passado = dados();
        passado.setData(LocalDate.now().minusDays(3));
        var evento = service.registrar(passado);
        em.flush();
        assertThrows(RuntimeException.class, () -> em.createNativeQuery(
                "update partida_externa set gols_mandante = 1 where id = :id")
                .setParameter("id", evento.getIdPartidaExterna()).executeUpdate());
    }

    @Test
    void rejeitaAdversarioPertencenteAOutroTimeNoBanco() {
        Time dono = criarTimeComAgenda();
        Time outro = criarTime();
        autenticar(dono.getResponsavel().getEmail());
        var evento = service.registrar(dados());
        em.flush();
        assertThrows(RuntimeException.class, () -> em.createNativeQuery(
                "update partida_externa set id_time = :outro where id = :id")
                .setParameter("outro", outro.getId()).setParameter("id", evento.getIdPartidaExterna()).executeUpdate());
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void requisicoesConcorrentesComMesmaChaveCriamUmaUnicaPartidaEAdversario() throws Exception {
        Time time = new TransactionTemplate(transactionManager).execute(status -> criarTimeComAgenda());
        String email = time.getResponsavel().getEmail();
        UUID chave = UUID.randomUUID();
        try (var executor = Executors.newFixedThreadPool(2)) {
            var tarefa = (java.util.concurrent.Callable<Long>) () -> {
                autenticar(email);
                try {
                    var dto = dados();
                    dto.setChaveSolicitacao(chave);
                    return service.registrar(dto).getIdPartidaExterna();
                } finally {
                    SecurityContextHolder.clearContext();
                }
            };
            var primeiro = executor.submit(tarefa);
            var segundo = executor.submit(tarefa);
            assertEquals(primeiro.get(20, TimeUnit.SECONDS), segundo.get(20, TimeUnit.SECONDS));
        }
        assertEquals(1, adversarios.findByTimeIdOrderByNomeAsc(time.getId()).size());
        assertEquals(1, partidas.findByTimeIdAndDataHoraInicioBetweenOrderByDataHoraInicioAsc(
                time.getId(), LocalDate.now().atStartOfDay(), LocalDate.now().plusDays(30).atStartOfDay()).size());
    }

    @Test
    void mandanteGravaHorarioLocalETaxaDoCadastroEVisitantePodeDeixarEmBranco() {
        Time mandante = criarTime();
        mandante.setMandoCampo(true);
        mandante.setNomeCampo("Arena de teste");
        mandante.setLogradouro("Rua A");
        mandante.setCidade("Campinas");
        mandante.setUf("SP");
        mandante.setValorTaxa(80.0);
        LocalDate sexta = LocalDate.now().plusDays(1).with(java.time.temporal.TemporalAdjusters.nextOrSame(java.time.DayOfWeek.FRIDAY));
        agendar(mandante, "Sexta", "20:00", "22:00");
        autenticar(mandante.getResponsavel().getEmail());
        var dto = dados();
        dto.setData(sexta);
        dto.setHoraInicio(null);
        dto.setHoraFim(null);
        dto.setNomeCampo(null);
        dto.setValorTaxa(null);
        var evento = service.registrar(dto);
        em.flush();
        em.clear();
        PartidaExterna partida = partidas.findById(evento.getIdPartidaExterna()).orElseThrow();
        assertEquals(sexta.atTime(20, 0), partida.getDataHoraInicio());
        assertEquals(sexta.atTime(22, 0), partida.getDataHoraFim());
        assertEquals("Arena de teste", partida.getNomeCampo());
        assertEquals("Rua A, Campinas/SP", partida.getEndereco());
        assertEquals(new BigDecimal("80.00"), partida.getValorTaxa());

        Time visitante = criarTime();
        agendar(visitante, "Sexta", "19:00", "23:00");
        autenticar(visitante.getResponsavel().getEmail());
        var semDados = dados();
        semDados.setData(sexta);
        semDados.setHoraInicio(null);
        semDados.setHoraFim(null);
        semDados.setNomeCampo(null);
        semDados.setValorTaxa(null);
        PartidaExterna semCampo = partidas.findById(service.registrar(semDados).getIdPartidaExterna()).orElseThrow();
        em.flush();
        assertNull(semCampo.getNomeCampo());
        assertNull(semCampo.getValorTaxa());
        assertEquals(sexta.atTime(19, 0), semCampo.getDataHoraInicio());
        var sabado = dados();
        sabado.setData(sexta.plusDays(1));
        assertEquals(org.springframework.http.HttpStatus.BAD_REQUEST, assertThrows(
                org.springframework.web.server.ResponseStatusException.class, () -> service.registrar(sabado)).getStatusCode());
    }

    /** ARENA-72: o Meu Scout soma Match confirmado e Off-line realizado, cada jogo uma vez, só do próprio time. */
    @Test
    void scoutSomaMatchConfirmadoEOfflineRealizadoSemCanceladosPendentesNemOutrosTimes() {
        Time meu = criarTimeComAgenda();
        Time rival = criarTime();
        rival.setNome("Rival Match");
        oficial(meu, rival, Modalidade.FUTEBOL_CAMPO, 2, 1, StatusPlacar.CONFIRMADO, 3);
        oficial(rival, meu, Modalidade.FUTEBOL_CAMPO, 5, 0, StatusPlacar.PENDENTE, 4);
        oficial(meu, rival, Modalidade.FUTSAL, 1, 0, StatusPlacar.CONFIRMADO, 5);

        // Meu time é visitante nos registros (sem mando de campo): 3 x 0 do mandante é derrota.
        autenticar(meu.getResponsavel().getEmail());
        Long derrota = registrarOffline(LocalDate.now().minusDays(6), 3, 0);
        Long cancelado = registrarOffline(LocalDate.now().minusDays(7), 0, 4);
        service.cancelar(cancelado);
        registrarOffline(LocalDate.now().minusDays(8), null, null);
        registrarOffline(LocalDate.now().plusDays(9), null, null);
        registrarOffline(LocalDate.now().minusDays(200), 1, 1);

        Time outro = criarTimeComAgenda();
        autenticar(outro.getResponsavel().getEmail());
        registrarOffline(LocalDate.now().minusDays(6), 0, 9);
        em.flush();

        LocalDateTime sempre = LocalDateTime.of(1900, 1, 1, 0, 0);
        var total = porOrigem(partidas.resumirScout(meu.getId(), "FUTEBOL_CAMPO", sempre, true, true));
        assertEquals(List.of(1, 1, 0, 0, 2, 1), total.get("MATCH"));
        assertEquals(List.of(2, 0, 1, 1, 1, 4), total.get("MANUAL"), "sem cancelado, aguardando, futuro e outro time");
        // Taxas: meu time é visitante nos registros (paga 150 em cada jogo realizado) e não tem taxa no cadastro.
        var taxas = partidas.resumirScout(meu.getId(), "FUTEBOL_CAMPO", sempre, true, true).stream()
                .collect(java.util.stream.Collectors.toMap(t -> t.get("origem", String.class), t -> (BigDecimal) t.get("saldo_taxas")));
        assertEquals(0, new BigDecimal("-300.00").compareTo(taxas.get("MANUAL")));
        assertEquals(0, BigDecimal.ZERO.compareTo(taxas.get("MATCH")));

        var soMatch = porOrigem(partidas.resumirScout(meu.getId(), "FUTEBOL_CAMPO", sempre, true, false));
        assertEquals(java.util.Set.of("MATCH"), soMatch.keySet());
        var soOffline = porOrigem(partidas.resumirScout(meu.getId(), "FUTEBOL_CAMPO", sempre, false, true));
        assertEquals(java.util.Set.of("MANUAL"), soOffline.keySet());
        var futsal = porOrigem(partidas.resumirScout(meu.getId(), "FUTSAL", sempre, true, true));
        assertEquals(List.of(1, 1, 0, 0, 1, 0), futsal.get("MATCH"));
        assertNull(futsal.get("MANUAL"));

        var ultimos90 = porOrigem(partidas.resumirScout(meu.getId(), "FUTEBOL_CAMPO",
                LocalDate.now().minusDays(90).atStartOfDay(), true, true));
        assertEquals(List.of(1, 0, 0, 1, 0, 3), ultimos90.get("MANUAL"));

        // Correção do placar muda o resultado sem duplicar o jogo.
        autenticar(meu.getResponsavel().getEmail());
        service.informarPlacar(derrota, new br.com.arenamatch.dto.PlacarPartidaExternaDTO(0, 2));
        em.flush();
        assertEquals(List.of(2, 1, 1, 0, 3, 1),
                porOrigem(partidas.resumirScout(meu.getId(), "FUTEBOL_CAMPO", sempre, true, true)).get("MANUAL"));

        var jogos = partidas.listarJogosDoScout(meu.getId(), "FUTEBOL_CAMPO", sempre, true, true, 10, 0);
        assertEquals(List.of("MATCH", "MANUAL", "MANUAL"), jogos.stream().map(j -> j.get("origem", String.class)).toList());
        assertEquals("Rival Match", jogos.get(0).get("nome_adversario", String.class));
        assertEquals(Boolean.TRUE, jogos.get(0).get("sou_mandante"));
        assertEquals(Boolean.FALSE, jogos.get(1).get("sou_mandante"));
        assertEquals(2, ((Number) jogos.get(1).get("gols_pro")).intValue());
        assertEquals("Campo de teste", jogos.get(1).get("nome_campo", String.class));
        assertEquals(0, new BigDecimal("150.00").compareTo((BigDecimal) jogos.get(1).get("valor_taxa")));
        assertEquals(1, partidas.listarJogosDoScout(meu.getId(), "FUTEBOL_CAMPO", sempre, true, true, 10, 2).size());

        // O ranking oficial continua só com a partida Match confirmada.
        var ranking = oficiais.buscarRankingPorModalidade("FUTEBOL_CAMPO");
        assertEquals(1, ranking.stream().filter(t -> meu.getId().equals(((Number) t.get("id")).longValue()))
                .mapToInt(t -> ((Number) t.get("jogos")).intValue()).sum());
    }

    /** ARENA-72: mandante que registrou o jogo com campo ou taxa vazios no cadastro vê os dados cadastrados depois. */
    @Test
    void mandanteVeCampoETaxaAtuaisDoCadastroQuandoORegistroFicouSemEles() {
        Time mandante = criarTimeComAgenda();
        mandante.setMandoCampo(true);
        autenticar(mandante.getResponsavel().getEmail());
        Long semCampo = registrarOffline(LocalDate.now().minusDays(3), 2, 0);
        em.flush();
        assertNull(partidas.findById(semCampo).orElseThrow().getNomeCampo(), "cadastro sem campo na época");

        mandante.setNomeCampo("Arena do Mandante");
        Long comCampo = registrarOffline(LocalDate.now().minusDays(2), 1, 0);
        mandante.setNomeCampo("Campo novo");
        em.flush();

        var jogos = partidas.listarJogosDoScout(mandante.getId(), "FUTEBOL_CAMPO",
                LocalDateTime.of(1900, 1, 1, 0, 0), false, true, 10, 0);
        var campoPorId = jogos.stream().collect(java.util.stream.Collectors.toMap(
                t -> ((Number) t.get("id")).longValue(), t -> String.valueOf(t.get("nome_campo", String.class))));
        assertEquals("Campo novo", campoPorId.get(semCampo), "sem campo no registro: usa o cadastro atual");
        assertEquals("Arena do Mandante", campoPorId.get(comCampo), "campo gravado no registro não muda");

        // Taxa: os dois registros ficaram sem taxa (cadastro vazio na época); vale a taxa atual do cadastro.
        mandante.setValorTaxa(80.0);
        em.flush();
        var taxas = partidas.resumirScout(mandante.getId(), "FUTEBOL_CAMPO", LocalDateTime.of(1900, 1, 1, 0, 0), false, true);
        assertEquals(0, new BigDecimal("160.00").compareTo((BigDecimal) taxas.getFirst().get("saldo_taxas")), "mandante recebe");

        // Agenda: o cartão do jogo registrado usa a mesma regra.
        var evento = service.buscar(semCampo);
        assertEquals("Campo novo", evento.getNomeCampo());
        assertEquals(0, new BigDecimal("80.00").compareTo(evento.getTaxaRegistroManual()));
        assertEquals("Arena do Mandante", service.buscar(comCampo).getNomeCampo());
    }

    /**
     * ARENA-73: jogo que A registrou contra "União de teste", vinculado ao time B cadastrado. Só o confirmado por B
     * entra no Meu Scout de B, na visão dele (mando e placar invertidos), e nunca no ranking oficial.
     */
    @Test
    void jogoVinculadoConfirmadoEntraNoScoutDoTimeVinculadoNaVisaoDele() {
        Time timeA = criarTimeComAgenda();
        timeA.setNome("Real Várzea");
        Time timeB = criarTime();
        timeB.setNome("União FC");
        timeB.setNomeCampo("Campo do União");
        em.flush();

        // A é visitante nos registros (sem mando de campo): o "União de teste" é o mandante.
        autenticar(timeA.getResponsavel().getEmail());
        var semCampo = dados();
        semCampo.setData(LocalDate.now().minusDays(3));
        semCampo.setNomeCampo(null);
        semCampo.setGolsMandante(3);
        semCampo.setGolsVisitante(1);
        Long confirmado = service.registrar(semCampo).getIdPartidaExterna();
        Long contestado = registrarOffline(LocalDate.now().minusDays(4), 0, 0);
        registrarOffline(LocalDate.now().minusDays(5), null, null);
        Long cancelado = registrarOffline(LocalDate.now().minusDays(6), 2, 2);
        service.cancelar(cancelado);
        em.flush();

        AdversarioExterno uniao = partidas.findById(confirmado).orElseThrow().getAdversario();
        assertNotNull(uniao.getCodigoConvite(), "adversário novo ganha código do convite");
        assertEquals(uniao.getCodigoConvite(), partidas.listarJogosDoScout(timeA.getId(), "FUTEBOL_CAMPO",
                LocalDateTime.of(1900, 1, 1, 0, 0), false, true, 10, 0).getFirst().get("codigo_convite", String.class));
        assertEquals(uniao.getId(), adversarios.findByCodigoConvite(uniao.getCodigoConvite()).orElseThrow().getId());

        uniao.setTimeVinculado(timeB);
        uniao.setVinculadoEm(LocalDateTime.now());
        em.flush();
        assertEquals(2, partidas.contarJogosParaRevisar(timeB.getId()), "com placar e sem cancelados");
        assertEquals(2, partidas.buscarJogosDosVinculos(timeB.getId()).size());
        assertTrue(partidas.listarJogosDoScout(timeB.getId(), "FUTEBOL_CAMPO",
                LocalDateTime.of(1900, 1, 1, 0, 0), false, true, 10, 0).isEmpty(), "sem revisão não conta");

        responder(confirmado, timeB, SituacaoReconhecimento.CONFIRMADA);
        responder(contestado, timeB, SituacaoReconhecimento.CONTESTADA);
        em.flush();
        assertEquals(0, partidas.contarJogosParaRevisar(timeB.getId()));

        var jogosB = partidas.listarJogosDoScout(timeB.getId(), "FUTEBOL_CAMPO",
                LocalDateTime.of(1900, 1, 1, 0, 0), true, true, 10, 0);
        assertEquals(1, jogosB.size());
        var jogo = jogosB.getFirst();
        assertEquals(confirmado, ((Number) jogo.get("id")).longValue());
        assertEquals("MANUAL", jogo.get("origem", String.class));
        assertEquals(Boolean.TRUE, jogo.get("sou_mandante", Boolean.class));
        assertEquals(3, ((Number) jogo.get("gols_pro")).intValue());
        assertEquals(1, ((Number) jogo.get("gols_contra")).intValue());
        assertEquals("Real Várzea", jogo.get("nome_adversario", String.class));
        assertEquals("Campo do União", jogo.get("nome_campo", String.class), "sem campo no registro: cadastro do mandante");
        assertEquals("Real Várzea", jogo.get("registrado_por", String.class));
        assertNull(jogo.get("codigo_convite", String.class));
        var resumoB = porOrigem(partidas.resumirScout(timeB.getId(), "FUTEBOL_CAMPO",
                LocalDateTime.of(1900, 1, 1, 0, 0), true, true));
        assertEquals(List.of(1, 1, 0, 0, 3, 1), resumoB.get("MANUAL"));
        assertTrue(oficiais.buscarRankingPorModalidade("FUTEBOL_CAMPO").isEmpty(), "vínculo não pontua no ranking");

        // O time A continua vendo os próprios registros, agora sem o convite.
        assertNull(partidas.listarJogosDoScout(timeA.getId(), "FUTEBOL_CAMPO",
                LocalDateTime.of(1900, 1, 1, 0, 0), false, true, 10, 0).getFirst().get("codigo_convite", String.class));
        var respostas = partidas.contarRespostasDosVinculos(timeA.getId());
        assertEquals(2, respostas.size());

        // Desfazer: as respostas de B somem e o jogo sai do Meu Scout dele.
        assertEquals(2, reconhecimentos.apagarDoAdversario(uniao.getId(), timeB.getId()));
        uniao.setTimeVinculado(null);
        uniao.setVinculadoEm(null);
        em.flush();
        assertTrue(partidas.listarJogosDoScout(timeB.getId(), "FUTEBOL_CAMPO",
                LocalDateTime.of(1900, 1, 1, 0, 0), true, true, 10, 0).isEmpty());
    }

    private void responder(Long idPartida, Time time, SituacaoReconhecimento situacao) {
        ReconhecimentoPartidaExterna resposta = new ReconhecimentoPartidaExterna();
        resposta.setIdPartidaExterna(idPartida);
        resposta.setIdTime(time.getId());
        resposta.setSituacao(situacao);
        resposta.setMotivo(situacao == SituacaoReconhecimento.CONTESTADA ? "Placar errado" : null);
        resposta.setRespondidoEm(LocalDateTime.now());
        em.persist(resposta);
    }

    private Long registrarOffline(LocalDate data, Integer golsMandante, Integer golsVisitante) {
        var dto = dados();
        dto.setData(data);
        dto.setGolsMandante(golsMandante);
        dto.setGolsVisitante(golsVisitante);
        return service.registrar(dto).getIdPartidaExterna();
    }

    private void oficial(Time mandante, Time visitante, Modalidade modalidade, int golsMandante, int golsVisitante,
            StatusPlacar statusPlacar, int diasAtras) {
        Partida partida = new Partida();
        partida.setMandante(mandante);
        partida.setVisitante(visitante);
        partida.setModalidade(modalidade);
        partida.setStatus(StatusPartida.AGENDADO);
        partida.setDataHora(LocalDateTime.now().minusDays(diasAtras));
        partida.setGolsMandante(golsMandante);
        partida.setGolsVisitante(golsVisitante);
        partida.setStatusPlacar(statusPlacar);
        em.persist(partida);
    }

    /** Linha do resumo por origem: jogos, vitórias, empates, derrotas, gols pró e gols contra. */
    private static java.util.Map<String, List<Integer>> porOrigem(List<jakarta.persistence.Tuple> linhas) {
        java.util.Map<String, List<Integer>> mapa = new java.util.HashMap<>();
        for (var t : linhas) {
            mapa.put(t.get("origem", String.class), java.util.stream.Stream.of("jogos", "vitorias", "empates", "derrotas",
                    "gols_pro", "gols_contra").map(c -> ((Number) t.get(c)).intValue()).toList());
        }
        return mapa;
    }

    /** Time que joga Futebol de Campo, categoria Esporte, todos os dias das 12:00 às 14:00. */
    private Time criarTimeComAgenda() {
        Time time = criarTime();
        for (String dia : List.of("Segunda", "Terça", "Quarta", "Quinta", "Sexta", "Sábado", "Domingo")) {
            agendar(time, dia, "12:00", "14:00");
        }
        return time;
    }

    private void agendar(Time time, String dia, String inicio, String fim) {
        Agenda agenda = new Agenda();
        agenda.setTime(time);
        agenda.setModalidade(Modalidade.FUTEBOL_CAMPO);
        agenda.setCategoria(Categoria.ESPORTE);
        agenda.setDiaSemana(dia);
        agenda.setHoraInicio(inicio);
        agenda.setHoraFim(fim);
        em.persist(agenda);
    }

    private Time criarTime() {
        Usuario usuario = new Usuario();
        usuario.setNome("Representante de teste");
        usuario.setEmail(UUID.randomUUID() + "@teste.local");
        usuario.setSenha("teste");
        usuario.setCpf(UUID.randomUUID().toString().replace("-", "").substring(0, 11));
        usuario.setPerfil(Perfil.REPRESENTANTE);
        em.persist(usuario);
        Time time = new Time();
        time.setNome("Time de teste");
        time.setResponsavel(usuario);
        time.getModalidades().addAll(List.of(Modalidade.FUTEBOL_CAMPO, Modalidade.FUTSAL));
        em.persist(time);
        em.flush();
        return time;
    }

    private void autenticar(String email) {
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(email, null, List.of()));
    }

    private RegistroPartidaExternaDTO dados() {
        var dto = new RegistroPartidaExternaDTO();
        dto.setChaveSolicitacao(UUID.randomUUID());
        dto.setNomeAdversario("União de teste");
        dto.setModalidade(Modalidade.FUTEBOL_CAMPO);
        dto.setCategoria(Categoria.ESPORTE);
        dto.setData(LocalDate.now().plusDays(13));
        dto.setHoraInicio(LocalTime.NOON);
        dto.setHoraFim(LocalTime.of(14, 0));
        dto.setNomeCampo("Campo de teste");
        dto.setValorTaxa(new BigDecimal("150.00"));
        return dto;
    }
}
