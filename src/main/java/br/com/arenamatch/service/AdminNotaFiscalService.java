package br.com.arenamatch.service;

import br.com.arenamatch.config.NfseProperties;
import br.com.arenamatch.dto.ArquivoDTO;
import br.com.arenamatch.dto.DadosPortalNotaFiscalDTO;
import br.com.arenamatch.dto.PaginaNotasFiscaisDTO;
import br.com.arenamatch.dto.ResultadoImportacaoNotaDTO;
import br.com.arenamatch.dto.ResumoNotasFiscaisDTO;
import br.com.arenamatch.entity.NotaFiscalDocumento;
import br.com.arenamatch.entity.NotaFiscalServico;
import br.com.arenamatch.entity.ParametroSistema;
import br.com.arenamatch.entity.Usuario;
import br.com.arenamatch.enums.AcaoHistoricoAssinatura;
import br.com.arenamatch.enums.OrigemHistorico;
import br.com.arenamatch.enums.StatusNotaFiscal;
import br.com.arenamatch.enums.TipoDocumentoNotaFiscal;
import br.com.arenamatch.enums.TipoOperacaoPendente;
import br.com.arenamatch.integracao.nfse.EmissorNfse;
import br.com.arenamatch.repository.NotaFiscalServicoRepository;
import br.com.arenamatch.repository.ParametroSistemaRepository;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.EnumSet;
import java.util.Set;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

/** Tela "Notas fiscais" do painel administrativo (ARENA-110). Toda ação exige perfil ADMIN. */
@Service
public class AdminNotaFiscalService {

    private static final int TAMANHO_MAXIMO_PAGINA = 100;

    private final NotaFiscalServicoRepository notaRepository;
    private final ParametroSistemaRepository parametroRepository;
    private final NotaFiscalService notaFiscalService;
    private final NotaFiscalImportacaoService importacaoService;
    private final NotaFiscalEnvioService envioService;
    private final NotaFiscalEmissaoService emissaoService;
    private final HistoricoAssinaturaService historicoService;
    private final OperacaoPendenteService operacaoService;
    private final UsuarioAutenticadoService usuarioAutenticado;
    private final NfseProperties nfseProperties;
    private final TransactionTemplate transactionTemplate;
    private final Clock clock;

    public AdminNotaFiscalService(NotaFiscalServicoRepository notaRepository, ParametroSistemaRepository parametroRepository,
                                  NotaFiscalService notaFiscalService, NotaFiscalImportacaoService importacaoService,
                                  NotaFiscalEnvioService envioService, NotaFiscalEmissaoService emissaoService,
                                  HistoricoAssinaturaService historicoService, OperacaoPendenteService operacaoService,
                                  UsuarioAutenticadoService usuarioAutenticado, NfseProperties nfseProperties,
                                  TransactionTemplate transactionTemplate, Clock clock) {
        this.notaRepository = notaRepository;
        this.parametroRepository = parametroRepository;
        this.notaFiscalService = notaFiscalService;
        this.importacaoService = importacaoService;
        this.envioService = envioService;
        this.emissaoService = emissaoService;
        this.historicoService = historicoService;
        this.operacaoService = operacaoService;
        this.usuarioAutenticado = usuarioAutenticado;
        this.nfseProperties = nfseProperties;
        this.transactionTemplate = transactionTemplate;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public ResumoNotasFiscaisDTO resumo() {
        usuarioAutenticado.exigirAdmin();
        ResumoNotasFiscaisDTO dto = new ResumoNotasFiscaisDTO();
        dto.setAguardandoEmissao(notaRepository.countByStatus(StatusNotaFiscal.AGUARDANDO_EMISSAO));
        dto.setAguardandoCancelamento(notaRepository.countByStatus(StatusNotaFiscal.AGUARDANDO_CANCELAMENTO));
        dto.setComErro(notaRepository.countByStatus(StatusNotaFiscal.ERRO_EMISSAO)
                + notaRepository.countByStatus(StatusNotaFiscal.ERRO_CANCELAMENTO));
        dto.setEmissaoAutomatica(notaFiscalService.emissaoAutomaticaAtiva());
        dto.setEmissorConfigurado(notaFiscalService.emissorConfigurado());
        dto.setEmissorSimulado(nfseProperties.isEmissorSimulado());
        dto.setAmbiente(nfseProperties.getAmbiente());
        dto.setCertificadoSituacao(nfseProperties.isEmissorSimulado() ? "Emissor simulado (sem certificado, sem valor fiscal)"
                : notaFiscalService.emissorConfigurado() ? "Emissor configurado" : "Sem emissor: emita no portal e importe o XML");
        return dto;
    }

    /** filtro: PENDENTES (padrão), TODAS ou um status. Período pela data do pagamento (competência). */
    @Transactional(readOnly = true)
    public PaginaNotasFiscaisDTO listar(String filtro, LocalDate desde, LocalDate ate, String termo, int pagina, int tamanho) {
        usuarioAutenticado.exigirAdmin();
        Set<StatusNotaFiscal> status = statusDoFiltro(filtro);
        int tam = Math.max(1, Math.min(tamanho <= 0 ? 20 : tamanho, TAMANHO_MAXIMO_PAGINA));
        int pag = Math.max(0, pagina);
        LocalDate inicio = desde != null ? desde : LocalDate.of(2000, 1, 1);
        LocalDate fim = ate != null ? ate : LocalDate.of(2999, 12, 31);
        String busca = termo == null ? "" : termo.trim();
        if (busca.replaceAll("\\D", "").length() >= 3 && busca.matches("[\\d.\\-\\s]+")) {
            busca = busca.replaceAll("\\D", "");
        }
        Page<NotaFiscalServico> page = notaRepository.buscar(status, inicio, fim, busca, PageRequest.of(pag, tam));
        PaginaNotasFiscaisDTO dto = new PaginaNotasFiscaisDTO();
        dto.setItens(notaFiscalService.paraResumo(page.getContent()));
        dto.setTotal(page.getTotalElements());
        dto.setPagina(pag);
        dto.setTamanho(tam);
        return dto;
    }

    static Set<StatusNotaFiscal> statusDoFiltro(String filtro) {
        if (filtro == null || filtro.isBlank() || "PENDENTES".equalsIgnoreCase(filtro)) {
            return NotaFiscalService.PENDENTES_DE_ACAO;
        }
        if ("TODAS".equalsIgnoreCase(filtro)) {
            return EnumSet.allOf(StatusNotaFiscal.class);
        }
        try {
            return EnumSet.of(StatusNotaFiscal.valueOf(filtro.toUpperCase()));
        } catch (IllegalArgumentException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Filtro de situação inválido.");
        }
    }

    /** "Dados para o portal": o CPF completo aparece só aqui, para o admin digitar no Emissor Nacional. */
    @Transactional(readOnly = true)
    public DadosPortalNotaFiscalDTO dadosPortal(Long notaId) {
        usuarioAutenticado.exigirAdmin();
        NotaFiscalServico n = exigirNota(notaId);
        DadosPortalNotaFiscalDTO dto = new DadosPortalNotaFiscalDTO();
        dto.setNotaId(n.getId());
        dto.setTomadorCpf(formatarCpf(n.getTomadorCpf()));
        dto.setTomadorNome(n.getTomadorNome());
        dto.setValor(n.getValorServico());
        dto.setCompetencia(n.getCompetencia());
        dto.setDescricao(n.getDescricao());
        dto.setCodigoTributacaoNacional(nfseProperties.getCodigoTributacaoNacionalFormatado());
        dto.setCodigoTributacaoMunicipal(n.getCodigoTributacaoMunicipal());
        dto.setCodigoNbs(n.getCodigoNbs());
        dto.setCnpjPrestador(nfseProperties.getCnpjPrestador());
        dto.setMotivoCancelamento(n.getMotivoCancelamento());
        return dto;
    }

    public ResultadoImportacaoNotaDTO importar(Long notaId, byte[] xml, String nomeXml, byte[] pdf, String nomePdf) {
        Usuario admin = usuarioAutenticado.exigirAdmin();
        return importacaoService.importar(notaId, xml, nomeXml, pdf, nomePdf, admin.getId());
    }

    public ResultadoImportacaoNotaDTO anexarPdf(Long notaId, byte[] pdf, String nomePdf) {
        Usuario admin = usuarioAutenticado.exigirAdmin();
        return importacaoService.anexarPdf(notaId, pdf, nomePdf, admin.getId());
    }

    public ResultadoImportacaoNotaDTO importarCancelamento(Long notaId, byte[] xml, String nomeXml) {
        Usuario admin = usuarioAutenticado.exigirAdmin();
        return importacaoService.importarCancelamento(notaId, xml, nomeXml, admin.getId());
    }

    public void reenviar(Long notaId) {
        Usuario admin = usuarioAutenticado.exigirAdmin();
        envioService.solicitarReenvio(notaId, admin.getId());
    }

    /** "Emitir agora" pelo emissor (só com emissor disponível). */
    public void emitirAgora(Long notaId) {
        Usuario admin = usuarioAutenticado.exigirAdmin();
        exigirNota(notaId);
        try {
            emissaoService.emitir(notaId, admin.getId());
        } catch (EmissorNfse.RejeitadaException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "O emissor recusou a nota: " + e.getMessage());
        } catch (EmissorNfse.IndisponivelException e) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "O emissor não respondeu. Tente de novo em instantes.");
        }
    }

    public void cancelarAgora(Long notaId) {
        Usuario admin = usuarioAutenticado.exigirAdmin();
        exigirNota(notaId);
        try {
            emissaoService.cancelar(notaId, admin.getId());
        } catch (EmissorNfse.RejeitadaException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, e.getMessage());
        } catch (EmissorNfse.IndisponivelException e) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "O emissor não respondeu. Tente de novo em instantes.");
        }
    }

    /** Liga/desliga a emissão automática. Ao ligar, as notas pendentes entram na fila. */
    public ResumoNotasFiscaisDTO configurar(boolean emissaoAutomatica) {
        Usuario admin = usuarioAutenticado.exigirAdmin();
        if (emissaoAutomatica && !notaFiscalService.emissorConfigurado()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Não há emissor configurado para ligar a emissão automática.");
        }
        transactionTemplate.executeWithoutResult(s -> {
            ParametroSistema p = parametroRepository.findById(ParametroSistemaService.NFSE_EMISSAO_AUTOMATICA)
                    .orElseGet(() -> {
                        ParametroSistema novo = new ParametroSistema();
                        novo.setChave(ParametroSistemaService.NFSE_EMISSAO_AUTOMATICA);
                        novo.setDescricao("Emite e cancela NFS-e automaticamente pelo emissor configurado.");
                        return novo;
                    });
            p.setValor(String.valueOf(emissaoAutomatica));
            parametroRepository.save(p);
            historicoService.registrar(admin.getId(), AcaoHistoricoAssinatura.NFSE_AUTOMACAO, OrigemHistorico.ADMIN, h -> {
                h.setOperadorId(admin.getId());
                h.setMotivo(emissaoAutomatica ? "Emissão automática ligada" : "Emissão automática desligada");
            });
        });
        emissaoService.enfileirarPendentes();
        return resumo();
    }

    @Transactional(readOnly = true)
    public ArquivoDTO documento(Long notaId, TipoDocumentoNotaFiscal tipo) {
        usuarioAutenticado.exigirAdmin();
        NotaFiscalDocumento d = notaFiscalService.documento(notaId, tipo);
        return new ArquivoDTO(d.getNomeArquivo(), d.getContentType(), d.getConteudo());
    }

    /** Alerta diário: nota esperando ação há mais de 24 h (um alerta por dia). */
    public void alertarPendentes() {
        LocalDateTime antes = LocalDateTime.now(clock).minusHours(24);
        long pendentes = notaRepository.countByStatusInAndAtualizadoEmBefore(EnumSet.of(StatusNotaFiscal.AGUARDANDO_EMISSAO,
                StatusNotaFiscal.ERRO_EMISSAO, StatusNotaFiscal.AGUARDANDO_CANCELAMENTO, StatusNotaFiscal.ERRO_CANCELAMENTO), antes);
        if (pendentes == 0) {
            return;
        }
        transactionTemplate.executeWithoutResult(s -> operacaoService.enfileirar(TipoOperacaoPendente.ALERTAR_ADMIN,
                "ALERTA:NFSE:" + LocalDate.now(clock), OperacaoPendenteService.Refs.de()
                        .param("assunto", "Notas fiscais pendentes")
                        .param("detalhe", pendentes + " nota(s) fiscal(is) aguardam emissão ou cancelamento há mais de 24 horas.")));
    }

    private NotaFiscalServico exigirNota(Long notaId) {
        return notaRepository.findById(notaId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Nota fiscal não encontrada."));
    }

    private static String formatarCpf(String cpf) {
        if (cpf == null || cpf.length() != 11) {
            return cpf;
        }
        return cpf.substring(0, 3) + "." + cpf.substring(3, 6) + "." + cpf.substring(6, 9) + "-" + cpf.substring(9);
    }
}
