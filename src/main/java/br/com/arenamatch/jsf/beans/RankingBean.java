package br.com.arenamatch.jsf.beans;

import java.io.Serializable;
import java.math.BigDecimal;
import java.text.NumberFormat;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import br.com.arenamatch.jsf.client.AgendaClient;
import br.com.arenamatch.jsf.client.TimeClient;
import br.com.arenamatch.dto.JogoRealizadoDTO;
import br.com.arenamatch.dto.ScoutDTO;
import br.com.arenamatch.dto.TimeDTO;
import br.com.arenamatch.enums.OrigemPartida;
import br.com.arenamatch.enums.OrigemScout;
import br.com.arenamatch.enums.PeriodoScout;
import jakarta.annotation.PostConstruct;
import jakarta.faces.view.ViewScoped;
import jakarta.inject.Inject;
import jakarta.inject.Named;
import lombok.Getter;

@Named
@ViewScoped
public class RankingBean implements Serializable {
    private static final Locale LOCALE_BR = Locale.of("pt", "BR");
    @Getter @lombok.Setter private br.com.arenamatch.enums.Modalidade modalidade = br.com.arenamatch.enums.Modalidade.FUTEBOL_CAMPO;

    public br.com.arenamatch.enums.Modalidade[] getModalidades() { return br.com.arenamatch.enums.Modalidade.values(); }

    public void alterarModalidade() {
        erroCarga = false;
        scout = null; jogosRealizados = new ArrayList<>(); temMaisJogos = false;
        if (sessaoBean.isAcessoCompleto()) {
            carregarRanking();
            if (isScoutAtivo() && sessaoBean.isPossuiTime()) carregarScout();
        }
    }
    @Inject private TimeClient timeClient;
    @Inject private SessaoBean sessaoBean;
    @Inject private AgendaClient agendaClient;
    @Getter private List<TimeDTO> ranking;
    @Getter private ScoutDTO scout;
    // ARENA-72: aba do Meu Scout (Geral = tudo somado; Arena Match; Partidas externas) e período.
    @Getter private OrigemScout origem = OrigemScout.TOTAL;
    @Getter @lombok.Setter private PeriodoScout periodo = PeriodoScout.TODO_PERIODO;
    @Getter private List<JogoRealizadoDTO> jogosRealizados = new ArrayList<>();
    @Getter private boolean temMaisJogos;
    private int paginaJogos;
    @Getter private String abaAtiva = "ranking";
    // Falha ao consultar o backend: a tela mostra um aviso com "Tentar novamente" em vez de quebrar.
    @Getter private boolean erroCarga;

    @PostConstruct
    public void init() {
        if (sessaoBean.isAcessoCompleto()) {
            definirModalidadeDoTime();
            carregarRanking();
        } else {
            this.ranking = List.of();
        }
        // Link "Meu Scout" do menu (ARENA-105): /ranking.xhtml?aba=scout abre direto nessa aba.
        jakarta.faces.context.FacesContext contexto = jakarta.faces.context.FacesContext.getCurrentInstance();
        if (contexto != null && "scout".equals(contexto.getExternalContext().getRequestParameterMap().get("aba"))) {
            exibirScout();
        }
    }

    // ARENA-99: abre na modalidade do time. Com o padrão fixo (Futebol de Campo), um time só de
    // Society via ranking vazio e scout zerado mesmo depois de jogos confirmados.
    private void definirModalidadeDoTime() {
        if (!sessaoBean.isPossuiTime()) {
            return;
        }
        try {
            var meuTime = agendaClient.buscarMeuTime(sessaoBean.getUsuarioLogado().getId());
            if (meuTime != null && meuTime.getModalidades() != null && !meuTime.getModalidades().isEmpty()
                    && !meuTime.getModalidades().contains(modalidade)) {
                modalidade = meuTime.getModalidades().get(0);
            }
        } catch (Exception e) {
            // Sem o time, mantém a modalidade padrão; o ranking continua utilizável.
        }
    }

    public void exibirRanking() {
        abaAtiva = "ranking";
        erroCarga = false;
        if (sessaoBean.isAcessoCompleto() && ranking.isEmpty()) {
            carregarRanking();
        }
    }

    public void exibirScout() {
        abaAtiva = "scout";
        erroCarga = false;
        if (sessaoBean.isAcessoCompleto() && sessaoBean.isPossuiTime() && scout == null) {
            carregarScout();
        }
    }

    public void tentarNovamente() {
        alterarModalidade();
    }

    public boolean isRankingAtivo() {
        return "ranking".equals(abaAtiva);
    }

    public boolean isScoutAtivo() {
        return "scout".equals(abaAtiva);
    }

    public PeriodoScout[] getPeriodos() { return PeriodoScout.values(); }

    /** Aba "Geral": todos os jogos, Arena Match e partidas externas somados. */
    public void exibirScoutGeral() {
        trocarOrigem(OrigemScout.TOTAL);
    }

    /** Aba "Arena Match": partidas combinadas pelo app, as mesmas do ranking. */
    public void exibirScoutMatch() {
        trocarOrigem(OrigemScout.MATCH);
    }

    /** Aba "Partidas externas": jogos registrados pelo próprio time. */
    public void exibirScoutExternas() {
        trocarOrigem(OrigemScout.MANUAL);
    }

    public boolean isScoutGeral() {
        return origem == OrigemScout.TOTAL;
    }

    public boolean isScoutMatch() {
        return origem == OrigemScout.MATCH;
    }

    public boolean isScoutExternas() {
        return origem == OrigemScout.MANUAL;
    }

    /** Partida externa (registrada pelo time): mostra mando, local e taxa gravados no registro. */
    public boolean isExterna(JogoRealizadoDTO jogo) {
        return jogo != null && jogo.getOrigem() == OrigemPartida.MANUAL;
    }

    private void trocarOrigem(OrigemScout novaOrigem) {
        if (origem == novaOrigem && scout != null) return;
        origem = novaOrigem;
        alterarFiltrosScout();
    }

    /** Período mudou (ou a aba): recarrega os números e a lista de jogos. */
    public void alterarFiltrosScout() {
        erroCarga = false;
        if (sessaoBean.isAcessoCompleto() && sessaoBean.isPossuiTime()) {
            carregarScout();
        }
    }

    /** Mesmos rótulos do cartão do jogo registrado na agenda. */
    /** "(Mandante)" ou "(Visitante)" depois do nome do adversário, no cartão da partida externa. */
    public String mandoDoJogo(JogoRealizadoDTO jogo) {
        return jogo == null || jogo.getMando() == null ? "" : "(" + jogo.getMando().getDescricao() + ")";
    }

    public String campoDoJogo(JogoRealizadoDTO jogo) {
        String campo = jogo == null || jogo.getNomeCampo() == null ? "" : jogo.getNomeCampo().trim();
        return campo.isEmpty() ? "Não informado" : campo;
    }

    /** Taxas da aba: "+R$ 730,00" (recebeu como mandante), "-R$ 550,00" (pagou como visitante) ou "R$ 0,00". */
    public String getTaxasTexto() {
        BigDecimal saldo = saldoTaxas();
        String valor = NumberFormat.getCurrencyInstance(LOCALE_BR).format(saldo.abs()).replace(' ', ' ');
        return switch (saldo.signum()) {
            case 1 -> "+" + valor;
            case -1 -> "-" + valor;
            default -> valor;
        };
    }

    public String getTaxasCss() {
        return switch (saldoTaxas().signum()) {
            case 1 -> "dsp-metrica--receita";
            case -1 -> "dsp-metrica--despesa";
            default -> "";
        };
    }

    private BigDecimal saldoTaxas() {
        return scout == null || scout.getSaldoTaxas() == null ? BigDecimal.ZERO : scout.getSaldoTaxas();
    }

    private void carregarScout() {
        this.paginaJogos = 0;
        this.jogosRealizados = new ArrayList<>();
        this.temMaisJogos = false;
        try {
            this.scout = timeClient.buscarMeuScout(modalidade, origem, periodo);
        } catch (Exception e) {
            this.scout = null;
            erroCarga = true;
            return;
        }
        carregarPaginaDeJogos();
    }

    public void carregarMaisJogos() {
        if (!temMaisJogos) {
            return;
        }

        erroCarga = false;
        paginaJogos++;
        if (!carregarPaginaDeJogos()) {
            paginaJogos--;
        }
    }

    private boolean carregarPaginaDeJogos() {
        try {
            var resultado = timeClient.buscarJogosRealizadosDoScout(paginaJogos, modalidade, origem, periodo);
            this.jogosRealizados.addAll(resultado.getJogos());
            this.temMaisJogos = resultado.isTemMais();
            return true;
        } catch (Exception e) {
            erroCarga = true;
            return false;
        }
    }

    private void carregarRanking() {
        try {
            this.ranking = timeClient.buscarRankingGeral(modalidade);
        } catch (Exception e) {
            this.ranking = List.of();
            erroCarga = true;
        }
    }
}
