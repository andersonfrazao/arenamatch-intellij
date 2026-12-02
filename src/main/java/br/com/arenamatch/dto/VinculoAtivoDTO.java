package br.com.arenamatch.dto;

import lombok.Data;

/** Adversário de outro time vinculado ao time autenticado (ARENA-73). */
@Data
public class VinculoAtivoDTO {
    private Long idAdversario;
    /** Nome que o outro time usou nos registros. */
    private String nomeAdversario;
    private String nomeTimeOrigem;
    private String escudoTimeOrigem;
}
