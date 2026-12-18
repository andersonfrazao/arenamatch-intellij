package br.com.arenamatch.jsf.beans;

import java.io.Serializable;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.List;
import br.com.arenamatch.jsf.client.ChatClient;
import br.com.arenamatch.jsf.client.NotificacaoClient;
import br.com.arenamatch.dto.NotificacaoDTO;
import br.com.arenamatch.dto.UsuarioDTO;
import br.com.arenamatch.enums.Perfil;
import br.com.arenamatch.enums.PlanoAssinatura;
import br.com.arenamatch.enums.StatusPagamento;
import jakarta.enterprise.context.SessionScoped;
import jakarta.faces.context.FacesContext;
import jakarta.inject.Inject;
import jakarta.inject.Named;
import lombok.Getter;

@Named
@SessionScoped
public class SessaoBean implements Serializable {

    // Fixo para que a sessão gravada pelo Tomcat (SESSIONS.ser) continue válida depois de mudanças compatíveis na classe.
    private static final long serialVersionUID = 1L;

    @Getter 
    private UsuarioDTO usuarioLogado;

    @Getter
    private String tokenJwt;
    
    @Getter @lombok.Setter
    private Long qtdMensagensNaoLidas = 0L;
    
    @Getter @lombok.Setter
    private Integer qtdNotificacoes = 0;
    
    @Inject private ChatClient chatClient;
    @Inject private NotificacaoClient notificacaoClient;

    public boolean isLogado() {
        return usuarioLogado != null;
    }

    public boolean isAdmin() {
        return usuarioLogado != null && Perfil.ADMIN.equals(usuarioLogado.getPerfil());
    }

    public boolean isPossuiTime() {
        return usuarioLogado != null && usuarioLogado.getIdTime() != null;
    }

    /** Texto da tela bloqueada da Gestão de Time. A autorização real fica no backend (ARENA-105). */
    public String getMensagemBloqueioGestaoTime() {
        atualizarTrialLocalSeExpirado();
        if (usuarioLogado == null) return "Entre para acessar a gestão do seu time.";
        return isPagamentoPendente()
                ? "Regularize o pagamento do plano PRO para reativar a gestão do seu time."
                : "Assine o plano PRO para acessar a gestão do seu time!";
    }

    public String getAcaoBloqueioGestaoTime() {
        return isPagamentoPendente() ? "Regularizar acesso" : "Conhecer o plano PRO";
    }

    private boolean isPagamentoPendente() {
        return usuarioLogado != null && usuarioLogado.getPlanoAssinatura() != null
                && usuarioLogado.getPlanoAssinatura().incluiPro()
                && !isPagoVigente();
    }

    /**
     * PRO/PREMIUM pago e dentro do prazo. ATRASADO é a tolerância depois de uma falha de pagamento: o acesso continua
     * até a data de expiração (ARENA-113). Espelha AssinaturaService, só para apresentação.
     */
    private boolean isPagoVigente() {
        return usuarioLogado != null && usuarioLogado.getPlanoAssinatura() != null
                && usuarioLogado.getPlanoAssinatura().incluiPro()
                && (usuarioLogado.getStatusPagamento() == StatusPagamento.PAGO
                    || usuarioLogado.getStatusPagamento() == StatusPagamento.ATRASADO)
                && usuarioLogado.getDataExpiracao() != null
                && LocalDateTime.now().isBefore(usuarioLogado.getDataExpiracao());
    }

    /** Pagamento em tolerância: o PRO continua, mas a tela avisa para regularizar. */
    public boolean isPagamentoEmTolerancia() {
        return isPagoVigente() && usuarioLogado.getStatusPagamento() == StatusPagamento.ATRASADO;
    }

    /** Atualiza o plano da sessão depois de uma confirmação de pagamento ou cancelamento (dados vindos da API). */
    public void atualizarPlano(PlanoAssinatura plano, StatusPagamento status, LocalDateTime dataExpiracao) {
        if (usuarioLogado == null) {
            return;
        }
        usuarioLogado.setPlanoAssinatura(plano);
        usuarioLogado.setStatusPagamento(status);
        usuarioLogado.setDataExpiracao(dataExpiracao);
        usuarioLogado.setExpirado(plano == PlanoAssinatura.BASICO);
    }

    public String getPlanoAssinaturaLabel() {
        atualizarTrialLocalSeExpirado();

        if (usuarioLogado == null || usuarioLogado.getPlanoAssinatura() == null) {
            return "Básico";
        }

        return switch (usuarioLogado.getPlanoAssinatura()) {
            case TRIAL -> "Período de teste";
            case PRO -> "Pró";
            case PREMIUM -> "Premium";
            case BASICO -> "Básico";
        };
    }

    public boolean isPlanoPagoAtivo() {
        return isPagoVigente();
    }

    public String getResumoPlano() {
        atualizarTrialLocalSeExpirado();

        if (usuarioLogado == null) {
            return "";
        }

        PlanoAssinatura plano = usuarioLogado.getPlanoAssinatura();
        if (isPagamentoEmTolerancia()) {
            return "Pagamento pendente";
        }
        if (isPagoVigente()) {
            return plano == PlanoAssinatura.PREMIUM ? "Recursos PREMIUM ativos" : "Recursos PRO ativos";
        }

        if (plano == PlanoAssinatura.BASICO || usuarioLogado.isExpirado()) {
            return "Acesso limitado";
        }

        Long diasRestantes = getDiasRestantesPlano();
        if (diasRestantes == null) {
            return "Plano ativo";
        }

        if (diasRestantes == 0) {
            return "Expira hoje";
        }

        return diasRestantes == 1 ? "1 dia restante" : diasRestantes + " dias restantes";
    }

    public Long getDiasRestantesPlano() {
        if (usuarioLogado == null || usuarioLogado.getDataExpiracao() == null) {
            return null;
        }

        long dias = ChronoUnit.DAYS.between(LocalDate.now(), usuarioLogado.getDataExpiracao().toLocalDate());
        return Math.max(dias, 0);
    }

    public String getPlanoCssClass() {
        atualizarTrialLocalSeExpirado();

        if (usuarioLogado == null || usuarioLogado.getPlanoAssinatura() == null) {
            return "basico";
        }

        if (isPagoVigente()) {
            return "pro";
        }

        if (usuarioLogado.isExpirado()) {
            return "basico";
        }

        return switch (usuarioLogado.getPlanoAssinatura()) {
            case TRIAL -> "trial";
            case PRO -> "pro";
            case PREMIUM -> "pro";
            case BASICO -> "basico";
        };
    }

    /**
     * Etiqueta de "Recursos PRO" no menu (ARENA-105): ATIVADO, EM_TESTE ou BLOQUEADO.
     * Só apresentação; a autorização real é feita no backend (AssinaturaService).
     */
    public String getEstadoRecursosPro() {
        if (!isAcessoCompleto()) {
            return "BLOQUEADO";
        }
        return usuarioLogado.getPlanoAssinatura() == PlanoAssinatura.TRIAL ? "EM_TESTE" : "ATIVADO";
    }

    /** Etiqueta de "Recursos PREMIUM" no menu: plano PREMIUM com pagamento em dia. */
    public boolean isPremiumAtivo() {
        return usuarioLogado != null
                && usuarioLogado.getPlanoAssinatura() == PlanoAssinatura.PREMIUM
                && isPagoVigente();
    }

    public boolean isAcessoCompleto() {
        atualizarTrialLocalSeExpirado();

        if (usuarioLogado == null) {
            return false;
        }

        // ARENA-121: o perfil ADMIN não dá acesso PRO (a conta ADMIN nem usa as telas de time).
        boolean proValido = isPagoVigente();
        boolean trialValido = usuarioLogado.getPlanoAssinatura() == PlanoAssinatura.TRIAL
                && usuarioLogado.getStatusPagamento() == StatusPagamento.TRIAL
                && usuarioLogado.getDataExpiracao() != null
                && LocalDateTime.now().isBefore(usuarioLogado.getDataExpiracao());

        return proValido || trialValido;
    }

    private void atualizarTrialLocalSeExpirado() {
        if (usuarioLogado == null
                || usuarioLogado.getPlanoAssinatura() != PlanoAssinatura.TRIAL
                || usuarioLogado.getDataExpiracao() == null
                || LocalDateTime.now().isBefore(usuarioLogado.getDataExpiracao())) {
            return;
        }

        usuarioLogado.setPlanoAssinatura(PlanoAssinatura.BASICO);
        usuarioLogado.setStatusPagamento(StatusPagamento.EXPIRADO);
        usuarioLogado.setExpirado(true);
    }

    // SETTER MANUAL PARA GARANTIR A SEGURANÇA
    public void setUsuarioLogado(UsuarioDTO usuarioLogado) {
        this.usuarioLogado = usuarioLogado;
        
        if (usuarioLogado != null) {
            // Garante que o atributo de autenticação seja injetado na sessão HTTP real
            FacesContext context = FacesContext.getCurrentInstance();
            if (context != null) {
                context.getExternalContext().getSessionMap().put("usuarioAutenticado", true);
                context.getExternalContext().getSessionMap().put("usuarioLogado", usuarioLogado);
            }
        }
    }

    public void setTokenJwt(String tokenJwt) {
        this.tokenJwt = tokenJwt;

        FacesContext context = FacesContext.getCurrentInstance();
        if (context != null) {
            context.getExternalContext().getSessionMap().put("jwtToken", tokenJwt);
        }

        atualizarNotificacoesChat();
    }
    
    public String logout() {
        this.usuarioLogado = null;
        this.tokenJwt = null;
        FacesContext context = FacesContext.getCurrentInstance();
        if (context != null) {
            context.getExternalContext().invalidateSession();
        }
        try {
            org.springframework.security.core.context.SecurityContextHolder.clearContext();
        } catch (Exception e) {}
        
        return "/login.xhtml?faces-redirect=true";
    }

    public void atualizarNotificacoesChat() {
        try {
            if (isLogado() && getUsuarioLogado().getIdTime() != null) {
                this.qtdMensagensNaoLidas = chatClient.contarNaoLidasGeral(getUsuarioLogado().getIdTime());
            } else {
                this.qtdMensagensNaoLidas = 0L;
            }
        } catch (Exception e) {
            this.qtdMensagensNaoLidas = 0L;
        }
    }
    
    public void atualizarNotificacoesGlobais() {
        try {
            if (this.isLogado()) {
                Long meuTimeId = this.getUsuarioLogado().getIdTime();
                List<NotificacaoDTO> pendentes = notificacaoClient.buscarNotificacoes(meuTimeId);
                this.qtdNotificacoes = pendentes != null ? pendentes.size() : 0;
                //org.primefaces.PrimeFaces.current().ajax().update("painelNotificacoesGlobais");
                org.primefaces.PrimeFaces.current().ajax().update("@([id$=painelNotificacoesGlobais])");
            }
        } catch (Exception e) {
            e.printStackTrace();
        }
    }
}
