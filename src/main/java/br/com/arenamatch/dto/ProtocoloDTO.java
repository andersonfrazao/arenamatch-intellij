package br.com.arenamatch.dto;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import lombok.Data;

@Data
public class ProtocoloDTO {
    private String protocolo;
    private LocalDateTime acessoAte;
    private BigDecimal valorDevolver;
}
