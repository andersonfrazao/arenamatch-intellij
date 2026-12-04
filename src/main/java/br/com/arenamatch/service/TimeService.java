package br.com.arenamatch.service;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import br.com.arenamatch.enums.MandoPartida;
import br.com.arenamatch.enums.Modalidade;
import br.com.arenamatch.enums.OrigemPartida;
import br.com.arenamatch.enums.OrigemScout;
import br.com.arenamatch.enums.PeriodoScout;
import jakarta.persistence.Tuple;
import java.util.Optional;
import java.util.stream.Collectors;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import br.com.arenamatch.dto.JogoRealizadoDTO;
import br.com.arenamatch.dto.AdversarioDetalhesDTO;
import br.com.arenamatch.dto.ConfrontoResumoDTO;
import br.com.arenamatch.dto.PaginaJogosRealizadosDTO;
import br.com.arenamatch.dto.ScoutDTO;
import br.com.arenamatch.dto.TimeDTO;
import br.com.arenamatch.dto.TimeResumoDTO;
import br.com.arenamatch.dto.TimeSimplesDTO;
import br.com.arenamatch.entity.Partida;
import br.com.arenamatch.entity.Time;
import br.com.arenamatch.entity.Usuario;
import br.com.arenamatch.enums.Perfil;
import br.com.arenamatch.enums.StatusUsuario;
import br.com.arenamatch.repository.PartidaExternaRepository;
import br.com.arenamatch.repository.PartidaRepository;
import br.com.arenamatch.repository.TimeRepository;
import br.com.arenamatch.repository.UsuarioRepository;

@Service
public class TimeService {

    private static final int TAMANHO_PAGINA_JOGOS = 10;
    private static final LocalDateTime INICIO_TODO_PERIODO = LocalDateTime.of(1900, 1, 1, 0, 0);

    @Autowired
    private TimeRepository timeRepository;

    @Autowired
    private UsuarioRepository usuarioRepository;

    @Autowired
    private AssinaturaService assinaturaService;

    @Autowired
    private PartidaRepository partidaRepository;

    @Autowired
    private DistanciaService distanciaService;

    @Autowired
    private PartidaExternaRepository partidaExternaRepository;

    public Optional<TimeResumoDTO> buscarResumoPorResponsavel(Long idResponsavel) {
        return timeRepository.findByResponsavelId(idResponsavel)
                .map(this::converterParaResumoDTO);
    }
    
    public List<TimeSimplesDTO> buscarTimesPorNome(String nome){
	    List<br.com.arenamatch.entity.Time> resultados = timeRepository.buscarAtivosPorNome(nome);
	    
	    List<TimeSimplesDTO> dtos = resultados.stream()
	            .map(t -> new TimeSimplesDTO(t.getId(), t.getNome()))
	            .toList();
		
	    return dtos;
    }
    
    public List<TimeDTO> buscarRankingGeral() {
        return buscarRankingGeral(Modalidade.FUTEBOL_CAMPO);
    }

    public List<TimeDTO> buscarRankingGeral(Modalidade modalidade) {
        buscarUsuarioAutenticadoComAcessoDesempenho();
        return carregarRanking(modalidade);
    }

    private List<TimeDTO> carregarRanking(Modalidade modalidade) {
        if (modalidade == null) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Selecione a modalidade.");
        return partidaRepository.buscarRankingPorModalidade(modalidade.name()).stream().map(t -> {
            TimeDTO dto = new TimeDTO();
            dto.setId(numeroLong(t.get("id")));
            dto.setNome(t.get("nome", String.class));
            dto.setEscudo(t.get("escudo", String.class));
            dto.setModalidade(modalidade);
            dto.setPontos(numeroLong(t.get("pontos")).intValue());
            dto.setPartidasJogadas(numeroLong(t.get("jogos")).intValue());
            dto.setVitorias(numeroLong(t.get("vitorias")).intValue());
            dto.setEmpates(numeroLong(t.get("empates")).intValue());
            dto.setDerrotas(numeroLong(t.get("derrotas")).intValue());
            dto.setGolsPro(numeroLong(t.get("golsPro")).intValue());
            dto.setGolsContra(numeroLong(t.get("golsContra")).intValue());
            return dto;
        }).toList();
    }

    private TimeDTO buscarEstatisticas(Time time, Modalidade modalidade) {
        return carregarRanking(modalidade).stream().filter(t -> t.getId().equals(time.getId())).findFirst()
                .orElseGet(() -> {
                    TimeDTO dto = new TimeDTO();
                    dto.setId(time.getId()); dto.setNome(time.getNome()); dto.setEscudo(time.getEscudo());
                    dto.setModalidade(modalidade); dto.setPontos(0); dto.setPartidasJogadas(0);
                    dto.setVitorias(0); dto.setEmpates(0); dto.setDerrotas(0); dto.setGolsPro(0); dto.setGolsContra(0);
                    return dto;
                });
    }

    public ScoutDTO buscarScoutDoUsuarioAutenticado() {
        return buscarScoutDoUsuarioAutenticado(Modalidade.FUTEBOL_CAMPO, OrigemScout.TOTAL, PeriodoScout.TODO_PERIODO);
    }

    /**
     * Meu Scout (ARENA-72): números privados do time do usuário autenticado. "Geral" (TOTAL) soma as partidas
     * do Arena Match (placar confirmado) com as partidas externas (placar informado pelo próprio time); as
     * outras abas mostram cada origem sozinha. O ranking oficial continua só com as partidas do Arena Match.
     */
    public ScoutDTO buscarScoutDoUsuarioAutenticado(Modalidade modalidade, OrigemScout origem, PeriodoScout periodo) {
        var usuario = buscarUsuarioAutenticadoComAcessoDesempenho();
        Time time = buscarTimeDoUsuario(usuario);
        exigirModalidade(modalidade);
        OrigemScout filtroOrigem = origem == null ? OrigemScout.TOTAL : origem;
        PeriodoScout filtroPeriodo = periodo == null ? PeriodoScout.TODO_PERIODO : periodo;

        ScoutDTO dto = new ScoutDTO();
        dto.setId(time.getId());
        dto.setNome(time.getNome());
        dto.setEscudo(time.getEscudo());
        dto.setModalidade(modalidade);
        dto.setOrigem(filtroOrigem);
        dto.setPeriodo(filtroPeriodo);
        for (Tuple linha : partidaExternaRepository.resumirScout(time.getId(), modalidade.name(),
                inicioDoPeriodo(filtroPeriodo), filtroOrigem.incluiMatch(), filtroOrigem.incluiManual())) {
            dto.setPartidasJogadas(dto.getPartidasJogadas() + numeroLong(linha.get("jogos")).intValue());
            dto.setVitorias(dto.getVitorias() + numeroLong(linha.get("vitorias")).intValue());
            dto.setEmpates(dto.getEmpates() + numeroLong(linha.get("empates")).intValue());
            dto.setDerrotas(dto.getDerrotas() + numeroLong(linha.get("derrotas")).intValue());
            dto.setGolsPro(dto.getGolsPro() + numeroLong(linha.get("gols_pro")).intValue());
            dto.setGolsContra(dto.getGolsContra() + numeroLong(linha.get("gols_contra")).intValue());
            BigDecimal taxas = decimal(linha.get("saldo_taxas"));
            if (taxas != null) dto.setSaldoTaxas(dto.getSaldoTaxas().add(taxas));
        }
        return dto;
    }

    public PaginaJogosRealizadosDTO buscarJogosRealizadosDoUsuarioAutenticado(int pagina) {
        return buscarJogosRealizadosDoUsuarioAutenticado(pagina, Modalidade.FUTEBOL_CAMPO,
                OrigemScout.TOTAL, PeriodoScout.TODO_PERIODO);
    }

    /** Jogos da aba do Meu Scout (Geral, Arena Match ou Partidas externas), do mais recente para o mais antigo. */
    public PaginaJogosRealizadosDTO buscarJogosRealizadosDoUsuarioAutenticado(int pagina, Modalidade modalidade,
            OrigemScout origem, PeriodoScout periodo) {
        var usuario = buscarUsuarioAutenticadoComAcessoDesempenho();
        Time meuTime = buscarTimeDoUsuario(usuario);
        exigirModalidade(modalidade);
        OrigemScout filtroOrigem = origem == null ? OrigemScout.TOTAL : origem;
        PeriodoScout filtroPeriodo = periodo == null ? PeriodoScout.TODO_PERIODO : periodo;

        int paginaNormalizada = Math.max(pagina, 0);
        // Busca um a mais para saber se existe a próxima página.
        List<Tuple> linhas = partidaExternaRepository.listarJogosDoScout(meuTime.getId(), modalidade.name(),
                inicioDoPeriodo(filtroPeriodo), filtroOrigem.incluiMatch(), filtroOrigem.incluiManual(),
                TAMANHO_PAGINA_JOGOS + 1, paginaNormalizada * TAMANHO_PAGINA_JOGOS);

        List<JogoRealizadoDTO> jogos = linhas.stream()
                .limit(TAMANHO_PAGINA_JOGOS)
                .map(linha -> converterParaJogoRealizado(linha, meuTime, modalidade))
                .toList();

        return new PaginaJogosRealizadosDTO(jogos, linhas.size() > TAMANHO_PAGINA_JOGOS);
    }

    private Time buscarTimeDoUsuario(Usuario usuario) {
        return timeRepository.findByResponsavel(usuario)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND, "Time do usuario nao encontrado."));
    }

    private void exigirModalidade(Modalidade modalidade) {
        if (modalidade == null) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Selecione a modalidade.");
    }

    /** Início do período, pela data e hora de início dos jogos. "Todo o período" usa uma data bem antiga. */
    private LocalDateTime inicioDoPeriodo(PeriodoScout periodo) {
        LocalDate hoje = LocalDate.now();
        return switch (periodo) {
            case ULTIMOS_30_DIAS -> hoje.minusDays(30).atStartOfDay();
            case ULTIMOS_90_DIAS -> hoje.minusDays(90).atStartOfDay();
            case ULTIMOS_12_MESES -> hoje.minusMonths(12).atStartOfDay();
            case TODO_PERIODO -> INICIO_TODO_PERIODO;
        };
    }

    private JogoRealizadoDTO converterParaJogoRealizado(Tuple linha, Time meuTime, Modalidade modalidade) {
        JogoRealizadoDTO dto = new JogoRealizadoDTO();
        dto.setOrigem(OrigemPartida.valueOf(linha.get("origem", String.class)));
        dto.setModalidade(modalidade);
        dto.setDataHora(dataHora(linha.get("data_hora")));
        dto.setNomeMeuTime(meuTime.getNome());
        dto.setGolsMeuTime(numeroLong(linha.get("gols_pro")).intValue());
        dto.setGolsAdversario(numeroLong(linha.get("gols_contra")).intValue());
        dto.setNomeAdversario(linha.get("nome_adversario", String.class));
        dto.setMando(Boolean.TRUE.equals(linha.get("sou_mandante")) ? MandoPartida.MANDANTE : MandoPartida.VISITANTE);
        dto.setNomeCampo(linha.get("nome_campo", String.class));
        dto.setEndereco(linha.get("endereco", String.class));
        dto.setValorTaxa(decimal(linha.get("valor_taxa")));
        dto.setCodigoConvite(linha.get("codigo_convite", String.class));
        dto.setRegistradoPor(linha.get("registrado_por", String.class));
        return dto;
    }

    private static BigDecimal decimal(Object valor) {
        if (valor instanceof BigDecimal numero) return numero;
        if (valor instanceof Number numero) return new BigDecimal(numero.toString());
        return null;
    }

    private static LocalDateTime dataHora(Object valor) {
        if (valor instanceof LocalDateTime data) return data;
        if (valor instanceof java.sql.Timestamp timestamp) return timestamp.toLocalDateTime();
        return null;
    }

    public AdversarioDetalhesDTO buscarDetalhesAdversario(Long adversarioId) {
        return buscarDetalhesAdversario(adversarioId, Modalidade.FUTEBOL_CAMPO);
    }

    public AdversarioDetalhesDTO buscarDetalhesAdversario(Long adversarioId, Modalidade modalidade) {
        Usuario usuario = buscarUsuarioAutenticadoComAcessoDesempenho();
        Time meuTime = timeRepository.findByResponsavel(usuario)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND, "Time do usuario nao encontrado."));
        Time adversario = timeRepository.findById(adversarioId)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND, "Adversario nao encontrado."));

        if (meuTime.getId().equals(adversario.getId())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "O time informado nao e um adversario.");
        }
        if (adversario.getResponsavel() == null
                || adversario.getResponsavel().getStatusUsuario() != StatusUsuario.ATIVO) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Adversario nao encontrado.");
        }

        AdversarioDetalhesDTO dto = converterParaDetalhes(adversario, meuTime, modalidade);
        dto.setConfronto(buscarResumoConfronto(meuTime.getId(), adversario.getId(), modalidade));

        var recentes = partidaRepository.buscarJogosConfirmadosPorModalidade(
                adversario.getId(), modalidade, PageRequest.of(0, 5));
        dto.setResultadosRecentes(recentes.getContent().stream()
                .map(partida -> converterParaJogoRealizado(partida, adversario))
                .toList());

        List<TimeDTO> ranking = carregarRanking(modalidade);
        for (int indice = 0; indice < ranking.size(); indice++) {
            if (ranking.get(indice).getId().equals(adversario.getId())) {
                dto.setPosicaoRanking(indice + 1);
                break;
            }
        }
        return dto;
    }

    private Usuario buscarUsuarioAutenticadoComAcessoDesempenho() {
        String email = SecurityContextHolder.getContext().getAuthentication() != null
                ? String.valueOf(SecurityContextHolder.getContext().getAuthentication().getPrincipal())
                : null;

        if (email == null || email.isBlank() || "null".equals(email)) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Usuario nao autenticado.");
        }

        var usuario = usuarioRepository.findByEmail(email)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.UNAUTHORIZED, "Usuario autenticado nao encontrado."));

        if (Perfil.ADMIN.equals(usuario.getPerfil())) {
            return usuario;
        }

        usuario = assinaturaService.atualizarTrialExpirado(usuario);
        if (!assinaturaService.temAcessoCompleto(usuario)) {
            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN,
                    "Ranking Geral e Meu Scout estao disponiveis no plano PRO.");
        }

        return usuario;
    }
    
    private AdversarioDetalhesDTO converterParaDetalhes(Time adversario, Time meuTime, Modalidade modalidade) {
        AdversarioDetalhesDTO dto = new AdversarioDetalhesDTO();
        dto.setId(adversario.getId());
        dto.setNome(adversario.getNome());
        dto.setEscudo(adversario.getEscudo());
        dto.setCategoria(adversario.getCategoria());
        dto.setModalidade(modalidade);
        dto.setCidade(adversario.getCidade());
        dto.setUf(adversario.getUf());
        dto.setRegiao(adversario.getRegiao());
        dto.setMandoCampo(adversario.isMandoCampo());
        dto.setDistanciaKm(distanciaService.calcularDistancia(
                meuTime.getLatitude(), meuTime.getLongitude(),
                adversario.getLatitude(), adversario.getLongitude()));
        TimeDTO estatisticas = buscarEstatisticas(adversario, modalidade);
        dto.setPartidasJogadas(estatisticas.getPartidasJogadas());
        dto.setVitorias(estatisticas.getVitorias());
        dto.setEmpates(estatisticas.getEmpates());
        dto.setDerrotas(estatisticas.getDerrotas());
        dto.setGolsPro(estatisticas.getGolsPro());
        dto.setGolsContra(estatisticas.getGolsContra());
        return dto;
    }

    private ConfrontoResumoDTO buscarResumoConfronto(Long meuTimeId, Long adversarioId, Modalidade modalidade) {
        return partidaRepository.buscarResumoConfrontosPorModalidade(meuTimeId, List.of(adversarioId), modalidade.name()).stream()
                .findFirst()
                .map(tuple -> new ConfrontoResumoDTO(
                        numeroLong(tuple.get("jogos")),
                        numeroLong(tuple.get("vitorias")),
                        numeroLong(tuple.get("empates")),
                        numeroLong(tuple.get("derrotas")),
                        numeroLong(tuple.get("golsMeuTime")),
                        numeroLong(tuple.get("golsAdversario"))))
                .orElseGet(() -> new ConfrontoResumoDTO(0L, 0L, 0L, 0L, 0L, 0L));
    }

    private Long numeroLong(Object valor) {
        return valor instanceof Number numero ? numero.longValue() : 0L;
    }

    private JogoRealizadoDTO converterParaJogoRealizado(Partida partida, Time meuTime) {
        boolean souMandante = partida.getMandante().getId().equals(meuTime.getId());
        Time adversario = souMandante ? partida.getVisitante() : partida.getMandante();

        JogoRealizadoDTO dto = new JogoRealizadoDTO();
        dto.setDataHora(partida.getDataHora());
        dto.setModalidade(partida.getModalidade());
        dto.setNomeMeuTime(meuTime.getNome());
        dto.setGolsMeuTime(souMandante ? partida.getGolsMandante() : partida.getGolsVisitante());
        dto.setGolsAdversario(souMandante ? partida.getGolsVisitante() : partida.getGolsMandante());
        dto.setNomeAdversario(adversario.getNome());
        dto.setMando(souMandante ? MandoPartida.MANDANTE : MandoPartida.VISITANTE);
        return dto;
    }

    private TimeResumoDTO converterParaResumoDTO(br.com.arenamatch.entity.Time time) {
        TimeResumoDTO dto = new TimeResumoDTO(
                time.getId(),
                time.getNome(),
                time.getCidade(),
                time.getUf(),
                time.getRegiao(),
                time.isMandoCampo()
        );
        dto.setEscudo(time.getEscudo());
        dto.setModalidades(new java.util.ArrayList<>(time.getModalidades()));
        return dto;
    }

}
