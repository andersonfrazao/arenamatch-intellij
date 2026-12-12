package br.com.arenamatch.jsf.beans;

import br.com.arenamatch.dto.AdminAssinaturaDetalheDTO;
import br.com.arenamatch.dto.AdminUsuarioResumoDTO;
import br.com.arenamatch.dto.EstenderTesteDTO;
import br.com.arenamatch.dto.PendenciasPagamentoDTO;
import br.com.arenamatch.dto.SimulacaoPagamentoDTO;
import br.com.arenamatch.jsf.client.AdminAssinaturaClient;
import br.com.arenamatch.jsf.client.AdminClient;
import jakarta.annotation.PostConstruct;
import jakarta.faces.view.ViewScoped;
import jakarta.inject.Inject;
import jakarta.inject.Named;
import java.io.Serializable;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import lombok.Getter;
import lombok.Setter;

/** admin-assinaturas.xhtml: assinatura de um usuário (estender teste, reconciliar, simulador) e pendências (ARENA-119). */
@Named
@ViewScoped
public class AdminAssinaturaBean implements Serializable {

    private static final long serialVersionUID = 1L;
    private static final DateTimeFormatter DATA_HORA = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");

    public static final int ABA_USUARIO = 0;
    public static final int ABA_PENDENCIAS = 1;

    @Inject private AdminAssinaturaClient client;
    @Inject private AdminClient adminClient;

    @Getter @Setter private int abaAtiva = ABA_USUARIO;
    @Getter @Setter private String termoBusca;
    @Getter private List<AdminUsuarioResumoDTO> usuarios = new ArrayList<>();
    @Getter private AdminAssinaturaDetalheDTO detalhe;
    @Getter private PendenciasPagamentoDTO pendencias;

    @Getter @Setter private LocalDate novaDataFim;
    @Getter @Setter private Integer dias;
    @Getter @Setter private String motivo;

    @PostConstruct
    public void init() {
        String aba = MensagemTela.parametro("aba");
        abaAtiva = "pendencias".equals(aba) ? ABA_PENDENCIAS : ABA_USUARIO;
        String usuario = MensagemTela.parametro("usuario");
        if (usuario != null && usuario.matches("\\d{1,18}")) {
            abrir(Long.valueOf(usuario));
        }
        carregarPendencias();
    }

    public void buscar() {
        if (termoBusca == null || termoBusca.trim().length() < 3) {
            MensagemTela.aviso("Busca", "Digite pelo menos 3 caracteres.");
            return;
        }
        try {
            usuarios = adminClient.buscarUsuarios(termoBusca.trim());
            if (usuarios.isEmpty()) {
                MensagemTela.aviso("Busca", "Nenhum usuário encontrado.");
            }
        } catch (Exception e) {
            MensagemTela.erro(e, "Falha ao buscar usuários.");
        }
    }

    public void abrir(Long usuarioId) {
        try {
            detalhe = client.detalhe(usuarioId);
            novaDataFim = null;
            dias = null;
            motivo = null;
        } catch (Exception e) {
            MensagemTela.erro(e, "Falha ao carregar a assinatura do usuário.");
        }
    }

    public void estenderTeste() {
        if (detalhe == null) {
            return;
        }
        if (novaDataFim == null && (dias == null || dias <= 0)) {
            MensagemTela.aviso("Estender teste", "Informe a nova data final ou o número de dias.");
            return;
        }
        if (motivo == null || motivo.trim().length() < 5) {
            MensagemTela.aviso("Estender teste", "Informe o motivo (pelo menos 5 caracteres).");
            return;
        }
        EstenderTesteDTO dto = new EstenderTesteDTO();
        dto.setNovaDataFim(novaDataFim);
        dto.setDias(novaDataFim == null ? dias : null);
        dto.setMotivo(motivo.trim());
        try {
            detalhe = client.estenderTeste(detalhe.getUsuarioId(), dto);
            novaDataFim = null;
            dias = null;
            motivo = null;
            MensagemTela.info("Teste estendido", "Novo acesso até o fim do dia " + ultimoDia(detalhe.getDataExpiracao()) + ".");
        } catch (Exception e) {
            MensagemTela.erro(e, "Não foi possível estender o teste.");
        }
    }

    public void reconciliar() {
        if (detalhe == null) {
            return;
        }
        try {
            detalhe = client.reconciliar(detalhe.getUsuarioId());
            MensagemTela.info("Reconciliado", "A situação foi conferida com o Mercado Pago.");
        } catch (Exception e) {
            MensagemTela.erro(e, "Não foi possível reconciliar agora.");
        }
    }

    /** Ações do simulador (só com o gateway simulado). */
    public void simular(String acao, Long assinaturaId, Long pagamentoId) {
        if (detalhe == null) {
            return;
        }
        SimulacaoPagamentoDTO dto = new SimulacaoPagamentoDTO();
        dto.setAcao(acao);
        dto.setAssinaturaId(assinaturaId);
        dto.setPagamentoId(pagamentoId);
        try {
            detalhe = client.simular(detalhe.getUsuarioId(), dto);
            MensagemTela.info("Simulador", "Ação executada: " + acao + ".");
            carregarPendencias();
        } catch (Exception e) {
            MensagemTela.erro(e, "O simulador não conseguiu executar a ação.");
        }
    }

    public void carregarPendencias() {
        try {
            pendencias = client.pendencias();
        } catch (Exception e) {
            MensagemTela.erro(e, "Falha ao carregar as pendências.");
        }
    }

    public void reprocessar(PendenciasPagamentoDTO.Item item) {
        try {
            pendencias = "EVENTO".equals(item.getTipo()) ? client.reprocessarEvento(item.getId())
                    : client.reprocessarOperacao(item.getId());
            MensagemTela.info("Reprocessado", "O item voltou para a fila.");
        } catch (Exception e) {
            MensagemTela.erro(e, "Não foi possível reprocessar.");
        }
    }

    public boolean isPodeEstenderTeste() {
        return detalhe != null && !detalhe.isPagamentoVigente() && detalhe.getPerfil() != br.com.arenamatch.enums.Perfil.ADMIN;
    }

    public String dataHora(LocalDateTime d) {
        return d == null ? "—" : d.format(DATA_HORA);
    }

    /** Fim exclusivo (meia-noite) mostrado como o último dia com acesso. */
    public String ultimoDia(LocalDateTime fimExclusivo) {
        return fimExclusivo == null ? "—" : fimExclusivo.minusSeconds(1).format(DateTimeFormatter.ofPattern("dd/MM/yyyy"));
    }

    public int total(List<?> lista) {
        return lista == null ? 0 : lista.size();
    }
}
