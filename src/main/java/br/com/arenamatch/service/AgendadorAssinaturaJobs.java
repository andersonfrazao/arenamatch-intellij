package br.com.arenamatch.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Todos os jobs da cobrança e da nota fiscal num lugar só (ARENA-112/113/116/110). Desligável com
 * arenamatch.pagamento.jobs-habilitados=false (testes, ferramentas). Cada job é seguro com mais de uma instância.
 */
@Component
@ConditionalOnProperty(name = "arenamatch.pagamento.jobs-habilitados", havingValue = "true", matchIfMissing = true)
public class AgendadorAssinaturaJobs {

    private static final Logger LOG = LoggerFactory.getLogger(AgendadorAssinaturaJobs.class);
    private static final String FUSO = "America/Sao_Paulo";

    private final EventoGatewayService eventoGatewayService;
    private final ExecutorOperacoesPendentes executor;
    private final VigenciaAssinaturaService vigenciaService;
    private final ReconciliacaoPagamentoService reconciliacaoService;
    private final NotaFiscalEmissaoService emissaoService;
    private final AdminNotaFiscalService adminNotaFiscalService;

    public AgendadorAssinaturaJobs(EventoGatewayService eventoGatewayService, ExecutorOperacoesPendentes executor,
                                   VigenciaAssinaturaService vigenciaService,
                                   ReconciliacaoPagamentoService reconciliacaoService,
                                   NotaFiscalEmissaoService emissaoService, AdminNotaFiscalService adminNotaFiscalService) {
        this.eventoGatewayService = eventoGatewayService;
        this.executor = executor;
        this.vigenciaService = vigenciaService;
        this.reconciliacaoService = reconciliacaoService;
        this.emissaoService = emissaoService;
        this.adminNotaFiscalService = adminNotaFiscalService;
    }

    @Scheduled(fixedDelay = 5_000, initialDelay = 20_000)
    public void eventosGateway() {
        rodar("eventos do gateway", eventoGatewayService::processarPendentes);
    }

    @Scheduled(fixedDelay = 10_000, initialDelay = 25_000)
    public void operacoesPendentes() {
        rodar("operacoes pendentes", executor::executarLote);
    }

    @Scheduled(fixedDelay = 60_000, initialDelay = 30_000)
    public void vigencia() {
        rodar("vigencia", vigenciaService::executar);
        rodar("reconciliacao rapida", reconciliacaoService::talvezReconciliarRapido);
    }

    @Scheduled(cron = "0 0 9 * * *", zone = FUSO)
    public void lembretesPix() {
        rodar("lembretes Pix", vigenciaService::enviarLembretesPix);
    }

    @Scheduled(cron = "0 0 3 * * *", zone = FUSO)
    public void reconciliacaoDiaria() {
        rodar("reconciliacao diaria", reconciliacaoService::reconciliarDiario);
    }

    @Scheduled(cron = "0 15 * * * *", zone = FUSO)
    public void filaNotasFiscais() {
        rodar("fila de notas fiscais", emissaoService::enfileirarPendentes);
    }

    @Scheduled(cron = "0 0 8 * * *", zone = FUSO)
    public void alertaNotasPendentes() {
        rodar("alerta de notas pendentes", adminNotaFiscalService::alertarPendentes);
    }

    private void rodar(String nome, Runnable job) {
        try {
            job.run();
        } catch (RuntimeException e) {
            LOG.error("Job '{}' falhou: {}", nome, e.getMessage());
        }
    }
}
