package br.com.arenamatch.dto;

import br.com.arenamatch.enums.ModalidadeAssinatura;
import lombok.Data;
import lombok.ToString;

/**
 * Contratação do PRO mensal (ARENA-113/116). O e-mail do pagador não é gravado. No cartão (ARENA-122), o
 * {@code tokenCartao} é o token de uso único do formulário do Mercado Pago: nunca vai para log nem para o banco.
 */
@Data
public class ContratacaoDTO {
    private ModalidadeAssinatura modalidade;
    private String cpf;
    private String emailPagador;
    private boolean aceiteTermos;
    private String versaoTermos;
    @ToString.Exclude
    private String tokenCartao;
}
