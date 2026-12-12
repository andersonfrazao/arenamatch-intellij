package br.com.arenamatch.dto;

import java.time.LocalDate;
import lombok.Data;

/** Admin "Estender teste" (ARENA-112): nova data final OU número de dias; motivo obrigatório. */
@Data
public class EstenderTesteDTO {
    private LocalDate novaDataFim;
    private Integer dias;
    private String motivo;
}
