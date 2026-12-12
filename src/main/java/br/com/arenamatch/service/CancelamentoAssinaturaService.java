package br.com.arenamatch.service;

import br.com.arenamatch.dto.PreviaCancelamentoDTO;
import br.com.arenamatch.dto.ProtocoloDTO;
import br.com.arenamatch.entity.Assinatura;
import br.com.arenamatch.entity.Cobranca;
import br.com.arenamatch.entity.Pagamento;
import br.com.arenamatch.entity.PedidoCancelamento;
import br.com.arenamatch.entity.Usuario;
import br.com.arenamatch.enums.AcaoHistoricoAssinatura;
import br.com.arenamatch.enums.CanalPedidoCancelamento;
import br.com.arenamatch.enums.EstadoAssinatura;
import br.com.arenamatch.enums.EstadoCobranca;
import br.com.arenamatch.enums.EstadoPagamento;
import br.com.arenamatch.enums.EstadoPedidoCancelamento;
import br.com.arenamatch.enums.MotivoEncerramento;
import br.com.arenamatch.enums.OrigemAssinatura;
import br.com.arenamatch.enums.OrigemConcessao;
import br.com.arenamatch.enums.OrigemHistorico;
import br.com.arenamatch.enums.TipoAjustePagamento;
import br.com.arenamatch.enums.TipoOperacaoPendente;
import br.com.arenamatch.enums.TipoPedidoCancelamento;
import br.com.arenamatch.repository.AjustePagamentoRepository;
import br.com.arenamatch.repository.AssinaturaRepository;
import br.com.arenamatch.repository.CobrancaRepository;
import br.com.arenamatch.repository.PagamentoRepository;
import br.com.arenamatch.repository.PedidoCancelamentoRepository;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.Optional;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * Cancelamento, arrependimento e reativação (ARENA-114). Tudo pelo usuário do JWT, com o usuário travado.
 * Cancelar mantém o acesso até o fim do período pago; o arrependimento (7 dias, uma vez a cada 12 meses, só na
 * primeira contratação) devolve o valor e encerra o acesso na hora.
 */
@Service
public class CancelamentoAssinaturaService {

    private final AssinaturaRepository assinaturaRepository;
    private final CobrancaRepository cobrancaRepository;
    private final PagamentoRepository pagamentoRepository;
    private final AjustePagamentoRepository ajusteRepository;
    private final PedidoCancelamentoRepository pedidoRepository;
    private final UsuarioAutenticadoService usuarioAutenticado;
    private final ProcessamentoPagamentoService processamento;
    private final ConcessaoAcessoService concessaoService;
    private final HistoricoAssinaturaService historicoService;
    private final OperacaoPendenteService operacaoService;
    private final ParametroSistemaService parametroService;
    private final Clock clock;

    public CancelamentoAssinaturaService(AssinaturaRepository assinaturaRepository, CobrancaRepository cobrancaRepository,
                                         PagamentoRepository pagamentoRepository,
                                         AjustePagamentoRepository ajusteRepository,
                                         PedidoCancelamentoRepository pedidoRepository,
                                         UsuarioAutenticadoService usuarioAutenticado,
                                         ProcessamentoPagamentoService processamento,
                                         ConcessaoAcessoService concessaoService,
                                         HistoricoAssinaturaService historicoService,
                                         OperacaoPendenteService operacaoService,
                                         ParametroSistemaService parametroService, Clock clock) {
        this.assinaturaRepository = assinaturaRepository;
        this.cobrancaRepository = cobrancaRepository;
        this.pagamentoRepository = pagamentoRepository;
        this.ajusteRepository = ajusteRepository;
        this.pedidoRepository = pedidoRepository;
        this.usuarioAutenticado = usuarioAutenticado;
        this.processamento = processamento;
        this.concessaoService = concessaoService;
        this.historicoService = historicoService;
        this.operacaoService = operacaoService;
        this.parametroService = parametroService;
        this.clock = clock;
    }

    /** Resultado da regra do arrependimento (também usado pela tela "Minha assinatura"). */
    public record Arrependimento(boolean elegivel, Pagamento pagamento, Cobranca cobranca, LocalDateTime prazo,
                                 String motivo) {
        static Arrependimento nao(String motivo) {
            return new Arrependimento(false, null, null, null, motivo);
        }
    }

    // ================================================================== prévia e cancelamento comum

    @Transactional(readOnly = true)
    public PreviaCancelamentoDTO previa() {
        Usuario usuario = usuarioAutenticado.exigirUsuario();
        Assinatura a = vigenteCancelavel(usuario.getId());
        Arrependimento arr = avaliarArrependimento(a);
        PreviaCancelamentoDTO dto = new PreviaCancelamentoDTO();
        dto.setModalidade(a.getModalidade());
        dto.setAcessoAte(a.getPagoAte());
        dto.setEncerraAgora(a.getEstado() == EstadoAssinatura.EM_ATRASO);
        dto.setPodeArrepender(arr.elegivel());
        dto.setPrazoArrependimento(arr.prazo());
        dto.setValorDevolver(arr.elegivel() ? valorDevolvivel(arr.pagamento()) : null);
        dto.setMotivoSemArrependimento(arr.elegivel() ? null : arr.motivo());
        return dto;
    }

    @Transactional
    public ProtocoloDTO cancelar(String motivoUsuario) {
        Usuario sessao = usuarioAutenticado.exigirUsuario();
        Usuario usuario = processamento.travar(sessao.getId());
        Assinatura a = assinaturaRepository.findFirstByUsuarioIdAndEstadoIn(usuario.getId(), EstadoAssinatura.VIGENTES)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.CONFLICT, "Você não tem assinatura ativa para cancelar."));
        if (a.getEstado() == EstadoAssinatura.CANCELAMENTO_AGENDADO) {
            // Idempotente: segundo clique devolve o mesmo protocolo.
            return pedidoRepository.findFirstByAssinaturaIdAndTipoAndEstadoNot(a.getId(), TipoPedidoCancelamento.FIM_RENOVACAO,
                    EstadoPedidoCancelamento.REVERTIDO).map(this::protocolo)
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.CONFLICT, "O cancelamento já foi solicitado."));
        }
        String estadoAnterior = a.getEstado().name();
        PedidoCancelamento pedido = processamento.novoPedido(a, TipoPedidoCancelamento.FIM_RENOVACAO, CanalPedidoCancelamento.APP);
        pedido.setAcessoAte(a.getPagoAte());
        pedido.setMotivoUsuario(limitar(motivoUsuario));
        boolean temContrato = a.isCartao() && a.getContratoExterno() != null;
        if (!temContrato) {
            // Pix: não há nada para cancelar no gateway, o pedido já nasce concluído.
            pedido.setEstado(EstadoPedidoCancelamento.CONCLUIDO);
            pedido.setConcluidoEm(agora());
        }
        PedidoCancelamento salvo = pedidoRepository.save(pedido);

        if (a.getEstado() == EstadoAssinatura.EM_ATRASO) {
            // Em atraso não há período pago à frente: encerra e a tolerância some.
            processamento.cancelarCobrancasFuturas(a);
            cobrancaRepository.findByAssinaturaIdAndEstadoOrderBySequenciaAsc(a.getId(), EstadoCobranca.ABERTA).forEach(c -> {
                c.setEstado(EstadoCobranca.CANCELADA);
                cobrancaRepository.save(c);
                concessaoService.revogarDaCobranca(c.getId(), OrigemConcessao.TOLERANCIA, "Cancelado em atraso");
            });
            processamento.encerrar(a, MotivoEncerramento.CANCELAMENTO, OrigemHistorico.USUARIO);
        } else {
            a.setEstado(EstadoAssinatura.CANCELAMENTO_AGENDADO);
            a.setCancelamentoSolicitadoEm(agora());
            processamento.cancelarCobrancasFuturas(a);
            assinaturaRepository.save(a);
        }
        if (temContrato) {
            operacaoService.enfileirar(TipoOperacaoPendente.CANCELAR_PREAPPROVAL, "CANCELAR:assinatura:" + a.getId(),
                    OperacaoPendenteService.Refs.de().usuario(usuario.getId()).assinatura(a.getId()).pedido(salvo.getId()));
        }
        historicoService.registrar(usuario.getId(), AcaoHistoricoAssinatura.CANCELAMENTO_SOLICITADO, OrigemHistorico.USUARIO, h -> {
            h.setAssinaturaId(a.getId());
            h.setPedidoId(salvo.getId());
            h.setEstadoAnterior(estadoAnterior);
            h.setEstadoNovo(a.getEstado().name());
            h.setAcessoAteNovo(a.getPagoAte());
            h.setMotivo(salvo.getMotivoUsuario());
        });
        processamento.enfileirarEmail(usuario.getId(), NotificacaoAssinaturaService.CANCELAMENTO_RECEBIDO,
                "EMAIL:CANCELAMENTO:pedido:" + salvo.getId(), r -> r.param("protocolo", salvo.getProtocolo())
                        .param("acessoAte", ProcessamentoPagamentoService.formatarFim(salvo.getAcessoAte())));
        concessaoService.recalcularProjecao(usuario, OrigemHistorico.USUARIO);
        return protocolo(salvo);
    }

    // ================================================================== arrependimento

    @Transactional
    public ProtocoloDTO arrepender(String motivoUsuario) {
        Usuario sessao = usuarioAutenticado.exigirUsuario();
        Usuario usuario = processamento.travar(sessao.getId());
        Optional<PedidoCancelamento> existente = pedidoRepository.findByUsuarioIdOrderByRecebidoEmDesc(usuario.getId()).stream()
                .filter(p -> p.getTipo() == TipoPedidoCancelamento.ARREPENDIMENTO)
                .filter(p -> p.getEstado() == EstadoPedidoCancelamento.RECEBIDO || p.getEstado() == EstadoPedidoCancelamento.PROCESSANDO)
                .findFirst();
        if (existente.isPresent()) {
            return protocolo(existente.get());
        }
        Assinatura a = assinaturaRepository.findFirstByUsuarioIdAndEstadoIn(usuario.getId(), EstadoAssinatura.VIGENTES)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.CONFLICT, "Você não tem assinatura ativa."));
        Arrependimento arr = avaliarArrependimento(a);
        if (!arr.elegivel()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, arr.motivo());
        }
        BigDecimal valor = valorDevolvivel(arr.pagamento());
        String estadoAnterior = a.getEstado().name();

        PedidoCancelamento pedido = processamento.novoPedido(a, TipoPedidoCancelamento.ARREPENDIMENTO, CanalPedidoCancelamento.APP);
        pedido.setCobrancaId(arr.cobranca().getId());
        pedido.setValorDevolver(valor);
        pedido.setAcessoAte(agora());
        pedido.setEstado(EstadoPedidoCancelamento.PROCESSANDO);
        pedido.setMotivoUsuario(limitar(motivoUsuario));
        PedidoCancelamento salvo = pedidoRepository.save(pedido);

        // Pedido de fim de renovação aberto (cancelou e depois se arrependeu) é absorvido pelo arrependimento.
        pedidoRepository.findFirstByAssinaturaIdAndTipoAndEstadoNot(a.getId(), TipoPedidoCancelamento.FIM_RENOVACAO,
                EstadoPedidoCancelamento.REVERTIDO).ifPresent(p -> {
                    if (p.getEstado() != EstadoPedidoCancelamento.CONCLUIDO) {
                        p.setEstado(EstadoPedidoCancelamento.CONCLUIDO);
                        p.setConcluidoEm(agora());
                        pedidoRepository.save(p);
                    }
                });

        a.setEstado(EstadoAssinatura.DESFEITA);
        a.setMotivoEncerramento(MotivoEncerramento.ARREPENDIMENTO);
        a.setEncerradaEm(agora());
        a.setCancelamentoSolicitadoEm(agora());
        processamento.cancelarCobrancasFuturas(a);
        assinaturaRepository.save(a);
        concessaoService.revogarDaCobranca(arr.cobranca().getId(), null, "Arrependimento");

        processamento.solicitarDevolucao(arr.pagamento(), TipoAjustePagamento.DEVOLUCAO_ARREPENDIMENTO, valor, salvo.getId(),
                usuario.getId(), OrigemHistorico.USUARIO);
        if (a.isCartao() && a.getContratoExterno() != null) {
            operacaoService.enfileirar(TipoOperacaoPendente.CANCELAR_PREAPPROVAL, "CANCELAR:assinatura:" + a.getId(),
                    OperacaoPendenteService.Refs.de().usuario(usuario.getId()).assinatura(a.getId()));
        }
        historicoService.registrar(usuario.getId(), AcaoHistoricoAssinatura.ARREPENDIMENTO, OrigemHistorico.USUARIO, h -> {
            h.setAssinaturaId(a.getId());
            h.setPedidoId(salvo.getId());
            h.setCobrancaId(arr.cobranca().getId());
            h.setEstadoAnterior(estadoAnterior);
            h.setEstadoNovo(EstadoAssinatura.DESFEITA.name());
            h.setMotivo("Devolver R$ " + valor);
        });
        processamento.enfileirarEmail(usuario.getId(), NotificacaoAssinaturaService.ARREPENDIMENTO_RECEBIDO,
                "EMAIL:ARREPENDIMENTO:pedido:" + salvo.getId(), r -> r.param("protocolo", salvo.getProtocolo())
                        .param("valor", ProcessamentoPagamentoService.formatarValor(valor)));
        concessaoService.recalcularProjecao(usuario, OrigemHistorico.USUARIO);
        return protocolo(salvo);
    }

    /**
     * Regra do arrependimento: primeira cobrança de uma contratação nova (não reativação), paga e aprovada há menos
     * de DIAS_ARREPENDIMENTO dias (até 23:59:59 do último dia), sem outro arrependimento nos últimos
     * MESES_INTERVALO_ARREPENDIMENTO meses e sem devolução já feita.
     */
    public Arrependimento avaliarArrependimento(Assinatura a) {
        if (a == null || !(a.getEstado() == EstadoAssinatura.ATIVA || a.getEstado() == EstadoAssinatura.CANCELAMENTO_AGENDADO)) {
            return Arrependimento.nao("Não há assinatura ativa.");
        }
        if (a.getOrigem() == OrigemAssinatura.REATIVACAO) {
            return Arrependimento.nao("O direito de arrependimento vale só para a primeira contratação.");
        }
        Cobranca primeira = cobrancaRepository.findByAssinaturaIdAndSequencia(a.getId(), 1).orElse(null);
        if (primeira == null || primeira.getEstado() != EstadoCobranca.QUITADA) {
            return Arrependimento.nao("O primeiro pagamento ainda não foi confirmado.");
        }
        boolean renovou = cobrancaRepository.findByAssinaturaIdOrderBySequenciaAsc(a.getId()).stream()
                .anyMatch(c -> c.getSequencia() > 1 && c.getEstado() == EstadoCobranca.QUITADA);
        if (renovou) {
            return Arrependimento.nao("O prazo de arrependimento já passou.");
        }
        Pagamento pagamento = pagamentoRepository.findFirstByCobrancaIdAndEstadoAndDivergenciaIsNullOrderByIdAsc(
                primeira.getId(), EstadoPagamento.APROVADO).orElse(null);
        if (pagamento == null || pagamento.getAprovadoEm() == null) {
            return Arrependimento.nao("O primeiro pagamento ainda não foi confirmado.");
        }
        LocalDateTime prazo = PrazosAssinatura.fimArrependimento(pagamento.getAprovadoEm(),
                parametroService.buscarDiasArrependimento());
        if (!agora().isBefore(prazo)) {
            return new Arrependimento(false, pagamento, primeira, prazo, "O prazo de arrependimento já passou.");
        }
        if (valorDevolvivel(pagamento).signum() <= 0) {
            return new Arrependimento(false, pagamento, primeira, prazo, "Este pagamento já foi devolvido.");
        }
        LocalDateTime janela = agora().minusMonths(parametroService.buscarMesesIntervaloArrependimento());
        boolean usouRecente = pedidoRepository.existsByUsuarioIdAndTipoAndEstadoInAndRecebidoEmAfter(a.getUsuarioId(),
                TipoPedidoCancelamento.ARREPENDIMENTO, ProcessamentoPagamentoService.PEDIDOS_QUE_CONTAM, janela);
        if (usouRecente) {
            return new Arrependimento(false, pagamento, primeira, prazo,
                    "O direito de arrependimento já foi usado nos últimos 12 meses.");
        }
        return new Arrependimento(true, pagamento, primeira, prazo, null);
    }

    private BigDecimal valorDevolvivel(Pagamento pagamento) {
        return pagamento.getValor().subtract(ajusteRepository.somarDevolucoes(pagamento.getId()));
    }

    // ================================================================== reativação

    /**
     * Reativar antes do fim do período. Pix: volta a ATIVA na hora (não há contrato). Cartão: o contrato antigo já foi
     * cancelado, então é preciso autorizar um novo, que começa em pago_ate (fluxo da contratação, origem REATIVACAO).
     */
    @Transactional
    public ProtocoloDTO reativarPix() {
        Usuario sessao = usuarioAutenticado.exigirUsuario();
        Usuario usuario = processamento.travar(sessao.getId());
        Assinatura a = assinaturaRepository.findFirstByUsuarioIdAndEstado(usuario.getId(), EstadoAssinatura.CANCELAMENTO_AGENDADO)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.CONFLICT, "Não há cancelamento para desfazer."));
        if (a.isCartao()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "No cartão, a reativação pede uma nova autorização no Mercado Pago.");
        }
        PedidoCancelamento pedido = pedidoRepository.findFirstByAssinaturaIdAndTipoAndEstadoNot(a.getId(),
                TipoPedidoCancelamento.FIM_RENOVACAO, EstadoPedidoCancelamento.REVERTIDO).orElse(null);
        if (pedido != null) {
            pedido.setEstado(EstadoPedidoCancelamento.REVERTIDO);
            pedidoRepository.save(pedido);
        }
        a.setEstado(EstadoAssinatura.ATIVA);
        a.setCancelamentoSolicitadoEm(null);
        assinaturaRepository.save(a);
        historicoService.registrar(usuario.getId(), AcaoHistoricoAssinatura.REATIVADA, OrigemHistorico.USUARIO, h -> {
            h.setAssinaturaId(a.getId());
            h.setEstadoAnterior(EstadoAssinatura.CANCELAMENTO_AGENDADO.name());
            h.setEstadoNovo(EstadoAssinatura.ATIVA.name());
        });
        processamento.enfileirarEmail(usuario.getId(), NotificacaoAssinaturaService.REATIVADA,
                "EMAIL:REATIVADA:assinatura:" + a.getId() + ":" + agora().toLocalDate(), r -> r);
        ProtocoloDTO dto = new ProtocoloDTO();
        dto.setAcessoAte(a.getPagoAte());
        dto.setProtocolo(pedido != null ? pedido.getProtocolo() : null);
        return dto;
    }

    // ================================================================== apoio

    private Assinatura vigenteCancelavel(Long usuarioId) {
        return assinaturaRepository.findFirstByUsuarioIdAndEstadoIn(usuarioId, EstadoAssinatura.VIGENTES)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.CONFLICT, "Você não tem assinatura ativa."));
    }

    private ProtocoloDTO protocolo(PedidoCancelamento p) {
        ProtocoloDTO dto = new ProtocoloDTO();
        dto.setProtocolo(p.getProtocolo());
        dto.setAcessoAte(p.getAcessoAte());
        dto.setValorDevolver(p.getValorDevolver());
        return dto;
    }

    private static String limitar(String texto) {
        if (texto == null || texto.isBlank()) {
            return null;
        }
        String t = texto.trim();
        return t.length() > 500 ? t.substring(0, 500) : t;
    }

    private LocalDateTime agora() {
        return LocalDateTime.now(clock);
    }
}
