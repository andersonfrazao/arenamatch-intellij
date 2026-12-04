package br.com.arenamatch.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/** Registro do próprio time que pode ser o mesmo jogo de um jogo vinculado (ARENA-73). */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class DuplicidadeVinculoDTO {
    private Long idPartidaExterna;
    private String descricao;
}
