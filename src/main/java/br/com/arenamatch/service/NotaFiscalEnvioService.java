package br.com.arenamatch.service;

import br.com.arenamatch.config.PagamentoProperties;
import br.com.arenamatch.entity.NotaFiscalDocumento;
import br.com.arenamatch.entity.NotaFiscalEnvio;
import br.com.arenamatch.entity.NotaFiscalServico;
import br.com.arenamatch.entity.OperacaoPendente;
import br.com.arenamatch.entity.Usuario;
import br.com.arenamatch.enums.AcaoHistoricoAssinatura;
import br.com.arenamatch.enums.OrigemEnvioNotaFiscal;
import br.com.arenamatch.enums.OrigemHistorico;
import br.com.arenamatch.enums.StatusNotaFiscal;
import br.com.arenamatch.enums.TipoDocumentoNotaFiscal;
import br.com.arenamatch.enums.TipoOperacaoPendente;
import br.com.arenamatch.repository.NotaFiscalDocumentoRepository;
import br.com.arenamatch.repository.NotaFiscalEnvioRepository;
import br.com.arenamatch.repository.NotaFiscalServicoRepository;
import br.com.arenamatch.repository.UsuarioRepository;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.util.HtmlUtils;

/**
 * E-mail da nota ao cliente (ARENA-110): sempre pela fila (ENVIAR_EMAIL_NFSE) e sempre para o e-mail atual do
 * usuário. Cada tentativa fica registrada em nota_fiscal_envio.
 */
@Service
public class NotaFiscalEnvioService {

    private final NotaFiscalServicoRepository notaRepository;
    private final NotaFiscalDocumentoRepository documentoRepository;
    private final NotaFiscalEnvioRepository envioRepository;
    private final UsuarioRepository usuarioRepository;
    private final OperacaoPendenteService operacaoService;
    private final HistoricoAssinaturaService historicoService;
    private final EmailService emailService;
    private final PagamentoProperties pagamentoProperties;
    private final TransactionTemplate transactionTemplate;
    private final Clock clock;

    public NotaFiscalEnvioService(NotaFiscalServicoRepository notaRepository,
                                  NotaFiscalDocumentoRepository documentoRepository,
                                  NotaFiscalEnvioRepository envioRepository, UsuarioRepository usuarioRepository,
                                  OperacaoPendenteService operacaoService, HistoricoAssinaturaService historicoService,
                                  EmailService emailService, PagamentoProperties pagamentoProperties,
                                  TransactionTemplate transactionTemplate, Clock clock) {
        this.notaRepository = notaRepository;
        this.documentoRepository = documentoRepository;
        this.envioRepository = envioRepository;
        this.usuarioRepository = usuarioRepository;
        this.operacaoService = operacaoService;
        this.historicoService = historicoService;
        this.emailService = emailService;
        this.pagamentoProperties = pagamentoProperties;
        this.transactionTemplate = transactionTemplate;
        this.clock = clock;
    }

    /** Primeiro envio, uma única vez por nota (chave fixa). Chamado dentro da transação que marcou EMITIDA. */
    public void enfileirarAutomatico(NotaFiscalServico nota) {
        operacaoService.enfileirar(TipoOperacaoPendente.ENVIAR_EMAIL_NFSE, "NFSE:EMAIL:nota:" + nota.getId() + ":AUTO",
                OperacaoPendenteService.Refs.de().usuario(nota.getUsuarioId()).notaFiscal(nota.getId())
                        .param("origem", OrigemEnvioNotaFiscal.AUTOMATICO.name()));
    }

    /** Admin "Reenviar por e-mail". */
    public void solicitarReenvio(Long notaId, Long adminId) {
        transactionTemplate.executeWithoutResult(s -> {
            NotaFiscalServico nota = notaRepository.findById(notaId)
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Nota fiscal não encontrada."));
            if (nota.getStatus() != StatusNotaFiscal.EMITIDA) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "Só é possível enviar uma nota emitida.");
            }
            operacaoService.enfileirar(TipoOperacaoPendente.ENVIAR_EMAIL_NFSE, "NFSE:EMAIL:nota:" + notaId + ":R:" + UUID.randomUUID(),
                    OperacaoPendenteService.Refs.de().usuario(nota.getUsuarioId()).notaFiscal(notaId)
                            .param("origem", OrigemEnvioNotaFiscal.REENVIO_ADMIN.name()).param("adminId", adminId));
            historicoService.registrar(nota.getUsuarioId(), AcaoHistoricoAssinatura.NFSE_REENVIO, OrigemHistorico.ADMIN, h -> {
                h.setNotaFiscalId(notaId);
                h.setOperadorId(adminId);
            });
        });
    }

    /** Executor da fila: envia e registra o resultado. Falha volta como exceção para a fila tentar de novo. */
    public void executar(OperacaoPendente op) {
        Map<String, String> p = operacaoService.parametros(op);
        OrigemEnvioNotaFiscal origem = "REENVIO_ADMIN".equals(p.get("origem")) ? OrigemEnvioNotaFiscal.REENVIO_ADMIN
                : OrigemEnvioNotaFiscal.AUTOMATICO;
        Long adminId = p.get("adminId") != null && !p.get("adminId").isBlank() && !"null".equals(p.get("adminId"))
                ? Long.valueOf(p.get("adminId")) : null;
        NotaFiscalServico nota = notaRepository.findById(op.getNotaFiscalId()).orElseThrow();
        if (nota.getStatus() != StatusNotaFiscal.EMITIDA) {
            return;
        }
        Usuario usuario = usuarioRepository.findById(nota.getUsuarioId()).orElseThrow();
        List<EmailService.Anexo> anexos = new ArrayList<>();
        documentoRepository.findByNotaFiscalIdAndTipo(nota.getId(), TipoDocumentoNotaFiscal.PDF_DANFSE)
                .ifPresent(d -> anexos.add(anexo(d)));
        documentoRepository.findByNotaFiscalIdAndTipo(nota.getId(), TipoDocumentoNotaFiscal.XML_NFSE)
                .ifPresent(d -> anexos.add(anexo(d)));
        String assunto = "Arena Match: nota fiscal da sua assinatura" + (nota.getNumeroNfse() != null ? " (NFS-e " + nota.getNumeroNfse() + ")" : "");
        String html = """
                <div style="font-family:Segoe UI,Arial,sans-serif;color:#0f172a">
                <p>Olá, %s!</p>
                <p>Segue a nota fiscal de serviço da sua assinatura do Arena Match.</p>
                <p><strong>%s</strong><br>Valor: R$ %s</p>
                <p>Você também pode baixar a nota em <a href="%s/minha-assinatura.xhtml">Minha assinatura</a>.</p>
                <p>Equipe Arena Match</p>
                </div>
                """.formatted(HtmlUtils.htmlEscape(primeiroNome(usuario.getNome())), HtmlUtils.htmlEscape(nota.getDescricao()),
                ProcessamentoPagamentoService.formatarValor(nota.getValorServico()), pagamentoProperties.getUrlPublica());
        String erro = null;
        try {
            emailService.enviarComAnexos(usuario.getEmail(), assunto, html, anexos);
        } catch (RuntimeException e) {
            erro = e.getClass().getSimpleName();
        }
        String erroFinal = erro;
        transactionTemplate.executeWithoutResult(s -> {
            NotaFiscalEnvio envio = new NotaFiscalEnvio();
            envio.setNotaFiscalId(nota.getId());
            envio.setEmailDestino(usuario.getEmail());
            envio.setEnviadoEm(LocalDateTime.now(clock));
            envio.setOrigem(origem);
            envio.setAdminId(adminId);
            envio.setSucesso(erroFinal == null);
            envio.setErro(erroFinal);
            envioRepository.save(envio);
        });
        if (erro != null) {
            throw new IllegalStateException("Falha no envio do e-mail da nota: " + erro);
        }
    }

    private static EmailService.Anexo anexo(NotaFiscalDocumento d) {
        return new EmailService.Anexo(d.getNomeArquivo(), d.getContentType(), d.getConteudo());
    }

    private static String primeiroNome(String nome) {
        if (nome == null || nome.isBlank()) {
            return "";
        }
        return nome.trim().split("\\s+")[0];
    }
}
