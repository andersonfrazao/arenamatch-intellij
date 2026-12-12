package br.com.arenamatch.dto;

import br.com.arenamatch.enums.EstadoCobranca;
import br.com.arenamatch.enums.EstadoPagamento;
import br.com.arenamatch.enums.MeioPagamento;
import br.com.arenamatch.enums.ModalidadeAssinatura;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import lombok.Data;

@Data
public class CobrancaResumoDTO {
    private Long id;
    private Long assinaturaId;
    private Integer sequencia;
    private ModalidadeAssinatura modalidade;
    private LocalDateTime inicioPeriodo;
    private LocalDateTime fimPeriodo;
    private LocalDateTime venceEm;
    private BigDecimal valor;
    private EstadoCobranca estado;
    private EstadoPagamento pagamentoEstado;
    private MeioPagamento meio;
    private LocalDateTime aprovadoEm;
    private String devolucao;
}
