package br.com.arenamatch.dto;

import lombok.Data;

/** Time cadastrado encontrado na busca do vínculo (ARENA-73): o suficiente para conferir a identidade. */
@Data
public class TimeVinculoDTO {
    private Long id;
    private String nome;
    private String escudo;
    private String cidade;
    private String uf;
}
