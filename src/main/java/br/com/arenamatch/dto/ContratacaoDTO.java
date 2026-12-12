package br.com.arenamatch.dto;

import br.com.arenamatch.enums.ModalidadeAssinatura;
import lombok.Data;

/** Contratação do PRO mensal (ARENA-113/116). O e-mail do Mercado Pago não é gravado. */
@Data
public class ContratacaoDTO {
    private ModalidadeAssinatura modalidade;
    private String cpf;
    private String emailPagador;
    private boolean aceiteTermos;
    private String versaoTermos;
}
