package br.com.arenamatch.service;

import br.com.arenamatch.config.NfseProperties;
import br.com.arenamatch.entity.NotaFiscalServico;
import br.com.arenamatch.enums.AcaoHistoricoAssinatura;
import br.com.arenamatch.enums.AmbienteNfse;
import br.com.arenamatch.enums.EstadoCobranca;
import br.com.arenamatch.enums.OrigemHistorico;
import br.com.arenamatch.enums.OrigemNotaFiscal;
import br.com.arenamatch.enums.StatusNotaFiscal;
import br.com.arenamatch.enums.TipoDocumentoNotaFiscal;
import br.com.arenamatch.enums.TipoOperacaoPendente;
import br.com.arenamatch.integracao.nfse.EmissorNfse;
import br.com.arenamatch.repository.CobrancaRepository;
import br.com.arenamatch.repository.NotaFiscalServicoRepository;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.EnumSet;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

/**
 * Parte B da ARENA-110: emissão e cancelamento pelo emissor (hoje o simulado). A nota é travada e marcada
 * PROCESSANDO antes da chamada; repetir uma emissão sem resposta consulta primeiro pela DPS, então não há nota dupla.
 */
@Service
public class NotaFiscalEmissaoService {

    private static final Logger LOG = LoggerFactory.getLogger(NotaFiscalEmissaoService.class);
    static final int DIAS_PRAZO_CANCELAMENTO = 180;
    private static final String PRAZO_VENCIDO = "#PRAZO_VENCIDO#";

    private final NotaFiscalServicoRepository notaRepository;
    private final CobrancaRepository cobrancaRepository;
    private final ObjectProvider<EmissorNfse> emissorProvider;
    private final NotaFiscalService notaFiscalService;
    private final NotaFiscalImportacaoService importacaoService;
    private final NotaFiscalEnvioService envioService;
    private final HistoricoAssinaturaService historicoService;
    private final OperacaoPendenteService operacaoService;
    private final NfseProperties nfseProperties;
    private final TransactionTemplate transactionTemplate;
    private final Clock clock;

    public NotaFiscalEmissaoService(NotaFiscalServicoRepository notaRepository, CobrancaRepository cobrancaRepository,
                                    ObjectProvider<EmissorNfse> emissorProvider, NotaFiscalService notaFiscalService,
                                    NotaFiscalImportacaoService importacaoService, NotaFiscalEnvioService envioService,
                                    HistoricoAssinaturaService historicoService, OperacaoPendenteService operacaoService,
                                    NfseProperties nfseProperties, TransactionTemplate transactionTemplate, Clock clock) {
        this.notaRepository = notaRepository;
        this.cobrancaRepository = cobrancaRepository;
        this.emissorProvider = emissorProvider;
        this.notaFiscalService = notaFiscalService;
        this.importacaoService = importacaoService;
        this.envioService = envioService;
        this.historicoService = historicoService;
        this.operacaoService = operacaoService;
        this.nfseProperties = nfseProperties;
        this.transactionTemplate = transactionTemplate;
        this.clock = clock;
    }

    /** Emite a nota. Rejeição de negócio vira ERRO_EMISSAO e RejeitadaException (a fila não repete). */
    public void emitir(Long notaId, Long operadorId) {
        EmissorNfse emissor = exigirEmissor();
        EmissorNfse.Dps dps = transactionTemplate.execute(s -> {
            NotaFiscalServico nota = notaRepository.travarPorId(notaId).orElseThrow();
            if (!EnumSet.of(StatusNotaFiscal.AGUARDANDO_EMISSAO, StatusNotaFiscal.ERRO_EMISSAO, StatusNotaFiscal.PROCESSANDO)
                    .contains(nota.getStatus())) {
                return null;
            }
            if (nota.getIdDps() == null) {
                nota.setSerieDps(nfseProperties.getSerieDps());
                nota.setNumeroDps(String.valueOf(notaRepository.proximoNumeroDps()));
                nota.setIdDps(idDps(nota));
            }
            nota.setStatus(StatusNotaFiscal.PROCESSANDO);
            nota.setTentativas(nota.getTentativas() + 1);
            notaRepository.save(nota);
            return montarDps(nota);
        });
        if (dps == null) {
            return;
        }
        EmissorNfse.ResultadoEmissao resultado;
        try {
            Optional<EmissorNfse.ResultadoEmissao> existente = emissor.consultarPorDps(dps.idDps());
            resultado = existente.orElseGet(() -> emissor.emitir(dps));
        } catch (EmissorNfse.RejeitadaException e) {
            registrarErro(notaId, StatusNotaFiscal.ERRO_EMISSAO, e.getMessage());
            throw e;
        } catch (RuntimeException e) {
            // Sem resposta: fica ERRO_EMISSAO; a próxima tentativa consulta pela DPS antes de emitir de novo.
            registrarErro(notaId, StatusNotaFiscal.ERRO_EMISSAO, "Emissor indisponível: " + e.getMessage());
            throw e;
        }
        Optional<byte[]> pdf = Optional.empty();
        try {
            pdf = emissor.baixarDanfse(resultado.chaveAcesso());
        } catch (RuntimeException e) {
            LOG.info("DANFSe da nota {} indisponivel: {}", notaId, e.getMessage());
        }
        Optional<byte[]> pdfFinal = pdf;
        transactionTemplate.executeWithoutResult(s -> {
            NotaFiscalServico nota = notaRepository.travarPorId(notaId).orElseThrow();
            nota.setStatus(StatusNotaFiscal.EMITIDA);
            nota.setOrigemEmissao(OrigemNotaFiscal.API);
            nota.setChaveAcesso(resultado.chaveAcesso());
            nota.setNumeroNfse(resultado.numeroNfse());
            nota.setEmitidaEm(resultado.emitidaEm());
            nota.setUltimoErro(null);
            notaRepository.save(nota);
            importacaoService.salvarDocumento(notaId, TipoDocumentoNotaFiscal.XML_NFSE, "nfse-" + resultado.numeroNfse() + ".xml",
                    "application/xml", resultado.xml(), null);
            pdfFinal.ifPresent(b -> importacaoService.salvarDocumento(notaId, TipoDocumentoNotaFiscal.PDF_DANFSE,
                    "danfse-" + resultado.numeroNfse() + ".pdf", "application/pdf", b, null));
            historicoService.registrar(nota.getUsuarioId(), AcaoHistoricoAssinatura.NFSE_EMITIDA,
                    operadorId != null ? OrigemHistorico.ADMIN : OrigemHistorico.JOB, h -> {
                        h.setNotaFiscalId(notaId);
                        h.setCobrancaId(nota.getCobrancaId());
                        h.setOperadorId(operadorId);
                        h.setMotivo("NFS-e " + resultado.numeroNfse() + " (" + emissor.nome() + ")");
                    });
            boolean devolvida = cobrancaRepository.findById(nota.getCobrancaId())
                    .map(c -> c.getEstado() == EstadoCobranca.REVERTIDA).orElse(false);
            if (devolvida) {
                // O pagamento foi devolvido enquanto a nota estava em processamento: segue para o cancelamento.
                notaFiscalService.aplicarDevolucao(nota);
            } else {
                envioService.enfileirarAutomatico(nota);
            }
        });
    }

    /** Cancela pelo emissor dentro do prazo; depois dele, só pelo portal (processo administrativo). */
    public void cancelar(Long notaId, Long operadorId) {
        EmissorNfse emissor = exigirEmissor();
        String chave = transactionTemplate.execute(s -> {
            NotaFiscalServico nota = notaRepository.travarPorId(notaId).orElseThrow();
            if (!EnumSet.of(StatusNotaFiscal.AGUARDANDO_CANCELAMENTO, StatusNotaFiscal.ERRO_CANCELAMENTO, StatusNotaFiscal.CANCELANDO)
                    .contains(nota.getStatus())) {
                return null;
            }
            LocalDateTime agora = LocalDateTime.now(clock);
            if (nota.getEmitidaEm() != null && nota.getEmitidaEm().plusDays(DIAS_PRAZO_CANCELAMENTO).isBefore(agora)) {
                nota.setStatus(StatusNotaFiscal.ERRO_CANCELAMENTO);
                nota.setUltimoErro("Passou o prazo de " + DIAS_PRAZO_CANCELAMENTO
                        + " dias: o cancelamento precisa ser pedido no portal (análise fiscal).");
                notaRepository.save(nota);
                return PRAZO_VENCIDO;
            }
            nota.setStatus(StatusNotaFiscal.CANCELANDO);
            nota.setTentativas(nota.getTentativas() + 1);
            notaRepository.save(nota);
            return nota.getChaveAcesso();
        });
        if (chave == null) {
            return;
        }
        if (PRAZO_VENCIDO.equals(chave)) {
            throw new EmissorNfse.RejeitadaException("Passou o prazo de " + DIAS_PRAZO_CANCELAMENTO
                    + " dias: o cancelamento precisa ser pedido no portal.");
        }
        EmissorNfse.ResultadoCancelamento resultado;
        try {
            resultado = emissor.cancelar(chave, nfseProperties.getMotivoCancelamento(), nfseProperties.getJustificativaCancelamento());
        } catch (RuntimeException e) {
            registrarErro(notaId, StatusNotaFiscal.ERRO_CANCELAMENTO, e.getMessage());
            throw e;
        }
        transactionTemplate.executeWithoutResult(s -> {
            NotaFiscalServico nota = notaRepository.travarPorId(notaId).orElseThrow();
            nota.setStatus(StatusNotaFiscal.CANCELADA);
            nota.setOrigemCancelamento(OrigemNotaFiscal.API);
            nota.setCanceladaEm(resultado.canceladaEm());
            nota.setUltimoErro(null);
            notaRepository.save(nota);
            importacaoService.salvarDocumento(notaId, TipoDocumentoNotaFiscal.XML_EVENTO_CANCELAMENTO,
                    "cancelamento-" + nota.getNumeroNfse() + ".xml", "application/xml", resultado.xmlEvento(), null);
            historicoService.registrar(nota.getUsuarioId(), AcaoHistoricoAssinatura.NFSE_CANCELADA,
                    operadorId != null ? OrigemHistorico.ADMIN : OrigemHistorico.JOB, h -> {
                        h.setNotaFiscalId(notaId);
                        h.setOperadorId(operadorId);
                        h.setMotivo("Cancelada pelo emissor (" + emissor.nome() + ")");
                    });
        });
    }

    /** Com a automação ligada, garante que toda nota pendente esteja na fila (chave fixa, então não duplica). */
    public int enfileirarPendentes() {
        if (!notaFiscalService.emissaoAutomaticaAtiva()) {
            return 0;
        }
        Integer total = transactionTemplate.execute(s -> {
            int n = 0;
            for (NotaFiscalServico nota : notaRepository.findByStatusOrderByIdAsc(StatusNotaFiscal.AGUARDANDO_EMISSAO)) {
                if (operacaoService.enfileirar(TipoOperacaoPendente.EMITIR_NFSE, "NFSE:EMITIR:nota:" + nota.getId(),
                        OperacaoPendenteService.Refs.de().usuario(nota.getUsuarioId()).notaFiscal(nota.getId()))) {
                    n++;
                }
            }
            for (NotaFiscalServico nota : notaRepository.findByStatusOrderByIdAsc(StatusNotaFiscal.AGUARDANDO_CANCELAMENTO)) {
                if (operacaoService.enfileirar(TipoOperacaoPendente.CANCELAR_NFSE, "NFSE:CANCELAR:nota:" + nota.getId(),
                        OperacaoPendenteService.Refs.de().usuario(nota.getUsuarioId()).notaFiscal(nota.getId()))) {
                    n++;
                }
            }
            return n;
        });
        return total == null ? 0 : total;
    }

    // ================================================================== apoio

    private EmissorNfse exigirEmissor() {
        EmissorNfse emissor = emissorProvider.getIfAvailable();
        if (emissor == null) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Nenhum emissor de NFS-e configurado. Emita no portal e importe o XML.");
        }
        return emissor;
    }

    private void registrarErro(Long notaId, StatusNotaFiscal status, String erro) {
        transactionTemplate.executeWithoutResult(s -> notaRepository.findById(notaId).ifPresent(n -> {
            n.setStatus(status);
            n.setUltimoErro(erro == null ? null : (erro.length() > 500 ? erro.substring(0, 500) : erro));
            notaRepository.save(n);
        }));
    }

    /** Id da DPS no padrão nacional: "DPS" + município (7) + tipo de inscrição (2 = CNPJ) + CNPJ (14) + série (5) + número (15). */
    String idDps(NotaFiscalServico nota) {
        String cnpj = nfseProperties.getCnpjPrestador().replaceAll("\\D", "");
        return "DPS" + nfseProperties.getCodigoMunicipio() + "2" + cnpj
                + String.format("%05d", Long.parseLong(nota.getSerieDps()))
                + String.format("%015d", Long.parseLong(nota.getNumeroDps()));
    }

    private EmissorNfse.Dps montarDps(NotaFiscalServico n) {
        return new EmissorNfse.Dps(n.getIdDps(), n.getSerieDps(), n.getNumeroDps(), n.getCompetencia(),
                nfseProperties.getCnpjPrestador().replaceAll("\\D", ""), nfseProperties.getInscricaoMunicipal(),
                nfseProperties.getCodigoMunicipio(), n.getTomadorCpf(), n.getTomadorNome(), n.getValorServico(),
                n.getDescricao(), n.getCodigoTributacaoNacional(), n.getCodigoTributacaoMunicipal(), n.getCodigoNbs(),
                nfseProperties.getAmbiente() == AmbienteNfse.PRODUCAO);
    }
}
