package br.com.arenamatch.jsf.beans;

import br.com.arenamatch.dto.CadastroDTO;
import br.com.arenamatch.dto.DisponibilidadeDTO;
import br.com.arenamatch.dto.EnderecoDTO;
import br.com.arenamatch.enums.Categoria;
import br.com.arenamatch.enums.Modalidade;
import br.com.arenamatch.jsf.client.CadastroClient;
import jakarta.annotation.PostConstruct;
import jakarta.faces.application.FacesMessage;
import jakarta.faces.context.FacesContext;
import jakarta.faces.view.ViewScoped;
import jakarta.inject.Inject;
import jakarta.inject.Named;
import java.io.Serializable;
import java.util.ArrayList;
import java.util.List;
import lombok.Getter;
import lombok.Setter;
import org.primefaces.PrimeFaces;
import org.primefaces.event.FileUploadEvent;
import org.primefaces.event.FlowEvent;
import org.springframework.beans.factory.annotation.Value;

@Named
@ViewScoped
public class CadastroBean implements Serializable {

    @Getter @Setter
    private CadastroDTO dto = new CadastroDTO();

    @Getter @Setter
    private String confirmarSenha;

    @Getter @Setter
    private String stepAtual = "responsavel";

    @Getter @Setter private Categoria tempCategoria;
    @Getter @Setter private Modalidade tempModalidade;
    private List<Modalidade> modalidadesSalvas = new ArrayList<>();
    @Getter @Setter private String tempDia;
    @Getter @Setter private String tempInicio;
    @Getter @Setter private String tempFim;

    @Getter @Setter
    private List<DisponibilidadeDTO> agenda = new ArrayList<>();

    @Inject private CadastroClient cadastroClient;
    @Inject private SessaoBean sessaoBean;

    @Getter
    @Value("${arenamatch.validation.email-activation-enabled:true}")
    private boolean ativacaoEmailHabilitada;

    @PostConstruct
    public void init() {
        if (sessaoBean.isLogado() && sessaoBean.getUsuarioLogado() != null) {
            try {
                Long idUsuario = sessaoBean.getUsuarioLogado().getId();
                this.dto = cadastroClient.buscarDadosParaEdicao(idUsuario);
                this.modalidadesSalvas = new ArrayList<>(dto.getModalidades());

                if (this.dto.getDisponibilidades() != null) {
                    this.agenda = new ArrayList<>(this.dto.getDisponibilidades());
                }
            } catch (Exception e) {
                msgErro("Erro ao carregar seus dados para edição.");
            }
        } else {
            this.dto = new CadastroDTO();
            this.agenda = new ArrayList<>();
            // ARENA-73: o link do convite traz o código (?convite=...); a pessoa também pode digitá-lo.
            String convite = FacesContext.getCurrentInstance().getExternalContext()
                    .getRequestParameterMap().get("convite");
            if (convite != null && !convite.isBlank()) {
                this.dto.setCodigoConvite(convite.strip().length() > 20 ? convite.strip().substring(0, 20) : convite.strip());
            }
        }
    }

    public String onFlowProcess(FlowEvent event) {
        String abaAtual = event.getOldStep();
        String proximaAba = event.getNewStep();

        if ("responsavel".equals(abaAtual) && "time".equals(proximaAba)) {
            try {
                cadastroClient.validarResponsavel(dto, confirmarSenha, !sessaoBean.isLogado());
            } catch (RuntimeException e) {
                msgErro(mensagemDoErro(e));
                return "responsavel";
            }
        }

        if ("time".equals(abaAtual) && "agenda".equals(proximaAba)) {
            try {
                cadastroClient.validarTime(dto);
            } catch (RuntimeException e) {
                msgErro(mensagemDoErro(e));
                PrimeFaces.current().executeScript("setTimeout(focarLunetaCep, 150);");
                return "time";
            }
        }

        this.stepAtual = proximaAba;
        return proximaAba;
    }

    public void adicionarHorario() {
        try {
            DisponibilidadeDTO novoItem = cadastroClient.criarDisponibilidade(
                    dto, agenda, tempCategoria, tempModalidade, tempDia, tempInicio, tempFim);
            this.agenda.add(novoItem);
            this.tempInicio = "";
            this.tempFim = "";
            this.tempCategoria = null;
        } catch (RuntimeException e) {
            msgErro(mensagemDoErro(e));
        }
    }

    public void removerHorario(DisponibilidadeDTO item) {
        agenda.remove(item);
    }

    public Modalidade[] getModalidades() {
        return Modalidade.values();
    }

    public Categoria[] getCategorias() {
        return Categoria.values();
    }

    public void uploadEscudo(FileUploadEvent event) {
        try {
            String escudo = cadastroClient.uploadEscudo(event.getFile());
            dto.setEscudo(escudo);
            msgInfo("Escudo enviado com sucesso.");
        } catch (RuntimeException e) {
            msgErro(mensagemDoErro(e));
        }
    }

    public String getCpfMascarado() {
        if (dto == null || dto.getCpf() == null) {
            return "";
        }

        String cpfLimpo = dto.getCpf().replaceAll("\\D", "");
        if (cpfLimpo.length() < 3) {
            return cpfLimpo;
        }

        String inicio = cpfLimpo.substring(0, 3);
        String fim = cpfLimpo.length() > 9 ? cpfLimpo.substring(cpfLimpo.length() - 2) : "";
        return inicio + ".***.***-" + fim;
    }

    public void buscarCep() {
        if (dto.getCep() != null && !dto.getCep().isEmpty()) {
            String cepLimpo = dto.getCep().replaceAll("\\D", "");
            if (cepLimpo.length() == 8) {
                try {
                    EnderecoDTO endereco = cadastroClient.buscarEnderecoPorCep(cepLimpo);
                    if (endereco != null && !endereco.isErro()) {
                        preencherEndereco(endereco);
                        dto.setLatitude(null);
                        dto.setLongitude(null);
                    } else {
                        informarCepNaoEncontrado();
                    }
                } catch (org.springframework.web.client.RestClientResponseException e) {
                    if (e.getStatusCode().value() == 400 || e.getStatusCode().value() == 404) {
                        informarCepNaoEncontrado();
                    } else {
                        msgErro("Não foi possível consultar o CEP agora. Tente novamente em instantes.");
                    }
                } catch (org.springframework.web.client.RestClientException e) {
                    msgErro("Não foi possível consultar o CEP agora. Tente novamente em instantes.");
                }
            } else {
                msgErro("Digite um CEP completo com 8 números para realizar a busca.");
            }
        } else {
            msgErro("Digite o CEP antes de clicar na luneta.");
        }
    }

    private void informarCepNaoEncontrado() {
        msgErro("CEP não encontrado. Confira os números e tente novamente ou use a localização atual do seu smartphone.");
    }

    public void buscarEnderecoPorLocalizacao() {
        if (dto.getLatitude() == null || dto.getLongitude() == null) {
            msgErro("Não foi possível obter sua localização atual.");
            return;
        }

        EnderecoDTO endereco = cadastroClient.buscarEnderecoPorCoordenadas(dto.getLatitude(), dto.getLongitude());
        preencherEndereco(endereco);
        msgInfo("Localização atual usada para preencher o endereço.");
    }

    public String finalizar() {
        try {
            java.util.Set<Modalidade> modalidades = new java.util.LinkedHashSet<>(modalidadesSalvas);
            agenda.stream().map(DisponibilidadeDTO::getModalidade)
                    .filter(java.util.Objects::nonNull).forEach(modalidades::add);
            dto.setModalidades(new ArrayList<>(modalidades));
            dto.setDisponibilidades(agenda);
            cadastroClient.validarFinalizacao(dto, agenda, !sessaoBean.isLogado());
            this.dto.setDisponibilidades(agenda);

            if (sessaoBean.isLogado()) {
                Long idUsuario = sessaoBean.getUsuarioLogado().getId();
                cadastroClient.atualizarConta(idUsuario, this.dto);
                sessaoBean.getUsuarioLogado().setNome(this.dto.getNomeResponsavel());

                msgInfo("Dados atualizados com sucesso!");
                FacesContext.getCurrentInstance().getExternalContext().getFlash().setKeepMessages(true);
                return "/minha-agenda.xhtml?faces-redirect=true";
            }

            cadastroClient.salvarTime(this.dto);
            FacesContext.getCurrentInstance().getExternalContext().getFlash().setKeepMessages(true);
            if (ativacaoEmailHabilitada) {
                msgInfo("Cadastro finalizado com sucesso! Foi enviado um codigo para seu e-mail para a ativacao da conta no primeiro acesso.");
                return "/ativar-conta.xhtml?faces-redirect=true";
            }
            msgInfo("Cadastro finalizado com sucesso! Faca login.");
            return "/login.xhtml?faces-redirect=true";
        } catch (org.springframework.web.client.RestClientResponseException e) {
            String msgServidor = e.getResponseBodyAsString();
            if (msgServidor == null || msgServidor.trim().isEmpty()) {
                msgErro("Erro ao processar a requisição. Código: " + e.getStatusCode());
            } else {
                msgErro(msgServidor);
            }
            return null;
        } catch (Exception e) {
            msgErro(e.getMessage() != null ? e.getMessage() : "Erro ao finalizar o processo.");
            return null;
        }
    }

    public String desativarConta() {
        if (!sessaoBean.isLogado() || sessaoBean.getUsuarioLogado() == null) {
            return "/login.xhtml?faces-redirect=true";
        }

        try {
            cadastroClient.desativarConta();
            return sessaoBean.logout();
        } catch (Exception e) {
            msgErro("Erro ao desativar a conta. Tente novamente.");
            return null;
        }
    }

    private void preencherEndereco(EnderecoDTO endereco) {
        dto.setCep(endereco.getCep());
        dto.setLogradouro(endereco.getLogradouro());
        dto.setBairro(endereco.getBairro());
        dto.setCidade(endereco.getLocalidade());
        dto.setUf(endereco.getUf());
        dto.setRegiao(endereco.getRegiao());
    }

    // ARENA-99: o backend responde a regra violada em texto puro; getMessage() do RestClient
    // mostrava "400 Bad Request: ..." na tela. Usa o corpo da resposta quando houver.
    static String mensagemDoErro(RuntimeException e) {
        if (e instanceof org.springframework.web.client.RestClientResponseException resposta) {
            String corpo = resposta.getResponseBodyAsString();
            if (corpo != null && !corpo.isBlank()) {
                return corpo.trim();
            }
        }
        return e.getMessage();
    }

    private void msgErro(String msg) {
        FacesContext.getCurrentInstance().addMessage(null,
                new FacesMessage(FacesMessage.SEVERITY_ERROR, "Atenção", msg));
    }

    private void msgInfo(String msg) {
        FacesContext.getCurrentInstance().addMessage(null,
                new FacesMessage(FacesMessage.SEVERITY_INFO, "Sucesso", msg));
    }
}
