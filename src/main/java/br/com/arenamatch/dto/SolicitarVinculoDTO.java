package br.com.arenamatch.dto;

import java.util.ArrayList;
import java.util.List;
import lombok.Data;

/** Pedido de vínculo feito pelo dono dos registros: o time escolhido e os nomes do adversário (ARENA-73). */
@Data
public class SolicitarVinculoDTO {
    private Long idTimeDestino;
    private List<Long> idsAdversarios = new ArrayList<>();
}
