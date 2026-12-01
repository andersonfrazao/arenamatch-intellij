package br.com.arenamatch.jsf.beans;

import java.io.Serializable;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.springframework.web.client.RestClientResponseException;

import br.com.arenamatch.jsf.client.AgendaClient;
import br.com.arenamatch.jsf.client.LigaClient;
import br.com.arenamatch.jsf.client.PartidaClient;
import br.com.arenamatch.jsf.client.PartidaExternaClient;
import br.com.arenamatch.dto.PlacarPartidaExternaDTO;
import br.com.arenamatch.dto.ConviteLigaDTO;
import br.com.arenamatch.dto.EventoAgendaDTO;
import br.com.arenamatch.dto.ProximoJogoDTO;
import br.com.arenamatch.dto.ResumoAgendaDTO;
import br.com.arenamatch.dto.TimeResumoDTO;
import jakarta.annotation.PostConstruct;
import jakarta.faces.application.FacesMessage;
import jakarta.faces.context.FacesContext;
import jakarta.faces.view.ViewScoped;
import jakarta.inject.Inject;
import jakarta.inject.Named;
import lombok.Getter;
import lombok.Setter;
import lombok.extern.slf4j.Slf4j;

@Named
@ViewScoped
@Slf4j
public class MinhaAgendaBean implements Serializable {

    @Inject
    private AgendaClient agendaClient;
    
    @Inject
    private PartidaClient partidaClient;

    @Inject
    private SessaoBean sessaoBean;
    
    @Inject
    private LigaClient ligaClient;

    // --- VARIÁVEIS DO NOVO LAYOUT (CALENDÁRIO) ---
    
    @Getter
    private List<ResumoAgendaDTO> diasCalendario; 

    @Getter
    private List<EventoAgendaDTO> eventosDoDia; 

    @Getter @Setter
    private ResumoAgendaDTO diaSelecionado; 

    @Getter @Setter
    private Long meuTimeId;
    
    @Getter @Setter
    private EventoAgendaDTO eventoParaCancelar;

    @Getter @Setter
    private String motivoCancelamento;
    
    @Getter @Setter
    private EventoAgendaDTO eventoEmCancelamento;
    
    private List<ConviteLigaDTO> todosConvitesLiga = new ArrayList<>();
    
    @Getter 
    private List<ConviteLigaDTO> convitesLigaDoDia = new ArrayList<>();
    
    @Getter @Setter
    private LocalDate dataBaseCalendario = LocalDate.now();

    // AQUI: Usando o DTO corretamente para o painel do topo
    @Getter @Setter
    private List<ConviteLigaDTO> convitesLigaPendentes = new ArrayList<>();

    @Getter @Setter
    private List<ProximoJogoDTO> todosMeusJogos = new ArrayList<>();
    
    @Getter @Setter
    private Integer golsMandanteInformado;
    @Getter @Setter
    private Integer golsVisitanteInformado;

    // --- ARENA-71: jogos registrados pelo próprio time (placar e cancelamento) ---

    @Inject
    private PartidaExternaClient partidaExternaClient;

    /**
     * Placar digitado em cada cartão de jogo registrado, pelo id da partida externa. Um mapa
     * (e não um par de campos, como nos jogos oficiais) impede que os campos de um cartão
     * sobrescrevam os de outro jogo do mesmo dia.
     */
    private final Map<Long, PlacarPartidaExternaDTO> placaresManuais = new HashMap<>();

    /** Jogo registrado com o placar aberto para correção. */
    @Getter
    private Long idManualCorrigindoPlacar;

    /** Jogo registrado com a confirmação de cancelamento aberta. */
    @Getter
    private Long idManualEmCancelamento;

    
    @PostConstruct
    public void init() {
        this.diasCalendario = new ArrayList<>();
        this.eventosDoDia = new ArrayList<>();

        LocalDate dataSolicitada = buscarDataSolicitada();
        if (dataSolicitada != null) {
            this.dataBaseCalendario = dataSolicitada;
        }
        
        if (sessaoBean.isLogado()) {
            try {
                Long idUsuario = sessaoBean.getUsuarioLogado().getId();
                TimeResumoDTO meuTime = agendaClient.buscarMeuTime(idUsuario);
                
                if (meuTime != null) {
                    this.meuTimeId = meuTime.getId();
                    carregarCalendario();
                    if (dataSolicitada != null) {
                        selecionarData(dataSolicitada);
                    }
                }
            } catch (Exception e) {
                e.printStackTrace();
                msgErro("Erro ao carregar agenda: " + e.getMessage());
            }
        }
    }

    private LocalDate buscarDataSolicitada() {
        String data = FacesContext.getCurrentInstance()
                .getExternalContext()
                .getRequestParameterMap()
                .get("data");

        if (data == null || data.isBlank()) {
            return null;
        }

        try {
            return LocalDate.parse(data);
        } catch (Exception e) {
            log.warn("Data invalida recebida para abertura da agenda: {}", data);
            return null;
        }
    }

    private void selecionarData(LocalDate data) {
        this.diasCalendario.stream()
                .filter(dia -> data.equals(dia.getData()))
                .findFirst()
                .ifPresent(this::selecionarDia);
    }

    public void carregarCalendario() {
        try {
            log.info("Buscando no banco a partir de: {}", this.dataBaseCalendario);
            
            this.diasCalendario = agendaClient.buscarCalendario(meuTimeId, this.dataBaseCalendario);

            // Busca TODOS os convites de liga (pendentes, aceitos, recusados, etc)
            this.todosConvitesLiga = ligaClient.buscarConvitesParaAgenda(meuTimeId);

            // --- A MÁGICA AQUI: Filtra apenas os pendentes para exibir no topo da tela! ---
            if (this.todosConvitesLiga != null) {
                this.convitesLigaPendentes = this.todosConvitesLiga.stream()
                    .filter(c -> c.getStatus() != null && "PENDENTE".equals(c.getStatus().name()))
                    .toList();
            }

            // ARENA-99: após uma ação (placar, aceite, cancelamento) o dia aberto continua
            // aberto; só volta ao primeiro dia quando ele saiu do período exibido.
            if (!diasCalendario.isEmpty()) {
                LocalDate dataAberta = diaSelecionado != null ? diaSelecionado.getData() : null;
                selecionarDia(diasCalendario.stream()
                        .filter(dia -> dia.getData() != null && dia.getData().equals(dataAberta))
                        .findFirst()
                        .orElse(diasCalendario.get(0)));
            }
            carregarTodosMeusJogos();
        } catch (Exception e) {
            log.error("Erro ao buscar calendário para a data {}", this.dataBaseCalendario, e);
            msgErro("Erro ao buscar calendário.");
        }
    }
    
    public void carregarTodosMeusJogos() {
        if (meuTimeId == null) {
            this.todosMeusJogos = new ArrayList<>();
            return;
        }

        try {
            this.todosMeusJogos = agendaClient.buscarTodosMeusJogos(meuTimeId);
            if (this.todosMeusJogos == null) {
                this.todosMeusJogos = new ArrayList<>();
            }
        } catch (Exception e) {
            log.error("Erro ao buscar todos meus jogos do time {}", meuTimeId, e);
            this.todosMeusJogos = new ArrayList<>();
        }
    }

    public void selecionarDiaDoJogo(ProximoJogoDTO jogo) {
        if (jogo == null || jogo.getDataHora() == null) {
            return;
        }

        LocalDate dataJogo = jogo.getDataHora().toLocalDate();
        this.dataBaseCalendario = dataJogo;
        carregarCalendario();
        this.diasCalendario.stream()
                .filter(dia -> dia.getData().equals(dataJogo))
                .findFirst()
                .ifPresent(this::selecionarDia);
    }

    public String registrarJogo() {
        LocalDate data = diaSelecionado != null ? diaSelecionado.getData() : dataBaseCalendario;
        return "/registrar-jogo.xhtml?faces-redirect=true&data=" + data;
    }

    public void selecionarDia(ResumoAgendaDTO dia) {
        this.diaSelecionado = dia;
        try {
            this.eventosDoDia = agendaClient.buscarDetalhesDia(meuTimeId, dia.getData());
            
            this.convitesLigaDoDia = this.todosConvitesLiga.stream()
                .filter(c -> c.getDataConvite() != null && c.getDataConvite().toLocalDate().equals(dia.getData()))
                .toList();
                
        } catch (Exception e) {
            log.error("Erro ao carregar detalhes da agenda para o dia {}", dia.getData(), e);
            this.eventosDoDia = new ArrayList<>();
            this.convitesLigaDoDia = new ArrayList<>();
            msgErro("Erro ao carregar detalhes do dia.");
        }
    }
    
    // --- AÇÕES DOS BOTÕES (Aceitar/Recusar) ---

    public void aceitarConvite(EventoAgendaDTO evento) {
        try {
            agendaClient.aceitarDesafio(evento.getIdPartida());
            msgInfo("Convite aceito! Jogo confirmado.");
            carregarCalendario(); 
            if(diaSelecionado != null) {
                selecionarDia(diaSelecionado);
            }
            // SINCRONIZA O SININHO
            org.primefaces.PrimeFaces.current().executeScript("atualizarSininhoAjax();");
        } catch (RestClientResponseException e) {
            log.warn("Convite nao aceito por regra de negocio: status={}", e.getStatusCode());
            msgErro(mensagemErroResposta(e, "Erro ao aceitar convite."));
        } catch (Exception e) {
            log.error("Erro inesperado ao aceitar convite", e);
            msgErro("Erro ao aceitar convite.");
        }
    }

    public void recusarConvite(EventoAgendaDTO evento) {
        try {
            agendaClient.excluirPartida(evento.getIdPartida());
            msgInfo("Convite recusado e removido.");
            carregarCalendario();
            if(diaSelecionado != null) selecionarDia(diaSelecionado);
            // SINCRONIZA O SININHO
            org.primefaces.PrimeFaces.current().executeScript("atualizarSininhoAjax();");
        } catch (Exception e) {
            msgErro("Erro ao recusar convite.");
            e.printStackTrace();
        }
    }

    public void cancelarEnvio(EventoAgendaDTO evento) {
        try {
            agendaClient.excluirPartida(evento.getIdPartida());
            msgInfo("Desafio cancelado com sucesso.");
            carregarCalendario();
            if(diaSelecionado != null) selecionarDia(diaSelecionado);
            // SINCRONIZA O SININHO
            org.primefaces.PrimeFaces.current().executeScript("atualizarSininhoAjax();");
        } catch (Exception e) {
            msgErro("Erro ao cancelar desafio.");
        }
    }
    
    // --- MÉTODOS DE CANCELAMENTO ---

    public void prepararCancelamento(EventoAgendaDTO evento) {
        this.eventoEmCancelamento = evento;
        this.motivoCancelamento = ""; 
    }
    
    public void abortarCancelamento() {
        this.eventoEmCancelamento = null;
        this.motivoCancelamento = "";
    }    

    public void confirmarSolicitacaoCancelamento() {
        try {
            if (motivoCancelamento == null || motivoCancelamento.trim().isEmpty()) {
                msgErro("Informe o motivo do cancelamento.");
                return;
            }
            agendaClient.solicitarCancelamento(eventoEmCancelamento.getIdPartida(), meuTimeId, motivoCancelamento);
            msgInfo("Solicitação de cancelamento enviada. Aguardando adversário.");
            this.eventoEmCancelamento = null; 
            carregarCalendario();
            if (diaSelecionado != null) selecionarDia(diaSelecionado);
            // SINCRONIZA O SININHO
            org.primefaces.PrimeFaces.current().executeScript("atualizarSininhoAjax();");
        } catch (RestClientResponseException e) {
            msgErro(e.getResponseBodyAsString()); 
        } catch (Exception e) {
            msgErro("Erro inesperado: " + e.getMessage());
        }
    }

    public void aceitarCancelamento(EventoAgendaDTO evento) {
        try {
            agendaClient.responderCancelamento(evento.getIdPartida(), meuTimeId, true);
            msgInfo("Partida cancelada oficialmente.");
            carregarCalendario();
            if (diaSelecionado != null) selecionarDia(diaSelecionado);
            // SINCRONIZA O SININHO
            org.primefaces.PrimeFaces.current().executeScript("atualizarSininhoAjax();");
        } catch (Exception e) {
            msgErro("Erro ao confirmar cancelamento.");
        }
    }

    public void recusarCancelamento(EventoAgendaDTO evento) {
        try {
            agendaClient.responderCancelamento(evento.getIdPartida(), meuTimeId, false);
            msgInfo("Cancelamento recusado. O jogo continua de pé!");
            carregarCalendario();
            if (diaSelecionado != null) selecionarDia(diaSelecionado);
            // SINCRONIZA O SININHO
            org.primefaces.PrimeFaces.current().executeScript("atualizarSininhoAjax();");
        } catch (Exception e) {
            msgErro("Erro ao recusar cancelamento.");
        }
    }
    
    // --- MÉTODOS AUXILIARES PARA A TELA (PINTAR AS CAIXINHAS) ---
    public boolean temConviteLigaPendenteNoDia(LocalDate data) {
        return todosConvitesLiga.stream().anyMatch(c -> 
            c.getDataConvite() != null && 
            c.getDataConvite().toLocalDate().equals(data) && 
            "PENDENTE".equals(c.getStatus().name())); 
    }
    
    public boolean temConviteLigaRecusadoNoDia(LocalDate data) {
        return todosConvitesLiga.stream().anyMatch(c -> 
            c.getDataConvite() != null && 
            c.getDataConvite().toLocalDate().equals(data) && 
            "RECUSADO".equals(c.getStatus().name())); 
    }

    // --- MÉTODOS PARA O TOPO DA TELA (ATALHOS) ---
    public void aceitarConviteLigaTopo(ConviteLigaDTO convite) {
        aceitarConviteLiga(convite); // Reaproveita a lógica de baixo
    }

    public void recusarConviteLigaTopo(ConviteLigaDTO convite) {
        recusarConviteLiga(convite); // Reaproveita a lógica de baixo
    }
    
    // --- MÉTODOS ORIGINAIS DE ACEITAR/RECUSAR LIGA ---
    public void aceitarConviteLiga(ConviteLigaDTO convite) {
        try {
            log.info("Aceitando convite da liga ID {}", convite.getLiga().getId());
            ligaClient.responderConvite(convite.getId(), true);
            msgInfo("Você entrou na liga " + convite.getLiga().getNome() + "!");
            carregarCalendario();
            if(diaSelecionado != null) selecionarDia(diaSelecionado);
            // SINCRONIZA O SININHO
            org.primefaces.PrimeFaces.current().executeScript("atualizarSininhoAjax();");
        } catch (Exception e) {
            log.error("Erro ao aceitar convite da liga ID {}", convite.getId(), e);
            msgErro("Erro ao aceitar o convite da liga.");
        }
    }
    
    public void recusarConviteLiga(ConviteLigaDTO convite) {
        try {
            log.info("Recusando convite da liga ID {}", convite.getLiga().getId());
            ligaClient.responderConvite(convite.getId(), false);
            msgInfo("Convite de liga recusado.");
            carregarCalendario();
            if(diaSelecionado != null) selecionarDia(diaSelecionado);
            // SINCRONIZA O SININHO
            org.primefaces.PrimeFaces.current().executeScript("atualizarSininhoAjax();");
        } catch (Exception e) {
            log.error("Erro ao recusar convite da liga ID {}", convite.getId(), e);
            msgErro("Erro ao recusar o convite.");
        }
    }
    
    // --- MÉTODOS DE NAVEGAÇÃO ---
    public void avancarPeriodo() {
        this.dataBaseCalendario = this.dataBaseCalendario.plusDays(15);
        log.info(">> AVANÇANDO CALENDÁRIO PARA: {}", this.dataBaseCalendario);
        carregarCalendario();
    }

    public void voltarPeriodo() {
        this.dataBaseCalendario = this.dataBaseCalendario.minusDays(15);
        log.info("<< VOLTANDO CALENDÁRIO PARA: {}", this.dataBaseCalendario);
        carregarCalendario();
    }

    public void voltarParaHoje() {
        this.dataBaseCalendario = LocalDate.now();
        log.info("== VOLTANDO PARA HOJE: {}", this.dataBaseCalendario);
        carregarCalendario();
    }

    public boolean isMostrandoHoje() {
        return LocalDate.now().equals(this.dataBaseCalendario);
    }
    
    // --- NOVO: TEXTO DO MÊS/ANO PARA O CABEÇALHO ---
    public String getMesAnoPeriodo() {
        if (diasCalendario == null || diasCalendario.isEmpty()) {
            return "";
        }
        
        LocalDate inicio = diasCalendario.get(0).getData();
        LocalDate fim = diasCalendario.get(diasCalendario.size() - 1).getData();
        
        java.util.Locale ptBR = new java.util.Locale("pt", "BR");
        java.time.format.DateTimeFormatter fmtMes = java.time.format.DateTimeFormatter.ofPattern("MMMM", ptBR);
        
        String mesInicio = inicio.format(fmtMes);
        mesInicio = mesInicio.substring(0, 1).toUpperCase() + mesInicio.substring(1);
        
        if (inicio.getMonthValue() == fim.getMonthValue()) {
            return mesInicio + " " + inicio.getYear();
        } else {
            String mesFim = fim.format(fmtMes);
            mesFim = mesFim.substring(0, 1).toUpperCase() + mesFim.substring(1);
            
            if (inicio.getYear() == fim.getYear()) {
                return mesInicio + " / " + mesFim + " " + inicio.getYear();
            } else {
                return mesInicio + " " + inicio.getYear() + " / " + mesFim + " " + fim.getYear();
            }
        }
    }
    
    public void cancelarConvite(Long idPartida) {
        try {
            partidaClient.cancelarConvitePorId(idPartida);
            msgInfo("Convite cancelado com sucesso.");
            carregarCalendario();
            if(diaSelecionado != null) selecionarDia(diaSelecionado);
            // SINCRONIZA O SININHO
            org.primefaces.PrimeFaces.current().executeScript("atualizarSininhoAjax();");
        } catch (Exception e) {
            msgErro("Não foi possível cancelar o convite.");
            log.error("Não foi possível cancelar o convite", e);
        }
    }
    
    public void salvarPlacarInline(EventoAgendaDTO evento) {
        try {
            if (golsMandanteInformado == null || golsVisitanteInformado == null) {
                msgErro("Por favor, preencha ambos os gols.");
                return;
            }
            
            partidaClient.informarPlacar(evento.getIdPartida(), 
                                         golsMandanteInformado, 
                                         golsVisitanteInformado, 
                                         meuTimeId);
            
            msgInfo("Placar enviado! Aguardando confirmação do adversário.");
            
            // Limpa os campos e atualiza a lista
            golsMandanteInformado = null;
            golsVisitanteInformado = null;
            carregarCalendario();
            selecionarDia(diaSelecionado);
            
            // ==========================================
            // O GOL DE PLACA: AS DUAS LINHAS NOVAS AQUI
            // ==========================================
            // 1. Atualiza a contagem no backend
            sessaoBean.atualizarNotificacoesGlobais();
            
            // 2. O grito global para apagar o sininho da TELA com o ":" 
            //org.primefaces.PrimeFaces.current().ajax().update(":painelNotificacoesGlobais");
         // O seletor @([id$=...]) procura em qualquer lugar da tela sem se importar com formulários!
            org.primefaces.PrimeFaces.current().ajax().update("@([id$=painelNotificacoesGlobais])");
            // ==========================================

            // Sincroniza o sininho do adversário via WebSocket
            org.primefaces.PrimeFaces.current().executeScript("atualizarSininhoAjax();");
            
        } catch (Exception e) {
            msgErro("Erro ao salvar placar: " + e.getMessage());
        }
    }
    
    public void confirmarPlacarAgenda(EventoAgendaDTO evento) {
        try {
            partidaClient.confirmarPlacar(evento.getIdPartida());
         // --- A MÁGICA DA SINCRONIZAÇÃO ---
            // 1. Recalcula os números (faz o buscarNotificacoes() novamente)
            sessaoBean.atualizarNotificacoesGlobais();
            
            // 2. Avisa o PrimeFaces para redesenhar o sininho lá no topo da tela
            //org.primefaces.PrimeFaces.current().ajax().update(":painelNotificacoesGlobais");
         // O seletor @([id$=...]) procura em qualquer lugar da tela sem se importar com formulários!
            org.primefaces.PrimeFaces.current().ajax().update("@([id$=painelNotificacoesGlobais])");
            // ---------------------------------
            
            msgInfo("Placar confirmado com sucesso!");
            carregarCalendario();
            selecionarDia(diaSelecionado);
        } catch (Exception e) {
            msgErro("Erro ao confirmar placar.");
        }
    }

    public void contestarPlacarAgenda(EventoAgendaDTO evento) {
        try {
            partidaClient.contestarPlacar(evento.getIdPartida());
            
         // Repete a mesma lógica aqui para o sininho sumir ao contestar
            sessaoBean.atualizarNotificacoesGlobais();
            org.primefaces.PrimeFaces.current().ajax().update(":painelNotificacoesGlobais");
            
            msgInfo("Placar contestado. O jogo entrou em disputa.");
            carregarCalendario();
            selecionarDia(diaSelecionado);
        } catch (Exception e) {
            msgErro("Erro ao contestar placar.");
        }
    }
    
    // --- ARENA-71: PLACAR E CANCELAMENTO DOS JOGOS REGISTRADOS ---

    /** Campos do placar do cartão (gols do mandante e do visitante, na ordem do confronto). */
    public PlacarPartidaExternaDTO placarManual(EventoAgendaDTO evento) {
        return placaresManuais.computeIfAbsent(evento.getIdPartidaExterna(), id -> new PlacarPartidaExternaDTO());
    }

    /** Abre o placar já salvo para correção, com os valores atuais preenchidos. */
    public void corrigirPlacarManual(EventoAgendaDTO evento) {
        Long id = evento.getIdPartidaExterna();
        placaresManuais.put(id, new PlacarPartidaExternaDTO(evento.getGolsMandante(), evento.getGolsVisitante()));
        idManualCorrigindoPlacar = id;
        idManualEmCancelamento = null;
    }

    public void desistirCorrecaoPlacar() {
        if (idManualCorrigindoPlacar != null) {
            placaresManuais.remove(idManualCorrigindoPlacar);
        }
        idManualCorrigindoPlacar = null;
    }

    public void salvarPlacarManual(EventoAgendaDTO evento) {
        Long id = evento.getIdPartidaExterna();
        PlacarPartidaExternaDTO placar = placarManual(evento);
        if (placar.getGolsMandante() == null || placar.getGolsVisitante() == null) {
            msgErro("Informe os gols dos dois times. Para empate sem gols, preencha 0 nos dois campos.");
            return;
        }
        boolean correcao = id.equals(idManualCorrigindoPlacar);
        try {
            partidaExternaClient.informarPlacar(id, placar);
            placaresManuais.remove(id);
            idManualCorrigindoPlacar = null;
            msgInfo(correcao ? "Placar corrigido." : "Placar salvo. O jogo agora aparece como realizado.");
            carregarCalendario();
        } catch (RestClientResponseException e) {
            msgErro(textoDaApi(e, "Não foi possível salvar o placar. Tente novamente."));
        } catch (Exception e) {
            log.error("Erro ao salvar o placar do jogo registrado {}", id, e);
            msgErro("Não foi possível salvar o placar. Tente novamente.");
        }
    }

    public void prepararCancelamentoManual(EventoAgendaDTO evento) {
        idManualEmCancelamento = evento.getIdPartidaExterna();
        idManualCorrigindoPlacar = null;
    }

    public void desistirCancelamentoManual() {
        idManualEmCancelamento = null;
    }

    public void confirmarCancelamentoManual(EventoAgendaDTO evento) {
        Long id = evento.getIdPartidaExterna();
        try {
            partidaExternaClient.cancelar(id);
            idManualEmCancelamento = null;
            placaresManuais.remove(id);
            msgInfo("Jogo cancelado. O registro continua no histórico e o horário ficou livre.");
            carregarCalendario();
        } catch (RestClientResponseException e) {
            msgErro(textoDaApi(e, "Não foi possível cancelar o jogo. Tente novamente."));
        } catch (Exception e) {
            log.error("Erro ao cancelar o jogo registrado {}", id, e);
            msgErro("Não foi possível cancelar o jogo. Tente novamente.");
        }
    }

    private static String textoDaApi(RestClientResponseException e, String padrao) {
        String texto = e.getResponseBodyAsString();
        return texto == null || texto.isBlank() ? padrao : texto;
    }

    // --- MENSAGENS ---
    private void msgInfo(String msg) {
        FacesContext.getCurrentInstance().addMessage(null, 
            new FacesMessage(FacesMessage.SEVERITY_INFO, "Sucesso", msg));
    }
    
    private void msgErro(String msg) {
        FacesContext.getCurrentInstance().addMessage(null, 
            new FacesMessage(FacesMessage.SEVERITY_ERROR, "Erro", msg));
    }

    private String mensagemErroResposta(RestClientResponseException e, String mensagemPadrao) {
        String mensagemServidor = e.getResponseBodyAsString();
        return mensagemServidor == null || mensagemServidor.isBlank()
                ? mensagemPadrao
                : mensagemServidor;
    }
}
