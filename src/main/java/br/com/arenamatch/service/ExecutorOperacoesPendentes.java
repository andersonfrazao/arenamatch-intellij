package br.com.arenamatch.service;

import br.com.arenamatch.config.PagamentoProperties;
import br.com.arenamatch.entity.OperacaoPendente;
import br.com.arenamatch.entity.Usuario;
import br.com.arenamatch.integracao.nfse.EmissorNfse;
import br.com.arenamatch.integracao.pagamento.GatewayPagamento;
import br.com.arenamatch.repository.UsuarioRepository;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.util.HtmlUtils;

/**
 * Executa a fila operacao_pendente (outbox). Toda chamada externa e todo e-mail saem daqui, fora da transação de
 * negócio que os decidiu. Falha técnica volta para a fila com espera crescente; recusa de negócio é definitiva.
 */
@Service
public class ExecutorOperacoesPendentes {

    private static final Logger LOG = LoggerFactory.getLogger(ExecutorOperacoesPendentes.class);
    private static final int LOTE = 20;

    private final OperacaoPendenteService operacaoService;
    private final ProcessamentoPagamentoService processamento;
    private final NotaFiscalEmissaoService emissaoService;
    private final NotaFiscalEnvioService envioService;
    private final NotificacaoAssinaturaService notificacaoService;
    private final EmailService emailService;
    private final UsuarioRepository usuarioRepository;
    private final PagamentoProperties properties;

    public ExecutorOperacoesPendentes(OperacaoPendenteService operacaoService, ProcessamentoPagamentoService processamento,
                                      NotaFiscalEmissaoService emissaoService, NotaFiscalEnvioService envioService,
                                      NotificacaoAssinaturaService notificacaoService, EmailService emailService,
                                      UsuarioRepository usuarioRepository, PagamentoProperties properties) {
        this.operacaoService = operacaoService;
        this.processamento = processamento;
        this.emissaoService = emissaoService;
        this.envioService = envioService;
        this.notificacaoService = notificacaoService;
        this.emailService = emailService;
        this.usuarioRepository = usuarioRepository;
        this.properties = properties;
    }

    /** Processa um lote; devolve quantas operações foram tentadas. */
    public int executarLote() {
        List<OperacaoPendente> lote = operacaoService.reservarLote(LOTE);
        for (OperacaoPendente op : lote) {
            executar(op);
        }
        return lote.size();
    }

    void executar(OperacaoPendente op) {
        try {
            switch (op.getTipo()) {
                case ENVIAR_EMAIL -> enviarEmail(op);
                case ALERTAR_ADMIN -> alertarAdmin(op);
                case DEVOLVER_PAGAMENTO -> processamento.executarDevolucao(op.getAjusteId());
                case CANCELAR_PREAPPROVAL, EXPIRAR_CHECKOUT -> processamento.executarCancelamentoContrato(op.getAssinaturaId(), op.getPedidoId());
                case CONCILIAR_CRIACAO -> processamento.executarConciliacaoCriacao(op.getAssinaturaId());
                case EMITIR_NFSE, CONSULTAR_DPS -> emissaoService.emitir(op.getNotaFiscalId(), null);
                case CANCELAR_NFSE -> emissaoService.cancelar(op.getNotaFiscalId(), null);
                case ENVIAR_EMAIL_NFSE -> envioService.executar(op);
                default -> throw new IllegalStateException("Tipo de operacao sem executor: " + op.getTipo());
            }
            operacaoService.concluir(op.getId());
        } catch (GatewayPagamento.RecusouException | EmissorNfse.RejeitadaException e) {
            LOG.warn("Operacao {} ({}) recusada: {}", op.getId(), op.getTipo(), e.getMessage());
            operacaoService.registrarFalha(op.getId(), "Recusada: " + e.getMessage(), true);
        } catch (RuntimeException e) {
            LOG.info("Operacao {} ({}) falhou, nova tentativa depois: {}", op.getId(), op.getTipo(), e.getMessage());
            operacaoService.registrarFalha(op.getId(), e.getClass().getSimpleName() + ": " + e.getMessage(), false);
        }
    }

    private void enviarEmail(OperacaoPendente op) {
        Map<String, String> p = operacaoService.parametros(op);
        Usuario usuario = usuarioRepository.findById(op.getUsuarioId()).orElse(null);
        if (usuario == null || usuario.getEmail() == null) {
            return;
        }
        NotificacaoAssinaturaService.Mensagem m = notificacaoService.montar(p.get("modelo"), usuario, p);
        emailService.enviar(usuario.getEmail(), m.assunto(), m.html());
    }

    private void alertarAdmin(OperacaoPendente op) {
        Map<String, String> p = operacaoService.parametros(op);
        String assunto = p.getOrDefault("assunto", "Alerta do Arena Match");
        String detalhe = p.getOrDefault("detalhe", "");
        String destino = properties.getAlertaEmail();
        if (destino == null || destino.isBlank()) {
            LOG.warn("ALERTA ADMIN: {} - {}", assunto, detalhe);
            return;
        }
        emailService.enviar(destino, "[Arena Match] " + assunto,
                "<p>" + HtmlUtils.htmlEscape(detalhe) + "</p><p>Veja em Pendências de pagamento no painel administrativo.</p>");
    }
}
