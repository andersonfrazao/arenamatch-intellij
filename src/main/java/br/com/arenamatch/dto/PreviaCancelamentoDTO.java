package br.com.arenamatch.dto;

import br.com.arenamatch.enums.ModalidadeAssinatura;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import lombok.Data;

/** Mostrada ANTES de confirmar o cancelamento (ARENA-114). */
@Data
public class PreviaCancelamentoDTO {
    private ModalidadeAssinatura modalidade;
    private LocalDateTime acessoAte;
    private boolean podeArrepender;
    private BigDecimal valorDevolver;
    private LocalDateTime prazoArrependimento;
    private String motivoSemArrependimento;
    /** Em atraso, cancelar encerra na hora (não há período pago a manter). */
    private boolean encerraAgora;
}
