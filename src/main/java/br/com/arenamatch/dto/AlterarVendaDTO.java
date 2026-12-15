package br.com.arenamatch.dto;

import lombok.Data;

/** Abre ou fecha a venda do PRO para todos (ARENA-119). */
@Data
public class AlterarVendaDTO {
    private boolean vendaHabilitada;
}
