package br.com.arenamatch.enums;

import lombok.AllArgsConstructor;
import lombok.Getter;

/** Situação do pedido de vínculo do adversário externo (ARENA-73). Quem responde é sempre o time de destino. */
@Getter
@AllArgsConstructor
public enum StatusVinculo {
    PENDENTE("Aguardando resposta"),
    ACEITA("Aceito"),
    RECUSADA("Recusado"),
    CANCELADA("Cancelado");

    private final String descricao;
}
