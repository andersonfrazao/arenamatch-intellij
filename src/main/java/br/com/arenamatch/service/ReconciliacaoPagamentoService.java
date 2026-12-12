package br.com.arenamatch.service;

import br.com.arenamatch.entity.AjustePagamento;
import br.com.arenamatch.entity.Assinatura;
import br.com.arenamatch.enums.EstadoAjustePagamento;
import br.com.arenamatch.enums.EstadoAssinatura;
import br.com.arenamatch.enums.OrigemHistorico;
import br.com.arenamatch.enums.TipoAjustePagamento;
import br.com.arenamatch.integracao.pagamento.GatewayPagamento;
import br.com.arenamatch.repository.AjustePagamentoRepository;
import br.com.arenamatch.repository.AssinaturaRepository;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.EnumSet;
import java.util.concurrent.atomic.AtomicReference;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * Reconciliação (ARENA-113, seção 5.10): o webhook pode se perder, então o estado do gateway é conferido sozinho.
 * Rápida: contratações pendentes, assinaturas em atraso e devoluções em andamento. Diária: pagamentos alterados nas
 * últimas 72 h e todas as assinaturas vigentes.
 */
@Service
public class ReconciliacaoPagamentoService {

    private static final Logger LOG = LoggerFactory.getLogger(ReconciliacaoPagamentoService.class);
    private static final int HORAS_JANELA = 72;

    private final GatewayPagamento gateway;
    private final AssinaturaRepository assinaturaRepository;
    private final AjustePagamentoRepository ajusteRepository;
    private final ProcessamentoPagamentoService processamento;
    private final ParametroSistemaService parametroService;
    private final Clock clock;
    private final AtomicReference<LocalDateTime> ultimaRapida = new AtomicReference<>();

    public ReconciliacaoPagamentoService(GatewayPagamento gateway, AssinaturaRepository assinaturaRepository,
                                         AjustePagamentoRepository ajusteRepository,
                                         ProcessamentoPagamentoService processamento,
                                         ParametroSistemaService parametroService, Clock clock) {
        this.gateway = gateway;
        this.assinaturaRepository = assinaturaRepository;
        this.ajusteRepository = ajusteRepository;
        this.processamento = processamento;
        this.parametroService = parametroService;
        this.clock = clock;
    }

    /** Chamado a cada minuto; só roda de fato a cada MINUTOS_RECONCILIACAO. */
    public void talvezReconciliarRapido() {
        LocalDateTime agora = LocalDateTime.now(clock);
        LocalDateTime ultima = ultimaRapida.get();
        if (ultima != null && ultima.plusMinutes(parametroService.buscarMinutosReconciliacao()).isAfter(agora)) {
            return;
        }
        ultimaRapida.set(agora);
        reconciliarRapido();
    }

    public void reconciliarRapido() {
        LocalDateTime limite = LocalDateTime.now(clock).minusHours(HORAS_JANELA);
        for (Assinatura a : assinaturaRepository.findByEstadoIn(EnumSet.of(EstadoAssinatura.PENDENTE, EstadoAssinatura.EM_ATRASO))) {
            if (a.getEstado() == EstadoAssinatura.PENDENTE && a.getCriadoEm() != null && a.getCriadoEm().isBefore(limite)) {
                continue;
            }
            sincronizar(a.getId());
        }
        for (AjustePagamento ajuste : ajusteRepository.findByEstadoIn(EnumSet.of(EstadoAjustePagamento.SOLICITADO,
                EstadoAjustePagamento.PROCESSANDO))) {
            if (ajuste.getTipo() == TipoAjustePagamento.CONTESTACAO || ajuste.getTipo() == TipoAjustePagamento.ESTORNO_EXTERNO) {
                continue;
            }
            try {
                processamento.reconciliarAjuste(ajuste.getId());
            } catch (RuntimeException e) {
                LOG.info("Reconciliacao do ajuste {} falhou: {}", ajuste.getId(), e.getMessage());
            }
        }
    }

    public void reconciliarDiario() {
        LocalDateTime desde = LocalDateTime.now(clock).minusHours(HORAS_JANELA);
        try {
            for (GatewayPagamento.PagamentoExterno p : gateway.buscarPagamentosAlterados(desde)) {
                try {
                    processamento.aplicarPagamento(p, OrigemHistorico.RECONCILIACAO);
                } catch (RuntimeException e) {
                    LOG.info("Reconciliacao do pagamento falhou: {}", e.getMessage());
                }
            }
        } catch (RuntimeException e) {
            LOG.warn("Busca de pagamentos alterados falhou: {}", e.getMessage());
        }
        for (Assinatura a : assinaturaRepository.findByEstadoIn(EstadoAssinatura.VIGENTES)) {
            sincronizar(a.getId());
        }
        reconciliarRapido();
    }

    /** Admin "Reconciliar agora" de um usuário. */
    public void reconciliarUsuario(Long usuarioId) {
        assinaturaRepository.findByUsuarioIdOrderByIdDesc(usuarioId).stream()
                .filter(a -> a.getEstado() == EstadoAssinatura.PENDENTE || a.getEstado().isVigente())
                .forEach(a -> processamento.sincronizarAssinatura(a.getId(), OrigemHistorico.ADMIN));
    }

    private void sincronizar(Long assinaturaId) {
        try {
            processamento.sincronizarAssinatura(assinaturaId, OrigemHistorico.RECONCILIACAO);
        } catch (RuntimeException e) {
            LOG.info("Reconciliacao da assinatura {} falhou: {}", assinaturaId, e.getMessage());
        }
    }
}
