package br.com.arenamatch.service;

import br.com.arenamatch.dto.DisponibilidadeGestaoPartidaDTO;
import br.com.arenamatch.dto.GestaoPartidaDTO;
import br.com.arenamatch.dto.GestaoPartidaRequestDTO;
import br.com.arenamatch.dto.PaginaHistoricoGestaoPartidaDTO;
import br.com.arenamatch.dto.ResumoHistoricoGestaoPartidaDTO;
import br.com.arenamatch.entity.Atleta;
import br.com.arenamatch.entity.EventoSumula;
import br.com.arenamatch.entity.GestaoPartida;
import br.com.arenamatch.entity.ParticipacaoPartida;
import br.com.arenamatch.entity.Partida;
import br.com.arenamatch.entity.PartidaExterna;
import br.com.arenamatch.entity.Time;
import br.com.arenamatch.entity.SubstituicaoPartida;
import br.com.arenamatch.entity.Usuario;
import br.com.arenamatch.enums.EtapaGestaoPartida;
import br.com.arenamatch.enums.MandoPartida;
import br.com.arenamatch.enums.OrigemPartida;
import br.com.arenamatch.enums.SituacaoAtleta;
import br.com.arenamatch.enums.StatusGestaoPartida;
import br.com.arenamatch.enums.StatusPartida;
import br.com.arenamatch.enums.StatusPlacar;
import br.com.arenamatch.enums.TipoEventoSumula;
import br.com.arenamatch.repository.AtletaRepository;
import br.com.arenamatch.repository.GestaoPartidaRepository;
import br.com.arenamatch.repository.PartidaExternaRepository;
import br.com.arenamatch.repository.PartidaRepository;
import br.com.arenamatch.repository.ParticipacaoPartidaRepository;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * Escalação e súmula do time (Gestão de Time). Desde a ARENA-105 vale para as duas origens de jogo:
 * a partida do app ({@code partida}, placar confirmado pelos dois times) e o jogo registrado pelo próprio
 * time ({@code partida_externa}, placar informado só por ele). O jogo registrado nunca entra no ranking.
 */
@Service
public class GestaoPartidaService {

    private static final int TAMANHO_PAGINA_HISTORICO = 10;

    private final GestaoPartidaRepository gestaoPartidaRepository;
    private final PartidaRepository partidaRepository;
    private final PartidaExternaRepository partidaExternaRepository;
    private final ParticipacaoPartidaRepository participacaoPartidaRepository;
    private final AtletaRepository atletaRepository;
    private final GestaoPartidaValidator validator;
    private final GestaoTimeAuthorizationService authorizationService;

    public GestaoPartidaService(
            GestaoPartidaRepository gestaoPartidaRepository,
            PartidaRepository partidaRepository,
            PartidaExternaRepository partidaExternaRepository,
            ParticipacaoPartidaRepository participacaoPartidaRepository,
            AtletaRepository atletaRepository,
            GestaoPartidaValidator validator,
            GestaoTimeAuthorizationService authorizationService) {
        this.gestaoPartidaRepository = gestaoPartidaRepository;
        this.partidaRepository = partidaRepository;
        this.partidaExternaRepository = partidaExternaRepository;
        this.participacaoPartidaRepository = participacaoPartidaRepository;
        this.atletaRepository = atletaRepository;
        this.validator = validator;
        this.authorizationService = authorizationService;
    }

    // ----- Partida do app -----

    @Transactional(readOnly = true)
    public DisponibilidadeGestaoPartidaDTO consultarDisponibilidade(Long partidaId) {
        return consultarDisponibilidade(partidaId, false);
    }

    @Transactional(readOnly = true)
    public GestaoPartidaDTO buscar(Long partidaId) {
        return buscar(partidaId, false);
    }

    @Transactional
    public GestaoPartidaDTO salvarRascunho(Long partidaId, GestaoPartidaRequestDTO request) {
        return salvarRascunho(partidaId, false, request);
    }

    @Transactional
    public GestaoPartidaDTO publicar(Long partidaId, GestaoPartidaRequestDTO request) {
        return publicar(partidaId, false, request);
    }

    // ----- Partida do app ou jogo registrado (externa = true) -----

    @Transactional(readOnly = true)
    public DisponibilidadeGestaoPartidaDTO consultarDisponibilidade(Long id, boolean externa) {
        Contexto contexto = carregarContexto(id, externa, false);
        Jogo jogo = contexto.jogo();
        boolean acessoPro = contexto.acessoPro();
        LocalDateTime agora = LocalDateTime.now();
        boolean estadoValido = jogo.estadoPermiteGestao();
        boolean liberada = estadoValido && jogo.liberado(agora);
        boolean pendenteConclusao = jogo.placarInformado()
                && gestaoExistente(contexto)
                        .map(gestao -> gestao.getStatus() != StatusGestaoPartida.PUBLICADO)
                        .orElse(true);

        String mensagem;
        if (!acessoPro) {
            mensagem = authorizationService.mensagemBloqueio(
                    contexto.usuario().getPlanoAssinatura(), contexto.usuario().getStatusPagamento());
        } else if (!estadoValido) {
            mensagem = externa ? "Este jogo foi cancelado e nao permite gestao." : "Esta partida nao permite gestao.";
        } else if (!liberada) {
            mensagem = "A prancheta sera liberada no horario marcado da partida.";
        } else if (pendenteConclusao) {
            mensagem = "Conclua a escalacao, os gols e os cartoes da partida.";
        } else {
            mensagem = "Prancheta disponivel.";
        }

        return new DisponibilidadeGestaoPartidaDTO(
                true,
                acessoPro,
                acessoPro && liberada,
                jogo.placarInformado(),
                jogo.placarValidoParaPublicar(),
                pendenteConclusao,
                jogo.dataHora(),
                jogo.nomeMandante(),
                jogo.golsMandante(),
                jogo.golsVisitante(),
                jogo.nomeVisitante(),
                jogo.golsDoTime(),
                mensagem);
    }

    @Transactional(readOnly = true)
    public GestaoPartidaDTO buscar(Long id, boolean externa) {
        Contexto contexto = carregarContexto(id, externa, true);
        return gestaoExistente(contexto).map(this::converter).orElse(null);
    }

    @Transactional
    public GestaoPartidaDTO salvarRascunho(Long id, boolean externa, GestaoPartidaRequestDTO request) {
        Contexto contexto = carregarContexto(id, externa, true);
        validarEditavel(contexto);
        validator.validarRascunho(request);
        gestaoExistente(contexto)
                .filter(gestao -> gestao.getStatus() == StatusGestaoPartida.PUBLICADO)
                .ifPresent(gestao -> {
                    throw new ResponseStatusException(HttpStatus.CONFLICT,
                            "Uma sumula publicada deve ser corrigida pelo fluxo de publicacao.");
                });
        GestaoPartida gestao = prepararGestao(contexto, request);
        gestao.setStatus(contexto.jogo().placarInformado()
                ? StatusGestaoPartida.PENDENTE_CONCLUSAO
                : StatusGestaoPartida.RASCUNHO);
        return converter(gestaoPartidaRepository.saveAndFlush(gestao));
    }

    @Transactional
    public GestaoPartidaDTO publicar(Long id, boolean externa, GestaoPartidaRequestDTO request) {
        Contexto contexto = carregarContexto(id, externa, true);
        validarEditavel(contexto);
        if (externa) {
            validator.validarPublicacaoJogoRegistrado(contexto.jogo().externa(), request);
        } else {
            validator.validarPublicacao(contexto.jogo().partida(), contexto.time(), request);
        }
        GestaoPartida gestao = prepararGestao(contexto, request);
        gestao.setStatus(StatusGestaoPartida.PUBLICADO);
        gestao.setEtapa(EtapaGestaoPartida.PUBLICACAO);
        gestao.setPublicadoPor(contexto.usuario());
        gestao.setDataPublicacao(LocalDateTime.now());
        return converter(gestaoPartidaRepository.saveAndFlush(gestao));
    }

    /** Partidas do app e jogos registrados que já começaram, juntos e do mais recente para o mais antigo. */
    @Transactional(readOnly = true)
    public PaginaHistoricoGestaoPartidaDTO buscarHistorico(int pagina) {
        GestaoTimeAuthorizationService.ContextoAcesso acesso = authorizationService.exigirAcessoPro();
        Long timeId = acesso.time().getId();
        int paginaNormalizada = Math.max(0, pagina);
        List<GestaoPartidaRepository.JogoGestaoProjection> linhas = gestaoPartidaRepository.buscarJogosElegiveis(
                timeId, TAMANHO_PAGINA_HISTORICO + 1, paginaNormalizada * TAMANHO_PAGINA_HISTORICO);
        boolean temMais = linhas.size() > TAMANHO_PAGINA_HISTORICO;
        List<GestaoPartidaRepository.JogoGestaoProjection> pagina1 = linhas.stream()
                .limit(TAMANHO_PAGINA_HISTORICO).toList();

        List<Long> partidaIds = idsDaOrigem(pagina1, OrigemPartida.MATCH);
        List<Long> externaIds = idsDaOrigem(pagina1, OrigemPartida.MANUAL);
        Map<Long, Partida> partidas = partidaIds.isEmpty() ? Map.of()
                : partidaRepository.findAllById(partidaIds).stream()
                        .collect(Collectors.toMap(Partida::getId, Function.identity()));
        Map<Long, PartidaExterna> externas = externaIds.isEmpty() ? Map.of()
                : partidaExternaRepository.findAllById(externaIds).stream()
                        .collect(Collectors.toMap(PartidaExterna::getId, Function.identity()));
        Map<Long, StatusGestaoPartida> statusPorPartida = partidaIds.isEmpty() ? Map.of()
                : gestaoPartidaRepository.findByTimeIdAndPartidaIdIn(timeId, partidaIds).stream()
                        .collect(Collectors.toMap(item -> item.getPartida().getId(), GestaoPartida::getStatus));
        Map<Long, StatusGestaoPartida> statusPorExterna = externaIds.isEmpty() ? Map.of()
                : gestaoPartidaRepository.findByTimeIdAndPartidaExternaIdIn(timeId, externaIds).stream()
                        .collect(Collectors.toMap(item -> item.getPartidaExterna().getId(), GestaoPartida::getStatus));

        List<ResumoHistoricoGestaoPartidaDTO> resumo = new ArrayList<>();
        for (var linha : pagina1) {
            if (OrigemPartida.MANUAL.name().equals(linha.getOrigem())) {
                PartidaExterna externa = externas.get(linha.getId());
                if (externa != null) {
                    resumo.add(resumir(Jogo.de(externa, validator), statusPorExterna.get(externa.getId())));
                }
            } else {
                Partida partida = partidas.get(linha.getId());
                if (partida != null) {
                    resumo.add(resumir(Jogo.de(partida, acesso.time(), validator), statusPorPartida.get(partida.getId())));
                }
            }
        }
        return new PaginaHistoricoGestaoPartidaDTO(resumo, temMais);
    }

    private List<Long> idsDaOrigem(List<GestaoPartidaRepository.JogoGestaoProjection> linhas, OrigemPartida origem) {
        return linhas.stream().filter(linha -> origem.name().equals(linha.getOrigem()))
                .map(GestaoPartidaRepository.JogoGestaoProjection::getId).toList();
    }

    private ResumoHistoricoGestaoPartidaDTO resumir(Jogo jogo, StatusGestaoPartida statusGestao) {
        boolean externa = jogo.externa() != null;
        StatusPartida statusPartida = externa ? StatusPartida.FINALIZADO : jogo.partida().getStatus();
        StatusPlacar statusPlacar = externa
                ? (jogo.placarInformado() ? StatusPlacar.CONFIRMADO : StatusPlacar.PENDENTE)
                : jogo.partida().getStatusPlacar();
        return new ResumoHistoricoGestaoPartidaDTO(
                jogo.id(), jogo.dataHora(),
                jogo.nomeMandante(), jogo.escudoMandante(),
                jogo.nomeVisitante(), jogo.escudoVisitante(),
                jogo.golsMandante(), jogo.golsVisitante(), statusGestao,
                statusPartida, statusPlacar, externa ? OrigemPartida.MANUAL : OrigemPartida.MATCH);
    }

    private void validarEditavel(Contexto contexto) {
        LocalDateTime agora = LocalDateTime.now();
        if (contexto.jogo().externa() != null) {
            validator.validarJogoRegistradoEditavel(contexto.jogo().externa(), contexto.time(), agora);
        } else {
            validator.validarPartidaEditavel(contexto.jogo().partida(), contexto.time(), agora);
        }
    }

    private Optional<GestaoPartida> gestaoExistente(Contexto contexto) {
        Long timeId = contexto.time().getId();
        return contexto.jogo().externa() != null
                ? gestaoPartidaRepository.findByPartidaExternaIdAndTimeId(contexto.jogo().id(), timeId)
                : gestaoPartidaRepository.findByPartidaIdAndTimeId(contexto.jogo().id(), timeId);
    }

    private GestaoPartida prepararGestao(Contexto contexto, GestaoPartidaRequestDTO request) {
        GestaoPartida gestao = gestaoExistente(contexto).orElseGet(() -> novaGestao(contexto));
        if (gestao.getId() != null && !Objects.equals(gestao.getVersao(), request.versao())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "O rascunho foi alterado em outra sessao. Recarregue antes de salvar.");
        }

        gestao.setEtapa(request.etapa() == null ? EtapaGestaoPartida.ESCALACAO : request.etapa());
        gestao.setFormacao(normalizar(request.formacao()));
        gestao.setFormacaoPersonalizada(normalizar(request.formacaoPersonalizada()));
        gestao.setDuracaoMinutos(request.duracaoMinutos());
        gestao.setAlteradoPor(contexto.usuario());

        Map<Long, Atleta> atletas = carregarAtletas(contexto.time(), request);
        // Remove os dependentes anteriores em duas etapas: primeiro trocas e eventos, que apontam para
        // as participações, e só depois as participações. No mesmo flush o Hibernate apagaria antes as
        // participações e recusaria a troca antiga ("not-null property references a null or transient
        // value"). O primeiro flush também dá identidade a uma gestão nova antes dos dependentes.
        gestao.substituirSubstituicoes(List.of());
        gestao.substituirEventos(List.of());
        gestaoPartidaRepository.saveAndFlush(gestao);
        gestao.substituirParticipacoes(List.of());
        gestaoPartidaRepository.saveAndFlush(gestao);

        List<ParticipacaoPartida> participacoes = criarParticipacoes(request, atletas);
        gestao.substituirParticipacoes(participacoes);
        participacaoPartidaRepository.saveAllAndFlush(participacoes);

        Map<Long, ParticipacaoPartida> participacaoPorAtleta = participacoes.stream()
                .collect(Collectors.toMap(item -> item.getAtleta().getId(), Function.identity()));
        List<SubstituicaoPartida> substituicoes = criarSubstituicoes(request, participacaoPorAtleta);
        gestao.substituirSubstituicoes(substituicoes);
        gestao.substituirEventos(criarEventos(contexto, request, participacaoPorAtleta));
        return gestao;
    }

    private GestaoPartida novaGestao(Contexto contexto) {
        GestaoPartida gestao = new GestaoPartida();
        gestao.setPartida(contexto.jogo().partida());
        gestao.setPartidaExterna(contexto.jogo().externa());
        gestao.setTime(contexto.time());
        gestao.setCriadoPor(contexto.usuario());
        return gestao;
    }

    private Map<Long, Atleta> carregarAtletas(Time time, GestaoPartidaRequestDTO request) {
        List<Long> ids = lista(request.participacoes()).stream()
                .map(GestaoPartidaRequestDTO.ParticipacaoRequestDTO::atletaId)
                .distinct()
                .toList();
        Map<Long, Atleta> atletas = atletaRepository.findAllById(ids).stream()
                .collect(Collectors.toMap(Atleta::getId, Function.identity()));
        if (atletas.size() != ids.size()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Atleta informado nao foi encontrado.");
        }
        for (Atleta atleta : atletas.values()) {
            authorizationService.exigirRecursoDoTime(atleta.getTime().getId(), time, "Atleta");
            if (atleta.getSituacao() != SituacaoAtleta.ATIVO) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                        "Atleta inativo nao pode entrar em uma nova escalacao.");
            }
        }
        return atletas;
    }

    private List<ParticipacaoPartida> criarParticipacoes(
            GestaoPartidaRequestDTO request, Map<Long, Atleta> atletas) {
        List<ParticipacaoPartida> resultado = new ArrayList<>();
        for (var item : lista(request.participacoes())) {
            ParticipacaoPartida participacao = new ParticipacaoPartida();
            participacao.setAtleta(atletas.get(item.atletaId()));
            participacao.setPapel(item.papel());
            participacao.setNumeroCamisa(item.numeroCamisa());
            participacao.setPosicao(normalizar(item.posicao()));
            participacao.setSlotTatico(normalizar(item.slotTatico()));
            participacao.setCoordenadaX(item.coordenadaX());
            participacao.setCoordenadaY(item.coordenadaY());
            participacao.setOrdem(item.ordem() == null ? resultado.size() : item.ordem());
            resultado.add(participacao);
        }
        return resultado;
    }

    private List<EventoSumula> criarEventos(
            Contexto contexto,
            GestaoPartidaRequestDTO request,
            Map<Long, ParticipacaoPartida> participacaoPorAtleta) {
        // Gol contra a favor: na partida do app aponta o time adversário; no jogo registrado o adversário
        // não é um time do app e fica vazio (é o adversário da partida_externa).
        Partida partida = contexto.jogo().partida();
        Time adversario = partida == null ? null
                : Objects.equals(partida.getMandante().getId(), contexto.time().getId())
                        ? partida.getVisitante()
                        : partida.getMandante();
        List<EventoSumula> resultado = new ArrayList<>();
        for (var item : lista(request.eventos())) {
            EventoSumula evento = new EventoSumula();
            evento.setTipo(item.tipo());
            evento.setMinuto(item.minuto());
            if (item.tipo() == TipoEventoSumula.GOL_CONTRA) {
                evento.setAdversario(adversario);
            } else {
                evento.setParticipacao(participacaoPorAtleta.get(item.atletaId()));
            }
            resultado.add(evento);
        }
        return resultado;
    }

    private List<SubstituicaoPartida> criarSubstituicoes(
            GestaoPartidaRequestDTO request, Map<Long, ParticipacaoPartida> participacaoPorAtleta) {
        List<SubstituicaoPartida> resultado = new ArrayList<>();
        for (var item : lista(request.substituicoes())) {
            SubstituicaoPartida substituicao = new SubstituicaoPartida();
            substituicao.setParticipacaoSaiu(participacaoPorAtleta.get(item.atletaSaiuId()));
            substituicao.setParticipacaoEntrou(participacaoPorAtleta.get(item.atletaEntrouId()));
            substituicao.setMinuto(item.minuto());
            substituicao.setOrdem(item.ordem());
            resultado.add(substituicao);
        }
        return resultado;
    }

    private Contexto carregarContexto(Long id, boolean externa, boolean exigirPro) {
        GestaoTimeAuthorizationService.ContextoAcesso acesso = exigirPro
                ? authorizationService.exigirAcessoPro()
                : authorizationService.consultarContexto();
        Time time = acesso.time();
        Jogo jogo;
        if (externa) {
            PartidaExterna registro = partidaExternaRepository.findById(id)
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Jogo nao encontrado."));
            authorizationService.exigirAcessoAoRecurso(validator.pertenceAoJogoRegistrado(registro, time), "Jogo");
            jogo = Jogo.de(registro, validator);
        } else {
            Partida partida = partidaRepository.findById(id)
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Partida nao encontrada."));
            authorizationService.exigirAcessoAoRecurso(validator.pertenceAPartida(partida, time), "Jogo");
            jogo = Jogo.de(partida, time, validator);
        }
        return new Contexto(acesso.usuario(), time, jogo, acesso.acessoPro());
    }

    private GestaoPartidaDTO converter(GestaoPartida gestao) {
        List<GestaoPartidaDTO.ParticipacaoDTO> participacoes = gestao.getParticipacoes().stream()
                .map(item -> new GestaoPartidaDTO.ParticipacaoDTO(
                        item.getId(), item.getAtleta().getId(), item.getAtleta().getNome(), item.getPapel(),
                        item.getNumeroCamisa(), item.getPosicao(), item.getSlotTatico(),
                        item.getCoordenadaX(), item.getCoordenadaY(), item.getOrdem()))
                .toList();
        List<GestaoPartidaDTO.EventoDTO> eventos = gestao.getEventos().stream()
                .map(item -> new GestaoPartidaDTO.EventoDTO(
                        item.getId(),
                        item.getParticipacao() == null ? null : item.getParticipacao().getAtleta().getId(),
                        item.getTipo(), item.getMinuto()))
                .toList();
        List<GestaoPartidaDTO.SubstituicaoDTO> substituicoes = gestao.getSubstituicoes().stream()
                .sorted(java.util.Comparator.comparing(SubstituicaoPartida::getOrdem))
                .map(item -> new GestaoPartidaDTO.SubstituicaoDTO(
                        item.getId(), item.getParticipacaoSaiu().getAtleta().getId(),
                        item.getParticipacaoSaiu().getAtleta().getNome(),
                        item.getParticipacaoEntrou().getAtleta().getId(),
                        item.getParticipacaoEntrou().getAtleta().getNome(), item.getMinuto(), item.getOrdem()))
                .toList();
        // partidaId: id da partida do app ou, no jogo registrado, da partida_externa.
        Long jogoId = gestao.getPartida() != null ? gestao.getPartida().getId()
                : gestao.getPartidaExterna() == null ? null : gestao.getPartidaExterna().getId();
        return new GestaoPartidaDTO(
                gestao.getId(), jogoId, gestao.getTime().getId(), gestao.getStatus(),
                gestao.getEtapa(), gestao.getFormacao(), gestao.getFormacaoPersonalizada(),
                gestao.getDuracaoMinutos(), gestao.getVersao(),
                gestao.getDataAlteracao(), gestao.getDataPublicacao(),
                gestao.getPublicadoPor() == null ? null : gestao.getPublicadoPor().getNome(),
                participacoes, eventos, substituicoes);
    }

    private String normalizar(String valor) {
        return valor == null || valor.isBlank() ? null : valor.trim();
    }

    private <T> List<T> lista(List<T> valores) {
        return valores == null ? List.of() : valores;
    }

    private record Contexto(Usuario usuario, Time time, Jogo jogo, boolean acessoPro) {
    }

    /**
     * Visão comum dos dois tipos de jogo para a Gestão de Time. Exatamente um de {@code partida}
     * (partida do app) ou {@code externa} (jogo registrado) vem preenchido.
     */
    private record Jogo(
            Long id,
            Partida partida,
            PartidaExterna externa,
            LocalDateTime dataHora,
            String nomeMandante,
            String escudoMandante,
            String nomeVisitante,
            String escudoVisitante,
            Integer golsMandante,
            Integer golsVisitante,
            Integer golsDoTime,
            boolean estadoPermiteGestao,
            boolean placarInformado,
            boolean placarValidoParaPublicar,
            GestaoPartidaValidator validator) {

        static Jogo de(Partida partida, Time time, GestaoPartidaValidator validator) {
            boolean placarInformado = partida.getStatusPlacar() != null
                    && partida.getStatusPlacar() != StatusPlacar.PENDENTE;
            boolean mandante = partida.getMandante() != null && time != null
                    && Objects.equals(partida.getMandante().getId(), time.getId());
            return new Jogo(partida.getId(), partida, null, partida.getDataHora(),
                    partida.getMandante().getNome(), partida.getMandante().getEscudo(),
                    partida.getVisitante().getNome(), partida.getVisitante().getEscudo(),
                    partida.getGolsMandante(), partida.getGolsVisitante(),
                    mandante ? partida.getGolsMandante() : partida.getGolsVisitante(),
                    validator.estadoPermiteGestao(partida), placarInformado,
                    partida.getStatusPlacar() == StatusPlacar.CONFIRMADO, validator);
        }

        static Jogo de(PartidaExterna registro, GestaoPartidaValidator validator) {
            boolean mandante = registro.getMando() == MandoPartida.MANDANTE;
            Time time = registro.getTime();
            boolean placarInformado = validator.placarInformado(registro);
            return new Jogo(registro.getId(), null, registro, registro.getDataHoraInicio(),
                    mandante ? time.getNome() : registro.getNomeAdversario(),
                    mandante ? time.getEscudo() : null,
                    mandante ? registro.getNomeAdversario() : time.getNome(),
                    mandante ? null : time.getEscudo(),
                    registro.getGolsMandante(), registro.getGolsVisitante(),
                    validator.golsDoTime(registro),
                    validator.estadoPermiteGestao(registro), placarInformado,
                    // Sem confirmação do adversário: o placar do próprio time basta para publicar.
                    placarInformado, validator);
        }

        boolean liberado(LocalDateTime agora) {
            return externa != null ? validator.estaLiberado(externa, agora) : validator.estaLiberada(partida, agora);
        }
    }
}
