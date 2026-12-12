package br.com.arenamatch.jsf.beans;

import br.com.arenamatch.dto.DadosPortalNotaFiscalDTO;
import br.com.arenamatch.dto.ImportacaoNotaFiscalDTO;
import br.com.arenamatch.dto.NotaFiscalResumoDTO;
import br.com.arenamatch.dto.PaginaNotasFiscaisDTO;
import br.com.arenamatch.dto.ResultadoImportacaoNotaDTO;
import br.com.arenamatch.dto.ResumoNotasFiscaisDTO;
import br.com.arenamatch.enums.StatusNotaFiscal;
import br.com.arenamatch.jsf.client.AdminAssinaturaClient;
import jakarta.annotation.PostConstruct;
import jakarta.faces.view.ViewScoped;
import jakarta.inject.Inject;
import jakarta.inject.Named;
import java.io.Serializable;
import java.math.BigDecimal;
import java.text.NumberFormat;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import lombok.Getter;
import lombok.Setter;
import org.primefaces.PrimeFaces;
import org.primefaces.event.FileUploadEvent;
import org.primefaces.model.StreamedContent;
import org.primefaces.model.file.UploadedFile;

/** admin-notas-fiscais.xhtml (ARENA-110): lista, dados para o portal, importação, reenvio e emissão automática. */
@Named
@ViewScoped
public class AdminNotaFiscalBean implements Serializable {

    private static final long serialVersionUID = 1L;
    private static final DateTimeFormatter DATA = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final DateTimeFormatter DATA_HORA = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");
    private static final int TAMANHO_PAGINA = 20;

    @Inject private AdminAssinaturaClient client;

    @Getter private ResumoNotasFiscaisDTO resumo;
    @Getter private List<NotaFiscalResumoDTO> notas = new ArrayList<>();
    @Getter private long total;
    @Getter private int pagina;

    @Getter @Setter private String situacao = "PENDENTES";
    @Getter @Setter private LocalDate desde;
    @Getter @Setter private LocalDate ate;
    @Getter @Setter private String termo;

    @Getter private NotaFiscalResumoDTO notaSelecionada;
    @Getter private DadosPortalNotaFiscalDTO dadosPortal;
    @Getter private List<String> avisosImportacao = new ArrayList<>();
    /** EMISSAO (XML + PDF), PDF (só PDF) ou CANCELAMENTO (XML do evento). */
    @Getter private String modoImportacao = "EMISSAO";

    private byte[] xml;
    @Getter private String nomeXml;
    private byte[] pdf;
    @Getter private String nomePdf;

    @PostConstruct
    public void init() {
        carregarResumo();
        filtrar();
    }

    public void carregarResumo() {
        try {
            resumo = client.resumoNotas();
        } catch (Exception e) {
            MensagemTela.erro(e, "Falha ao carregar o resumo das notas.");
        }
    }

    public void filtrar() {
        pagina = 0;
        carregarPagina();
    }

    public void carregarPagina() {
        if (desde != null && ate != null && ate.isBefore(desde)) {
            MensagemTela.aviso("Período", "A data final não pode ser antes da inicial.");
            return;
        }
        try {
            PaginaNotasFiscaisDTO p = client.listarNotas(situacao, desde, ate, termo, pagina, TAMANHO_PAGINA);
            notas = p.getItens();
            total = p.getTotal();
        } catch (Exception e) {
            MensagemTela.erro(e, "Falha ao listar as notas fiscais.");
        }
    }

    public void proximaPagina() {
        if ((long) (pagina + 1) * TAMANHO_PAGINA < total) {
            pagina++;
            carregarPagina();
        }
    }

    public void paginaAnterior() {
        if (pagina > 0) {
            pagina--;
            carregarPagina();
        }
    }

    public boolean isTemProxima() {
        return (long) (pagina + 1) * TAMANHO_PAGINA < total;
    }

    public void abrirDadosPortal(NotaFiscalResumoDTO nota) {
        try {
            notaSelecionada = nota;
            dadosPortal = client.dadosPortal(nota.getId());
            PrimeFaces.current().executeScript("PF('dlgPortal').show()");
        } catch (Exception e) {
            MensagemTela.erro(e, "Falha ao carregar os dados da nota.");
        }
    }

    public void abrirImportacao(NotaFiscalResumoDTO nota, String modo) {
        notaSelecionada = nota;
        modoImportacao = modo;
        xml = null;
        nomeXml = null;
        pdf = null;
        nomePdf = null;
        avisosImportacao = new ArrayList<>();
        PrimeFaces.current().executeScript("PF('dlgImportar').show()");
    }

    public void receberXml(FileUploadEvent event) {
        UploadedFile f = event.getFile();
        xml = f.getContent();
        nomeXml = f.getFileName();
    }

    public void receberPdf(FileUploadEvent event) {
        UploadedFile f = event.getFile();
        pdf = f.getContent();
        nomePdf = f.getFileName();
    }

    public void confirmarImportacao() {
        if (notaSelecionada == null) {
            return;
        }
        boolean precisaXml = !"PDF".equals(modoImportacao);
        if (precisaXml && xml == null) {
            MensagemTela.aviso("Importar", "Envie o arquivo XML.");
            return;
        }
        if ("PDF".equals(modoImportacao) && pdf == null) {
            MensagemTela.aviso("Importar", "Envie o arquivo PDF.");
            return;
        }
        ImportacaoNotaFiscalDTO dto = new ImportacaoNotaFiscalDTO();
        dto.setXml(xml);
        dto.setNomeXml(nomeXml);
        dto.setPdf(pdf);
        dto.setNomePdf(nomePdf);
        try {
            ResultadoImportacaoNotaDTO r = switch (modoImportacao) {
                case "PDF" -> client.anexarPdf(notaSelecionada.getId(), dto);
                case "CANCELAMENTO" -> client.importarCancelamento(notaSelecionada.getId(), dto);
                default -> client.importarNota(notaSelecionada.getId(), dto);
            };
            avisosImportacao = r.getAvisos() != null ? r.getAvisos() : new ArrayList<>();
            MensagemTela.info("Nota fiscal", r.getMensagem());
            for (String aviso : avisosImportacao) {
                MensagemTela.aviso("Atenção", aviso);
            }
            PrimeFaces.current().executeScript("PF('dlgImportar').hide()");
            carregarResumo();
            carregarPagina();
        } catch (Exception e) {
            MensagemTela.erro(e, "A importação não foi concluída.");
        }
    }

    public void reenviar(NotaFiscalResumoDTO nota) {
        try {
            client.reenviarNota(nota.getId());
            MensagemTela.info("Reenvio", "O e-mail com a nota foi colocado na fila.");
        } catch (Exception e) {
            MensagemTela.erro(e, "Não foi possível reenviar.");
        }
    }

    public void emitir(NotaFiscalResumoDTO nota) {
        try {
            client.emitirNota(nota.getId());
            MensagemTela.info("Emissão", "Nota emitida pelo emissor.");
            carregarResumo();
            carregarPagina();
        } catch (Exception e) {
            MensagemTela.erro(e, "Não foi possível emitir.");
            carregarPagina();
        }
    }

    public void cancelar(NotaFiscalResumoDTO nota) {
        try {
            client.cancelarNota(nota.getId());
            MensagemTela.info("Cancelamento", "Nota cancelada pelo emissor.");
            carregarResumo();
            carregarPagina();
        } catch (Exception e) {
            MensagemTela.erro(e, "Não foi possível cancelar.");
            carregarPagina();
        }
    }

    public void alternarAutomacao() {
        if (resumo == null) {
            return;
        }
        try {
            resumo = client.configurarNfse(!resumo.isEmissaoAutomatica());
            MensagemTela.info("Emissão automática", resumo.isEmissaoAutomatica() ? "Ligada: as notas pendentes entraram na fila."
                    : "Desligada: as notas voltam a ser emitidas pelo portal.");
            carregarPagina();
        } catch (Exception e) {
            MensagemTela.erro(e, "Não foi possível alterar a emissão automática.");
        }
    }

    public StreamedContent baixar(Long notaId, String formato) {
        try {
            return MensagemTela.arquivo(client.documentoNota(notaId, formato));
        } catch (Exception e) {
            MensagemTela.erro(e, "Não foi possível baixar o arquivo.");
            return null;
        }
    }

    // ------------------------------------------------------------------ apresentação

    public boolean podeImportar(NotaFiscalResumoDTO n) {
        return n.getStatus() == StatusNotaFiscal.AGUARDANDO_EMISSAO || n.getStatus() == StatusNotaFiscal.ERRO_EMISSAO;
    }

    public boolean podeImportarCancelamento(NotaFiscalResumoDTO n) {
        return n.getStatus() == StatusNotaFiscal.AGUARDANDO_CANCELAMENTO || n.getStatus() == StatusNotaFiscal.ERRO_CANCELAMENTO;
    }

    public String rotulo(StatusNotaFiscal s) {
        return switch (s) {
            case AGUARDANDO_EMISSAO -> "Aguardando emissão";
            case PROCESSANDO -> "Processando";
            case EMITIDA -> "Emitida";
            case ERRO_EMISSAO -> "Erro na emissão";
            case DISPENSADA -> "Dispensada";
            case AGUARDANDO_CANCELAMENTO -> "Aguardando cancelamento";
            case CANCELANDO -> "Cancelando";
            case CANCELADA -> "Cancelada";
            case ERRO_CANCELAMENTO -> "Erro no cancelamento";
        };
    }

    public String classe(StatusNotaFiscal s) {
        return switch (s) {
            case EMITIDA -> "am-chip--success";
            case AGUARDANDO_EMISSAO, PROCESSANDO, AGUARDANDO_CANCELAMENTO, CANCELANDO -> "am-chip--warning";
            case DISPENSADA, CANCELADA -> "am-chip--neutro";
            default -> "am-chip--danger";
        };
    }

    public List<String> getSituacoes() {
        List<String> lista = new ArrayList<>(List.of("PENDENTES", "TODAS"));
        for (StatusNotaFiscal s : StatusNotaFiscal.values()) {
            lista.add(s.name());
        }
        return lista;
    }

    public String rotuloSituacao(String s) {
        return switch (s) {
            case "PENDENTES" -> "Pendentes de ação";
            case "TODAS" -> "Todas";
            default -> rotulo(StatusNotaFiscal.valueOf(s));
        };
    }

    public String data(Object d) {
        if (d instanceof LocalDateTime dt) {
            return dt.format(DATA_HORA);
        }
        if (d instanceof LocalDate ld) {
            return ld.format(DATA);
        }
        return "—";
    }

    public String moeda(BigDecimal valor) {
        if (valor == null) {
            return "—";
        }
        NumberFormat f = NumberFormat.getNumberInstance(Locale.of("pt", "BR"));
        f.setMinimumFractionDigits(2);
        f.setMaximumFractionDigits(2);
        return f.format(valor);
    }
}
