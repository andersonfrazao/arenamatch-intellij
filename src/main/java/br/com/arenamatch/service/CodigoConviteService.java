package br.com.arenamatch.service;

import br.com.arenamatch.repository.AdversarioExternoRepository;
import java.security.SecureRandom;
import java.util.Locale;
import org.springframework.stereotype.Service;

/**
 * Código do convite do adversário externo (ARENA-73): 8 letras e números, sem os caracteres que se confundem
 * ao digitar (0/O, 1/I/L). Vai no link do convite e pode ser digitado no cadastro.
 */
@Service
public class CodigoConviteService {
    static final String ALFABETO = "ABCDEFGHJKMNPQRSTUVWXYZ23456789";
    static final int TAMANHO = 8;

    private final SecureRandom aleatorio = new SecureRandom();
    private final AdversarioExternoRepository adversarios;

    public CodigoConviteService(AdversarioExternoRepository adversarios) {
        this.adversarios = adversarios;
    }

    /** Código novo, que ainda não existe em nenhum adversário. */
    public String gerar() {
        String codigo;
        do {
            StringBuilder texto = new StringBuilder(TAMANHO);
            for (int i = 0; i < TAMANHO; i++) {
                texto.append(ALFABETO.charAt(aleatorio.nextInt(ALFABETO.length())));
            }
            codigo = texto.toString();
        } while (adversarios.existsByCodigoConvite(codigo));
        return codigo;
    }

    /**
     * Aceita o código como a pessoa digitou (minúsculas, espaços, hífen). Devolve {@code null} se não tiver
     * o formato de um código.
     */
    public static String normalizar(String digitado) {
        if (digitado == null) {
            return null;
        }
        String codigo = digitado.replaceAll("[\\s-]", "").toUpperCase(Locale.ROOT);
        if (codigo.length() != TAMANHO) {
            return null;
        }
        for (char caractere : codigo.toCharArray()) {
            if (ALFABETO.indexOf(caractere) < 0) {
                return null;
            }
        }
        return codigo;
    }
}
