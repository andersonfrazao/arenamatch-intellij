package br.com.arenamatch.jsf.beans;

import br.com.arenamatch.dto.ArquivoDTO;
import jakarta.faces.application.FacesMessage;
import jakarta.faces.context.FacesContext;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import org.primefaces.model.DefaultStreamedContent;
import org.primefaces.model.StreamedContent;
import org.springframework.http.HttpStatusCode;
import org.springframework.web.client.RestClientResponseException;

/** Apoio comum das telas da cobrança: mensagens no growl, erro amigável da API, redirecionamento e download. */
final class MensagemTela {

    private MensagemTela() {
    }

    static void info(String resumo, String detalhe) {
        adicionar(FacesMessage.SEVERITY_INFO, resumo, detalhe);
    }

    static void aviso(String resumo, String detalhe) {
        adicionar(FacesMessage.SEVERITY_WARN, resumo, detalhe);
    }

    /** Mostra a mensagem da API (texto do Service) ou a mensagem padrão, sem detalhe técnico. */
    static void erro(Exception e, String padrao) {
        String mensagem = padrao;
        if (e instanceof RestClientResponseException r) {
            String corpo = r.getResponseBodyAsString();
            boolean textoSimples = corpo != null && !corpo.isBlank() && !corpo.trim().startsWith("{")
                    && !corpo.trim().startsWith("<") && corpo.length() < 400;
            if (textoSimples) {
                mensagem = corpo.trim();
            } else if (r.getStatusCode().isSameCodeAs(HttpStatusCode.valueOf(503))) {
                mensagem = "O serviço de pagamento não respondeu. Tente novamente em instantes.";
            }
        }
        adicionar(FacesMessage.SEVERITY_ERROR, "Não foi possível concluir", mensagem);
    }

    static void adicionar(FacesMessage.Severity severidade, String resumo, String detalhe) {
        FacesContext.getCurrentInstance().addMessage(null, new FacesMessage(severidade, resumo, detalhe));
    }

    /** Redireciona para uma URL (interna ou do checkout do Mercado Pago). */
    static void redirecionar(String url) {
        try {
            FacesContext ctx = FacesContext.getCurrentInstance();
            ctx.getExternalContext().getFlash().setKeepMessages(true);
            ctx.getExternalContext().redirect(url);
        } catch (IOException e) {
            adicionar(FacesMessage.SEVERITY_ERROR, "Erro", "Não foi possível abrir a página.");
        }
    }

    static StreamedContent arquivo(ArquivoDTO a) {
        byte[] conteudo = a.conteudo() != null ? a.conteudo() : new byte[0];
        return DefaultStreamedContent.builder()
                .name(a.nome())
                .contentType(a.contentType())
                .contentLength((long) conteudo.length)
                .stream(() -> new ByteArrayInputStream(conteudo))
                .build();
    }

    static String parametro(String nome) {
        return FacesContext.getCurrentInstance().getExternalContext().getRequestParameterMap().get(nome);
    }
}
