package br.com.arenamatch.jsf.beans;

import br.com.arenamatch.dto.CheckoutDTO;
import br.com.arenamatch.dto.CobrancaResumoDTO;
import br.com.arenamatch.dto.ContratacaoDTO;
import br.com.arenamatch.dto.MinhaAssinaturaDTO;
import br.com.arenamatch.dto.NotaFiscalResumoDTO;
import br.com.arenamatch.dto.PreviaCancelamentoDTO;
import br.com.arenamatch.dto.ProtocoloDTO;
import br.com.arenamatch.enums.EstadoAssinatura;
import br.com.arenamatch.enums.ModalidadeAssinatura;
import br.com.arenamatch.jsf.client.AssinaturaClient;
import jakarta.annotation.PostConstruct;
import jakarta.faces.view.ViewScoped;
import jakarta.inject.Inject;
import jakarta.inject.Named;
import java.io.Serializable;
import java.math.BigDecimal;
import java.text.NumberFormat;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import lombok.Getter;
import lombok.Setter;
import org.primefaces.PrimeFaces;
import org.primefaces.model.StreamedContent;

/**
 * Tela "Minha assinatura" (ARENA-114). Só apresentação: o que pode ser feito vem decidido da API (pode*), e toda
 * validação real acontece no backend.
 */
@Named
@ViewScoped
public class MinhaAssinaturaBean implements Serializable {

    private static final long serialVersionUID = 1L;
    private static final DateTimeFormatter DATA = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final DateTimeFormatter DATA_HORA = DateTimeFormatter.ofPattern("dd/MM/yyyy 'às' HH:mm");

    @Inject private AssinaturaClient assinaturaClient;
    @Inject private SessaoBean sessaoBean;

    @Getter private MinhaAssinaturaDTO assinatura;
    @Getter private List<CobrancaResumoDTO> cobrancas = new ArrayList<>();
    @Getter private List<NotaFiscalResumoDTO> notas = new ArrayList<>();
    @Getter private PreviaCancelamentoDTO previa;
    @Getter private ProtocoloDTO ultimoProtocolo;
    @Getter private boolean erroCarregamento;

    // formulário de contratação
    @Getter @Setter private String modalidade = ModalidadeAssinatura.CARTAO_RECORRENTE.name();
    @Getter @Setter private String cpf;
    @Getter @Setter private String emailPagador;
    @Getter @Setter private boolean aceiteTermos;
    @Getter @Setter private String motivoCancelamento;

    @PostConstruct
    public void init() {
        carregar();
    }

    public void carregar() {
        try {
            assinatura = assinaturaClient.minha();
            cobrancas = assinaturaClient.cobrancas();
            notas = assinaturaClient.notasFiscais();
            erroCarregamento = false;
            if (emailPagador == null && assinatura != null) {
                emailPagador = assinatura.getEmailSugerido();
            }
            if (assinatura != null) {
                sessaoBean.atualizarPlano(assinatura.getPlanoAssinatura(), assinatura.getStatusPagamento(), assinatura.getAcessoAte());
            }
        } catch (Exception e) {
            erroCarregamento = true;
            MensagemTela.erro(e, "Não foi possível carregar a sua assinatura agora.");
        }
    }

    // ------------------------------------------------------------------ ações

    public void assinar() {
        if (!aceiteTermos) {
            MensagemTela.aviso("Termos", "Para assinar, aceite os termos de uso e a política de privacidade.");
            return;
        }
        if (assinatura != null && !assinatura.isCpfCadastrado() && (cpf == null || cpf.replaceAll("\\D", "").length() != 11)) {
            MensagemTela.aviso("CPF", "Informe o CPF (11 dígitos) para a nota fiscal.");
            return;
        }
        ContratacaoDTO dto = new ContratacaoDTO();
        dto.setModalidade(ModalidadeAssinatura.valueOf(modalidade));
        dto.setCpf(cpf);
        dto.setEmailPagador(emailPagador);
        dto.setAceiteTermos(true);
        dto.setVersaoTermos(assinatura != null ? assinatura.getVersaoTermos() : null);
        try {
            CheckoutDTO checkout = assinaturaClient.contratar(dto);
            MensagemTela.redirecionar(checkout.getUrl());
        } catch (Exception e) {
            MensagemTela.erro(e, "Não foi possível abrir o pagamento.");
        }
    }

    public void continuarPagamento() {
        if (assinatura != null && assinatura.getCheckoutPendenteUrl() != null) {
            MensagemTela.redirecionar(assinatura.getCheckoutPendenteUrl());
        }
    }

    public void pagarProximoPeriodo() {
        try {
            MensagemTela.redirecionar(assinaturaClient.pagarProximoPeriodo().getUrl());
        } catch (Exception e) {
            MensagemTela.erro(e, "Não foi possível gerar o pagamento.");
        }
    }

    public void abrirCancelamento() {
        try {
            previa = assinaturaClient.previaCancelamento();
            motivoCancelamento = null;
            PrimeFaces.current().executeScript("PF('dlgCancelar').show()");
        } catch (Exception e) {
            MensagemTela.erro(e, "Não foi possível abrir o cancelamento.");
        }
    }

    public void confirmarCancelamento() {
        try {
            ultimoProtocolo = assinaturaClient.cancelar(motivoCancelamento);
            PrimeFaces.current().executeScript("PF('dlgCancelar').hide()");
            MensagemTela.info("Cancelamento recebido", "Protocolo " + ultimoProtocolo.getProtocolo()
                    + ". Não haverá novas cobranças" + (ultimoProtocolo.getAcessoAte() != null
                    ? " e o PRO continua até " + fim(ultimoProtocolo.getAcessoAte()) : "") + ".");
            carregar();
        } catch (Exception e) {
            MensagemTela.erro(e, "Não foi possível cancelar agora.");
        }
    }

    public void confirmarArrependimento() {
        try {
            ultimoProtocolo = assinaturaClient.arrepender(motivoCancelamento);
            PrimeFaces.current().executeScript("PF('dlgCancelar').hide(); PF('dlgArrepender').hide()");
            MensagemTela.info("Desistência recebida", "Protocolo " + ultimoProtocolo.getProtocolo()
                    + ". A devolução de R$ " + moeda(ultimoProtocolo.getValorDevolver()) + " foi solicitada.");
            carregar();
        } catch (Exception e) {
            MensagemTela.erro(e, "Não foi possível registrar a desistência agora.");
        }
    }

    public void reativar() {
        if (assinatura == null) {
            return;
        }
        if (assinatura.getModalidade() == ModalidadeAssinatura.PIX_MENSAL) {
            try {
                assinaturaClient.reativarPix();
                MensagemTela.info("Assinatura reativada", "O cancelamento foi desfeito.");
                carregar();
            } catch (Exception e) {
                MensagemTela.erro(e, "Não foi possível reativar agora.");
            }
            return;
        }
        // Cartão: nova autorização no Mercado Pago, começando no fim do período já pago (sem cobrança dupla).
        modalidade = ModalidadeAssinatura.CARTAO_RECORRENTE.name();
        assinar();
    }

    public StreamedContent baixarNota(Long notaId, String formato) {
        try {
            return MensagemTela.arquivo(assinaturaClient.documentoNota(notaId, formato));
        } catch (Exception e) {
            MensagemTela.erro(e, "Não foi possível baixar a nota.");
            return null;
        }
    }

    // ------------------------------------------------------------------ apresentação

    public boolean isCartaoSelecionado() {
        return ModalidadeAssinatura.CARTAO_RECORRENTE.name().equals(modalidade);
    }

    public boolean isTemAssinatura() {
        return assinatura != null && assinatura.getEstado() != null;
    }

    public String getTituloPlano() {
        if (assinatura == null || assinatura.getPlanoAssinatura() == null) {
            return "Básico";
        }
        return switch (assinatura.getPlanoAssinatura()) {
            case TRIAL -> "Período de teste";
            case PRO -> "PRO";
            case PREMIUM -> "Premium";
            case BASICO -> "Básico";
        };
    }

    public String getDescricaoAcesso() {
        if (assinatura == null) {
            return "";
        }
        String ate = assinatura.getAcessoAte() != null ? fim(assinatura.getAcessoAte()) : null;
        return switch (assinatura.getOrigemAcesso() == null ? "NENHUM" : assinatura.getOrigemAcesso()) {
            case "TESTE" -> "Teste gratuito com todos os recursos até " + ate + ".";
            case "PAGAMENTO" -> assinatura.getEstado() == EstadoAssinatura.CANCELAMENTO_AGENDADO
                    ? "Cancelada: o PRO continua até " + ate + ", sem novas cobranças."
                    : "Recursos PRO liberados até " + ate + ".";
            case "TOLERANCIA" -> "Pagamento pendente: o PRO continua até " + ate + ". Regularize para não perder os recursos.";
            default -> "Plano Básico: agenda, busca, desafios, chat e registro manual de jogos. Seus dados ficam guardados.";
        };
    }

    public String getRotuloEstado() {
        if (assinatura == null || assinatura.getEstado() == null) {
            return null;
        }
        return switch (assinatura.getEstado()) {
            case ATIVA -> "Ativa";
            case EM_ATRASO -> "Pagamento pendente";
            case CANCELAMENTO_AGENDADO -> "Cancelamento agendado";
            default -> assinatura.getEstado().name();
        };
    }

    public String getClasseEstado() {
        if (assinatura == null || assinatura.getEstado() == null) {
            return "";
        }
        return switch (assinatura.getEstado()) {
            case ATIVA -> "am-chip--success";
            case EM_ATRASO, CANCELAMENTO_AGENDADO -> "am-chip--warning";
            default -> "am-chip--danger";
        };
    }

    public String getRotuloModalidade() {
        if (assinatura == null || assinatura.getModalidade() == null) {
            return "";
        }
        return assinatura.getModalidade() == ModalidadeAssinatura.PIX_MENSAL ? "Pix (30 dias)" : "Cartão (renovação mensal)";
    }

    public String rotuloCobranca(CobrancaResumoDTO c) {
        return switch (c.getEstado()) {
            case QUITADA -> "Paga";
            case ABERTA -> "Em aberto";
            case VENCIDA -> "Vencida";
            case CANCELADA -> "Cancelada";
            case REVERTIDA -> "Devolvida";
        };
    }

    public String classeCobranca(CobrancaResumoDTO c) {
        return switch (c.getEstado()) {
            case QUITADA -> "am-chip--success";
            case ABERTA -> "am-chip--warning";
            default -> "am-chip--danger";
        };
    }

    public String rotuloNota(NotaFiscalResumoDTO n) {
        return switch (n.getStatus()) {
            case EMITIDA -> "Emitida";
            case CANCELADA -> "Cancelada";
            case DISPENSADA -> "Não emitida (pagamento devolvido)";
            case AGUARDANDO_CANCELAMENTO, CANCELANDO, ERRO_CANCELAMENTO -> "Em cancelamento";
            default -> "Em emissão";
        };
    }

    public String data(LocalDateTime d) {
        return d == null ? "—" : d.format(DATA);
    }

    public String dataHora(LocalDateTime d) {
        return d == null ? "—" : d.format(DATA_HORA);
    }

    /** Último dia coberto (o fim guardado é exclusivo: 00:00 do dia seguinte). */
    public String fim(LocalDateTime fimExclusivo) {
        return fimExclusivo == null ? "—" : fimExclusivo.minusSeconds(1).format(DATA);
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
