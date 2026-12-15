package br.com.arenamatch.service;

import br.com.arenamatch.config.PagamentoProperties;
import br.com.arenamatch.dto.AdminAssinaturaDetalheDTO;
import br.com.arenamatch.dto.CobrancaResumoDTO;
import br.com.arenamatch.dto.EstenderTesteDTO;
import br.com.arenamatch.dto.PendenciasPagamentoDTO;
import br.com.arenamatch.entity.AjustePagamento;
import br.com.arenamatch.entity.Assinatura;
import br.com.arenamatch.entity.Cobranca;
import br.com.arenamatch.entity.EventoGateway;
import br.com.arenamatch.entity.OperacaoPendente;
import br.com.arenamatch.entity.Pagamento;
import br.com.arenamatch.entity.PedidoCancelamento;
import br.com.arenamatch.entity.Usuario;
import br.com.arenamatch.enums.AcaoHistoricoAssinatura;
import br.com.arenamatch.enums.EstadoAjustePagamento;
import br.com.arenamatch.enums.EstadoAssinatura;
import br.com.arenamatch.enums.EstadoEventoGateway;
import br.com.arenamatch.enums.EstadoOperacaoPendente;
import br.com.arenamatch.enums.EstadoPedidoCancelamento;
import br.com.arenamatch.enums.OrigemHistorico;
import br.com.arenamatch.enums.StatusNotaFiscal;
import br.com.arenamatch.enums.TipoAjustePagamento;
import br.com.arenamatch.integracao.pagamento.GatewayPagamento;
import br.com.arenamatch.repository.AjustePagamentoRepository;
import br.com.arenamatch.repository.AssinaturaRepository;
import br.com.arenamatch.repository.CobrancaRepository;
import br.com.arenamatch.repository.ConcessaoAcessoRepository;
import br.com.arenamatch.repository.EventoGatewayRepository;
import br.com.arenamatch.repository.HistoricoAssinaturaRepository;
import br.com.arenamatch.repository.NotaFiscalServicoRepository;
import br.com.arenamatch.repository.OperacaoPendenteRepository;
import br.com.arenamatch.repository.PagamentoRepository;
import br.com.arenamatch.repository.PedidoCancelamentoRepository;
import br.com.arenamatch.repository.UsuarioRepository;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

/** Assinaturas e pendências de pagamento no painel administrativo (ARENA-112/113/119). Só ADMIN. */
@Service
public class AdminAssinaturaService {

    private final UsuarioRepository usuarioRepository;
    private final AssinaturaRepository assinaturaRepository;
    private final CobrancaRepository cobrancaRepository;
    private final PagamentoRepository pagamentoRepository;
    private final AjustePagamentoRepository ajusteRepository;
    private final PedidoCancelamentoRepository pedidoRepository;
    private final ConcessaoAcessoRepository concessaoRepository;
    private final HistoricoAssinaturaRepository historicoRepository;
    private final EventoGatewayRepository eventoRepository;
    private final OperacaoPendenteRepository operacaoRepository;
    private final NotaFiscalServicoRepository notaRepository;
    private final UsuarioAutenticadoService usuarioAutenticado;
    private final TesteGratuitoService testeGratuitoService;
    private final ReconciliacaoPagamentoService reconciliacaoService;
    private final EventoGatewayService eventoGatewayService;
    private final OperacaoPendenteService operacaoService;
    private final ConcessaoAcessoService concessaoService;
    private final HistoricoAssinaturaService historicoService;
    private final GatewayPagamento gateway;
    private final PagamentoProperties properties;
    private final LiberacaoVendaService liberacaoVenda;
    private final TransactionTemplate transactionTemplate;
    private final Clock clock;

    public AdminAssinaturaService(UsuarioRepository usuarioRepository, AssinaturaRepository assinaturaRepository,
                                  CobrancaRepository cobrancaRepository, PagamentoRepository pagamentoRepository,
                                  AjustePagamentoRepository ajusteRepository, PedidoCancelamentoRepository pedidoRepository,
                                  ConcessaoAcessoRepository concessaoRepository,
                                  HistoricoAssinaturaRepository historicoRepository,
                                  EventoGatewayRepository eventoRepository, OperacaoPendenteRepository operacaoRepository,
                                  NotaFiscalServicoRepository notaRepository, UsuarioAutenticadoService usuarioAutenticado,
                                  TesteGratuitoService testeGratuitoService,
                                  ReconciliacaoPagamentoService reconciliacaoService,
                                  EventoGatewayService eventoGatewayService, OperacaoPendenteService operacaoService,
                                  ConcessaoAcessoService concessaoService, HistoricoAssinaturaService historicoService,
                                  GatewayPagamento gateway, PagamentoProperties properties,
                                  LiberacaoVendaService liberacaoVenda,
                                  TransactionTemplate transactionTemplate, Clock clock) {
        this.usuarioRepository = usuarioRepository;
        this.assinaturaRepository = assinaturaRepository;
        this.cobrancaRepository = cobrancaRepository;
        this.pagamentoRepository = pagamentoRepository;
        this.ajusteRepository = ajusteRepository;
        this.pedidoRepository = pedidoRepository;
        this.concessaoRepository = concessaoRepository;
        this.historicoRepository = historicoRepository;
        this.eventoRepository = eventoRepository;
        this.operacaoRepository = operacaoRepository;
        this.notaRepository = notaRepository;
        this.usuarioAutenticado = usuarioAutenticado;
        this.testeGratuitoService = testeGratuitoService;
        this.reconciliacaoService = reconciliacaoService;
        this.eventoGatewayService = eventoGatewayService;
        this.operacaoService = operacaoService;
        this.concessaoService = concessaoService;
        this.historicoService = historicoService;
        this.gateway = gateway;
        this.properties = properties;
        this.liberacaoVenda = liberacaoVenda;
        this.transactionTemplate = transactionTemplate;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public AdminAssinaturaDetalheDTO detalhe(Long usuarioId) {
        usuarioAutenticado.exigirAdmin();
        Usuario u = usuarioRepository.findById(usuarioId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Usuário não encontrado."));
        AdminAssinaturaDetalheDTO dto = new AdminAssinaturaDetalheDTO();
        dto.setUsuarioId(u.getId());
        dto.setNome(u.getNome());
        dto.setEmail(u.getEmail());
        dto.setPerfil(u.getPerfil());
        dto.setPlanoAssinatura(u.getPlanoAssinatura());
        dto.setStatusPagamento(u.getStatusPagamento());
        dto.setDataExpiracao(u.getDataExpiracao());
        dto.setPagamentoVigente(concessaoService.temPagamentoVigente(u.getId()));
        dto.setSimuladorDisponivel(properties.isGatewaySimulado());

        List<Assinatura> assinaturas = assinaturaRepository.findByUsuarioIdOrderByIdDesc(u.getId());
        Map<Long, Assinatura> porId = assinaturas.stream().collect(Collectors.toMap(Assinatura::getId, Function.identity()));
        for (Assinatura a : assinaturas) {
            AdminAssinaturaDetalheDTO.Assinatura x = new AdminAssinaturaDetalheDTO.Assinatura();
            x.setId(a.getId());
            x.setModalidade(a.getModalidade().name());
            x.setOrigem(a.getOrigem().name());
            x.setEstado(a.getEstado().name());
            x.setContratoExterno(a.getContratoExterno());
            x.setInicioEm(a.getInicioEm());
            x.setPagoAte(a.getPagoAte());
            x.setProximaCobrancaEm(a.getProximaCobrancaEm());
            x.setMotivoEncerramento(a.getMotivoEncerramento() != null ? a.getMotivoEncerramento().name() : null);
            x.setCriadoEm(a.getCriadoEm());
            dto.getAssinaturas().add(x);
        }
        if (!assinaturas.isEmpty()) {
            List<Cobranca> cobrancas = cobrancaRepository.findByAssinaturaIdInOrderByIdDesc(porId.keySet());
            for (Cobranca c : cobrancas) {
                CobrancaResumoDTO x = new CobrancaResumoDTO();
                x.setId(c.getId());
                x.setAssinaturaId(c.getAssinaturaId());
                x.setSequencia(c.getSequencia());
                x.setModalidade(porId.get(c.getAssinaturaId()).getModalidade());
                x.setInicioPeriodo(c.getInicioPeriodo());
                x.setFimPeriodo(c.getFimPeriodo());
                x.setVenceEm(c.getVenceEm());
                x.setValor(c.getValor());
                x.setEstado(c.getEstado());
                dto.getCobrancas().add(x);
            }
            List<Pagamento> pagamentos = cobrancas.isEmpty() ? List.of()
                    : pagamentoRepository.findByCobrancaIdIn(cobrancas.stream().map(Cobranca::getId).toList());
            for (Pagamento p : pagamentos) {
                AdminAssinaturaDetalheDTO.Pagamento x = new AdminAssinaturaDetalheDTO.Pagamento();
                x.setId(p.getId());
                x.setCobrancaId(p.getCobrancaId());
                x.setPagamentoExterno(p.getPagamentoExterno());
                x.setMeio(p.getMeio() != null ? p.getMeio().name() : null);
                x.setValor(p.getValor());
                x.setEstado(p.getEstado().name());
                x.setEstadoGateway(p.getEstadoGateway());
                x.setDivergencia(p.getDivergencia() != null ? p.getDivergencia().name() : null);
                x.setAprovadoEm(p.getAprovadoEm());
                dto.getPagamentos().add(x);
            }
        }
        concessaoRepository.findByUsuarioIdOrderByInicioEmDesc(u.getId()).forEach(c -> {
            AdminAssinaturaDetalheDTO.Concessao x = new AdminAssinaturaDetalheDTO.Concessao();
            x.setId(c.getId());
            x.setPlano(c.getPlano().name());
            x.setOrigem(c.getOrigem().name());
            x.setInicioEm(c.getInicioEm());
            x.setFimEm(c.getFimEm());
            x.setRevogadaEm(c.getRevogadaEm());
            x.setMotivoRevogacao(c.getMotivoRevogacao());
            x.setMotivo(c.getMotivo());
            dto.getConcessoes().add(x);
        });
        historicoRepository.findTop100ByUsuarioIdOrderByRegistradoEmDescIdDesc(u.getId()).forEach(h -> {
            AdminAssinaturaDetalheDTO.Historico x = new AdminAssinaturaDetalheDTO.Historico();
            x.setRegistradoEm(h.getRegistradoEm());
            x.setAcao(h.getAcao().name());
            x.setOrigem(h.getOrigem().name());
            x.setEstadoAnterior(h.getEstadoAnterior());
            x.setEstadoNovo(h.getEstadoNovo());
            x.setAcessoAteNovo(h.getAcessoAteNovo());
            x.setMotivo(h.getMotivo());
            dto.getHistorico().add(x);
        });
        return dto;
    }

    public AdminAssinaturaDetalheDTO estenderTeste(Long usuarioId, EstenderTesteDTO dto) {
        Usuario admin = usuarioAutenticado.exigirAdmin();
        if (dto == null || (dto.getNovaDataFim() == null && (dto.getDias() == null || dto.getDias() <= 0))) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Informe a nova data final ou o número de dias.");
        }
        testeGratuitoService.estenderTeste(usuarioId, dto.getNovaDataFim(), dto.getDias(), dto.getMotivo(), admin.getId());
        return detalhe(usuarioId);
    }

    public AdminAssinaturaDetalheDTO reconciliar(Long usuarioId) {
        Usuario admin = usuarioAutenticado.exigirAdmin();
        try {
            reconciliacaoService.reconciliarUsuario(usuarioId);
        } catch (GatewayPagamento.IndisponivelException e) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "O Mercado Pago não respondeu. Tente de novo em instantes.");
        }
        transactionTemplate.executeWithoutResult(s -> {
            Usuario u = usuarioRepository.travarPorId(usuarioId).orElseThrow();
            concessaoService.recalcularProjecao(u, OrigemHistorico.ADMIN);
            historicoService.registrar(usuarioId, AcaoHistoricoAssinatura.RECONCILIACAO_ADMIN, OrigemHistorico.ADMIN,
                    h -> h.setOperadorId(admin.getId()));
        });
        return detalhe(usuarioId);
    }

    @Transactional(readOnly = true)
    public PendenciasPagamentoDTO pendencias() {
        usuarioAutenticado.exigirAdmin();
        LocalDateTime agora = LocalDateTime.now(clock);
        PendenciasPagamentoDTO dto = new PendenciasPagamentoDTO();
        dto.setVendaHabilitada(liberacaoVenda.isVendaHabilitada());
        dto.setGateway(properties.isGatewaySimulado() ? "Simulado (sem cobrança real)" : "Mercado Pago");
        dto.setAmbiente(gateway.ambiente().name());
        dto.setEventosPendentes(eventoRepository.countByEstado(EstadoEventoGateway.PENDENTE));
        eventoRepository.findFirstByEstadoInOrderByRecebidoEmAsc(EnumSet.of(EstadoEventoGateway.PENDENTE, EstadoEventoGateway.ERRO))
                .ifPresent(e -> dto.setEventoMaisAntigoSemProcessar(e.getRecebidoEm()));
        for (EventoGateway e : eventoRepository.findTop50ByEstadoOrderByIdDesc(EstadoEventoGateway.ERRO)) {
            dto.getEventosComErro().add(item("EVENTO", e.getId(), null, e.getTopico() + " " + e.getRecursoExterno(),
                    e.getUltimoErro(), e.getRecebidoEm(), e.getTentativas()));
        }
        for (OperacaoPendente op : operacaoRepository.findTop50ByEstadoInAndTentativasGreaterThanEqualOrderByIdDesc(
                EnumSet.of(EstadoOperacaoPendente.PENDENTE, EstadoOperacaoPendente.ERRO_DEFINITIVO), 3)) {
            dto.getOperacoesAtrasadas().add(item("OPERACAO", op.getId(), op.getUsuarioId(), op.getTipo().name()
                    + (op.getEstado() == EstadoOperacaoPendente.ERRO_DEFINITIVO ? " (erro definitivo)" : ""),
                    op.getUltimoErro(), op.getCriadaEm(), op.getTentativas()));
        }
        for (PedidoCancelamento p : pedidoRepository.findByEstadoInAndRecebidoEmBefore(
                EnumSet.of(EstadoPedidoCancelamento.RECEBIDO, EstadoPedidoCancelamento.PROCESSANDO), agora.minusHours(24))) {
            dto.getPedidosSemConclusao().add(item("PEDIDO", p.getId(), p.getUsuarioId(), p.getProtocolo() + " " + p.getTipo(),
                    "Sem conclusão há mais de 24 h", p.getRecebidoEm(), null));
        }
        pagamentoRepository.findByDivergenciaIsNotNullOrderByIdDesc().stream().limit(50).forEach(p ->
                dto.getPagamentosDivergentes().add(item("PAGAMENTO", p.getId(), usuarioDaCobranca(p.getCobrancaId()),
                        p.getPagamentoExterno() + " R$ " + ProcessamentoPagamentoService.formatarValor(p.getValor()),
                        "Divergência: " + p.getDivergencia(), p.getCriadoEm(), null)));
        for (AjustePagamento a : ajusteRepository.findByTipoAndEstadoIn(TipoAjustePagamento.CONTESTACAO,
                EnumSet.of(EstadoAjustePagamento.SOLICITADO))) {
            Long usuarioId = pagamentoRepository.findById(a.getPagamentoId()).map(p -> usuarioDaCobranca(p.getCobrancaId())).orElse(null);
            dto.getContestacoesAbertas().add(item("CONTESTACAO", a.getId(), usuarioId, "Contestação R$ "
                    + ProcessamentoPagamentoService.formatarValor(a.getValor()), "Em disputa no Mercado Pago", a.getCriadoEm(), null));
        }
        for (Assinatura a : assinaturaRepository.findByEstadoIn(EnumSet.of(EstadoAssinatura.EM_ATRASO))) {
            String nome = usuarioRepository.findById(a.getUsuarioId()).map(Usuario::getNome).orElse("");
            dto.getAssinaturasEmAtraso().add(item("ASSINATURA", a.getId(), a.getUsuarioId(), nome + " - " + a.getModalidade(),
                    "Vencida em " + ProcessamentoPagamentoService.formatarFim(a.getPagoAte()), a.getPagoAte(), null));
        }
        dto.setNotasPendentesHaMaisDe24h(notaRepository.countByStatusInAndAtualizadoEmBefore(
                EnumSet.of(StatusNotaFiscal.AGUARDANDO_EMISSAO, StatusNotaFiscal.AGUARDANDO_CANCELAMENTO), agora.minusHours(24)));
        dto.setNotasComErro(notaRepository.countByStatus(StatusNotaFiscal.ERRO_EMISSAO)
                + notaRepository.countByStatus(StatusNotaFiscal.ERRO_CANCELAMENTO));
        return dto;
    }

    public PendenciasPagamentoDTO reprocessarEvento(Long eventoId) {
        usuarioAutenticado.exigirAdmin();
        eventoGatewayService.reprocessar(eventoId);
        return pendencias();
    }

    public PendenciasPagamentoDTO reprocessarOperacao(Long operacaoId) {
        Usuario admin = usuarioAutenticado.exigirAdmin();
        OperacaoPendente op = operacaoRepository.findById(operacaoId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Operação não encontrada."));
        transactionTemplate.executeWithoutResult(s -> {
            operacaoService.reprocessar(operacaoId);
            if (op.getUsuarioId() != null) {
                historicoService.registrar(op.getUsuarioId(), AcaoHistoricoAssinatura.REPROCESSAMENTO_ADMIN, OrigemHistorico.ADMIN, h -> {
                    h.setOperadorId(admin.getId());
                    h.setMotivo("Operação " + op.getTipo());
                });
            }
        });
        return pendencias();
    }

    private Long usuarioDaCobranca(Long cobrancaId) {
        return cobrancaRepository.findById(cobrancaId)
                .flatMap(c -> assinaturaRepository.findById(c.getAssinaturaId()))
                .map(Assinatura::getUsuarioId).orElse(null);
    }

    private static PendenciasPagamentoDTO.Item item(String tipo, Long id, Long usuarioId, String titulo, String detalhe,
                                                    LocalDateTime desde, Integer tentativas) {
        PendenciasPagamentoDTO.Item i = new PendenciasPagamentoDTO.Item();
        i.setTipo(tipo);
        i.setId(id);
        i.setUsuarioId(usuarioId);
        i.setTitulo(titulo);
        i.setDetalhe(detalhe);
        i.setDesde(desde);
        i.setTentativas(tentativas);
        return i;
    }
}
