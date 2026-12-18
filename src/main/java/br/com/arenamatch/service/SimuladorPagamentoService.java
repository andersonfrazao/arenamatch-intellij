package br.com.arenamatch.service;

import br.com.arenamatch.config.PagamentoProperties;
import br.com.arenamatch.dto.AdminAssinaturaDetalheDTO;
import br.com.arenamatch.dto.SimulacaoPagamentoDTO;
import br.com.arenamatch.entity.Assinatura;
import br.com.arenamatch.entity.Cobranca;
import br.com.arenamatch.entity.ConcessaoAcesso;
import br.com.arenamatch.entity.Pagamento;
import br.com.arenamatch.entity.Usuario;
import br.com.arenamatch.enums.AmbientePagamento;
import br.com.arenamatch.enums.EstadoCobranca;
import br.com.arenamatch.enums.OrigemConcessao;
import br.com.arenamatch.enums.OrigemHistorico;
import br.com.arenamatch.integracao.pagamento.GatewayPagamento;
import br.com.arenamatch.integracao.pagamento.GatewayPagamentoSimulado;
import br.com.arenamatch.integracao.pagamento.GatewayPagamentoSimulado.EventoSimulado;
import br.com.arenamatch.repository.AssinaturaRepository;
import br.com.arenamatch.repository.CobrancaRepository;
import br.com.arenamatch.repository.ConcessaoAcessoRepository;
import br.com.arenamatch.repository.PagamentoRepository;
import br.com.arenamatch.repository.UsuarioRepository;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

/**
 * Simulador do Mercado Pago para desenvolvimento e homologação (dados mockados). Só existe com
 * arenamatch.pagamento.gateway=simulado; com o gateway real, todas as ações respondem 404.
 * Os eventos simulados entram na mesma fila dos webhooks e são processados na hora.
 */
@Service
public class SimuladorPagamentoService {

    private final ObjectProvider<GatewayPagamentoSimulado> simuladorProvider;
    private final AssinaturaRepository assinaturaRepository;
    private final CobrancaRepository cobrancaRepository;
    private final PagamentoRepository pagamentoRepository;
    private final ConcessaoAcessoRepository concessaoRepository;
    private final UsuarioRepository usuarioRepository;
    private final UsuarioAutenticadoService usuarioAutenticado;
    private final ContratacaoAssinaturaService contratacaoService;
    private final EventoGatewayService eventoGatewayService;
    private final ExecutorOperacoesPendentes executor;
    private final VigenciaAssinaturaService vigenciaService;
    private final ConcessaoAcessoService concessaoService;
    private final AdminAssinaturaService adminAssinaturaService;
    private final PagamentoProperties properties;
    private final TransactionTemplate transactionTemplate;
    private final Clock clock;

    public SimuladorPagamentoService(ObjectProvider<GatewayPagamentoSimulado> simuladorProvider,
                                     AssinaturaRepository assinaturaRepository, CobrancaRepository cobrancaRepository,
                                     PagamentoRepository pagamentoRepository, ConcessaoAcessoRepository concessaoRepository,
                                     UsuarioRepository usuarioRepository, UsuarioAutenticadoService usuarioAutenticado,
                                     ContratacaoAssinaturaService contratacaoService,
                                     EventoGatewayService eventoGatewayService, ExecutorOperacoesPendentes executor,
                                     VigenciaAssinaturaService vigenciaService, ConcessaoAcessoService concessaoService,
                                     AdminAssinaturaService adminAssinaturaService, PagamentoProperties properties,
                                     TransactionTemplate transactionTemplate, Clock clock) {
        this.simuladorProvider = simuladorProvider;
        this.assinaturaRepository = assinaturaRepository;
        this.cobrancaRepository = cobrancaRepository;
        this.pagamentoRepository = pagamentoRepository;
        this.concessaoRepository = concessaoRepository;
        this.usuarioRepository = usuarioRepository;
        this.usuarioAutenticado = usuarioAutenticado;
        this.contratacaoService = contratacaoService;
        this.eventoGatewayService = eventoGatewayService;
        this.executor = executor;
        this.vigenciaService = vigenciaService;
        this.concessaoService = concessaoService;
        this.adminAssinaturaService = adminAssinaturaService;
        this.properties = properties;
        this.transactionTemplate = transactionTemplate;
        this.clock = clock;
    }

    /** Dados da página "pagamento simulado" (valor e modalidade), só para o dono da referência. */
    public String descreverCheckout(String referencia) {
        exigirSimulador();
        Usuario u = usuarioAutenticado.exigirUsuario();
        Assinatura a = contratacaoService.localizarDoUsuario(referencia, u.getId());
        return a.getModalidade().name();
    }

    /** O comprador conclui o checkout simulado: APROVAR, RECUSAR ou PENDENTE. Devolve a URL de retorno. */
    public String concluirCheckout(String referencia, String acao) {
        GatewayPagamentoSimulado simulador = exigirSimulador();
        Usuario u = usuarioAutenticado.exigirUsuario();
        Assinatura a = contratacaoService.localizarDoUsuario(referencia, u.getId());
        String refGateway = a.isCartao() ? a.getReferencia().toString() : referenciaCobrancaAberta(a, referencia);
        GatewayPagamentoSimulado.Resultado resultado = switch (acao == null ? "" : acao) {
            case SimulacaoPagamentoDTO.APROVAR -> GatewayPagamentoSimulado.Resultado.APROVADO;
            case SimulacaoPagamentoDTO.RECUSAR -> GatewayPagamentoSimulado.Resultado.RECUSADO;
            case SimulacaoPagamentoDTO.PENDENTE -> GatewayPagamentoSimulado.Resultado.PENDENTE;
            default -> throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Ação do simulador inválida.");
        };
        try {
            processar(simulador.simularCheckout(refGateway, resultado));
        } catch (GatewayPagamento.RecusouException e) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "O simulador não conhece este pagamento (o estado do simulador se perde ao reiniciar o app). Gere um novo link.");
        }
        // Pix (ARENA-123): volta para a página do Pix, que mostra a confirmação. Cartão: página de retorno.
        return a.isCartao() ? "assinatura-retorno.xhtml?ref=" + a.getReferencia() : "pagamento-pix.xhtml?ref=" + refGateway;
    }

    /** Ações do admin sobre um usuário (renovação, estorno, contestação, cancelamento na conta, relógio). */
    public AdminAssinaturaDetalheDTO acaoAdmin(Long usuarioId, SimulacaoPagamentoDTO dto) {
        GatewayPagamentoSimulado simulador = exigirSimulador();
        usuarioAutenticado.exigirAdmin();
        String acao = dto == null || dto.getAcao() == null ? "" : dto.getAcao();
        try {
            switch (acao) {
                case SimulacaoPagamentoDTO.RENOVACAO_APROVADA, SimulacaoPagamentoDTO.RENOVACAO_RECUSADA ->
                        processar(simulador.simularRenovacao(contratoDe(usuarioId, dto.getAssinaturaId()),
                                SimulacaoPagamentoDTO.RENOVACAO_APROVADA.equals(acao)));
                case SimulacaoPagamentoDTO.CANCELAR_NA_CONTA ->
                        processar(simulador.simularCancelamentoNaConta(contratoDe(usuarioId, dto.getAssinaturaId())));
                case SimulacaoPagamentoDTO.ESTORNO -> processar(simulador.simularEstornoExterno(pagamentoDe(usuarioId, dto.getPagamentoId())));
                case SimulacaoPagamentoDTO.CONTESTACAO -> processar(simulador.simularContestacao(pagamentoDe(usuarioId, dto.getPagamentoId())));
                case "ANTECIPAR_VENCIMENTO" -> anteciparVencimento(usuarioId, dto.getAssinaturaId());
                case "GATEWAY_INDISPONIVEL" -> simulador.setIndisponivel(true);
                case "GATEWAY_DISPONIVEL" -> simulador.setIndisponivel(false);
                case "EXECUTAR_JOBS" -> executarJobs();
                default -> throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Ação do simulador inválida.");
            }
        } catch (GatewayPagamento.RecusouException e) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Simulador: " + e.getMessage());
        }
        return adminAssinaturaService.detalhe(usuarioId);
    }

    public boolean gatewayIndisponivel() {
        GatewayPagamentoSimulado s = simuladorProvider.getIfAvailable();
        return s != null && s.isIndisponivel();
    }

    /**
     * "Viagem no tempo" de homologação: encerra agora o período pago da assinatura vigente (concessões de pagamento
     * e tolerância, pago_ate) para ver renovação, atraso e inadimplência sem esperar um mês. Só no ambiente TESTE.
     */
    private void anteciparVencimento(Long usuarioId, Long assinaturaId) {
        if (simuladorProvider.getIfAvailable() == null || simuladorProvider.getObject().ambiente() != AmbientePagamento.TESTE) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        transactionTemplate.executeWithoutResult(s -> {
            Usuario u = usuarioRepository.travarPorId(usuarioId).orElseThrow();
            Assinatura a = assinaturaDe(usuarioId, assinaturaId);
            LocalDateTime agora = LocalDateTime.now(clock).minusMinutes(1);
            if (a.getPagoAte() == null || !a.getPagoAte().isAfter(agora)) {
                // Já vencida: antecipa o fim da tolerância.
                for (ConcessaoAcesso c : concessaoRepository.findByUsuarioIdAndOrigemAndRevogadaEmIsNullAndFimEmAfter(
                        usuarioId, OrigemConcessao.TOLERANCIA, agora)) {
                    c.setFimEm(agora);
                    if (!c.getInicioEm().isBefore(agora)) {
                        c.setInicioEm(agora.minusMinutes(1));
                    }
                    concessaoRepository.save(c);
                }
            } else {
                long deslocamentoSegundos = java.time.Duration.between(agora, a.getPagoAte()).getSeconds();
                for (ConcessaoAcesso c : concessaoRepository.findByUsuarioIdAndRevogadaEmIsNullOrderByInicioEmAsc(usuarioId)) {
                    if (c.getOrigem() == OrigemConcessao.TRIAL || !c.getFimEm().isAfter(agora)) {
                        continue;
                    }
                    c.setInicioEm(c.getInicioEm().minusSeconds(deslocamentoSegundos));
                    c.setFimEm(c.getFimEm().minusSeconds(deslocamentoSegundos));
                    concessaoRepository.save(c);
                }
                for (Cobranca c : cobrancaRepository.findByAssinaturaIdOrderBySequenciaAsc(a.getId())) {
                    if (c.getInicioPeriodo() != null) {
                        c.setInicioPeriodo(c.getInicioPeriodo().minusSeconds(deslocamentoSegundos));
                    }
                    if (c.getFimPeriodo() != null) {
                        c.setFimPeriodo(c.getFimPeriodo().minusSeconds(deslocamentoSegundos));
                    }
                    cobrancaRepository.save(c);
                }
                pagamentoRepository.findByCobrancaIdIn(cobrancaRepository.findByAssinaturaIdOrderBySequenciaAsc(a.getId())
                        .stream().map(Cobranca::getId).toList()).forEach(p -> {
                            if (p.getAprovadoEm() != null) {
                                p.setAprovadoEm(p.getAprovadoEm().minusSeconds(deslocamentoSegundos));
                                pagamentoRepository.save(p);
                            }
                        });
                if (a.getInicioEm() != null) {
                    a.setInicioEm(a.getInicioEm().minusSeconds(deslocamentoSegundos));
                }
                a.setPagoAte(agora);
                a.setProximaCobrancaEm(agora);
                assinaturaRepository.save(a);
            }
            concessaoService.recalcularProjecao(u, OrigemHistorico.ADMIN);
        });
        executarJobs();
    }

    private void executarJobs() {
        vigenciaService.executar();
        eventoGatewayService.processarPendentes();
        executor.executarLote();
    }

    private void processar(List<EventoSimulado> eventos) {
        for (EventoSimulado e : eventos) {
            eventoGatewayService.registrarInterno(e.topico(), e.recursoId());
        }
        eventoGatewayService.processarPendentes();
        executor.executarLote();
        // Uma devolução pedida no processamento (duplicidade, arrependimento) também sai na hora.
        eventoGatewayService.processarPendentes();
    }

    private String referenciaCobrancaAberta(Assinatura a, String referenciaInformada) {
        return cobrancaRepository.findByReferencia(java.util.UUID.fromString(referenciaInformada))
                .filter(c -> c.getAssinaturaId().equals(a.getId()))
                .or(() -> cobrancaRepository.findByAssinaturaIdAndEstadoOrderBySequenciaAsc(a.getId(), EstadoCobranca.ABERTA)
                        .stream().filter(c -> c.getCheckoutExterno() != null).reduce((x, y) -> y))
                .map(c -> c.getReferencia().toString())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.CONFLICT, "Não há pagamento Pix em aberto."));
    }

    private Assinatura assinaturaDe(Long usuarioId, Long assinaturaId) {
        if (assinaturaId != null) {
            return assinaturaRepository.findById(assinaturaId).filter(a -> a.getUsuarioId().equals(usuarioId))
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Assinatura não encontrada."));
        }
        return assinaturaRepository.findFirstByUsuarioIdAndEstadoIn(usuarioId, br.com.arenamatch.enums.EstadoAssinatura.VIGENTES)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.CONFLICT, "O usuário não tem assinatura vigente."));
    }

    private String contratoDe(Long usuarioId, Long assinaturaId) {
        Assinatura a = assinaturaDe(usuarioId, assinaturaId);
        if (a.getContratoExterno() == null) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "A assinatura não tem contrato no cartão.");
        }
        return a.getContratoExterno();
    }

    private String pagamentoDe(Long usuarioId, Long pagamentoId) {
        if (pagamentoId == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Informe o pagamento.");
        }
        Pagamento p = pagamentoRepository.findById(pagamentoId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Pagamento não encontrado."));
        Long dono = cobrancaRepository.findById(p.getCobrancaId())
                .flatMap(c -> assinaturaRepository.findById(c.getAssinaturaId())).map(Assinatura::getUsuarioId).orElse(null);
        if (!usuarioId.equals(dono)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Pagamento não encontrado.");
        }
        return p.getPagamentoExterno();
    }

    private GatewayPagamentoSimulado exigirSimulador() {
        GatewayPagamentoSimulado s = simuladorProvider.getIfAvailable();
        if (s == null || !properties.isGatewaySimulado()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        return s;
    }
}
