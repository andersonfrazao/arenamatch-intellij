package br.com.arenamatch.jsf.beans;

import br.com.arenamatch.dto.AdversarioVinculoDTO;
import br.com.arenamatch.dto.JogoVinculadoDTO;
import br.com.arenamatch.dto.PedidoVinculoDTO;
import br.com.arenamatch.dto.ReconhecimentoJogoDTO;
import br.com.arenamatch.dto.SolicitarVinculoDTO;
import br.com.arenamatch.dto.TimeVinculoDTO;
import br.com.arenamatch.dto.VinculosDTO;
import br.com.arenamatch.enums.SituacaoReconhecimento;
import br.com.arenamatch.jsf.client.VinculoClient;
import jakarta.annotation.PostConstruct;
import jakarta.faces.application.FacesMessage;
import jakarta.faces.context.FacesContext;
import jakarta.faces.view.ViewScoped;
import jakarta.inject.Inject;
import jakarta.inject.Named;
import java.io.Serializable;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.function.Supplier;
import lombok.Getter;
import lombok.Setter;
import lombok.extern.slf4j.Slf4j;
import org.primefaces.PrimeFaces;
import org.springframework.web.client.RestClientResponseException;

/**
 * Tela de vínculos do adversário externo (ARENA-73). Só guarda o estado da tela; as regras ficam na API.
 */
@Slf4j
@Named
@ViewScoped
public class VinculoBean implements Serializable {
    @Inject private VinculoClient vinculoClient;

    @Getter private VinculosDTO vinculos = new VinculosDTO();
    @Getter private boolean erroCarga;

    // "Tenho um código de convite"
    @Getter @Setter private String codigo;

    // Diálogo "Vincular": nomes do adversário e time escolhido.
    @Getter private AdversarioVinculoDTO adversarioBase;
    @Getter @Setter private String termoBusca;
    @Getter private List<TimeVinculoDTO> timesEncontrados = new ArrayList<>();
    @Getter private boolean buscaFeita;
    @Getter private TimeVinculoDTO timeEscolhido;
    @Getter @Setter private List<Long> idsEscolhidos = new ArrayList<>();

    // Diálogos de revisão de um jogo (contestar ou marcar como o mesmo jogo).
    @Getter private JogoVinculadoDTO jogoSelecionado;
    @Getter @Setter private String motivo;
    @Getter @Setter private Long idDuplicada;

    @PostConstruct
    public void init() {
        carregar();
    }

    public void carregar() {
        try {
            vinculos = vinculoClient.consultar();
            erroCarga = false;
        } catch (Exception e) {
            log.error("Erro ao carregar os vínculos", e);
            vinculos = new VinculosDTO();
            erroCarga = true;
        }
    }

    // ---------------------------------------------------------------- listas da tela

    /** Jogos que outros times registraram contra este: os que aguardam revisão primeiro. */
    public List<JogoVinculadoDTO> getJogosOrdenados() {
        return vinculos.getJogos().stream()
                .sorted(Comparator.comparing((JogoVinculadoDTO jogo) -> jogo.getSituacao() != null)
                        .thenComparing(JogoVinculadoDTO::getDataHora, Comparator.reverseOrder()))
                .toList();
    }

    public long getTotalParaRevisar() {
        return vinculos.getJogos().stream().filter(jogo -> jogo.getSituacao() == null).count();
    }

    /** Placar na visão deste time, com o mandante à esquerda. */
    public String placar(JogoVinculadoDTO jogo) {
        boolean souMandante = jogo.getMando() == br.com.arenamatch.enums.MandoPartida.MANDANTE;
        String eu = vinculos.getNomeTime();
        return souMandante
                ? eu + " " + jogo.getGolsMeuTime() + " x " + jogo.getGolsAdversario() + " " + jogo.getNomeTimeOrigem()
                : jogo.getNomeTimeOrigem() + " " + jogo.getGolsAdversario() + " x " + jogo.getGolsMeuTime() + " " + eu;
    }

    public boolean isSemNada() {
        return vinculos.getRecebidos().isEmpty() && vinculos.getJogos().isEmpty()
                && vinculos.getMeusAdversarios().isEmpty() && vinculos.getVinculadosAMim().isEmpty();
    }

    /** Nomes que podem entrar no pedido: o escolhido primeiro, depois os parecidos e os demais livres. */
    public List<AdversarioVinculoDTO> getNomesDisponiveis() {
        if (adversarioBase == null) return List.of();
        return vinculos.getMeusAdversarios().stream()
                .filter(item -> AdversarioVinculoDTO.LIVRE.equals(item.getSituacao()))
                .sorted(Comparator.comparing((AdversarioVinculoDTO item) -> !item.getId().equals(adversarioBase.getId()))
                        .thenComparing(item -> !isParecido(item))
                        .thenComparing(AdversarioVinculoDTO::getNome, String.CASE_INSENSITIVE_ORDER))
                .toList();
    }

    public boolean isParecido(AdversarioVinculoDTO item) {
        return adversarioBase != null && adversarioBase.getIdsParecidos().contains(item.getId());
    }

    public String rotuloNome(AdversarioVinculoDTO item) {
        String jogos = item.getTotalJogos() == 1 ? "1 jogo" : item.getTotalJogos() + " jogos";
        return item.getNome() + " (" + jogos + (isParecido(item) ? ", nome parecido" : "") + ")";
    }

    public String quantidade(long total, String singular, String plural) {
        return total + " " + (total == 1 ? singular : plural);
    }

    /** Nomes do adversário no pedido, entre aspas: "União", "União FC". */
    public String nomes(PedidoVinculoDTO pedido) {
        return pedido.getNomesAdversario().stream().map(nome -> "\"" + nome + "\"")
                .collect(java.util.stream.Collectors.joining(", "));
    }

    public String descricaoSituacao(JogoVinculadoDTO jogo) {
        return jogo.getSituacao() == null ? "Aguardando sua revisão" : jogo.getSituacao().getDescricao();
    }

    public String classeSituacao(JogoVinculadoDTO jogo) {
        if (jogo.getSituacao() == null) return "am-chip--warning";
        return switch (jogo.getSituacao()) {
            case CONFIRMADA -> "am-chip--success";
            case CONTESTADA -> "am-chip--danger";
            case DUPLICADA -> "am-chip--info";
        };
    }

    // ---------------------------------------------------------------- código do convite

    public void usarCodigo() {
        if (codigo == null || codigo.isBlank()) {
            msgErro("Informe o código do convite.");
            return;
        }
        if (executar(() -> vinculoClient.usarCodigo(codigo), "Não foi possível usar o código.")) {
            codigo = null;
            msgInfo(vinculos.getRecebidos().isEmpty() ? "Código registrado."
                    : "Convite encontrado. Confira o pedido abaixo e aceite para trazer os jogos.");
        }
    }

    // ---------------------------------------------------------------- pedidos

    public void aceitar(PedidoVinculoDTO pedido) {
        if (executar(() -> vinculoClient.aceitar(pedido.getId()), "Não foi possível aceitar o pedido.")) {
            msgInfo(pedido.getTotalJogos() > 0
                    ? "Vínculo aceito. Revise os jogos abaixo: só os confirmados entram no seu Meu Scout."
                    : "Vínculo aceito.");
        }
    }

    public void recusar(PedidoVinculoDTO pedido) {
        if (executar(() -> vinculoClient.recusar(pedido.getId()), "Não foi possível recusar o pedido.")) {
            msgInfo("Pedido recusado.");
        }
    }

    public void cancelar(Long idPedido) {
        if (executar(() -> vinculoClient.cancelar(idPedido), "Não foi possível cancelar o pedido.")) {
            msgInfo("Pedido cancelado.");
        }
    }

    public void desfazer(Long idAdversario) {
        if (executar(() -> vinculoClient.desfazer(idAdversario), "Não foi possível desfazer o vínculo.")) {
            msgInfo("Vínculo desfeito. Os jogos continuam com quem registrou.");
        }
    }

    // ---------------------------------------------------------------- diálogo "Vincular"

    public void abrirVincular(AdversarioVinculoDTO adversario) {
        adversarioBase = adversario;
        termoBusca = null;
        timesEncontrados = new ArrayList<>();
        buscaFeita = false;
        timeEscolhido = null;
        idsEscolhidos = new ArrayList<>(List.of(adversario.getId()));
    }

    public void buscarTimes() {
        timeEscolhido = null;
        String termo = termoBusca == null ? "" : termoBusca.strip();
        if (termo.length() < 3) {
            msgErro("Digite pelo menos 3 letras do nome do time.");
            return;
        }
        try {
            timesEncontrados = vinculoClient.buscarTimes(termo);
            buscaFeita = true;
        } catch (RestClientResponseException e) {
            msgErro(textoDaApi(e, "Não foi possível buscar os times."));
        } catch (Exception e) {
            log.error("Erro ao buscar times para vínculo", e);
            msgErro("Não foi possível buscar os times. Tente novamente.");
        }
    }

    public void escolherTime(TimeVinculoDTO time) {
        timeEscolhido = time;
    }

    public void trocarTime() {
        timeEscolhido = null;
    }

    public void solicitar() {
        if (timeEscolhido == null) {
            msgErro("Escolha o time cadastrado.");
            return;
        }
        if (idsEscolhidos == null || idsEscolhidos.isEmpty()) {
            msgErro("Marque pelo menos um nome do adversário.");
            return;
        }
        SolicitarVinculoDTO dto = new SolicitarVinculoDTO();
        dto.setIdTimeDestino(timeEscolhido.getId());
        dto.setIdsAdversarios(new ArrayList<>(idsEscolhidos));
        String nomeTime = timeEscolhido.getNome();
        if (executar(() -> vinculoClient.solicitar(dto), "Não foi possível enviar o pedido.")) {
            PrimeFaces.current().executeScript("PF('dlgVincular').hide();");
            msgInfo("Pedido enviado para " + nomeTime + ". O vínculo vale depois que o time aceitar.");
        }
    }

    // ---------------------------------------------------------------- revisão dos jogos

    public void confirmar(JogoVinculadoDTO jogo) {
        responder(jogo.getIdPartidaExterna(), SituacaoReconhecimento.CONFIRMADA, null, null,
                "Jogo confirmado. Ele já aparece no seu Meu Scout.");
    }

    public void abrirContestacao(JogoVinculadoDTO jogo) {
        jogoSelecionado = jogo;
        motivo = jogo.getSituacao() == SituacaoReconhecimento.CONTESTADA ? jogo.getMotivo() : null;
    }

    public void contestar() {
        if (jogoSelecionado == null) return;
        if (motivo == null || motivo.isBlank()) {
            msgErro("Conte o que está errado, por exemplo o placar certo.");
            return;
        }
        if (responder(jogoSelecionado.getIdPartidaExterna(), SituacaoReconhecimento.CONTESTADA, motivo, null,
                "Jogo contestado. Ele não entra no seu Meu Scout.")) {
            PrimeFaces.current().executeScript("PF('dlgContestar').hide();");
        }
    }

    public void abrirDuplicidade(JogoVinculadoDTO jogo) {
        jogoSelecionado = jogo;
        motivo = null;
        idDuplicada = jogo.getPossiveisDuplicados().isEmpty() ? null
                : jogo.getPossiveisDuplicados().getFirst().getIdPartidaExterna();
    }

    public void marcarDuplicado() {
        if (jogoSelecionado == null) return;
        if (idDuplicada == null) {
            msgErro("Escolha qual registro do seu time é o mesmo jogo.");
            return;
        }
        if (responder(jogoSelecionado.getIdPartidaExterna(), SituacaoReconhecimento.DUPLICADA, motivo, idDuplicada,
                "Pronto. O jogo fica só com o seu registro, sem contar duas vezes.")) {
            PrimeFaces.current().executeScript("PF('dlgDuplicado').hide();");
        }
    }

    private boolean responder(Long idPartida, SituacaoReconhecimento situacao, String texto, Long duplicada, String sucesso) {
        ReconhecimentoJogoDTO dto = new ReconhecimentoJogoDTO();
        dto.setSituacao(situacao);
        dto.setMotivo(texto);
        dto.setIdPartidaDuplicada(duplicada);
        if (executar(() -> vinculoClient.reconhecer(idPartida, dto), "Não foi possível salvar a resposta.")) {
            msgInfo(sucesso);
            return true;
        }
        return false;
    }

    // ---------------------------------------------------------------- apoio

    /** Chama a API e troca a tela pelos dados devolvidos. Em erro, mostra a mensagem e mantém o que foi digitado. */
    private boolean executar(Supplier<VinculosDTO> chamada, String mensagemPadrao) {
        try {
            vinculos = Objects.requireNonNullElseGet(chamada.get(), VinculosDTO::new);
            erroCarga = false;
            return true;
        } catch (RestClientResponseException e) {
            msgErro(textoDaApi(e, mensagemPadrao));
        } catch (Exception e) {
            log.error(mensagemPadrao, e);
            msgErro(mensagemPadrao + " Tente novamente.");
        }
        return false;
    }

    private static String textoDaApi(RestClientResponseException e, String padrao) {
        String texto = e.getResponseBodyAsString();
        return texto == null || texto.isBlank() || texto.length() > 300 ? padrao : texto;
    }

    private void msgInfo(String msg) {
        FacesContext.getCurrentInstance().addMessage(null, new FacesMessage(FacesMessage.SEVERITY_INFO, msg, null));
    }

    private void msgErro(String msg) {
        FacesContext.getCurrentInstance().addMessage(null, new FacesMessage(FacesMessage.SEVERITY_ERROR, msg, null));
    }
}
