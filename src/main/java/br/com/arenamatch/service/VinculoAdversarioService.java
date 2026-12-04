package br.com.arenamatch.service;

import br.com.arenamatch.dto.*;
import br.com.arenamatch.entity.*;
import br.com.arenamatch.enums.MandoPartida;
import br.com.arenamatch.enums.OrigemVinculo;
import br.com.arenamatch.enums.SituacaoReconhecimento;
import br.com.arenamatch.enums.StatusUsuario;
import br.com.arenamatch.enums.StatusVinculo;
import br.com.arenamatch.repository.*;
import java.text.Normalizer;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.http.HttpStatus;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * Vínculo do adversário externo com o time que se cadastrou depois (ARENA-73).
 * <ul>
 *   <li>O vínculo é por adversário: os jogos que o time A registrou contra "União" passam a ser vistos pelo time
 *       B cadastrado. Nada é copiado; o registro continua de A (autoria e dados originais).</li>
 *   <li>Coincidência de nome nunca vincula. B sempre aceita o pedido, venha ele do código do convite ou da busca
 *       feita por A. Um pedido pode levar vários nomes do mesmo adversário ("União" e "União FC").</li>
 *   <li>Depois do vínculo, B confirma, contesta ou marca como duplicado cada jogo. Só os confirmados entram no
 *       Meu Scout de B; nenhum entra no ranking oficial (regra da ARENA-70).</li>
 *   <li>Desfazer o vínculo (A ou B) não apaga nada: os jogos continuam com A e as respostas de B deixam de
 *       valer. Vale para todos os planos.</li>
 * </ul>
 */
@Service
@Transactional(readOnly = true)
public class VinculoAdversarioService {
    static final int TAMANHO_MINIMO_BUSCA = 3;
    static final int LIMITE_BUSCA = 10;
    static final int TAMANHO_MAXIMO_MOTIVO = 300;
    private static final DateTimeFormatter DATA_HORA = DateTimeFormatter.ofPattern("dd/MM/yyyy 'às' HH:mm");
    /** Palavras que não ajudam a reconhecer o time ("União FC" e "União" são parecidos). */
    private static final Set<String> PALAVRAS_GENERICAS = Set.of(
            "fc", "f", "c", "ec", "e", "sc", "ac", "afc", "futebol", "clube", "club", "esporte", "esportes",
            "esportivo", "de", "do", "da", "dos", "das", "time");

    private final PartidaExternaService partidaExternaService;
    private final AdversarioExternoRepository adversarios;
    private final SolicitacaoVinculoRepository solicitacoes;
    private final ReconhecimentoPartidaExternaRepository reconhecimentos;
    private final PartidaExternaRepository partidas;
    private final TimeRepository times;
    private final SimpMessagingTemplate mensageria;

    public VinculoAdversarioService(PartidaExternaService partidaExternaService, AdversarioExternoRepository adversarios,
            SolicitacaoVinculoRepository solicitacoes, ReconhecimentoPartidaExternaRepository reconhecimentos,
            PartidaExternaRepository partidas, TimeRepository times, SimpMessagingTemplate mensageria) {
        this.partidaExternaService = partidaExternaService;
        this.adversarios = adversarios;
        this.solicitacoes = solicitacoes;
        this.reconhecimentos = reconhecimentos;
        this.partidas = partidas;
        this.times = times;
        this.mensageria = mensageria;
    }

    // ---------------------------------------------------------------- consulta

    public VinculosDTO consultar() {
        Time time = partidaExternaService.buscarTimeAutenticado();
        VinculosDTO dto = new VinculosDTO();
        dto.setIdTime(time.getId());
        dto.setNomeTime(time.getNome());

        dto.setRecebidos(solicitacoes.buscarRecebidas(time.getId(), StatusVinculo.PENDENTE).stream()
                .map(this::converterPedido).toList());
        List<SolicitacaoVinculo> enviados = solicitacoes.buscarEnviadas(time.getId(), StatusVinculo.PENDENTE);
        dto.setEnviados(enviados.stream().map(this::converterPedido).toList());
        dto.setMeusAdversarios(montarMeusAdversarios(time, enviados));

        dto.setVinculadosAMim(adversarios.buscarVinculadosAoTime(time.getId()).stream().map(adversario -> {
            VinculoAtivoDTO vinculo = new VinculoAtivoDTO();
            vinculo.setIdAdversario(adversario.getId());
            vinculo.setNomeAdversario(adversario.getNome());
            vinculo.setNomeTimeOrigem(adversario.getTime().getNome());
            vinculo.setEscudoTimeOrigem(adversario.getTime().getEscudo());
            return vinculo;
        }).toList());
        dto.setJogos(montarJogos(time));
        return dto;
    }

    /** Times ativos pelo nome, sem o próprio time, para o dono dos registros escolher o adversário. */
    public List<TimeVinculoDTO> buscarTimes(String termo) {
        Time time = partidaExternaService.buscarTimeAutenticado();
        String busca = termo == null ? "" : termo.strip();
        if (busca.length() < TAMANHO_MINIMO_BUSCA) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Digite pelo menos " + TAMANHO_MINIMO_BUSCA + " letras do nome do time.");
        }
        return times.buscarAtivosPorNome(busca).stream()
                .filter(encontrado -> !Objects.equals(encontrado.getId(), time.getId()))
                .sorted(Comparator.comparing(Time::getNome, String.CASE_INSENSITIVE_ORDER))
                .limit(LIMITE_BUSCA)
                .map(encontrado -> {
                    TimeVinculoDTO dto = new TimeVinculoDTO();
                    dto.setId(encontrado.getId());
                    dto.setNome(encontrado.getNome());
                    dto.setEscudo(encontrado.getEscudo());
                    dto.setCidade(encontrado.getCidade());
                    dto.setUf(encontrado.getUf());
                    return dto;
                }).toList();
    }

    /**
     * Avisos do sino: pedidos de vínculo recebidos (VINCULO) e jogos vinculados aguardando revisão
     * (VINCULO_REVISAO). Os dois levam à tela de vínculos.
     */
    public List<NotificacaoDTO> avisos(Long timeId) {
        List<NotificacaoDTO> lista = new ArrayList<>();
        for (SolicitacaoVinculo pedido : solicitacoes.buscarRecebidas(timeId, StatusVinculo.PENDENTE)) {
            NotificacaoDTO aviso = new NotificacaoDTO();
            aviso.setIdReferencia(pedido.getId());
            aviso.setTipo("VINCULO");
            aviso.setTitulo("Pedido de vínculo");
            aviso.setSubtitulo(pedido.getTimeOrigem().getNome()
                    + " registrou jogos contra o seu time e quer ligá-los a você. Confira em Vínculos.");
            aviso.setDataCriacao(pedido.getCriadaEm());
            lista.add(aviso);
        }
        long paraRevisar = partidas.contarJogosParaRevisar(timeId);
        if (paraRevisar > 0) {
            NotificacaoDTO aviso = new NotificacaoDTO();
            aviso.setTipo("VINCULO_REVISAO");
            aviso.setTitulo("Jogos para revisar");
            aviso.setSubtitulo((paraRevisar == 1 ? "1 jogo registrado" : paraRevisar + " jogos registrados")
                    + " por outro time contra você aguardando sua confirmação.");
            aviso.setDataCriacao(LocalDateTime.now());
            lista.add(aviso);
        }
        return lista;
    }

    // ---------------------------------------------------------------- pedido

    /** O dono dos registros pede o vínculo de um ou mais nomes do adversário com um time cadastrado. */
    @Transactional
    public VinculosDTO solicitar(SolicitarVinculoDTO dto) {
        Time origem = partidaExternaService.buscarTimeAutenticado();
        if (dto == null || dto.getIdTimeDestino() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Escolha o time cadastrado.");
        }
        Set<Long> ids = dto.getIdsAdversarios() == null ? Set.of()
                : dto.getIdsAdversarios().stream().filter(Objects::nonNull).collect(Collectors.toCollection(TreeSet::new));
        if (ids.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Escolha pelo menos um nome do adversário.");
        }
        if (Objects.equals(dto.getIdTimeDestino(), origem.getId())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Escolha o time do adversário, não o seu.");
        }
        Time destino = times.findById(dto.getIdTimeDestino())
                .filter(time -> time.getResponsavel() != null
                        && time.getResponsavel().getStatusUsuario() == StatusUsuario.ATIVO)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Time não encontrado."));

        List<AdversarioExterno> lista = adversarios.travarPorIds(ids);
        if (lista.size() != ids.size()
                || lista.stream().anyMatch(adversario -> !Objects.equals(adversario.getTime().getId(), origem.getId()))) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Adversário não encontrado na sua lista.");
        }
        for (AdversarioExterno adversario : lista) {
            if (adversario.getTimeVinculado() != null) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                        "\"" + adversario.getNome() + "\" já está vinculado a " + adversario.getTimeVinculado().getNome() + ".");
            }
        }
        exigirSemPedidoAberto(lista, null);

        SolicitacaoVinculo pedido = new SolicitacaoVinculo();
        pedido.setTimeOrigem(origem);
        pedido.setTimeDestino(destino);
        pedido.setOrigem(OrigemVinculo.BUSCA);
        pedido.setAutor(origem.getResponsavel());
        pedido.getAdversarios().addAll(lista);
        solicitacoes.save(pedido);
        avisar(destino.getId());
        return consultar();
    }

    /** O time convidado informa o código do convite: vira um pedido para ele mesmo aceitar. */
    @Transactional
    public VinculosDTO usarCodigo(CodigoConviteDTO dto) {
        Time time = partidaExternaService.buscarTimeAutenticado();
        registrarPorCodigo(dto == null ? null : dto.getCodigo(), time, time.getResponsavel());
        return consultar();
    }

    /**
     * Cadastro feito pelo link ou com o código do convite: cria o pedido para o time novo aceitar quando entrar.
     * O código já foi conferido na validação do cadastro; se algo mudou nesse meio tempo (outro time usou o
     * convite), o cadastro segue sem o pedido.
     */
    @Transactional
    public void registrarConviteDoCadastro(String codigo, Time timeNovo, Usuario autor) {
        if (codigo == null || codigo.isBlank()) {
            return;
        }
        try {
            registrarPorCodigo(codigo, timeNovo, autor);
        } catch (ResponseStatusException e) {
            // O cadastro não depende do convite; o time pode informar o código depois, em Vínculos.
        }
    }

    /** Validação do cadastro: código vazio é aceito; preenchido, precisa existir e estar livre. */
    public void validarCodigoDoCadastro(String digitado) {
        if (digitado == null || digitado.isBlank()) {
            return;
        }
        AdversarioExterno adversario = buscarPorCodigo(digitado);
        if (adversario.getTimeVinculado() != null) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Este código de convite já foi usado. Deixe o campo em branco para continuar o cadastro.");
        }
    }

    private void registrarPorCodigo(String digitado, Time destino, Usuario autor) {
        AdversarioExterno encontrado = buscarPorCodigo(digitado);
        AdversarioExterno adversario = adversarios.travarPorIds(List.of(encontrado.getId())).getFirst();
        if (Objects.equals(adversario.getTime().getId(), destino.getId())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Este código é de um convite enviado pelo seu próprio time.");
        }
        if (adversario.getTimeVinculado() != null) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    Objects.equals(adversario.getTimeVinculado().getId(), destino.getId())
                            ? "Os jogos deste convite já estão vinculados ao seu time."
                            : "Este convite já foi usado por outro time. Fale com quem enviou.");
        }
        if (exigirSemPedidoAberto(List.of(adversario), destino)) {
            return; // Já existe pedido para este time: usar o código de novo não muda nada.
        }
        SolicitacaoVinculo pedido = new SolicitacaoVinculo();
        pedido.setTimeOrigem(adversario.getTime());
        pedido.setTimeDestino(destino);
        pedido.setOrigem(OrigemVinculo.CONVITE);
        pedido.setAutor(autor);
        pedido.getAdversarios().add(adversario);
        solicitacoes.save(pedido);
        avisar(destino.getId());
    }

    private AdversarioExterno buscarPorCodigo(String digitado) {
        String codigo = CodigoConviteService.normalizar(digitado);
        if (codigo == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Código de convite inválido. Confira as 8 letras e números da mensagem.");
        }
        return adversarios.findByCodigoConvite(codigo)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                        "Código de convite não encontrado. Confira com quem enviou o convite."));
    }

    /**
     * Um adversário só pode estar em um pedido aberto. Devolve {@code true} quando o pedido aberto já é para o
     * mesmo time de destino (pedido repetido); para outro time, recusa.
     */
    private boolean exigirSemPedidoAberto(List<AdversarioExterno> lista, Time destino) {
        List<SolicitacaoVinculo> abertos = solicitacoes.buscarPendentesComAdversarios(
                lista.stream().map(AdversarioExterno::getId).toList());
        if (abertos.isEmpty()) {
            return false;
        }
        if (destino != null && abertos.stream()
                .allMatch(pedido -> Objects.equals(pedido.getTimeDestino().getId(), destino.getId()))) {
            return true;
        }
        throw new ResponseStatusException(HttpStatus.CONFLICT, destino == null
                ? "Já existe um pedido aguardando resposta para este adversário. Cancele o pedido antes de enviar outro."
                : "Este convite já está aguardando a resposta de outro time. Fale com quem enviou.");
    }

    // ---------------------------------------------------------------- resposta

    /** O time de destino aceita: os nomes do pedido passam a apontar para ele. */
    @Transactional
    public VinculosDTO aceitar(Long idPedido) {
        Time time = partidaExternaService.buscarTimeAutenticado();
        SolicitacaoVinculo pedido = pedidoPendente(idPedido, time, true);
        List<AdversarioExterno> lista = adversarios.travarPorIds(
                pedido.getAdversarios().stream().map(AdversarioExterno::getId).toList());
        LocalDateTime agora = LocalDateTime.now();
        for (AdversarioExterno adversario : lista) {
            if (adversario.getTimeVinculado() != null && !Objects.equals(adversario.getTimeVinculado().getId(), time.getId())) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                        "\"" + adversario.getNome() + "\" já foi vinculado a outro time.");
            }
            if (adversario.getTimeVinculado() == null) {
                adversario.setTimeVinculado(time);
                adversario.setVinculadoEm(agora);
            }
        }
        pedido.setStatus(StatusVinculo.ACEITA);
        pedido.setRespondidaEm(agora);
        return consultar();
    }

    @Transactional
    public VinculosDTO recusar(Long idPedido) {
        Time time = partidaExternaService.buscarTimeAutenticado();
        SolicitacaoVinculo pedido = pedidoPendente(idPedido, time, true);
        pedido.setStatus(StatusVinculo.RECUSADA);
        pedido.setRespondidaEm(LocalDateTime.now());
        return consultar();
    }

    /** Quem enviou desiste do pedido antes da resposta. */
    @Transactional
    public VinculosDTO cancelar(Long idPedido) {
        Time time = partidaExternaService.buscarTimeAutenticado();
        SolicitacaoVinculo pedido = pedidoPendente(idPedido, time, false);
        pedido.setStatus(StatusVinculo.CANCELADA);
        pedido.setRespondidaEm(LocalDateTime.now());
        return consultar();
    }

    private SolicitacaoVinculo pedidoPendente(Long idPedido, Time time, boolean comoDestino) {
        SolicitacaoVinculo pedido = solicitacoes.travarPorId(idPedido)
                .filter(encontrado -> Objects.equals(
                        (comoDestino ? encontrado.getTimeDestino() : encontrado.getTimeOrigem()).getId(), time.getId()))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Pedido de vínculo não encontrado."));
        if (pedido.getStatus() != StatusVinculo.PENDENTE) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Este pedido já foi respondido.");
        }
        return pedido;
    }

    /**
     * Desfaz o vínculo de um adversário. Pode ser o dono dos registros ou o time vinculado. Os jogos continuam
     * com o dono; as respostas do time vinculado sobre eles deixam de valer. Desfazer de novo não muda nada.
     */
    @Transactional
    public VinculosDTO desfazer(Long idAdversario) {
        Time time = partidaExternaService.buscarTimeAutenticado();
        AdversarioExterno adversario = adversarios.travarPorIds(List.of(idAdversario)).stream().findFirst()
                .filter(encontrado -> Objects.equals(encontrado.getTime().getId(), time.getId())
                        || (encontrado.getTimeVinculado() != null
                            && Objects.equals(encontrado.getTimeVinculado().getId(), time.getId())))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Vínculo não encontrado."));
        if (adversario.getTimeVinculado() != null) {
            reconhecimentos.apagarDoAdversario(adversario.getId(), adversario.getTimeVinculado().getId());
            adversario.setTimeVinculado(null);
            adversario.setVinculadoEm(null);
        }
        return consultar();
    }

    // ---------------------------------------------------------------- revisão dos jogos

    /** O time vinculado confirma, contesta ou marca como duplicado um jogo registrado pelo adversário. */
    @Transactional
    public VinculosDTO reconhecer(Long idPartida, ReconhecimentoJogoDTO dto) {
        Time time = partidaExternaService.buscarTimeAutenticado();
        PartidaExterna partida = partidas.findById(idPartida)
                .filter(encontrada -> encontrada.getAdversario().getTimeVinculado() != null
                        && Objects.equals(encontrada.getAdversario().getTimeVinculado().getId(), time.getId()))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Jogo não encontrado nos seus vínculos."));
        if (partida.getCanceladaEm() != null) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Este jogo foi cancelado por quem registrou.");
        }
        if (partida.getGolsMandante() == null || partida.getGolsVisitante() == null) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Este jogo ainda não tem placar.");
        }
        if (dto == null || dto.getSituacao() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Escolha confirmar, contestar ou marcar como duplicado.");
        }
        String motivo = dto.getMotivo() == null ? null : dto.getMotivo().strip();
        if (motivo != null && motivo.isEmpty()) motivo = null;
        if (motivo != null && motivo.length() > TAMANHO_MAXIMO_MOTIVO) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Use até " + TAMANHO_MAXIMO_MOTIVO + " caracteres para explicar.");
        }
        if (dto.getSituacao() == SituacaoReconhecimento.CONTESTADA && motivo == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Conte o que está errado, por exemplo o placar certo.");
        }
        Long duplicada = null;
        if (dto.getSituacao() == SituacaoReconhecimento.DUPLICADA) {
            duplicada = validarDuplicidade(partida, dto.getIdPartidaDuplicada(), time);
        }

        ReconhecimentoPartidaExterna resposta = reconhecimentos.findById(partida.getId())
                .orElseGet(ReconhecimentoPartidaExterna::new);
        resposta.setIdPartidaExterna(partida.getId());
        resposta.setIdTime(time.getId());
        resposta.setSituacao(dto.getSituacao());
        resposta.setMotivo(dto.getSituacao() == SituacaoReconhecimento.CONFIRMADA ? null : motivo);
        resposta.setIdPartidaDuplicada(duplicada);
        resposta.setRespondidoEm(LocalDateTime.now());
        reconhecimentos.save(resposta);
        return consultar();
    }

    private Long validarDuplicidade(PartidaExterna partida, Long idPropria, Time time) {
        if (idPropria == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Escolha qual registro do seu time é o mesmo jogo.");
        }
        PartidaExterna propria = partidas.findByIdAndTimeId(idPropria, time.getId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST, "Escolha um jogo registrado pelo seu time."));
        if (propria.getCanceladaEm() != null
                || propria.getModalidade() != partida.getModalidade()
                || !propria.getDataHoraInicio().toLocalDate().equals(partida.getDataHoraInicio().toLocalDate())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "O jogo escolhido precisa ser do mesmo dia e da mesma modalidade, e não pode estar cancelado.");
        }
        return propria.getId();
    }

    // ---------------------------------------------------------------- montagem

    private PedidoVinculoDTO converterPedido(SolicitacaoVinculo pedido) {
        PedidoVinculoDTO dto = new PedidoVinculoDTO();
        dto.setId(pedido.getId());
        dto.setOrigem(pedido.getOrigem());
        dto.setNomeTimeOrigem(pedido.getTimeOrigem().getNome());
        dto.setEscudoTimeOrigem(pedido.getTimeOrigem().getEscudo());
        dto.setCidadeTimeOrigem(cidade(pedido.getTimeOrigem()));
        dto.setNomeTimeDestino(pedido.getTimeDestino().getNome());
        dto.setEscudoTimeDestino(pedido.getTimeDestino().getEscudo());
        dto.setCidadeTimeDestino(cidade(pedido.getTimeDestino()));
        dto.setNomesAdversario(pedido.getAdversarios().stream().map(AdversarioExterno::getNome).toList());
        dto.setTotalJogos(partidas.countByAdversarioIdInAndCanceladaEmIsNull(
                pedido.getAdversarios().stream().map(AdversarioExterno::getId).toList()));
        dto.setCriadaEm(pedido.getCriadaEm());
        return dto;
    }

    private static String cidade(Time time) {
        if (time.getCidade() == null || time.getCidade().isBlank()) return null;
        return time.getUf() == null || time.getUf().isBlank()
                ? time.getCidade().strip() : time.getCidade().strip() + "/" + time.getUf().strip();
    }

    private List<AdversarioVinculoDTO> montarMeusAdversarios(Time time, List<SolicitacaoVinculo> enviados) {
        Map<Long, SolicitacaoVinculo> pedidoPorAdversario = new HashMap<>();
        enviados.forEach(pedido -> pedido.getAdversarios().forEach(adversario -> pedidoPorAdversario.put(adversario.getId(), pedido)));
        Map<Long, Map<SituacaoReconhecimento, Long>> respostas = new HashMap<>();
        for (Object[] linha : partidas.contarRespostasDosVinculos(time.getId())) {
            respostas.computeIfAbsent(((Number) linha[0]).longValue(), id -> new EnumMap<>(SituacaoReconhecimento.class))
                    .put(SituacaoReconhecimento.valueOf((String) linha[1]), ((Number) linha[2]).longValue());
        }

        List<AdversarioVinculoDTO> lista = new ArrayList<>();
        for (Object[] linha : adversarios.listarComTotalDeJogos(time.getId())) {
            AdversarioExterno adversario = (AdversarioExterno) linha[0];
            AdversarioVinculoDTO dto = new AdversarioVinculoDTO();
            dto.setId(adversario.getId());
            dto.setNome(adversario.getNome());
            dto.setTotalJogos(((Number) linha[1]).longValue());
            SolicitacaoVinculo pedido = pedidoPorAdversario.get(adversario.getId());
            if (adversario.getTimeVinculado() != null) {
                dto.setSituacao(AdversarioVinculoDTO.VINCULADO);
                dto.setNomeTimeVinculado(adversario.getTimeVinculado().getNome());
                dto.setEscudoTimeVinculado(adversario.getTimeVinculado().getEscudo());
                Map<SituacaoReconhecimento, Long> contagem = respostas.getOrDefault(adversario.getId(), Map.of());
                dto.setJogosConfirmados(contagem.getOrDefault(SituacaoReconhecimento.CONFIRMADA, 0L));
                dto.setJogosContestados(contagem.getOrDefault(SituacaoReconhecimento.CONTESTADA, 0L));
                dto.setJogosDuplicados(contagem.getOrDefault(SituacaoReconhecimento.DUPLICADA, 0L));
            } else if (pedido != null) {
                dto.setSituacao(AdversarioVinculoDTO.PENDENTE);
                dto.setIdPedidoPendente(pedido.getId());
                dto.setNomeTimePedido(pedido.getTimeDestino().getNome());
                dto.setCodigoConvite(adversario.getCodigoConvite());
            } else {
                dto.setSituacao(AdversarioVinculoDTO.LIVRE);
                dto.setCodigoConvite(adversario.getCodigoConvite());
            }
            lista.add(dto);
        }
        sugerirParecidos(lista);
        return lista;
    }

    /** Liga os adversários livres de nome parecido entre si ("União", "Uniao" e "União FC"). */
    private static void sugerirParecidos(List<AdversarioVinculoDTO> lista) {
        List<AdversarioVinculoDTO> livres = lista.stream()
                .filter(item -> AdversarioVinculoDTO.LIVRE.equals(item.getSituacao())).toList();
        Map<Long, String> chaves = livres.stream()
                .collect(Collectors.toMap(AdversarioVinculoDTO::getId, item -> chaveDoNome(item.getNome())));
        for (AdversarioVinculoDTO item : livres) {
            String chave = chaves.get(item.getId());
            for (AdversarioVinculoDTO outro : livres) {
                if (!outro.getId().equals(item.getId()) && parecidos(chave, chaves.get(outro.getId()))) {
                    item.getIdsParecidos().add(outro.getId());
                }
            }
        }
    }

    static boolean parecidos(String chaveA, String chaveB) {
        if (chaveA.isEmpty() || chaveB.isEmpty()) return false;
        if (chaveA.equals(chaveB)) return true;
        String menor = chaveA.length() <= chaveB.length() ? chaveA : chaveB;
        String maior = menor == chaveA ? chaveB : chaveA;
        return menor.length() >= 4 && maior.contains(menor);
    }

    /** Nome sem acentos, pontuação e palavras genéricas: "União F.C." e "uniao" viram "uniao". */
    static String chaveDoNome(String nome) {
        String semAcento = Normalizer.normalize(nome == null ? "" : nome, Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "").toLowerCase(Locale.ROOT);
        return Arrays.stream(semAcento.split("[^a-z0-9]+"))
                .filter(palavra -> !palavra.isEmpty() && !PALAVRAS_GENERICAS.contains(palavra))
                .collect(Collectors.joining());
    }

    private List<JogoVinculadoDTO> montarJogos(Time time) {
        List<PartidaExterna> lista = partidas.buscarJogosDosVinculos(time.getId());
        if (lista.isEmpty()) return List.of();
        Map<Long, ReconhecimentoPartidaExterna> respostas = reconhecimentos
                .findByIdPartidaExternaIn(lista.stream().map(PartidaExterna::getId).toList()).stream()
                .filter(resposta -> Objects.equals(resposta.getIdTime(), time.getId()))
                .collect(Collectors.toMap(ReconhecimentoPartidaExterna::getIdPartidaExterna, Function.identity()));

        List<JogoVinculadoDTO> jogos = new ArrayList<>();
        for (PartidaExterna partida : lista) {
            boolean souMandante = partida.getMando() == MandoPartida.VISITANTE;
            Time dono = partida.getTime();
            JogoVinculadoDTO dto = new JogoVinculadoDTO();
            dto.setIdPartidaExterna(partida.getId());
            dto.setNomeTimeOrigem(dono.getNome());
            dto.setEscudoTimeOrigem(dono.getEscudo());
            dto.setNomeRegistrado(partida.getNomeAdversario());
            dto.setModalidade(partida.getModalidade());
            dto.setCategoria(partida.getCategoria());
            dto.setDataHora(partida.getDataHoraInicio());
            dto.setMando(souMandante ? MandoPartida.MANDANTE : MandoPartida.VISITANTE);
            dto.setGolsMeuTime(souMandante ? partida.getGolsMandante() : partida.getGolsVisitante());
            dto.setGolsAdversario(souMandante ? partida.getGolsVisitante() : partida.getGolsMandante());
            dto.setNomeCampo(partida.getNomeCampo() != null && !partida.getNomeCampo().isBlank()
                    ? partida.getNomeCampo() : (souMandante ? time.getNomeCampo() : dono.getNomeCampo()));
            ReconhecimentoPartidaExterna resposta = respostas.get(partida.getId());
            if (resposta != null) {
                dto.setSituacao(resposta.getSituacao());
                dto.setMotivo(resposta.getMotivo());
            }
            dto.setPossiveisDuplicados(partidas
                    .findByTimeIdAndModalidadeAndCanceladaEmIsNullAndDataHoraInicioBetweenOrderByDataHoraInicioAsc(
                            time.getId(), partida.getModalidade(),
                            partida.getDataHoraInicio().toLocalDate().atStartOfDay(),
                            partida.getDataHoraInicio().toLocalDate().atTime(23, 59, 59))
                    .stream()
                    .map(propria -> new DuplicidadeVinculoDTO(propria.getId(), descreverProprio(propria)))
                    .toList());
            jogos.add(dto);
        }
        return jogos;
    }

    private static String descreverProprio(PartidaExterna propria) {
        String placar = propria.getGolsMandante() == null || propria.getGolsVisitante() == null ? "sem placar"
                : propria.getGolsMandante() + " x " + propria.getGolsVisitante();
        return "Seu registro contra " + propria.getNomeAdversario() + ", " + propria.getDataHoraInicio().format(DATA_HORA)
                + " (" + placar + ")";
    }

    /** Atualiza o sino de avisos do time em tempo real. */
    private void avisar(Long idTime) {
        try {
            mensageria.convertAndSend("/topic/notificacoes/" + idTime, "CHEGOU_CONVITE");
        } catch (Exception e) {
            // O aviso em tempo real é só uma conveniência: o pedido já está salvo e aparece ao abrir a tela.
        }
    }
}
