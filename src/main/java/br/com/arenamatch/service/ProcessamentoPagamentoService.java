package br.com.arenamatch.service;

import br.com.arenamatch.entity.AjustePagamento;
import br.com.arenamatch.entity.Assinatura;
import br.com.arenamatch.entity.Cobranca;
import br.com.arenamatch.entity.Pagamento;
import br.com.arenamatch.entity.PedidoCancelamento;
import br.com.arenamatch.entity.PlanoOferta;
import br.com.arenamatch.entity.Usuario;
import br.com.arenamatch.enums.AcaoHistoricoAssinatura;
import br.com.arenamatch.enums.AmbientePagamento;
import br.com.arenamatch.enums.CanalPedidoCancelamento;
import br.com.arenamatch.enums.DivergenciaPagamento;
import br.com.arenamatch.enums.EstadoAjustePagamento;
import br.com.arenamatch.enums.EstadoAssinatura;
import br.com.arenamatch.enums.EstadoCobranca;
import br.com.arenamatch.enums.EstadoPagamento;
import br.com.arenamatch.enums.EstadoPedidoCancelamento;
import br.com.arenamatch.enums.MeioPagamento;
import br.com.arenamatch.enums.MotivoEncerramento;
import br.com.arenamatch.enums.OrigemAssinatura;
import br.com.arenamatch.enums.OrigemConcessao;
import br.com.arenamatch.enums.OrigemHistorico;
import br.com.arenamatch.enums.PlanoAssinatura;
import br.com.arenamatch.enums.TipoAjustePagamento;
import br.com.arenamatch.enums.TipoCobranca;
import br.com.arenamatch.enums.TipoOperacaoPendente;
import br.com.arenamatch.enums.TipoPedidoCancelamento;
import br.com.arenamatch.integracao.pagamento.GatewayPagamento;
import br.com.arenamatch.integracao.pagamento.GatewayPagamento.Contrato;
import br.com.arenamatch.integracao.pagamento.GatewayPagamento.Fatura;
import br.com.arenamatch.integracao.pagamento.GatewayPagamento.PagamentoExterno;
import br.com.arenamatch.repository.AjustePagamentoRepository;
import br.com.arenamatch.repository.AssinaturaRepository;
import br.com.arenamatch.repository.CobrancaRepository;
import br.com.arenamatch.repository.PagamentoRepository;
import br.com.arenamatch.repository.PedidoCancelamentoRepository;
import br.com.arenamatch.repository.PlanoOfertaRepository;
import br.com.arenamatch.repository.UsuarioRepository;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Núcleo da cobrança (ARENA-113, seção 5.3): aplica o estado atual de um contrato, de uma fatura ou de um pagamento.
 * Usado pelo webhook, pela reconciliação e pela sincronização do retorno. O recurso é sempre buscado no gateway FORA
 * da transação; depois a transação trava o usuário e aplica. Como todo efeito tem chave única, processar o mesmo
 * evento duas vezes dá o mesmo resultado. Pagamento aprovado nunca se perde: ou concede o período, ou é devolvido.
 */
@Service
public class ProcessamentoPagamentoService {

    private static final Logger LOG = LoggerFactory.getLogger(ProcessamentoPagamentoService.class);
    static final DateTimeFormatter DATA_BR = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    private final GatewayPagamento gateway;
    private final AssinaturaRepository assinaturaRepository;
    private final CobrancaRepository cobrancaRepository;
    private final PagamentoRepository pagamentoRepository;
    private final AjustePagamentoRepository ajusteRepository;
    private final PedidoCancelamentoRepository pedidoRepository;
    private final PlanoOfertaRepository ofertaRepository;
    private final UsuarioRepository usuarioRepository;
    private final ConcessaoAcessoService concessaoService;
    private final HistoricoAssinaturaService historicoService;
    private final OperacaoPendenteService operacaoService;
    private final NotaFiscalService notaFiscalService;
    private final ParametroSistemaService parametroService;
    private final TransactionTemplate transactionTemplate;
    private final Clock clock;

    public ProcessamentoPagamentoService(GatewayPagamento gateway, AssinaturaRepository assinaturaRepository,
                                         CobrancaRepository cobrancaRepository, PagamentoRepository pagamentoRepository,
                                         AjustePagamentoRepository ajusteRepository,
                                         PedidoCancelamentoRepository pedidoRepository,
                                         PlanoOfertaRepository ofertaRepository, UsuarioRepository usuarioRepository,
                                         ConcessaoAcessoService concessaoService,
                                         HistoricoAssinaturaService historicoService,
                                         OperacaoPendenteService operacaoService, NotaFiscalService notaFiscalService,
                                         ParametroSistemaService parametroService,
                                         TransactionTemplate transactionTemplate, Clock clock) {
        this.gateway = gateway;
        this.assinaturaRepository = assinaturaRepository;
        this.cobrancaRepository = cobrancaRepository;
        this.pagamentoRepository = pagamentoRepository;
        this.ajusteRepository = ajusteRepository;
        this.pedidoRepository = pedidoRepository;
        this.ofertaRepository = ofertaRepository;
        this.usuarioRepository = usuarioRepository;
        this.concessaoService = concessaoService;
        this.historicoService = historicoService;
        this.operacaoService = operacaoService;
        this.notaFiscalService = notaFiscalService;
        this.parametroService = parametroService;
        this.transactionTemplate = transactionTemplate;
        this.clock = clock;
    }

    // ================================================================== entradas

    /** Processa um webhook pelo tópico. Devolve false para tópico desconhecido (evento IGNORADO). */
    public boolean processarEvento(String topico, String recursoId, OrigemHistorico origem) {
        if (topico == null || recursoId == null) {
            return false;
        }
        if (topico.startsWith(GatewayPagamento.TOPICO_PAGAMENTO)) {
            gateway.buscarPagamento(recursoId).ifPresent(p -> aplicarPagamento(p, origem));
            return true;
        }
        if (topico.equals(GatewayPagamento.TOPICO_CONTRATO)) {
            gateway.buscarContrato(recursoId).ifPresent(c -> aplicarContrato(c, origem));
            return true;
        }
        if (topico.equals(GatewayPagamento.TOPICO_FATURA)) {
            gateway.buscarFatura(recursoId).ifPresent(f -> aplicarFatura(f, origem));
            return true;
        }
        return false;
    }

    /** Busca no gateway tudo o que importa para uma assinatura e aplica (retorno, reconciliação, admin). */
    public void sincronizarAssinatura(Long assinaturaId, OrigemHistorico origem) {
        Assinatura a = assinaturaRepository.findById(assinaturaId).orElse(null);
        if (a == null) {
            return;
        }
        if (a.isCartao()) {
            Optional<Contrato> contrato = a.getContratoExterno() != null
                    ? gateway.buscarContrato(a.getContratoExterno())
                    : gateway.buscarContratoPorReferencia(a.getReferencia().toString());
            contrato.ifPresent(c -> {
                aplicarContrato(c, origem);
                gateway.buscarFaturasDoContrato(c.id()).forEach(f -> aplicarFatura(f, origem));
            });
        }
        for (Cobranca c : cobrancaRepository.findByAssinaturaIdOrderBySequenciaAsc(assinaturaId)) {
            if (c.getEstado() == EstadoCobranca.ABERTA || c.getEstado() == EstadoCobranca.QUITADA
                    || c.getEstado() == EstadoCobranca.CANCELADA) {
                gateway.buscarPagamentosPorReferencia(c.getReferencia().toString()).forEach(p -> aplicarPagamento(p, origem));
            }
        }
        transactionTemplate.executeWithoutResult(s -> assinaturaRepository.findById(assinaturaId).ifPresent(x -> {
            x.setSincronizadaEm(agora());
            assinaturaRepository.save(x);
        }));
    }

    // ================================================================== contrato (preapproval)

    public void aplicarContrato(Contrato contrato, OrigemHistorico origem) {
        transactionTemplate.executeWithoutResult(status -> {
            Assinatura a = localizarAssinatura(contrato.id(), contrato.referencia());
            if (a == null) {
                return;
            }
            Usuario usuario = travar(a.getUsuarioId());
            a = assinaturaRepository.findById(a.getId()).orElseThrow();
            if (a.getContratoExterno() == null) {
                a.setContratoExterno(contrato.id());
            }
            switch (contrato.status()) {
                case GatewayPagamento.STATUS_CONTRATO_AUTORIZADO -> {
                    if (a.getEstado() == EstadoAssinatura.PENDENTE && a.getOrigem() == OrigemAssinatura.REATIVACAO) {
                        efetivarReativacao(a, origem);
                    }
                }
                case GatewayPagamento.STATUS_CONTRATO_CANCELADO -> aplicarContratoCancelado(a, origem);
                default -> {
                    // pending/paused: o acesso só vem de pagamento aprovado.
                }
            }
            assinaturaRepository.save(a);
            concessaoService.recalcularProjecao(usuario, origem);
        });
    }

    private void aplicarContratoCancelado(Assinatura a, OrigemHistorico origem) {
        switch (a.getEstado()) {
            case PENDENTE -> expirar(a, origem);
            case EM_ATRASO -> encerrar(a, MotivoEncerramento.INADIMPLENCIA, origem);
            case ATIVA -> {
                // Cancelado na conta do Mercado Pago, sem pedido nosso: segue o cancelamento comum (5.7).
                PedidoCancelamento pedido = novoPedido(a, TipoPedidoCancelamento.FIM_RENOVACAO, CanalPedidoCancelamento.GATEWAY);
                pedido.setAcessoAte(a.getPagoAte());
                pedido.setEstado(EstadoPedidoCancelamento.CONCLUIDO);
                pedido.setConcluidoEm(agora());
                pedidoRepository.save(pedido);
                String estadoAnterior = a.getEstado().name();
                a.setEstado(EstadoAssinatura.CANCELAMENTO_AGENDADO);
                a.setCancelamentoSolicitadoEm(agora());
                cancelarCobrancasFuturas(a);
                Assinatura finalA = a;
                historicoService.registrar(a.getUsuarioId(), AcaoHistoricoAssinatura.CANCELAMENTO_NO_GATEWAY, origem, h -> {
                    h.setAssinaturaId(finalA.getId());
                    h.setPedidoId(pedido.getId());
                    h.setEstadoAnterior(estadoAnterior);
                    h.setEstadoNovo(EstadoAssinatura.CANCELAMENTO_AGENDADO.name());
                });
                enfileirarEmail(a.getUsuarioId(), NotificacaoAssinaturaService.CANCELAMENTO_RECEBIDO,
                        "EMAIL:CANCELAMENTO:pedido:" + pedido.getId(), r -> r.param("protocolo", pedido.getProtocolo())
                                .param("acessoAte", formatarFim(pedido.getAcessoAte())));
            }
            case CANCELAMENTO_AGENDADO -> pedidoRepository
                    .findFirstByAssinaturaIdAndTipoAndEstadoNot(a.getId(), TipoPedidoCancelamento.FIM_RENOVACAO,
                            EstadoPedidoCancelamento.REVERTIDO)
                    .filter(p -> p.getEstado() != EstadoPedidoCancelamento.CONCLUIDO)
                    .ifPresent(p -> {
                        p.setEstado(EstadoPedidoCancelamento.CONCLUIDO);
                        p.setConcluidoEm(agora());
                        pedidoRepository.save(p);
                    });
            default -> {
                // ENCERRADA, EXPIRADA, DESFEITA: nada a fazer.
            }
        }
    }

    /** Reativação no cartão autorizada (5.8): a antiga é substituída e a nova começa em pago_ate, sem cobrança dupla. */
    private void efetivarReativacao(Assinatura nova, OrigemHistorico origem) {
        Optional<Assinatura> antiga = assinaturaRepository.findFirstByUsuarioIdAndEstado(nova.getUsuarioId(),
                EstadoAssinatura.CANCELAMENTO_AGENDADO);
        LocalDateTime inicio = antiga.map(Assinatura::getPagoAte).filter(d -> d.isAfter(agora())).orElse(agora());
        antiga.ifPresent(velha -> {
            velha.setEstado(EstadoAssinatura.ENCERRADA);
            velha.setMotivoEncerramento(MotivoEncerramento.SUBSTITUIDA);
            velha.setEncerradaEm(agora());
            assinaturaRepository.saveAndFlush(velha);
            pedidoRepository.findFirstByAssinaturaIdAndTipoAndEstadoNot(velha.getId(), TipoPedidoCancelamento.FIM_RENOVACAO,
                    EstadoPedidoCancelamento.REVERTIDO).ifPresent(p -> {
                        p.setEstado(EstadoPedidoCancelamento.REVERTIDO);
                        pedidoRepository.save(p);
                    });
        });
        nova.setEstado(EstadoAssinatura.ATIVA);
        nova.setInicioEm(inicio);
        nova.setPagoAte(inicio);
        nova.setProximaCobrancaEm(inicio);
        nova.setCheckoutUrl(null);
        nova.setCheckoutExpiraEm(null);
        cobrancaRepository.findByAssinaturaIdAndSequencia(nova.getId(), 1).ifPresent(c -> {
            c.setInicioPeriodo(inicio);
            c.setFimPeriodo(PrazosAssinatura.fimCiclo(inicio, 1));
            c.setVenceEm(inicio);
            cobrancaRepository.save(c);
        });
        historicoService.registrar(nova.getUsuarioId(), AcaoHistoricoAssinatura.REATIVADA, origem, h -> {
            h.setAssinaturaId(nova.getId());
            h.setEstadoNovo(EstadoAssinatura.ATIVA.name());
            h.setAcessoAteNovo(inicio);
        });
        enfileirarEmail(nova.getUsuarioId(), NotificacaoAssinaturaService.REATIVADA, "EMAIL:REATIVADA:assinatura:" + nova.getId(),
                r -> r);
    }

    // ================================================================== fatura (authorized_payment)

    public void aplicarFatura(Fatura fatura, OrigemHistorico origem) {
        PagamentoExterno pagamento = fatura.pagamentoId() != null
                ? gateway.buscarPagamento(fatura.pagamentoId()).orElse(null) : null;
        transactionTemplate.executeWithoutResult(status -> {
            Assinatura a = assinaturaRepository.findByContratoExterno(fatura.contratoId()).orElse(null);
            if (a == null) {
                return;
            }
            Usuario usuario = travar(a.getUsuarioId());
            a = assinaturaRepository.findById(a.getId()).orElseThrow();
            Cobranca cobranca = cobrancaDaFatura(a, fatura);
            if (pagamento != null) {
                aplicarPagamentoNaTransacao(pagamento, cobranca, a, usuario, origem);
            }
            boolean falhou = GatewayPagamento.STATUS_FATURA_RETENTATIVA.equals(fatura.status())
                    || (pagamento != null && GatewayPagamento.STATUS_PAGAMENTO_RECUSADO.equals(pagamento.status()));
            boolean vigente = a.getEstado() == EstadoAssinatura.ATIVA || a.getEstado() == EstadoAssinatura.EM_ATRASO;
            // Recusa na 1ª cobrança (contratação) não dá tolerância: o usuário tenta de novo no checkout.
            if (falhou && vigente && cobranca.getEstado() == EstadoCobranca.ABERTA) {
                marcarEmAtraso(a, cobranca, origem);
            }
            assinaturaRepository.save(a);
            concessaoService.recalcularProjecao(usuario, origem);
        });
    }

    private Cobranca cobrancaDaFatura(Assinatura a, Fatura fatura) {
        Optional<Cobranca> ligada = cobrancaRepository.findByFaturaExterna(fatura.id());
        if (ligada.isPresent()) {
            return ligada.get();
        }
        if (fatura.pagamentoId() != null) {
            // O webhook do pagamento pode chegar antes do da fatura: a cobrança já está no pagamento gravado.
            Optional<Cobranca> pelaPagamento = pagamentoRepository.findByPagamentoExterno(fatura.pagamentoId())
                    .flatMap(p -> cobrancaRepository.findById(p.getCobrancaId()));
            if (pelaPagamento.isPresent()) {
                Cobranca c = pelaPagamento.get();
                if (c.getFaturaExterna() == null) {
                    c.setFaturaExterna(fatura.id());
                    cobrancaRepository.save(c);
                }
                return c;
            }
        }
        Cobranca cobranca = cobrancaRepository.findByAssinaturaIdAndEstadoOrderBySequenciaAsc(a.getId(), EstadoCobranca.ABERTA)
                .stream().filter(c -> c.getFaturaExterna() == null).findFirst()
                .orElseGet(() -> criarProximaCobranca(a));
        cobranca.setFaturaExterna(fatura.id());
        return cobrancaRepository.save(cobranca);
    }

    /** Cria a cobrança do próximo ciclo (cartão) ou do próximo período (Pix), sem checkout. */
    public Cobranca criarProximaCobranca(Assinatura a) {
        int sequencia = cobrancaRepository.findFirstByAssinaturaIdOrderBySequenciaDesc(a.getId())
                .map(c -> c.getSequencia() + 1).orElse(1);
        PlanoOferta oferta = ofertaRepository.findById(a.getOfertaId()).orElseThrow();
        Cobranca c = new Cobranca();
        c.setAssinaturaId(a.getId());
        c.setOfertaId(oferta.getId());
        c.setReferencia(UUID.randomUUID());
        c.setTipo(TipoCobranca.CICLO);
        c.setSequencia(sequencia);
        c.setValor(oferta.getValor());
        c.setMoeda(oferta.getMoeda());
        c.setEstado(EstadoCobranca.ABERTA);
        if (a.isCartao() && a.getInicioEm() != null) {
            c.setInicioPeriodo(PrazosAssinatura.inicioCiclo(a.getInicioEm(), sequencia));
            c.setFimPeriodo(PrazosAssinatura.fimCiclo(a.getInicioEm(), sequencia));
            c.setVenceEm(c.getInicioPeriodo());
        } else {
            c.setVenceEm(a.getPagoAte());
        }
        return cobrancaRepository.save(c);
    }

    // ================================================================== pagamento (payment)

    public void aplicarPagamento(PagamentoExterno p, OrigemHistorico origem) {
        transactionTemplate.executeWithoutResult(status -> {
            Cobranca cobranca = localizarCobranca(p);
            if (cobranca == null) {
                // Pagamento sem vínculo: nunca concede; o admin confere (ARENA-119).
                operacaoService.enfileirar(TipoOperacaoPendente.ALERTAR_ADMIN, "ALERTA:SEM_VINCULO:" + p.id(),
                        OperacaoPendenteService.Refs.de().param("assunto", "Pagamento sem vinculo no Arena Match")
                                .param("detalhe", "Pagamento " + p.id() + " (" + p.status() + ") sem cobranca correspondente."));
                return;
            }
            Assinatura a = assinaturaRepository.findById(cobranca.getAssinaturaId()).orElseThrow();
            Usuario usuario = travar(a.getUsuarioId());
            a = assinaturaRepository.findById(a.getId()).orElseThrow();
            cobranca = cobrancaRepository.findById(cobranca.getId()).orElseThrow();
            aplicarPagamentoNaTransacao(p, cobranca, a, usuario, origem);
            assinaturaRepository.save(a);
            concessaoService.recalcularProjecao(usuario, origem);
        });
    }

    private Cobranca localizarCobranca(PagamentoExterno p) {
        Optional<Pagamento> conhecido = pagamentoRepository.findByPagamentoExterno(p.id());
        if (conhecido.isPresent()) {
            return cobrancaRepository.findById(conhecido.get().getCobrancaId()).orElse(null);
        }
        UUID referencia = uuid(p.referencia());
        if (referencia != null) {
            Optional<Cobranca> porReferencia = cobrancaRepository.findByReferencia(referencia);
            if (porReferencia.isPresent()) {
                return porReferencia.get();
            }
        }
        Assinatura a = null;
        if (p.contratoId() != null) {
            a = assinaturaRepository.findByContratoExterno(p.contratoId()).orElse(null);
        }
        if (a == null && referencia != null) {
            a = assinaturaRepository.findByReferencia(referencia).orElse(null);
        }
        if (a == null) {
            return null;
        }
        Assinatura assinatura = a;
        return cobrancaRepository.findByAssinaturaIdAndEstadoOrderBySequenciaAsc(a.getId(), EstadoCobranca.ABERTA).stream()
                .findFirst().orElseGet(() -> criarProximaCobranca(assinatura));
    }

    private void aplicarPagamentoNaTransacao(PagamentoExterno p, Cobranca cobranca, Assinatura a, Usuario usuario,
                                             OrigemHistorico origem) {
        Pagamento registro = pagamentoRepository.findByPagamentoExterno(p.id()).orElseGet(Pagamento::new);
        boolean novo = registro.getId() == null;
        EstadoPagamento estadoAnterior = registro.getEstado();
        if (novo) {
            registro.setCobrancaId(cobranca.getId());
            registro.setPagamentoExterno(p.id());
        }
        registro.setMeio(meio(p.meio()));
        registro.setParcelas(p.parcelas() != null ? p.parcelas().shortValue() : null);
        registro.setValor(p.valor() != null ? p.valor() : BigDecimal.ZERO);
        registro.setValorPagoComprador(p.valorPagoComprador());
        registro.setMoeda(p.moeda());
        registro.setEstado(estado(p.status()));
        registro.setEstadoGateway(p.status());
        registro.setDetalheGateway(p.statusDetalhe());
        if (p.aprovadoEm() != null) {
            registro.setAprovadoEm(p.aprovadoEm());
        }
        registro.setAtualizadoGatewayEm(p.atualizadoEm());
        DivergenciaPagamento divergencia = registro.getEstado() == EstadoPagamento.APROVADO
                ? conferir(p, cobranca, a, gateway.contaRecebedora()) : null;
        registro.setDivergencia(divergencia);
        registro = pagamentoRepository.save(registro);
        Pagamento salvo = registro;

        if (divergencia != null) {
            if (novo || estadoAnterior != EstadoPagamento.APROVADO) {
                historicoService.registrar(a.getUsuarioId(), AcaoHistoricoAssinatura.PAGAMENTO_DIVERGENTE, origem, h -> {
                    h.setAssinaturaId(a.getId());
                    h.setCobrancaId(cobranca.getId());
                    h.setPagamentoId(salvo.getId());
                    h.setMotivo("Divergencia: " + divergencia);
                });
            }
            operacaoService.enfileirar(TipoOperacaoPendente.ALERTAR_ADMIN, "ALERTA:DIVERGENCIA:pagamento:" + salvo.getId(),
                    OperacaoPendenteService.Refs.de().usuario(a.getUsuarioId())
                            .param("assunto", "Pagamento divergente no Arena Match")
                            .param("detalhe", "Pagamento " + p.id() + " com divergencia " + divergencia + " nao concedeu acesso."));
            return;
        }

        switch (p.status()) {
            case GatewayPagamento.STATUS_PAGAMENTO_APROVADO -> aplicarAprovado(salvo, cobranca, a, usuario, origem);
            case GatewayPagamento.STATUS_PAGAMENTO_RECUSADO, GatewayPagamento.STATUS_PAGAMENTO_CANCELADO -> {
                if (novo || estadoAnterior != registro.getEstado()) {
                    historicoService.registrar(a.getUsuarioId(), AcaoHistoricoAssinatura.PAGAMENTO_RECUSADO, origem, h -> {
                        h.setAssinaturaId(a.getId());
                        h.setCobrancaId(cobranca.getId());
                        h.setPagamentoId(salvo.getId());
                        h.setMotivo(p.statusDetalhe());
                    });
                }
                if (a.isCartao() && a.getEstado() == EstadoAssinatura.ATIVA && cobranca.getEstado() == EstadoCobranca.ABERTA) {
                    marcarEmAtraso(a, cobranca, origem);
                }
            }
            case GatewayPagamento.STATUS_PAGAMENTO_DEVOLVIDO -> aplicarDevolvido(salvo, cobranca, a, p, origem);
            case GatewayPagamento.STATUS_PAGAMENTO_CONTESTADO -> aplicarContestacao(salvo, cobranca, a, origem, true);
            case GatewayPagamento.STATUS_PAGAMENTO_EM_MEDIACAO -> aplicarContestacao(salvo, cobranca, a, origem, false);
            default -> {
                // pending/in_process: aguardando. Não concede nada.
            }
        }
    }

    private void aplicarAprovado(Pagamento pagamento, Cobranca cobranca, Assinatura a, Usuario usuario, OrigemHistorico origem) {
        switch (cobranca.getEstado()) {
            case ABERTA, VENCIDA -> {
                boolean assinaturaMorta = a.getEstado() == EstadoAssinatura.EXPIRADA
                        || a.getEstado() == EstadoAssinatura.ENCERRADA || a.getEstado() == EstadoAssinatura.DESFEITA;
                if (assinaturaMorta) {
                    // Pagamento tardio num link antigo: retoma a contratação se não há outra vigente; senão devolve.
                    boolean outraVigente = assinaturaRepository.findFirstByUsuarioIdAndEstadoIn(a.getUsuarioId(),
                            EstadoAssinatura.VIGENTES).filter(x -> !x.getId().equals(a.getId())).isPresent();
                    boolean outraPendente = assinaturaRepository.findFirstByUsuarioIdAndEstado(a.getUsuarioId(),
                            EstadoAssinatura.PENDENTE).filter(x -> !x.getId().equals(a.getId())).isPresent();
                    if (a.getEstado() != EstadoAssinatura.EXPIRADA || outraVigente || outraPendente) {
                        solicitarDevolucao(pagamento, TipoAjustePagamento.DEVOLUCAO_POS_CANCELAMENTO, pagamento.getValor(),
                                null, a.getUsuarioId(), origem);
                        return;
                    }
                    a.setEstado(EstadoAssinatura.PENDENTE);
                    a.setMotivoEncerramento(null);
                    a.setEncerradaEm(null);
                    assinaturaRepository.saveAndFlush(a);
                }
                quitar(cobranca, pagamento, a, usuario, origem);
            }
            case QUITADA -> {
                boolean outroQuitou = pagamentoRepository
                        .findFirstByCobrancaIdAndEstadoAndDivergenciaIsNullOrderByIdAsc(cobranca.getId(), EstadoPagamento.APROVADO)
                        .filter(outro -> !outro.getId().equals(pagamento.getId())).isPresent();
                if (outroQuitou) {
                    solicitarDevolucao(pagamento, TipoAjustePagamento.DEVOLUCAO_DUPLICIDADE, pagamento.getValor(), null,
                            a.getUsuarioId(), origem);
                }
            }
            case CANCELADA -> solicitarDevolucao(pagamento, TipoAjustePagamento.DEVOLUCAO_POS_CANCELAMENTO,
                    pagamento.getValor(), null, a.getUsuarioId(), origem);
            default -> {
                // REVERTIDA: já devolvida ou estornada.
            }
        }
    }

    /** Quita a cobrança e concede o período (5.3, item 3). */
    void quitar(Cobranca cobranca, Pagamento pagamento, Assinatura a, Usuario usuario, OrigemHistorico origem) {
        LocalDateTime agora = agora();
        LocalDateTime aprovado = pagamento.getAprovadoEm() != null ? pagamento.getAprovadoEm() : agora;
        boolean primeiro = a.getEstado() == EstadoAssinatura.PENDENTE;
        String estadoAnterior = a.getEstado().name();
        LocalDateTime acessoAnterior = usuario.getDataExpiracao();

        LocalDateTime inicio;
        LocalDateTime fim;
        if (a.isCartao()) {
            if (primeiro && a.getOrigem() != OrigemAssinatura.REATIVACAO) {
                a.setInicioEm(aprovado);
                inicio = aprovado;
                fim = PrazosAssinatura.fimCiclo(aprovado, 1);
            } else if (cobranca.getInicioPeriodo() != null && cobranca.getFimPeriodo() != null) {
                inicio = cobranca.getInicioPeriodo();
                fim = cobranca.getFimPeriodo();
            } else {
                LocalDateTime ancora = a.getInicioEm() != null ? a.getInicioEm() : aprovado;
                inicio = PrazosAssinatura.inicioCiclo(ancora, cobranca.getSequencia());
                fim = PrazosAssinatura.fimCiclo(ancora, cobranca.getSequencia());
            }
        } else {
            // Pix: [max(aprovado, pago_ate atual), +DIAS_VIGENCIA_PIX). Pagar antes do vencimento soma os dias.
            LocalDateTime pagoAteAtual = assinaturaRepository.findFirstByUsuarioIdAndEstadoIn(a.getUsuarioId(),
                    EstadoAssinatura.VIGENTES).map(Assinatura::getPagoAte).orElse(null);
            pagoAteAtual = PrazosAssinatura.maior(pagoAteAtual, a.getPagoAte());
            inicio = PrazosAssinatura.maior(aprovado, pagoAteAtual);
            fim = inicio.plusDays(parametroService.buscarDiasVigenciaPix());
            if (a.getInicioEm() == null) {
                a.setInicioEm(inicio);
            }
        }

        cobranca.setEstado(EstadoCobranca.QUITADA);
        cobranca.setInicioPeriodo(inicio);
        cobranca.setFimPeriodo(fim);
        cobranca.setCheckoutUrl(null);
        cobranca.setCheckoutExpiraEm(null);
        cobrancaRepository.save(cobranca);

        PlanoAssinatura plano = ofertaRepository.findById(cobranca.getOfertaId()).map(PlanoOferta::getPlano)
                .orElse(PlanoAssinatura.PRO);
        concessaoService.conceder(a.getUsuarioId(), plano, OrigemConcessao.PAGAMENTO, cobranca.getId(),
                "PAGAMENTO:cobranca:" + cobranca.getId(), inicio, fim, null, null);
        concessaoService.revogarDaCobranca(cobranca.getId(), OrigemConcessao.TOLERANCIA, "Pagamento aprovado");

        String modeloEmail;
        AcaoHistoricoAssinatura acao;
        if (primeiro) {
            concessaoService.revogarTestesVigentes(a.getUsuarioId(), "Assinatura confirmada");
            assinaturaRepository.findFirstByUsuarioIdAndEstadoIn(a.getUsuarioId(), EstadoAssinatura.VIGENTES)
                    .filter(outra -> !outra.getId().equals(a.getId()))
                    .ifPresent(outra -> substituir(outra));
            a.setEstado(EstadoAssinatura.ATIVA);
            a.setCheckoutUrl(null);
            a.setCheckoutExpiraEm(null);
            modeloEmail = NotificacaoAssinaturaService.PAGAMENTO_CONFIRMADO;
            acao = AcaoHistoricoAssinatura.PAGAMENTO_APROVADO;
        } else if (a.getEstado() == EstadoAssinatura.EM_ATRASO) {
            a.setEstado(EstadoAssinatura.ATIVA);
            modeloEmail = NotificacaoAssinaturaService.REGULARIZADO;
            acao = AcaoHistoricoAssinatura.REGULARIZADA;
        } else {
            modeloEmail = NotificacaoAssinaturaService.RENOVADA;
            acao = AcaoHistoricoAssinatura.RENOVADA;
        }
        a.setPagoAte(PrazosAssinatura.maior(a.getPagoAte(), fim));
        a.setProximaCobrancaEm(a.getPagoAte());
        assinaturaRepository.saveAndFlush(a);

        historicoService.registrar(a.getUsuarioId(), acao, origem, h -> {
            h.setAssinaturaId(a.getId());
            h.setCobrancaId(cobranca.getId());
            h.setPagamentoId(pagamento.getId());
            h.setEstadoAnterior(estadoAnterior);
            h.setEstadoNovo(a.getEstado().name());
            h.setAcessoAteAnterior(acessoAnterior);
            h.setAcessoAteNovo(a.getPagoAte());
        });
        enfileirarEmail(a.getUsuarioId(), modeloEmail, "EMAIL:" + modeloEmail + ":cobranca:" + cobranca.getId(),
                r -> r.param("acessoAte", formatarFim(a.getPagoAte())));
        // Ponto único da nota fiscal: registrada na mesma transação que quita a cobrança (ARENA-110).
        notaFiscalService.registrarDevida(cobranca, pagamento, usuario, plano.name());
    }

    /** Troca ou reativação: a antiga vira ENCERRADA/SUBSTITUIDA e as concessões dela continuam valendo. */
    private void substituir(Assinatura antiga) {
        antiga.setEstado(EstadoAssinatura.ENCERRADA);
        antiga.setMotivoEncerramento(MotivoEncerramento.SUBSTITUIDA);
        antiga.setEncerradaEm(agora());
        assinaturaRepository.saveAndFlush(antiga);
        if (antiga.isCartao() && antiga.getContratoExterno() != null) {
            operacaoService.enfileirar(TipoOperacaoPendente.CANCELAR_PREAPPROVAL, "CANCELAR:assinatura:" + antiga.getId(),
                    OperacaoPendenteService.Refs.de().usuario(antiga.getUsuarioId()).assinatura(antiga.getId()));
        }
    }

    private void aplicarDevolvido(Pagamento pagamento, Cobranca cobranca, Assinatura a, PagamentoExterno p,
                                  OrigemHistorico origem) {
        List<AjustePagamento> ajustes = ajusteRepository.findByPagamentoIdOrderByIdAsc(pagamento.getId());
        List<AjustePagamento> nossos = ajustes.stream()
                .filter(x -> x.getTipo() != TipoAjustePagamento.ESTORNO_EXTERNO && x.getTipo() != TipoAjustePagamento.CONTESTACAO)
                .filter(x -> x.getEstado() == EstadoAjustePagamento.SOLICITADO || x.getEstado() == EstadoAjustePagamento.PROCESSANDO)
                .toList();
        if (!nossos.isEmpty()) {
            nossos.forEach(x -> confirmarDevolucaoNaTransacao(x, null, origem));
            return;
        }
        boolean jaConhecido = ajustes.stream().anyMatch(x -> x.getEstado() == EstadoAjustePagamento.CONFIRMADO);
        if (jaConhecido) {
            return;
        }
        // Estorno feito fora do Arena Match.
        AjustePagamento estorno = new AjustePagamento();
        estorno.setPagamentoId(pagamento.getId());
        estorno.setChaveOperacao(UUID.randomUUID());
        estorno.setTipo(TipoAjustePagamento.ESTORNO_EXTERNO);
        estorno.setEstado(EstadoAjustePagamento.CONFIRMADO);
        BigDecimal valor = p.valorDevolvido() != null && p.valorDevolvido().signum() > 0 ? p.valorDevolvido() : pagamento.getValor();
        estorno.setValor(valor);
        estorno.setMotivo("Estorno informado pelo gateway");
        estorno.setLiquidadoEm(agora());
        ajusteRepository.save(estorno);
        reverterCobranca(cobranca, "Estorno externo");
        notaFiscalService.registrarDevolucao(cobranca.getId());
        historicoService.registrar(a.getUsuarioId(), AcaoHistoricoAssinatura.ESTORNO_EXTERNO, origem, h -> {
            h.setAssinaturaId(a.getId());
            h.setCobrancaId(cobranca.getId());
            h.setPagamentoId(pagamento.getId());
        });
        operacaoService.enfileirar(TipoOperacaoPendente.ALERTAR_ADMIN, "ALERTA:ESTORNO:pagamento:" + pagamento.getId(),
                OperacaoPendenteService.Refs.de().usuario(a.getUsuarioId()).param("assunto", "Estorno externo no Arena Match")
                        .param("detalhe", "Pagamento " + pagamento.getPagamentoExterno() + " estornado fora do app."));
    }

    /** charged_back (concluída) revoga o período; in_mediation (aberta) só registra e alerta. */
    private void aplicarContestacao(Pagamento pagamento, Cobranca cobranca, Assinatura a, OrigemHistorico origem,
                                    boolean concluida) {
        List<AjustePagamento> contestacoes = ajusteRepository.findByPagamentoIdOrderByIdAsc(pagamento.getId()).stream()
                .filter(x -> x.getTipo() == TipoAjustePagamento.CONTESTACAO).toList();
        AjustePagamento contestacao = contestacoes.isEmpty() ? null : contestacoes.get(0);
        if (contestacao != null && (contestacao.getEstado() == EstadoAjustePagamento.CONFIRMADO || !concluida)) {
            return;
        }
        if (contestacao == null) {
            contestacao = new AjustePagamento();
            contestacao.setPagamentoId(pagamento.getId());
            contestacao.setChaveOperacao(UUID.randomUUID());
            contestacao.setTipo(TipoAjustePagamento.CONTESTACAO);
            contestacao.setValor(pagamento.getValor());
            contestacao.setMotivo("Contestacao no gateway");
        }
        contestacao.setEstado(concluida ? EstadoAjustePagamento.CONFIRMADO : EstadoAjustePagamento.SOLICITADO);
        if (concluida) {
            contestacao.setLiquidadoEm(agora());
            reverterCobranca(cobranca, "Contestacao concluida");
            notaFiscalService.registrarDevolucao(cobranca.getId());
        }
        ajusteRepository.save(contestacao);
        historicoService.registrar(a.getUsuarioId(), AcaoHistoricoAssinatura.CONTESTACAO, origem, h -> {
            h.setAssinaturaId(a.getId());
            h.setCobrancaId(cobranca.getId());
            h.setPagamentoId(pagamento.getId());
            h.setMotivo(concluida ? "Contestacao concluida" : "Contestacao aberta");
        });
        operacaoService.enfileirar(TipoOperacaoPendente.ALERTAR_ADMIN,
                "ALERTA:CONTESTACAO:" + (concluida ? "concluida" : "aberta") + ":pagamento:" + pagamento.getId(),
                OperacaoPendenteService.Refs.de().usuario(a.getUsuarioId()).param("assunto", "Contestacao no Arena Match")
                        .param("detalhe", "Pagamento " + pagamento.getPagamentoExterno() + " contestado ("
                                + (concluida ? "concluida" : "aberta") + ")."));
    }

    private void reverterCobranca(Cobranca cobranca, String motivo) {
        cobranca.setEstado(EstadoCobranca.REVERTIDA);
        cobrancaRepository.save(cobranca);
        concessaoService.revogarDaCobranca(cobranca.getId(), null, motivo);
    }

    // ================================================================== atraso, encerramento, expiração

    /** Falha da renovação: EM_ATRASO, tolerância até o fim do último dia e um único e-mail (chave por cobrança). */
    public void marcarEmAtraso(Assinatura a, Cobranca cobranca, OrigemHistorico origem) {
        LocalDateTime vencimento = cobranca.getInicioPeriodo() != null ? cobranca.getInicioPeriodo()
                : (a.getPagoAte() != null ? a.getPagoAte() : agora());
        LocalDateTime fimTolerancia = PrazosAssinatura.fimTolerancia(vencimento, parametroService.buscarDiasToleranciaPagamento());
        PlanoAssinatura plano = ofertaRepository.findById(cobranca.getOfertaId()).map(PlanoOferta::getPlano)
                .orElse(PlanoAssinatura.PRO);
        concessaoService.conceder(a.getUsuarioId(), plano, OrigemConcessao.TOLERANCIA, cobranca.getId(),
                "TOLERANCIA:cobranca:" + cobranca.getId(), PrazosAssinatura.maior(vencimento, a.getPagoAte()),
                fimTolerancia, null, null);
        if (a.getEstado() == EstadoAssinatura.ATIVA) {
            a.setEstado(EstadoAssinatura.EM_ATRASO);
            assinaturaRepository.save(a);
            historicoService.registrar(a.getUsuarioId(), AcaoHistoricoAssinatura.EM_ATRASO, origem, h -> {
                h.setAssinaturaId(a.getId());
                h.setCobrancaId(cobranca.getId());
                h.setEstadoAnterior(EstadoAssinatura.ATIVA.name());
                h.setEstadoNovo(EstadoAssinatura.EM_ATRASO.name());
                h.setAcessoAteNovo(fimTolerancia);
            });
        }
        enfileirarEmail(a.getUsuarioId(), a.isCartao() ? NotificacaoAssinaturaService.ATRASO_CARTAO
                        : NotificacaoAssinaturaService.ATRASO_PIX, "EMAIL:ATRASO:cobranca:" + cobranca.getId(),
                r -> r.param("toleranciaAte", formatarFim(fimTolerancia)));
    }

    public void encerrar(Assinatura a, MotivoEncerramento motivo, OrigemHistorico origem) {
        String anterior = a.getEstado().name();
        a.setEstado(EstadoAssinatura.ENCERRADA);
        a.setMotivoEncerramento(motivo);
        a.setEncerradaEm(agora());
        assinaturaRepository.save(a);
        historicoService.registrar(a.getUsuarioId(), AcaoHistoricoAssinatura.ENCERRADA, origem, h -> {
            h.setAssinaturaId(a.getId());
            h.setEstadoAnterior(anterior);
            h.setEstadoNovo(EstadoAssinatura.ENCERRADA.name());
            h.setMotivo(motivo.name());
        });
    }

    /** Checkout abandonado: a cobrança continua ABERTA para um pagamento tardio cair no lugar certo. */
    public void expirar(Assinatura a, OrigemHistorico origem) {
        a.setEstado(EstadoAssinatura.EXPIRADA);
        a.setMotivoEncerramento(MotivoEncerramento.CHECKOUT_EXPIRADO);
        a.setEncerradaEm(agora());
        a.setCheckoutUrl(null);
        assinaturaRepository.save(a);
        cobrancaRepository.findByAssinaturaIdOrderBySequenciaAsc(a.getId()).forEach(c -> {
            c.setCheckoutUrl(null);
            c.setCheckoutExpiraEm(null);
            cobrancaRepository.save(c);
        });
        historicoService.registrar(a.getUsuarioId(), AcaoHistoricoAssinatura.EXPIRADA, origem, h -> {
            h.setAssinaturaId(a.getId());
            h.setEstadoAnterior(EstadoAssinatura.PENDENTE.name());
            h.setEstadoNovo(EstadoAssinatura.EXPIRADA.name());
        });
    }

    /**
     * Gateway recusou criar o checkout, o Pix ou o contrato: nada foi criado lá, então não existe pagamento tardio
     * possível e a cobrança é cancelada junto (no checkout abandonado ela fica ABERTA, ver {@link #expirar}).
     */
    public void expirarRecusado(Assinatura a, OrigemHistorico origem) {
        expirar(a, origem);
        cobrancaRepository.findByAssinaturaIdAndEstadoOrderBySequenciaAsc(a.getId(), EstadoCobranca.ABERTA).forEach(c -> {
            c.setEstado(EstadoCobranca.CANCELADA);
            cobrancaRepository.save(c);
        });
    }

    public void cancelarCobrancasFuturas(Assinatura a) {
        cobrancaRepository.findByAssinaturaIdAndEstadoOrderBySequenciaAsc(a.getId(), EstadoCobranca.ABERTA).forEach(c -> {
            if (c.getSequencia() > 1 || a.getEstado() != EstadoAssinatura.PENDENTE) {
                c.setEstado(EstadoCobranca.CANCELADA);
                c.setCheckoutUrl(null);
                c.setCheckoutExpiraEm(null);
                cobrancaRepository.save(c);
            }
        });
    }

    // ================================================================== devoluções

    /** Ajuste SOLICITADO + operação DEVOLVER_PAGAMENTO. A soma das devoluções nunca passa do valor do pagamento. */
    public AjustePagamento solicitarDevolucao(Pagamento pagamento, TipoAjustePagamento tipo, BigDecimal valor, Long pedidoId,
                                              Long usuarioId, OrigemHistorico origem) {
        BigDecimal jaDevolvido = ajusteRepository.somarDevolucoes(pagamento.getId());
        BigDecimal restante = pagamento.getValor().subtract(jaDevolvido);
        BigDecimal aDevolver = valor.min(restante);
        if (aDevolver.signum() <= 0) {
            return null;
        }
        AjustePagamento ajuste = new AjustePagamento();
        ajuste.setPagamentoId(pagamento.getId());
        ajuste.setPedidoId(pedidoId);
        ajuste.setChaveOperacao(UUID.randomUUID());
        ajuste.setTipo(tipo);
        ajuste.setEstado(EstadoAjustePagamento.SOLICITADO);
        ajuste.setValor(aDevolver);
        ajuste = ajusteRepository.save(ajuste);
        AjustePagamento salvo = ajuste;
        operacaoService.enfileirar(TipoOperacaoPendente.DEVOLVER_PAGAMENTO, "DEVOLVER:ajuste:" + salvo.getId(),
                OperacaoPendenteService.Refs.de().usuario(usuarioId).ajuste(salvo.getId()).pedido(pedidoId));
        historicoService.registrar(usuarioId, tipo == TipoAjustePagamento.DEVOLUCAO_DUPLICIDADE
                ? AcaoHistoricoAssinatura.DUPLICIDADE : AcaoHistoricoAssinatura.DEVOLUCAO_SOLICITADA, origem, h -> {
                    h.setPagamentoId(pagamento.getId());
                    h.setCobrancaId(pagamento.getCobrancaId());
                    h.setPedidoId(pedidoId);
                    h.setMotivo(tipo.name() + " R$ " + salvo.getValor());
                });
        return salvo;
    }

    /** Executor de DEVOLVER_PAGAMENTO: chama o gateway fora da transação, com a mesma chave de idempotência. */
    public void executarDevolucao(Long ajusteId) {
        AjustePagamento ajuste = ajusteRepository.findById(ajusteId).orElseThrow();
        if (ajuste.getEstado() == EstadoAjustePagamento.CONFIRMADO || ajuste.getEstado() == EstadoAjustePagamento.REVERTIDO) {
            return;
        }
        Pagamento pagamento = pagamentoRepository.findById(ajuste.getPagamentoId()).orElseThrow();
        GatewayPagamento.Devolucao devolucao = gateway.devolver(pagamento.getPagamentoExterno(), ajuste.getValor(),
                ajuste.getChaveOperacao().toString());
        transactionTemplate.executeWithoutResult(s -> {
            Long usuarioId = usuarioDoPagamento(pagamento);
            Usuario usuario = travar(usuarioId);
            AjustePagamento atual = ajusteRepository.findById(ajusteId).orElseThrow();
            atual.setAjusteExterno(devolucao.id());
            if ("approved".equals(devolucao.status())) {
                confirmarDevolucaoNaTransacao(atual, devolucao.id(), OrigemHistorico.JOB);
            } else {
                atual.setEstado(EstadoAjustePagamento.PROCESSANDO);
                ajusteRepository.save(atual);
            }
            concessaoService.recalcularProjecao(usuario, OrigemHistorico.JOB);
        });
    }

    /** Devolução confirmada pelo gateway: pedido concluído, e-mail e cancelamento da nota (arrependimento). */
    void confirmarDevolucaoNaTransacao(AjustePagamento ajuste, String ajusteExterno, OrigemHistorico origem) {
        if (ajuste.getEstado() == EstadoAjustePagamento.CONFIRMADO) {
            return;
        }
        ajuste.setEstado(EstadoAjustePagamento.CONFIRMADO);
        ajuste.setLiquidadoEm(agora());
        if (ajusteExterno != null) {
            ajuste.setAjusteExterno(ajusteExterno);
        }
        ajusteRepository.save(ajuste);
        Pagamento pagamento = pagamentoRepository.findById(ajuste.getPagamentoId()).orElseThrow();
        Long usuarioId = usuarioDoPagamento(pagamento);
        if (ajuste.getTipo() == TipoAjustePagamento.DEVOLUCAO_ARREPENDIMENTO) {
            cobrancaRepository.findById(pagamento.getCobrancaId()).ifPresent(c -> {
                reverterCobranca(c, "Arrependimento");
                notaFiscalService.registrarDevolucao(c.getId());
            });
        }
        if (ajuste.getPedidoId() != null) {
            pedidoRepository.findById(ajuste.getPedidoId()).ifPresent(p -> {
                p.setEstado(EstadoPedidoCancelamento.CONCLUIDO);
                p.setConcluidoEm(agora());
                pedidoRepository.save(p);
            });
        }
        historicoService.registrar(usuarioId, AcaoHistoricoAssinatura.DEVOLUCAO_CONFIRMADA, origem, h -> {
            h.setPagamentoId(pagamento.getId());
            h.setCobrancaId(pagamento.getCobrancaId());
            h.setPedidoId(ajuste.getPedidoId());
            h.setMotivo(ajuste.getTipo().name() + " R$ " + ajuste.getValor());
        });
        enfileirarEmail(usuarioId, NotificacaoAssinaturaService.DEVOLUCAO_CONCLUIDA, "EMAIL:DEVOLUCAO:ajuste:" + ajuste.getId(),
                r -> r.param("valor", formatarValor(ajuste.getValor())));
    }

    /** Reconciliação dos ajustes SOLICITADO/PROCESSANDO: confere no gateway se a devolução já saiu. */
    public void reconciliarAjuste(Long ajusteId) {
        AjustePagamento ajuste = ajusteRepository.findById(ajusteId).orElseThrow();
        Pagamento pagamento = pagamentoRepository.findById(ajuste.getPagamentoId()).orElseThrow();
        List<GatewayPagamento.Devolucao> devolucoes = gateway.buscarDevolucoes(pagamento.getPagamentoExterno());
        Optional<GatewayPagamento.Devolucao> confirmada = devolucoes.stream()
                .filter(d -> "approved".equals(d.status()))
                .filter(d -> (ajuste.getAjusteExterno() != null && ajuste.getAjusteExterno().equals(d.id()))
                        || ajuste.getChaveOperacao().toString().equals(d.chaveIdempotencia()))
                .findFirst();
        confirmada.ifPresent(d -> transactionTemplate.executeWithoutResult(s -> {
            Usuario usuario = travar(usuarioDoPagamento(pagamento));
            confirmarDevolucaoNaTransacao(ajusteRepository.findById(ajusteId).orElseThrow(), d.id(), OrigemHistorico.RECONCILIACAO);
            concessaoService.recalcularProjecao(usuario, OrigemHistorico.RECONCILIACAO);
        }));
    }

    // ================================================================== outbox: contrato

    /** Executor de CANCELAR_PREAPPROVAL e EXPIRAR_CHECKOUT: consulta antes de repetir. */
    public void executarCancelamentoContrato(Long assinaturaId, Long pedidoId) {
        Assinatura a = assinaturaRepository.findById(assinaturaId).orElseThrow();
        String contratoId = a.getContratoExterno();
        if (contratoId == null) {
            contratoId = gateway.buscarContratoPorReferencia(a.getReferencia().toString()).map(Contrato::id).orElse(null);
        }
        if (contratoId != null) {
            boolean jaCancelado = gateway.buscarContrato(contratoId)
                    .map(c -> GatewayPagamento.STATUS_CONTRATO_CANCELADO.equals(c.status())).orElse(false);
            if (!jaCancelado) {
                gateway.cancelarContrato(contratoId);
            }
        }
        if (pedidoId != null) {
            transactionTemplate.executeWithoutResult(s -> pedidoRepository.findById(pedidoId)
                    .filter(p -> p.getEstado() == EstadoPedidoCancelamento.RECEBIDO
                            || p.getEstado() == EstadoPedidoCancelamento.PROCESSANDO)
                    .ifPresent(p -> {
                        p.setEstado(EstadoPedidoCancelamento.CONCLUIDO);
                        p.setConcluidoEm(agora());
                        pedidoRepository.save(p);
                    }));
        }
    }

    /** Executor de CONCILIAR_CRIACAO: depois de um timeout na criação, procura o contrato pela referência. */
    public void executarConciliacaoCriacao(Long assinaturaId) {
        Assinatura a = assinaturaRepository.findById(assinaturaId).orElseThrow();
        if (a.getEstado() != EstadoAssinatura.PENDENTE || a.getContratoExterno() != null) {
            return;
        }
        Optional<Contrato> contrato = gateway.buscarContratoPorReferencia(a.getReferencia().toString());
        transactionTemplate.executeWithoutResult(s -> {
            travar(a.getUsuarioId());
            Assinatura atual = assinaturaRepository.findById(assinaturaId).orElseThrow();
            if (atual.getEstado() != EstadoAssinatura.PENDENTE) {
                return;
            }
            if (contrato.isPresent()) {
                atual.setContratoExterno(contrato.get().id());
                atual.setCheckoutUrl(contrato.get().checkoutUrl());
                assinaturaRepository.save(atual);
            } else {
                expirar(atual, OrigemHistorico.RECONCILIACAO);
            }
        });
    }

    // ================================================================== apoio

    /** Conferências do pagamento (5.3, item 1). Qualquer divergência impede a concessão. */
    public static DivergenciaPagamento conferir(PagamentoExterno p, Cobranca cobranca, Assinatura a, String contaRecebedora) {
        if (contaRecebedora != null && !contaRecebedora.isBlank() && p.contaRecebedora() != null
                && !contaRecebedora.equals(p.contaRecebedora())) {
            return DivergenciaPagamento.CONTA;
        }
        // Pagamento de teste nunca libera acesso em produção. O contrário não se confere: as contas de teste do
        // Mercado Pago usam credenciais APP_USR e os pagamentos delas chegam com live_mode=true (sandbox,
        // 18/12/2026). No teste, quem garante a origem é a conta recebedora (a vendedora de teste), conferida acima.
        if (a.getAmbiente() == AmbientePagamento.PRODUCAO && !p.producao()) {
            return DivergenciaPagamento.AMBIENTE;
        }
        if (p.moeda() != null && !"BRL".equals(p.moeda())) {
            return DivergenciaPagamento.MOEDA;
        }
        if (p.valor() == null || p.valor().compareTo(cobranca.getValor()) != 0) {
            return DivergenciaPagamento.VALOR;
        }
        if (p.referencia() != null && !p.referencia().equals(cobranca.getReferencia().toString())
                && !p.referencia().equals(a.getReferencia().toString())) {
            return DivergenciaPagamento.REFERENCIA;
        }
        return null;
    }

    static EstadoPagamento estado(String status) {
        if (status == null) {
            return EstadoPagamento.PENDENTE;
        }
        return switch (status) {
            case GatewayPagamento.STATUS_PAGAMENTO_APROVADO, GatewayPagamento.STATUS_PAGAMENTO_DEVOLVIDO,
                 GatewayPagamento.STATUS_PAGAMENTO_CONTESTADO, GatewayPagamento.STATUS_PAGAMENTO_EM_MEDIACAO -> EstadoPagamento.APROVADO;
            case GatewayPagamento.STATUS_PAGAMENTO_RECUSADO -> EstadoPagamento.RECUSADO;
            case GatewayPagamento.STATUS_PAGAMENTO_CANCELADO -> EstadoPagamento.CANCELADO;
            default -> EstadoPagamento.PENDENTE;
        };
    }

    static MeioPagamento meio(String tipo) {
        if (tipo == null) {
            return MeioPagamento.OUTRO;
        }
        return switch (tipo) {
            case "credit_card" -> MeioPagamento.CARTAO_CREDITO;
            case "debit_card" -> MeioPagamento.CARTAO_DEBITO;
            case "account_money" -> MeioPagamento.SALDO_MP;
            case "bank_transfer", "pix" -> MeioPagamento.PIX;
            default -> MeioPagamento.OUTRO;
        };
    }

    private Assinatura localizarAssinatura(String contratoId, String referencia) {
        if (contratoId != null) {
            Optional<Assinatura> a = assinaturaRepository.findByContratoExterno(contratoId);
            if (a.isPresent()) {
                return a.get();
            }
        }
        UUID ref = uuid(referencia);
        return ref != null ? assinaturaRepository.findByReferencia(ref).orElse(null) : null;
    }

    PedidoCancelamento novoPedido(Assinatura a, TipoPedidoCancelamento tipo, CanalPedidoCancelamento canal) {
        PedidoCancelamento p = new PedidoCancelamento();
        p.setAssinaturaId(a.getId());
        p.setUsuarioId(a.getUsuarioId());
        p.setProtocolo(String.format("AM-%d-%06d", agora().getYear(), pedidoRepository.proximoNumeroProtocolo()));
        p.setTipo(tipo);
        p.setCanal(canal);
        p.setEstado(EstadoPedidoCancelamento.RECEBIDO);
        p.setRecebidoEm(agora());
        return p;
    }

    Usuario travar(Long usuarioId) {
        return usuarioRepository.travarPorId(usuarioId).orElseThrow();
    }

    private Long usuarioDoPagamento(Pagamento pagamento) {
        Cobranca c = cobrancaRepository.findById(pagamento.getCobrancaId()).orElseThrow();
        return assinaturaRepository.findById(c.getAssinaturaId()).orElseThrow().getUsuarioId();
    }

    void enfileirarEmail(Long usuarioId, String modelo, String chave,
                         java.util.function.UnaryOperator<OperacaoPendenteService.Refs> parametros) {
        operacaoService.enfileirar(TipoOperacaoPendente.ENVIAR_EMAIL, chave,
                parametros.apply(OperacaoPendenteService.Refs.de().usuario(usuarioId).param("modelo", modelo)));
    }

    static String formatarFim(LocalDateTime fimExclusivo) {
        return fimExclusivo == null ? "" : fimExclusivo.minusSeconds(1).format(DATA_BR);
    }

    static String formatarValor(BigDecimal valor) {
        return valor == null ? "" : String.format(new java.util.Locale("pt", "BR"), "%,.2f", valor);
    }

    private static UUID uuid(String texto) {
        if (texto == null) {
            return null;
        }
        try {
            return UUID.fromString(texto);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    private LocalDateTime agora() {
        return LocalDateTime.now(clock);
    }

    /** Estados de pedido que contam para o limite de 1 arrependimento a cada 12 meses. */
    static final EnumSet<EstadoPedidoCancelamento> PEDIDOS_QUE_CONTAM = EnumSet.of(EstadoPedidoCancelamento.RECEBIDO,
            EstadoPedidoCancelamento.PROCESSANDO, EstadoPedidoCancelamento.CONCLUIDO);
}
