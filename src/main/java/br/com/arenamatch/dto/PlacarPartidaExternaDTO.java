package br.com.arenamatch.dto;

import java.io.Serializable;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * Placar de uma partida externa, informado ou corrigido pelo time proprietário (ARENA-71).
 * Os gols seguem o confronto (mandante x visitante), e não "meu time x adversário": a tela
 * mostra os nomes dos dois times, na ordem do confronto, ao lado de cada campo.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class PlacarPartidaExternaDTO implements Serializable {
    private Integer golsMandante;
    private Integer golsVisitante;
}
