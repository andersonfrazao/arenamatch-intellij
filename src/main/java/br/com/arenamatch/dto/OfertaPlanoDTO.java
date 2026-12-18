package br.com.arenamatch.dto;

import br.com.arenamatch.enums.Periodicidade;
import br.com.arenamatch.enums.PlanoAssinatura;
import java.math.BigDecimal;
import lombok.Data;

@Data
public class OfertaPlanoDTO {
    private Long id;
    private PlanoAssinatura plano;
    private Periodicidade periodicidade;
    private BigDecimal valor;
    private String moeda;
}
