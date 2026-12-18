package br.com.arenamatch.dto;

import lombok.Data;

/** Inclui uma conta piloto da venda do PRO (ARENA-119). */
@Data
public class IncluirPilotoVendaDTO {
    private Long usuarioId;
    private String observacao;
}
