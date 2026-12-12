package br.com.arenamatch.service;

import br.com.arenamatch.entity.Assinatura;
import br.com.arenamatch.entity.Cobranca;
import br.com.arenamatch.entity.PlanoOferta;
import br.com.arenamatch.entity.Usuario;
import br.com.arenamatch.enums.EstadoAssinatura;
import br.com.arenamatch.enums.EstadoCobranca;
import br.com.arenamatch.enums.ModalidadeAssinatura;
import br.com.arenamatch.enums.MotivoEncerramento;
import br.com.arenamatch.enums.OrigemConcessao;
import br.com.arenamatch.enums.OrigemHistorico;
import br.com.arenamatch.enums.PlanoAssinatura;
import br.com.arenamatch.enums.TipoOperacaoPendente;
import br.com.arenamatch.repository.AssinaturaRepository;
import br.com.arenamatch.repository.CobrancaRepository;
import br.com.arenamatch.repository.ConcessaoAcessoRepository;
import br.com.arenamatch.repository.PlanoOfertaRepository;
import br.com.arenamatch.repository.UsuarioRepository;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.EnumSet;
import java.util.List;
import java.util.function.Consumer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Passagem do tempo (ARENA-113/114/116). Cada assinatura é tratada na sua própria transação, com o usuário travado,
 * e toda ação é idempotente: rodar o job duas vezes dá o mesmo resultado.
 */
@Service
public class VigenciaAssinaturaService {

    private static final Logger LOG = LoggerFactory.getLogger(VigenciaAssinaturaService.class);

    private final AssinaturaRepository assinaturaRepository;
    private final CobrancaRepository cobrancaRepository;
    private final ConcessaoAcessoRepository concessaoRepository;
    private final PlanoOfertaRepository ofertaRepository;
    private final UsuarioRepository usuarioRepository;
    private final ProcessamentoPagamentoService processamento;
    private final ConcessaoAcessoService concessaoService;
    private final OperacaoPendenteService operacaoService;
    private final ParametroSistemaService parametroService;
    private final TransactionTemplate transactionTemplate;
    private final Clock clock;

    public VigenciaAssinaturaService(AssinaturaRepository assinaturaRepository, CobrancaRepository cobrancaRepository,
                                     ConcessaoAcessoRepository concessaoRepository, PlanoOfertaRepository ofertaRepository,
                                     UsuarioRepository usuarioRepository, ProcessamentoPagamentoService processamento,
                                     ConcessaoAcessoService concessaoService, OperacaoPendenteService operacaoService,
                                     ParametroSistemaService parametroService, TransactionTemplate transactionTemplate,
                                     Clock clock) {
        this.assinaturaRepository = assinaturaRepository;
        this.cobrancaRepository = cobrancaRepository;
        this.concessaoRepository = concessaoRepository;
        this.ofertaRepository = ofertaRepository;
        this.usuarioRepository = usuarioRepository;
        this.processamento = processamento;
        this.concessaoService = concessaoService;
        this.operacaoService = operacaoService;
        this.parametroService = parametroService;
        this.transactionTemplate = transactionTemplate;
        this.clock = clock;
    }

    /** Executa todas as etapas; cada uma isolada para que a falha de uma não pare as outras. */
    public void executar() {
        etapa("checkouts vencidos", this::expirarCheckoutsVencidos);
        etapa("links Pix vencidos", this::limparLinksPixVencidos);
        etapa("fim de cancelamento", this::encerrarCancelamentosAgendados);
        etapa("fim do periodo pago", this::iniciarToleranciaDosVencidos);
        etapa("fim da tolerancia", this::encerrarInadimplentes);
        etapa("projecoes vencidas", this::recalcularProjecoesVencidas);
    }

    /** a) Contratação abandonada: EXPIRADA; o contrato pendente do cartão é cancelado pela fila. */
    void expirarCheckoutsVencidos() {
        for (Long id : assinaturaRepository.buscarIdsPendentesComCheckoutVencido(agora())) {
            porAssinatura(id, a -> {
                if (a.getEstado() != EstadoAssinatura.PENDENTE) {
                    return;
                }
                processamento.expirar(a, OrigemHistorico.JOB);
                if (a.isCartao() && a.getContratoExterno() != null) {
                    operacaoService.enfileirar(TipoOperacaoPendente.EXPIRAR_CHECKOUT, "EXPIRAR:assinatura:" + a.getId(),
                            OperacaoPendenteService.Refs.de().usuario(a.getUsuarioId()).assinatura(a.getId()));
                }
            });
        }
    }

    /** b) Link do próximo período (Pix) vencido: some da tela; o usuário gera outro na hora. */
    void limparLinksPixVencidos() {
        transactionTemplate.executeWithoutResult(s -> {
            for (Cobranca c : cobrancaRepository.findByEstadoAndCheckoutExpiraEmLessThanEqual(EstadoCobranca.ABERTA, agora())) {
                if (c.getSequencia() > 1) {
                    c.setCheckoutUrl(null);
                    c.setCheckoutExpiraEm(null);
                    cobrancaRepository.save(c);
                }
            }
        });
    }

    /** c) Cancelamento agendado que chegou ao fim do período pago: ENCERRADA e e-mail "seu PRO terminou". */
    void encerrarCancelamentosAgendados() {
        for (Long id : assinaturaRepository.buscarIdsComPeriodoVencido(EnumSet.of(EstadoAssinatura.CANCELAMENTO_AGENDADO), agora())) {
            porAssinatura(id, a -> {
                if (a.getEstado() != EstadoAssinatura.CANCELAMENTO_AGENDADO) {
                    return;
                }
                processamento.encerrar(a, MotivoEncerramento.CANCELAMENTO, OrigemHistorico.JOB);
                processamento.enfileirarEmail(a.getUsuarioId(), NotificacaoAssinaturaService.PRO_TERMINOU,
                        "EMAIL:PRO_TERMINOU:assinatura:" + a.getId(), r -> r);
            });
        }
    }

    /**
     * d) Período pago acabou sem confirmação do próximo pagamento. Pix: EM_ATRASO com tolerância e e-mail. Cartão: só a
     * tolerância (o Mercado Pago cobra no dia e o aviso pode atrasar); o EM_ATRASO vem quando a cobrança falhar.
     */
    void iniciarToleranciaDosVencidos() {
        for (Long id : assinaturaRepository.buscarIdsComPeriodoVencido(EnumSet.of(EstadoAssinatura.ATIVA), agora())) {
            porAssinatura(id, a -> {
                if (a.getEstado() != EstadoAssinatura.ATIVA || a.getPagoAte() == null || a.getPagoAte().isAfter(agora())) {
                    return;
                }
                Cobranca proxima = cobrancaRepository.findByAssinaturaIdAndEstadoOrderBySequenciaAsc(a.getId(), EstadoCobranca.ABERTA)
                        .stream().filter(c -> c.getSequencia() > 1).findFirst()
                        .orElseGet(() -> processamento.criarProximaCobranca(a));
                if (a.getModalidade() == ModalidadeAssinatura.PIX_MENSAL) {
                    processamento.marcarEmAtraso(a, proxima, OrigemHistorico.JOB);
                } else {
                    PlanoAssinatura plano = ofertaRepository.findById(proxima.getOfertaId()).map(PlanoOferta::getPlano)
                            .orElse(PlanoAssinatura.PRO);
                    concessaoService.conceder(a.getUsuarioId(), plano, OrigemConcessao.TOLERANCIA, proxima.getId(),
                            "TOLERANCIA:cobranca:" + proxima.getId(), a.getPagoAte(),
                            PrazosAssinatura.fimTolerancia(a.getPagoAte(), parametroService.buscarDiasToleranciaPagamento()),
                            null, null);
                }
            });
        }
    }

    /** e) Tolerância acabou sem pagamento: ENCERRADA por inadimplência, volta ao Básico (sem apagar dados). */
    void encerrarInadimplentes() {
        LocalDateTime agora = agora();
        for (Long id : assinaturaRepository.buscarIdsComPeriodoVencido(EnumSet.of(EstadoAssinatura.ATIVA, EstadoAssinatura.EM_ATRASO), agora)) {
            porAssinatura(id, a -> {
                if (a.getEstado() != EstadoAssinatura.EM_ATRASO && a.getEstado() != EstadoAssinatura.ATIVA) {
                    return;
                }
                boolean emTolerancia = !concessaoRepository.findByUsuarioIdAndOrigemAndRevogadaEmIsNullAndFimEmAfter(
                        a.getUsuarioId(), OrigemConcessao.TOLERANCIA, agora).isEmpty();
                boolean pagoVigente = concessaoService.temPagamentoVigente(a.getUsuarioId());
                boolean toleranciaJaDada = !concessaoRepository.findByUsuarioIdOrderByInicioEmDesc(a.getUsuarioId()).stream()
                        .filter(c -> c.getOrigem() == OrigemConcessao.TOLERANCIA)
                        .filter(c -> !c.getInicioEm().isBefore(a.getPagoAte().minusSeconds(1)))
                        .toList().isEmpty();
                if (emTolerancia || pagoVigente || !toleranciaJaDada) {
                    return;
                }
                cobrancaRepository.findByAssinaturaIdAndEstadoOrderBySequenciaAsc(a.getId(), EstadoCobranca.ABERTA).forEach(c -> {
                    c.setEstado(EstadoCobranca.VENCIDA);
                    c.setCheckoutUrl(null);
                    c.setCheckoutExpiraEm(null);
                    cobrancaRepository.save(c);
                });
                processamento.encerrar(a, MotivoEncerramento.INADIMPLENCIA, OrigemHistorico.JOB);
                if (a.isCartao() && a.getContratoExterno() != null) {
                    operacaoService.enfileirar(TipoOperacaoPendente.CANCELAR_PREAPPROVAL, "CANCELAR:assinatura:" + a.getId(),
                            OperacaoPendenteService.Refs.de().usuario(a.getUsuarioId()).assinatura(a.getId()));
                }
                processamento.enfileirarEmail(a.getUsuarioId(), NotificacaoAssinaturaService.DOWNGRADE_INADIMPLENCIA,
                        "EMAIL:DOWNGRADE:assinatura:" + a.getId(), r -> r);
            });
        }
    }

    /** f) Projeção vencida (teste ou período que acabou): recalcula plano/status a partir das concessões. */
    void recalcularProjecoesVencidas() {
        for (Long usuarioId : usuarioRepository.buscarIdsComProjecaoVencida(agora())) {
            try {
                transactionTemplate.executeWithoutResult(s -> {
                    Usuario u = usuarioRepository.travarPorId(usuarioId).orElseThrow();
                    concessaoService.recalcularProjecao(u, OrigemHistorico.JOB);
                });
            } catch (RuntimeException e) {
                LOG.warn("Falha ao recalcular a projecao do usuario {}: {}", usuarioId, e.getMessage());
            }
        }
    }

    /** Lembretes do Pix (D-5 e D-1, configurável em DIAS_AVISO_VENCIMENTO_PIX), uma vez por período. */
    public void enviarLembretesPix() {
        LocalDate hoje = LocalDate.now(clock);
        for (Integer dias : parametroService.buscarDiasAvisoVencimentoPix()) {
            LocalDateTime desde = hoje.plusDays(dias).atStartOfDay();
            LocalDateTime ate = desde.plusDays(1);
            List<Long> ids = assinaturaRepository.buscarIdsVencendoEntre(ModalidadeAssinatura.PIX_MENSAL,
                    EnumSet.of(EstadoAssinatura.ATIVA), desde, ate);
            for (Long id : ids) {
                porAssinatura(id, a -> processamento.enfileirarEmail(a.getUsuarioId(), NotificacaoAssinaturaService.LEMBRETE_PIX,
                        "EMAIL:LEMBRETE_PIX:assinatura:" + a.getId() + ":" + a.getPagoAte().toLocalDate() + ":D" + dias,
                        r -> r.param("vencimento", ProcessamentoPagamentoService.formatarFim(a.getPagoAte()))
                                .param("valor", ProcessamentoPagamentoService.formatarValor(
                                        ofertaRepository.findById(a.getOfertaId()).map(PlanoOferta::getValor).orElse(null)))));
            }
        }
    }

    // ================================================================== apoio

    private void porAssinatura(Long assinaturaId, Consumer<Assinatura> acao) {
        try {
            transactionTemplate.executeWithoutResult(s -> {
                Assinatura previa = assinaturaRepository.findById(assinaturaId).orElse(null);
                if (previa == null) {
                    return;
                }
                Usuario u = usuarioRepository.travarPorId(previa.getUsuarioId()).orElseThrow();
                Assinatura a = assinaturaRepository.findById(assinaturaId).orElseThrow();
                acao.accept(a);
                concessaoService.recalcularProjecao(u, OrigemHistorico.JOB);
            });
        } catch (RuntimeException e) {
            LOG.warn("Falha no job de vigencia para a assinatura {}: {}", assinaturaId, e.getMessage());
        }
    }

    private void etapa(String nome, Runnable r) {
        try {
            r.run();
        } catch (RuntimeException e) {
            LOG.error("Etapa '{}' do job de vigencia falhou: {}", nome, e.getMessage());
        }
    }

    private LocalDateTime agora() {
        return LocalDateTime.now(clock);
    }
}
