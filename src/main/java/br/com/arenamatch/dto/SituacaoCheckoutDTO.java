package br.com.arenamatch.dto;

import br.com.arenamatch.enums.PlanoAssinatura;
import br.com.arenamatch.enums.StatusPagamento;
import java.time.LocalDateTime;
import lombok.Data;

@Data
public class SituacaoCheckoutDTO {
    public static final String AGUARDANDO = "AGUARDANDO";
    public static final String CONFIRMADO = "CONFIRMADO";
    public static final String RECUSADO = "RECUSADO";
    public static final String EXPIRADO = "EXPIRADO";

    private String situacao;
    private LocalDateTime acessoAte;
    private PlanoAssinatura planoAssinatura;
    private StatusPagamento statusPagamento;
}
