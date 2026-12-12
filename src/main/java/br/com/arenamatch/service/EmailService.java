package br.com.arenamatch.service;

import jakarta.mail.MessagingException;
import jakarta.mail.internet.MimeMessage;
import java.util.List;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Service;

import br.com.arenamatch.dto.FaleConoscoDTO;

@Service
public class EmailService {

    @Autowired
    private JavaMailSender mailSender;

    public void enviarCodigoRecuperacao(String destinatario, String codigo) {
        SimpleMailMessage mensagem = new SimpleMailMessage();
        mensagem.setTo(destinatario);
        mensagem.setSubject("Arena Match - Código de Recuperação de Senha");
        mensagem.setText("Olá!\n\nSeu código de recuperação de senha é: " + codigo + "\n\nEste código é válido por 15 minutos.");
        
        mailSender.send(mensagem);
    }
    
    public void enviarCodigoAtivacao(String destinatario, String codigo) {
        SimpleMailMessage mensagem = new SimpleMailMessage();
        mensagem.setTo(destinatario);
        mensagem.setSubject("Arena Match - Codigo de ativacao");
        mensagem.setText("Ola!\n\nSeu codigo de ativacao do Arena Match e: " + codigo + "\n\nEste codigo e valido por 15 minutos.");

        mailSender.send(mensagem);
    }

    public void enviarCodigoAcessoAdmin(String destinatario, String codigo) {
        SimpleMailMessage mensagem = new SimpleMailMessage();
        mensagem.setTo(destinatario);
        mensagem.setSubject("Arena Match - Codigo de acesso");
        mensagem.setText("Ola!\n\nSeu codigo de acesso e: " + codigo
                + "\n\nEste codigo e valido por 10 minutos e pode ser usado uma unica vez."
                + "\n\nSe voce nao tentou entrar, altere sua senha imediatamente.");

        mailSender.send(mensagem);
    }
    
    public void enviarEmailSuporte(FaleConoscoDTO dto) {
    	
        SimpleMailMessage mensagem = new SimpleMailMessage();
        mensagem.setTo(dto.getEmail());
        mensagem.setSubject(dto.getAssunto());
        mensagem.setText(dto.getTextoEmail());
        mensagem.setFrom(dto.getFrom());
        
        mailSender.send(mensagem);
    	
    }

    /** Anexo de e-mail (ex.: PDF e XML da nota fiscal, ARENA-110). */
    public record Anexo(String nome, String contentType, byte[] conteudo) {
    }

    /** Envio genérico em HTML (ARENA-112): e-mails da assinatura, da nota fiscal e alertas. */
    public void enviar(String destinatario, String assunto, String corpoHtml) {
        enviarComAnexos(destinatario, assunto, corpoHtml, List.of());
    }

    public void enviarComAnexos(String destinatario, String assunto, String corpoHtml, List<Anexo> anexos) {
        try {
            MimeMessage mensagem = mailSender.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(mensagem, !anexos.isEmpty(), "UTF-8");
            helper.setTo(destinatario);
            helper.setSubject(assunto);
            helper.setText(corpoHtml, true);
            for (Anexo anexo : anexos) {
                helper.addAttachment(anexo.nome(), new ByteArrayResource(anexo.conteudo()), anexo.contentType());
            }
            mailSender.send(mensagem);
        } catch (MessagingException e) {
            throw new IllegalStateException("Falha ao montar o e-mail", e);
        }
    }
}
