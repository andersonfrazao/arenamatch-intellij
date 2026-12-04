package br.com.arenamatch.enums;

import lombok.AllArgsConstructor;
import lombok.Getter;

/** Como o pedido de vínculo do adversário externo foi criado (ARENA-73). */
@Getter
@AllArgsConstructor
public enum OrigemVinculo {
    /** O time convidado usou o código do convite (no cadastro ou depois). */
    CONVITE("Pelo código do convite"),
    /** O dono dos registros escolheu o time na busca. */
    BUSCA("Pela busca de times");

    private final String descricao;
}
