package br.com.arenamatch.service;

import br.com.arenamatch.config.NfseProperties;
import br.com.arenamatch.dto.ResultadoImportacaoNotaDTO;
import br.com.arenamatch.entity.NotaFiscalDocumento;
import br.com.arenamatch.entity.NotaFiscalServico;
import br.com.arenamatch.enums.AcaoHistoricoAssinatura;
import br.com.arenamatch.enums.AmbienteNfse;
import br.com.arenamatch.enums.OrigemDocumentoNotaFiscal;
import br.com.arenamatch.enums.OrigemHistorico;
import br.com.arenamatch.enums.OrigemNotaFiscal;
import br.com.arenamatch.enums.StatusNotaFiscal;
import br.com.arenamatch.enums.TipoDocumentoNotaFiscal;
import br.com.arenamatch.integracao.nfse.NfseXmlLeitor;
import br.com.arenamatch.repository.NotaFiscalDocumentoRepository;
import br.com.arenamatch.repository.NotaFiscalServicoRepository;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HexFormat;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * Parte A da ARENA-110: o admin emite no portal do Emissor Nacional e importa o XML (e o PDF) aqui. O XML é
 * conferido contra a nota esperada antes de marcar EMITIDA; qualquer divergência de dado fiscal recusa a importação.
 */
@Service
public class NotaFiscalImportacaoService {

    private static final byte[] ASSINATURA_PDF = "%PDF".getBytes(StandardCharsets.US_ASCII);

    private final NotaFiscalServicoRepository notaRepository;
    private final NotaFiscalDocumentoRepository documentoRepository;
    private final NfseXmlLeitor leitor;
    private final NfseProperties nfseProperties;
    private final NotaFiscalService notaFiscalService;
    private final NotaFiscalEnvioService envioService;
    private final HistoricoAssinaturaService historicoService;
    private final Clock clock;

    public NotaFiscalImportacaoService(NotaFiscalServicoRepository notaRepository,
                                       NotaFiscalDocumentoRepository documentoRepository, NfseXmlLeitor leitor,
                                       NfseProperties nfseProperties, NotaFiscalService notaFiscalService,
                                       NotaFiscalEnvioService envioService, HistoricoAssinaturaService historicoService,
                                       Clock clock) {
        this.notaRepository = notaRepository;
        this.documentoRepository = documentoRepository;
        this.leitor = leitor;
        this.nfseProperties = nfseProperties;
        this.notaFiscalService = notaFiscalService;
        this.envioService = envioService;
        this.historicoService = historicoService;
        this.clock = clock;
    }

    /** Importa a nota emitida no portal: XML obrigatório, PDF opcional (pode ser anexado depois). */
    @Transactional
    public ResultadoImportacaoNotaDTO importar(Long notaId, byte[] xml, String nomeXml, byte[] pdf, String nomePdf, Long adminId) {
        NotaFiscalServico nota = travar(notaId);
        // DISPENSADA: o pagamento foi devolvido depois de o admin emitir no portal; a nota entra e já vai para cancelamento.
        boolean dispensada = nota.getStatus() == StatusNotaFiscal.DISPENSADA;
        if (!EnumSet.of(StatusNotaFiscal.AGUARDANDO_EMISSAO, StatusNotaFiscal.ERRO_EMISSAO, StatusNotaFiscal.DISPENSADA)
                .contains(nota.getStatus())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Esta nota não está aguardando emissão (situação: "
                    + nota.getStatus() + ").");
        }
        validarTamanho(xml, "XML");
        if (pdf != null && pdf.length > 0) {
            validarPdf(pdf);
        }
        NfseXmlLeitor.DadosNfse dados = ler(xml);
        List<String> avisos = conferir(nota, dados);

        LocalDateTime agora = LocalDateTime.now(clock);
        nota.setStatus(StatusNotaFiscal.EMITIDA);
        nota.setOrigemEmissao(OrigemNotaFiscal.PORTAL);
        nota.setChaveAcesso(dados.chaveAcesso());
        nota.setNumeroNfse(dados.numero());
        nota.setEmitidaEm(dados.emitidaEm() != null ? dados.emitidaEm() : agora);
        nota.setUltimoErro(null);
        notaRepository.save(nota);
        salvarDocumento(nota.getId(), TipoDocumentoNotaFiscal.XML_NFSE, nomeOuPadrao(nomeXml, "nfse-" + dados.numero() + ".xml"),
                "application/xml", xml, adminId);
        if (pdf != null && pdf.length > 0) {
            salvarDocumento(nota.getId(), TipoDocumentoNotaFiscal.PDF_DANFSE,
                    nomeOuPadrao(nomePdf, "danfse-" + dados.numero() + ".pdf"), "application/pdf", pdf, adminId);
        }
        historicoService.registrar(nota.getUsuarioId(), AcaoHistoricoAssinatura.NFSE_IMPORTADA, OrigemHistorico.ADMIN, h -> {
            h.setNotaFiscalId(nota.getId());
            h.setCobrancaId(nota.getCobrancaId());
            h.setOperadorId(adminId);
            h.setMotivo("NFS-e " + dados.numero());
        });
        ResultadoImportacaoNotaDTO r = new ResultadoImportacaoNotaDTO();
        if (dispensada) {
            notaFiscalService.aplicarDevolucao(nota);
            r.setMensagem("Nota " + dados.numero() + " importada. Como o pagamento foi devolvido, ela agora aguarda cancelamento.");
        } else {
            envioService.enfileirarAutomatico(nota);
            r.setMensagem("Nota " + dados.numero() + " importada e marcada como emitida. O e-mail ao cliente foi colocado na fila.");
        }
        r.setAvisos(avisos);
        r.setNota(notaFiscalService.paraResumo(List.of(nota)).get(0));
        return r;
    }

    /** Anexa (ou troca) o PDF de uma nota já emitida. */
    @Transactional
    public ResultadoImportacaoNotaDTO anexarPdf(Long notaId, byte[] pdf, String nomePdf, Long adminId) {
        NotaFiscalServico nota = travar(notaId);
        if (nota.getChaveAcesso() == null) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Importe primeiro o XML da nota.");
        }
        validarPdf(pdf);
        salvarDocumento(nota.getId(), TipoDocumentoNotaFiscal.PDF_DANFSE,
                nomeOuPadrao(nomePdf, "danfse-" + nota.getNumeroNfse() + ".pdf"), "application/pdf", pdf, adminId);
        ResultadoImportacaoNotaDTO r = new ResultadoImportacaoNotaDTO();
        r.setMensagem("PDF anexado à nota " + nota.getNumeroNfse() + ".");
        r.setNota(notaFiscalService.paraResumo(List.of(nota)).get(0));
        return r;
    }

    /** Cancelamento feito no portal: importa o XML do evento e marca CANCELADA. */
    @Transactional
    public ResultadoImportacaoNotaDTO importarCancelamento(Long notaId, byte[] xml, String nomeXml, Long adminId) {
        NotaFiscalServico nota = travar(notaId);
        if (!EnumSet.of(StatusNotaFiscal.AGUARDANDO_CANCELAMENTO, StatusNotaFiscal.ERRO_CANCELAMENTO, StatusNotaFiscal.EMITIDA)
                .contains(nota.getStatus())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Esta nota não pode ser cancelada (situação: "
                    + nota.getStatus() + ").");
        }
        validarTamanho(xml, "XML");
        NfseXmlLeitor.EventoCancelamento evento;
        try {
            evento = leitor.lerEventoCancelamento(xml);
        } catch (NfseXmlLeitor.XmlInvalidoException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, e.getMessage());
        }
        if (!evento.chaveAcesso().equals(nota.getChaveAcesso())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "O evento é de outra nota (chave diferente).");
        }
        if (!"101101".equals(evento.tipoEvento())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "O XML não é um evento de cancelamento (101101).");
        }
        LocalDateTime agora = LocalDateTime.now(clock);
        nota.setStatus(StatusNotaFiscal.CANCELADA);
        nota.setOrigemCancelamento(OrigemNotaFiscal.PORTAL);
        nota.setCanceladaEm(evento.registradoEm() != null ? evento.registradoEm() : agora);
        nota.setUltimoErro(null);
        notaRepository.save(nota);
        salvarDocumento(nota.getId(), TipoDocumentoNotaFiscal.XML_EVENTO_CANCELAMENTO,
                nomeOuPadrao(nomeXml, "cancelamento-" + nota.getNumeroNfse() + ".xml"), "application/xml", xml, adminId);
        historicoService.registrar(nota.getUsuarioId(), AcaoHistoricoAssinatura.NFSE_CANCELADA, OrigemHistorico.ADMIN, h -> {
            h.setNotaFiscalId(nota.getId());
            h.setCobrancaId(nota.getCobrancaId());
            h.setOperadorId(adminId);
            h.setMotivo("Cancelamento importado do portal");
        });
        ResultadoImportacaoNotaDTO r = new ResultadoImportacaoNotaDTO();
        r.setMensagem("Cancelamento da nota " + nota.getNumeroNfse() + " registrado.");
        r.setNota(notaFiscalService.paraResumo(List.of(nota)).get(0));
        return r;
    }

    // ================================================================== conferência

    /** Divergência fiscal recusa; competência diferente só avisa (o pagamento pode ter sido no fim do mês). */
    List<String> conferir(NotaFiscalServico nota, NfseXmlLeitor.DadosNfse d) {
        String cnpj = nfseProperties.getCnpjPrestador().replaceAll("\\D", "");
        if (!cnpj.equals(d.cnpjPrestador())) {
            throw recusa("O CNPJ do prestador no XML não é o da empresa.");
        }
        if (d.cpfTomador() == null || !d.cpfTomador().equals(nota.getTomadorCpf())) {
            throw recusa("O CPF do tomador no XML não é o do cliente desta nota.");
        }
        if (d.valor() == null || d.valor().compareTo(nota.getValorServico()) != 0) {
            throw recusa("O valor do serviço no XML (" + d.valor() + ") é diferente do valor pago (" + nota.getValorServico() + ").");
        }
        String codigo = nota.getCodigoTributacaoNacional() == null ? "" : nota.getCodigoTributacaoNacional().replaceAll("\\D", "");
        if (!codigo.equals(d.codigoTributacaoNacional())) {
            throw recusa("O código de tributação nacional no XML não é o esperado (" + codigo + ").");
        }
        boolean exigeProducao = nfseProperties.getAmbiente() == AmbienteNfse.PRODUCAO;
        if (exigeProducao && !d.ambienteProducao()) {
            throw recusa("O XML é de homologação (tpAmb 2); importe a nota emitida em produção.");
        }
        if (notaRepository.existsByChaveAcessoAndIdNot(d.chaveAcesso(), nota.getId())) {
            throw recusa("Esta NFS-e já foi importada em outra nota.");
        }
        List<String> avisos = new ArrayList<>();
        if (d.competencia() != null && nota.getCompetencia() != null && !d.competencia().equals(nota.getCompetencia())) {
            avisos.add("A competência do XML (" + d.competencia().format(NotaFiscalService.DATA_BR)
                    + ") é diferente da data do pagamento (" + nota.getCompetencia().format(NotaFiscalService.DATA_BR) + ").");
        }
        if (!exigeProducao && !d.ambienteProducao()) {
            avisos.add("Nota de homologação: sem valor fiscal.");
        }
        return avisos;
    }

    // ================================================================== apoio

    private NfseXmlLeitor.DadosNfse ler(byte[] xml) {
        try {
            return leitor.lerNfse(xml);
        } catch (NfseXmlLeitor.XmlInvalidoException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, e.getMessage());
        } catch (RuntimeException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Não foi possível ler os dados do XML.");
        }
    }

    private void validarTamanho(byte[] arquivo, String tipo) {
        if (arquivo == null || arquivo.length == 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Envie o arquivo " + tipo + ".");
        }
        if (arquivo.length > nfseProperties.getTamanhoMaximoArquivoBytes()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "O arquivo " + tipo + " passou do limite de "
                    + (nfseProperties.getTamanhoMaximoArquivoBytes() / 1024) + " KB.");
        }
    }

    private void validarPdf(byte[] pdf) {
        validarTamanho(pdf, "PDF");
        for (int i = 0; i < ASSINATURA_PDF.length; i++) {
            if (pdf.length <= i || pdf[i] != ASSINATURA_PDF[i]) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "O arquivo enviado como PDF não é um PDF.");
            }
        }
    }

    void salvarDocumento(Long notaId, TipoDocumentoNotaFiscal tipo, String nome, String contentType, byte[] conteudo,
                         Long adminId) {
        NotaFiscalDocumento doc = documentoRepository.findByNotaFiscalIdAndTipo(notaId, tipo).orElseGet(NotaFiscalDocumento::new);
        doc.setNotaFiscalId(notaId);
        doc.setTipo(tipo);
        doc.setNomeArquivo(nome.length() > 150 ? nome.substring(nome.length() - 150) : nome);
        doc.setContentType(contentType);
        doc.setTamanhoBytes(conteudo.length);
        doc.setSha256(sha256(conteudo));
        doc.setConteudo(conteudo);
        doc.setOrigem(adminId != null ? OrigemDocumentoNotaFiscal.IMPORTACAO : OrigemDocumentoNotaFiscal.API);
        doc.setAdminId(adminId);
        doc.setCriadoEm(LocalDateTime.now(clock));
        documentoRepository.save(doc);
    }

    private NotaFiscalServico travar(Long notaId) {
        return notaRepository.travarPorId(notaId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Nota fiscal não encontrada."));
    }

    private static ResponseStatusException recusa(String mensagem) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, "Importação recusada: " + mensagem);
    }

    private static String nomeOuPadrao(String nome, String padrao) {
        if (nome == null || nome.isBlank()) {
            return padrao;
        }
        String limpo = nome.replaceAll("[\\\\/:*?\"<>|\\r\\n]", "_").trim();
        return limpo.isEmpty() ? padrao : limpo;
    }

    static String sha256(byte[] conteudo) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(conteudo));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
